// The bootstrap of the script runtime, which runs before the area files of the prelude.
//
// The runtime defines its host functions as globals with dotted names: core.<namespace>.<function> for the game API, random.<function> and
// Math.random for the script RNG, and sc4j.<function> for the runtime itself. The bootstrap moves the first ones into the globals core (each
// namespace closed to new properties, with read-only, non-enumerable and permanent members), random and Math.random, keeps the runtime's own
// ones to itself, and removes the globals that read the clock (Date), compile code from strings (eval) or follow the garbage collector
// (WeakRef, FinalizationRegistry). random.nextInt and random.chance convert their argument to a number. The constructors of the function
// kinds, which compile code from strings, become functions that throw a TypeError, also as the constructor of their prototypes; the
// prototypes and instanceof Function stay. The records of core.events.getFrameEvents are the same frozen objects for the whole frame, apart
// for shared and local code, those of core.local.getInputEvents the frozen input records the local input hooks had, and those of
// core.unit.getOrderQueue frozen.
//
// Each area file calls definePreludeArea(area) with a function of core and of the names the earlier files made, a read-only object, which
// returns {exports, shared}: its exports become read-only globals and, with its shared names, names of the later files. The names start
// with datTables, the DAT tables of the type objects.
//
// A module is a script of the package that loads at its first require. The runtime checks its source alone, then evaluates it wrapped in a
// function on its first line, so that its lines stay (ScriptModule.java); the function receives module, exports, require, log and
// defineHooks, and its body defines the accessors of the module's names on the module's scope object, whose prototype is the global object,
// and runs with this set to the scope object. The hooks, timers and handlers of the module run with this set to it too. An own property of
// the scope object with the form of a hook name that no hook has, on and an upper-case letter, that holds a function is warned of once when
// the module has loaded; it is not called. A module that throws while it loads is forgotten. The loaded modules, in the order their loading
// started, are those the prelude calls the hooks of; a function's module is the one of its script name.
//
// Every hook, timer and handler runs as a guarded call, which the runtime keeps on its stack of calls (sc4j.enterCall, sc4j.exitCall): an
// error it throws is reported with the call name and the module and ends only the call, and then the promise jobs it queued run; onStart may
// register types. A timer or handler also has a usage name for the runtime's warnings of heavy calls, named once when it is added
// (nameCallback, which the area files receive): its function's own name, else its line in its module. The entry points that the runtime
// calls are read-only globals, which throw a TypeError when a script calls them:
// __sc4jLoad(main), __sc4jFrame(frame), __sc4jDecide(kind, record), the local __sc4jLocalFrame(frame, localFrameCount),
// __sc4jRender(localFrameCount) and __sc4jLocalInput(record, localFrameCount) with the runtime's count of local frames, and
// __sc4jResetCalls() after a call that the runtime ended. __sc4jDefineModule(factory) receives the function of the module wrapper.
//
// The console of DevTools runs between __sc4jEnterConsole(local), which runs the following code as local or shared code and returns the
// console's scope object, and __sc4jExitConsole(), which returns to the code that ran before; consoles may nest. The scope object has the
// console's own names ($_, modules, globalThis and the names the console code defines), then the top-level names of the main module, then
// the globals; modules has the scope object of each loaded module by name. Assigning a top-level name of a module or a global that exists
// changes it in shared code and throws a TypeError in local code.
(function (global) {
    'use strict';

    const reflectApply = Reflect.apply;
    const defineProperty = Object.defineProperty;
    const getOwnPropertyNames = Object.getOwnPropertyNames;
    const getPrototypeOf = Object.getPrototypeOf;
    const getOwnPropertyDescriptor = Object.getOwnPropertyDescriptor;
    const createObject = Object.create;
    const setPrototypeOf = Object.setPrototypeOf;
    const freeze = Object.freeze;
    const preventExtensions = Object.preventExtensions;
    const keys = Object.keys;
    const hasOwnProperty = Object.prototype.hasOwnProperty;
    const objectToString = Object.prototype.toString;
    const functionBind = Function.prototype.bind;
    const reflectSet = Reflect.set;
    const reflectDefineProperty = Reflect.defineProperty;
    const ProxyType = Proxy;
    const arraySlice = Array.prototype.slice;
    const toText = String;
    const toNumber = Number;
    const readFileName = getOwnPropertyDescriptor(Function.prototype, 'fileName').get;
    const readLineNumber = getOwnPropertyDescriptor(Function.prototype, 'lineNumber').get;
    const TypeErrorType = TypeError;
    const ErrorType = Error;
    const ERROR_TYPES = {SyntaxError: SyntaxError, RangeError: RangeError, TypeError: TypeError, ReferenceError: ReferenceError};

    const HOST_SEPARATOR = '.';
    const CORE_NAME = 'core';
    const LOAD_CALL = 'Loading';
    const START_HOOK = 'onStart';
    const LOG_INFO = 0;
    const LOG_WARNING = 1;
    const LOG_ERROR = 2;
    const REMOVED_GLOBALS = ['Date', 'eval', 'WeakRef', 'FinalizationRegistry'];
    const STRING_CODE_MESSAGE = 'Creating functions from strings is not supported.';

    // Takes a global away and returns its value.
    function takeGlobal(name) {
        const value = global[name];

        delete global[name];

        return value;
    }

    // Defines a read-only, non-enumerable and permanent property.
    function defineMember(object, name, value) {
        defineProperty(object, name, {value: value, writable: false, enumerable: false, configurable: false});
    }

    // Defines a writable, non-enumerable and configurable property, as the standard objects have their functions.
    function defineFunctionMember(object, name, value) {
        defineProperty(object, name, {value: value, writable: true, enumerable: false, configurable: true});
    }

    const getSetup = takeGlobal('sc4j.getSetup');
    const enterCall = takeGlobal('sc4j.enterCall');
    const exitCall = takeGlobal('sc4j.exitCall');
    const reportError = takeGlobal('sc4j.reportError');
    const resolveModule = takeGlobal('sc4j.resolveModule');
    const loadModuleSource = takeGlobal('sc4j.loadModule');
    const writeLog = takeGlobal('sc4j.log');
    const setTypeRegistration = takeGlobal('sc4j.setTypeRegistration');
    const setDecisionHooks = takeGlobal('sc4j.setDecisionHooks');
    const reportDecision = takeGlobal('sc4j.reportDecision');
    const reportInput = takeGlobal('sc4j.reportInput');
    const addInput = takeGlobal('sc4j.addInput');
    const takeEntry = takeGlobal('sc4j.takeEntry');
    const setup = getSetup();
    const hookNames = setup.hookNames;
    const knownHooks = createObject(null);

    for (let index = 0; index < hookNames.length; index++) {
        knownHooks[hookNames[index]] = true;
    }

    // The state of the running code: whether local code runs, whether the script may register types, the record objects of the frame events
    // of shared and of local code, and the record objects of the local inputs of the current local frame and of those that wait for the next
    // one, by index, which belong to the local frame count of the runtime that inputFrame holds.
    let local = false;
    let registration = false;
    let frameEvents = null;
    let localFrameEvents = null;
    let inputFrame = 0;
    let frameInputObjects = [];
    let waitingInputObjects = [];

    // The state of the console: its scope object over its own names, the name of the main module and, per entered console, whether local
    // code ran before it.
    let consoleScope = null;
    let consoleNames = null;
    let mainName = null;
    const localsBeforeConsole = [];

    // Gives a wrapper of a host function the host function's name and length.
    function copyIdentity(wrapper, target) {
        defineProperty(wrapper, 'name', {value: target.name});
        defineProperty(wrapper, 'length', {value: target.length});

        return wrapper;
    }

    // Freezes the records of an array and returns the array.
    function freezeRecords(records) {
        for (let index = 0; index < records.length; index++) {
            freeze(records[index]);
        }

        return records;
    }

    // The core functions whose records the scripts see frozen, by their global names.
    const CORE_WRAPPERS = {
        'core.events.getFrameEvents': function (getFrameEvents) {
            return copyIdentity(function () {
                let records = local ? localFrameEvents : frameEvents;

                if (records === null) {
                    records = freezeRecords(getFrameEvents());

                    if (local) {
                        localFrameEvents = records;
                    } else {
                        frameEvents = records;
                    }
                }

                return reflectApply(arraySlice, records, []);
            }, getFrameEvents);
        },
        'core.local.getInputEvents': function (getInputEvents) {
            return copyIdentity(function () {
                const records = getInputEvents();
                const objects = [];

                for (let index = 0; index < records.length; index++) {
                    let object = frameInputObjects[index];

                    if (object === undefined) {
                        object = freeze(records[index]);
                        frameInputObjects[index] = object;
                    }

                    objects[index] = object;
                }

                return objects;
            }, getInputEvents);
        },
        'core.unit.getOrderQueue': function (getOrderQueue) {
            return copyIdentity(function (unitId) {
                return freezeRecords(reflectApply(getOrderQueue, undefined, arguments));
            }, getOrderQueue);
        }
    };

    // Moves the host functions of a namespace into a new namespace object: its functions, then its inner namespaces.
    function createNamespace(path, layout) {
        const namespace = {};
        const functionNames = layout.functions;
        const namespaces = layout.namespaces;

        for (let index = 0; index < functionNames.length; index++) {
            const name = functionNames[index];
            const globalName = path + HOST_SEPARATOR + name;
            const wrap = CORE_WRAPPERS[globalName];
            let target = takeGlobal(globalName);

            defineProperty(target, 'name', {value: name});

            if (wrap !== undefined) {
                target = wrap(target);
            }

            defineMember(namespace, name, target);
        }

        for (let index = 0; index < namespaces.length; index++) {
            const inner = namespaces[index];

            defineMember(namespace, inner.name, createNamespace(path + HOST_SEPARATOR + inner.name, inner));
        }

        return preventExtensions(namespace);
    }

    const core = createNamespace(CORE_NAME, setup.core);
    const random = {};
    const randomNext = takeGlobal('random.next');
    const randomNextInt = takeGlobal('random.nextInt');
    const randomChance = takeGlobal('random.chance');

    defineMember(global, CORE_NAME, core);

    defineProperty(randomNext, 'name', {value: 'next'});
    defineFunctionMember(random, 'next', randomNext);
    defineFunctionMember(random, 'nextInt', {
        nextInt(bound) {
            return randomNextInt(toNumber(bound));
        }
    }.nextInt);
    defineFunctionMember(random, 'chance', {
        chance(probability) {
            return randomChance(toNumber(probability));
        }
    }.chance);
    defineFunctionMember(global, 'random', random);

    const mathRandom = takeGlobal('Math.random');

    defineProperty(mathRandom, 'name', {value: 'random'});
    defineFunctionMember(Math, 'random', mathRandom);

    getOwnPropertyNames(global).forEach(function (name) {
        if (name.indexOf(HOST_SEPARATOR) >= 0) {
            delete global[name];
        }
    });

    REMOVED_GLOBALS.forEach(function (name) {
        delete global[name];
    });

    // Replaces the constructor of a kind of functions by a function that throws a TypeError and is no constructor, with the same prototype;
    // the prototype's constructor becomes the replacement.
    function disableConstructor(constructor) {
        const prototype = constructor.prototype;
        const replacement = {
            Function() {
                throw new TypeErrorType(STRING_CODE_MESSAGE);
            }
        }.Function;

        defineProperty(replacement, 'prototype', {value: prototype, writable: false, enumerable: false, configurable: false});
        defineProperty(prototype, 'constructor', {value: replacement});

        return replacement;
    }

    defineFunctionMember(global, 'Function', disableConstructor(Function));
    disableConstructor(getPrototypeOf(function* () {
    }).constructor);
    disableConstructor(getPrototypeOf(async function () {
    }).constructor);
    disableConstructor(getPrototypeOf(async function* () {
    }).constructor);

    // Converts a thrown value to its text without letting a failing conversion through.
    function describeError(error) {
        try {
            return toText(error);
        } catch {
            try {
                return reflectApply(objectToString, error, []);
            } catch {
                return 'an error without a text';
            }
        }
    }

    // Reads the stack of a thrown value, or an empty string if it has none.
    function readStack(error) {
        try {
            const stack = error !== null && (typeof error === 'object' || typeof error === 'function') ? error.stack : undefined;

            return typeof stack === 'string' ? stack : '';
        } catch {
            return '';
        }
    }

    // Runs a function as a guarded call of a call name and a module name, null for a call of no module, and a usage name, undefined for the
    // call name: an error it throws is reported with the thrown value and ends only the call; then the promise jobs it queued run. Returns true
    // if the function returned.
    function runGuarded(callName, moduleName, target, thisValue, argumentList, usageName) {
        let completed = true;

        enterCall(callName, moduleName, usageName === undefined ? null : usageName);

        try {
            reflectApply(target, thisValue, argumentList);
        } catch (error) {
            completed = false;

            reportError(describeError(error), readStack(error), error);
        }

        exitCall();

        return completed;
    }

    // Runs a hook, timer or handler of a module, or of no module for null, as a guarded call with this set to the module's scope object, in
    // which the script may register types only if it is onStart.
    function callHook(callName, target, argumentList, module, usageName) {
        const wanted = callName === START_HOOK;
        const previous = registration;

        if (wanted !== previous) {
            registration = wanted;
            setTypeRegistration(wanted);
        }

        const completed = module === null ? runGuarded(callName, null, target, undefined, argumentList, usageName)
                                          : runGuarded(callName, module.name, target, module.scope, argumentList, usageName);

        if (wanted !== previous) {
            registration = previous;
            setTypeRegistration(previous);
        }

        return completed;
    }

    // Brings the record objects of the local inputs to the local frame count of the runtime: a local frame start makes the waiting objects
    // the frame's; any other change of the count, after the runtime returned the script to an earlier state, drops the objects, so that the
    // records of those inputs become new objects.
    function syncInputs(localFrameCount, frameStart) {
        if (inputFrame === localFrameCount) {
            return;
        }

        frameInputObjects = frameStart && inputFrame === localFrameCount - 1 ? waitingInputObjects : [];
        waitingInputObjects = [];
        inputFrame = localFrameCount;
    }

    // Copies the own enumerable properties of a record that hold null, a boolean, a number or a string into a new object.
    function toPlainRecord(record) {
        const plain = {};
        const names = keys(record);

        for (let index = 0; index < names.length; index++) {
            const value = record[names[index]];
            const type = typeof value;

            if (value === null || type === 'boolean' || type === 'number' || type === 'string') {
                defineProperty(plain, names[index], {value: value, writable: true, enumerable: true, configurable: true});
            }
        }

        return plain;
    }

    // Hands a copy of a record to the runtime, unless reading the record fails.
    function reportRecord(report, record) {
        let plain;

        try {
            plain = toPlainRecord(record);
        } catch {
            return;
        }

        report(plain);
    }

    // The modules in the order their loading started, by name, and the loaded ones, a new array after each load.
    const modules = [];
    const modulesByName = createObject(null);
    let loadedModules = [];
    let expectingModule = false;
    let pendingFactory;

    // Receives the function of a module wrapper while the runtime evaluates it.
    function defineModule(factory) {
        if (!expectingModule || typeof factory !== 'function') {
            throw new TypeErrorType('__sc4jDefineModule is called only by the module wrapper.');
        }

        expectingModule = false;
        pendingFactory = factory;
    }

    // Creates the error of a module source that does not compile: [error name, message, line, column], located at the error.
    function createSyntaxError(name, error) {
        const errorType = ERROR_TYPES[error[0]];
        const created = new (errorType !== undefined ? errorType : ErrorType)(error[1]);
        const stack = error[2] > 0 ? '    at ' + name + ':' + error[2] + ':' + error[3] + '\n' : '';

        defineProperty(created, 'stack', {value: stack, writable: true, enumerable: false, configurable: true});

        return created;
    }

    // Reads an own property of a module's scope object, undefined if it has none, it is not initialized yet or reading it throws.
    function readTopLevel(record, name) {
        try {
            return reflectApply(hasOwnProperty, record.scope, [name]) ? record.scope[name] : undefined;
        } catch {
            return undefined;
        }
    }

    // Returns whether a name has the form of a hook name: on and an upper-case letter.
    function isHookName(name) {
        return name.length > 2 && name[0] === 'o' && name[1] === 'n' && name[2] >= 'A' && name[2] <= 'Z';
    }

    // Defines the accessors of an object on a scope object, permanent and enumerable or not.
    function defineAccessors(scope, accessors, enumerable) {
        const names = getOwnPropertyNames(accessors);

        for (let index = 0; index < names.length; index++) {
            const descriptor = getOwnPropertyDescriptor(accessors, names[index]);

            defineProperty(scope, names[index], {get: descriptor.get, set: descriptor.set, enumerable: enumerable, configurable: false});
        }
    }

    // Lists the names of the global object and of its prototypes.
    function listGlobalNames() {
        const globalNames = [];

        for (let object = global; object !== null; object = getPrototypeOf(object)) {
            const ownNames = getOwnPropertyNames(object);

            for (let index = 0; index < ownNames.length; index++) {
                globalNames[globalNames.length] = ownNames[index];
            }
        }

        return globalNames;
    }

    // Finds the loaded or loading module of a function by the function's script name, undefined for a function of no module.
    function findModule(target) {
        let fileName;

        try {
            fileName = reflectApply(readFileName, target, []);
        } catch {
            return undefined;
        }

        return typeof fileName === 'string' ? modulesByName[fileName] : undefined;
    }

    // Names a timer or handler function for the warnings of heavy calls: the prefix and the function's own name, else the call name and the
    // function's line in its module, else the call name. Reads no getter of the function.
    function nameCallback(callName, prefix, target) {
        try {
            const descriptor = getOwnPropertyDescriptor(target, 'name');
            const name = descriptor !== undefined ? descriptor.value : undefined;

            if (typeof name === 'string' && name !== '') {
                return prefix + name;
            }

            const module = findModule(target);
            const line = module !== undefined ? reflectApply(readLineNumber, target, []) : undefined;

            return typeof line === 'number' && line > 0 ? callName + ' (' + module.name + ':' + line + ')' : callName;
        } catch {
            return callName;
        }
    }

    function checkNotTopLevel(record, hookName) {
        if (typeof readTopLevel(record, hookName) === 'function') {
            throw new ErrorType('The hook ' + hookName + ' is both a top-level function and defined with defineHooks.');
        }
    }

    // Creates the require of a module: a script name relative to the module's folder for ./ and ../, else to the package root.
    function createRequire(requiringName) {
        return function require(id) {
            if (typeof id !== 'string') {
                throw new TypeErrorType('require needs a script name.');
            }

            const name = resolveModule(requiringName, id);
            const record = modulesByName[name];

            return record !== undefined ? record.module.exports : loadModule(name).exports;
        };
    }

    // Creates the log of a module: info, warn and error write their arguments as text, joined with spaces, under the module name.
    function createLog(moduleName) {
        const log = {};

        [['info', LOG_INFO], ['warn', LOG_WARNING], ['error', LOG_ERROR]].forEach(function (entry) {
            const level = entry[1];
            const write = {
                [entry[0]](message) {
                    let text = '';

                    for (let index = 0; index < arguments.length; index++) {
                        text += (index > 0 ? ' ' : '') + toText(arguments[index]);
                    }

                    writeLog(level, moduleName, text);
                }
            }[entry[0]];

            defineFunctionMember(log, entry[0], write);
        });

        return log;
    }

    // Creates the defineHooks of a module: each own enumerable property of the object becomes the hook of its name, which runs with this set
    // to the object; the call adds no hook when one property fails.
    function createDefineHooks(record) {
        return function defineHooks(hooks) {
            if (record.loaded) {
                throw new ErrorType('defineHooks works only while the module loads.');
            }

            if (hooks === null || typeof hooks !== 'object') {
                throw new TypeErrorType('defineHooks needs an object of hooks.');
            }

            const names = keys(hooks);
            const added = [];

            for (let index = 0; index < names.length; index++) {
                const hookName = names[index];

                if (knownHooks[hookName] !== true) {
                    throw new TypeErrorType(hookName + ' is not a known hook.');
                }

                const hook = hooks[hookName];

                if (typeof hook !== 'function') {
                    throw new TypeErrorType('The hook ' + hookName + ' is not a function.');
                }

                if (reflectApply(hasOwnProperty, record.definedHooks, [hookName])) {
                    throw new ErrorType('The hook ' + hookName + ' is defined twice with defineHooks.');
                }

                checkNotTopLevel(record, hookName);

                added[added.length] = [hookName, reflectApply(functionBind, hook, [hooks])];
            }

            for (let index = 0; index < added.length; index++) {
                record.definedHooks[added[index][0]] = added[index][1];
            }
        };
    }

    // Loads a script as a module and returns its module object.
    function loadModule(name) {
        let syntaxError;

        expectingModule = true;

        try {
            syntaxError = loadModuleSource(name, listGlobalNames());
        } finally {
            expectingModule = false;
        }

        if (syntaxError !== undefined) {
            throw createSyntaxError(name, syntaxError);
        }

        const factory = pendingFactory;

        pendingFactory = undefined;

        const exports = {};
        const moduleObject = {};
        const record = {
            name: name, module: moduleObject, scope: createObject(global), definedHooks: {}, topLevelHooks: {}, loaded: false,
            scopeDefined: false
        };

        defineProperty(moduleObject, 'id', {value: name, writable: false, enumerable: true, configurable: false});
        moduleObject.exports = exports;

        modules[modules.length] = record;
        modulesByName[name] = record;

        try {
            const body = factory(moduleObject, exports, createRequire(name), createLog(name), createDefineHooks(record),
                                 function (ownAccessors, otherAccessors) {
                                     if (!record.scopeDefined) {
                                         record.scopeDefined = true;

                                         defineAccessors(record.scope, ownAccessors, true);
                                         defineAccessors(record.scope, otherAccessors, false);
                                     }
                                 });

            reflectApply(body, record.scope, []);

            keys(record.definedHooks).forEach(function (hookName) {
                checkNotTopLevel(record, hookName);
            });
        } catch (error) {
            delete modulesByName[name];
            modules.splice(modules.indexOf(record), 1);

            throw error;
        }

        record.loaded = true;

        for (let index = 0; index < hookNames.length; index++) {
            const hookName = hookNames[index];
            const hook = readTopLevel(record, hookName);

            if (typeof hook === 'function' && !reflectApply(hasOwnProperty, record.definedHooks, [hookName])) {
                record.topLevelHooks[hookName] = hook;
            }
        }

        const scopeNames = getOwnPropertyNames(record.scope);

        for (let index = 0; index < scopeNames.length; index++) {
            const scopeName = scopeNames[index];

            if (isHookName(scopeName) && knownHooks[scopeName] !== true && typeof readTopLevel(record, scopeName) === 'function') {
                writeLog(LOG_WARNING, name, scopeName + ' is not a known hook and is not called.');
            }
        }

        loadedModules = modules.filter(function (module) {
            return module.loaded;
        });

        setDecisionHooks();

        return moduleObject;
    }

    // The host of the prelude's entry points (hooks.js).
    const preludeHost = freeze({
                                   getModules: function () {
                                       return loadedModules;
                                   },
                                   findModule: findModule,
                                   call: function (callName, target, argumentList, module, usageName) {
                                       return callHook(callName, target, argumentList, module === undefined ? null : module, usageName);
                                   },
                                   setDecisionHooks: function (hooked) {
                                       setDecisionHooks(hooked);
                                   },
                                   reportDecision: function (record) {
                                       reportRecord(reportDecision, record);
                                   },
                                   reportInput: function (record) {
                                       reportRecord(reportInput, record);
                                   }
                               });

    function refuseLocalChange(name) {
        throw new TypeErrorType('Local code cannot change the variable ' + toText(name) + ' of the script.');
    }

    // Creates the view of a module's scope object for the console: it changes the module's names in shared code only.
    function createModuleView(scope) {
        return new ProxyType(scope, {
            set: function (target, name, value) {
                if (local) {
                    refuseLocalChange(name);
                }

                return reflectSet(target, name, value);
            },
            defineProperty: function (target, name, descriptor) {
                if (local) {
                    refuseLocalChange(name);
                }

                return reflectDefineProperty(target, name, descriptor);
            }
        });
    }

    // Returns the scope object of the console, its own names over the main module's scope object, or over the global object while the main
    // module has not loaded.
    function getConsoleScope() {
        if (consoleScope === null) {
            consoleNames = createObject(global);
            consoleScope = new ProxyType(consoleNames, {
                set: function (target, name, value) {
                    if (reflectApply(hasOwnProperty, target, [name])) {
                        target[name] = value;

                        return true;
                    }

                    for (let owner = getPrototypeOf(target); owner !== null; owner = getPrototypeOf(owner)) {
                        if (reflectApply(hasOwnProperty, owner, [name])) {
                            if (local) {
                                refuseLocalChange(name);
                            }

                            return reflectSet(owner, name, value);
                        }
                    }

                    return reflectDefineProperty(target, name, {value: value, writable: true, enumerable: true, configurable: true});
                }
            });

            defineProperty(consoleNames, '$_', {value: undefined, writable: true, enumerable: false, configurable: false});
            defineProperty(consoleNames, 'globalThis', {value: consoleScope, writable: false, enumerable: false, configurable: false});
            defineProperty(consoleNames, 'modules', {
                get: function () {
                    const views = createObject(null);

                    loadedModules.forEach(function (module) {
                        views[module.name] = createModuleView(module.scope);
                    });

                    return freeze(views);
                },
                enumerable: false,
                configurable: false
            });
        }

        const main = mainName !== null ? modulesByName[mainName] : undefined;
        const prototype = main !== undefined && main.loaded ? main.scope : global;

        if (getPrototypeOf(consoleNames) !== prototype) {
            setPrototypeOf(consoleNames, prototype);
        }

        return consoleScope;
    }

    // Gives the area files the names of the earlier ones and defines their exports.
    const names = {datTables: setup.datTables, nameCallback: nameCallback};

    function createSnapshot() {
        const snapshot = {};

        keys(names).forEach(function (name) {
            defineProperty(snapshot, name, {value: names[name], writable: false, enumerable: true, configurable: false});
        });

        return preventExtensions(snapshot);
    }

    function definePreludeArea(area) {
        const result = area(core, createSnapshot());

        if (result === null || typeof result !== 'object' || result.exports === null || typeof result.exports !== 'object' ||
            result.shared === null || typeof result.shared !== 'object') {
            throw new ErrorType('A prelude area returned no exports and shared names.');
        }

        keys(result.exports).forEach(function (name) {
            defineMember(global, name, result.exports[name]);
            names[name] = result.exports[name];
        });

        keys(result.shared).forEach(function (name) {
            names[name] = result.shared[name];
        });
    }

    // Defines an entry point: a read-only global that throws a TypeError unless the runtime calls it, which it marks for each of its calls
    // (sc4j.takeEntry).
    function defineEntry(name, target) {
        defineMember(global, name, function () {
            if (takeEntry() !== true) {
                throw new TypeErrorType(name + ' is called only by the runtime.');
            }

            return reflectApply(target, undefined, arguments);
        });
    }

    // Ends the setup: makes the entry points of the last area file the read-only entry globals.
    function finishSetup() {
        delete global.definePreludeArea;
        delete global.__sc4jFinishSetup;

        const entryPoints = names.createEntryPoints(preludeHost);

        defineEntry('__sc4jLoad', function (main) {
            local = false;
            registration = true;
            mainName = main;

            runGuarded(LOAD_CALL, main, loadModule, undefined, [main]);

            registration = false;

            entryPoints.updateModules();
        });
        defineEntry('__sc4jFrame', function (frameNumber) {
            local = false;
            frameEvents = null;
            localFrameEvents = null;

            entryPoints.frame(frameNumber);
        });
        defineEntry('__sc4jLocalFrame', function (frameNumber, localFrameCount) {
            local = true;
            syncInputs(localFrameCount, true);

            entryPoints.localFrame(frameNumber);
        });
        defineEntry('__sc4jRender', function (localFrameCount) {
            local = true;
            syncInputs(localFrameCount, false);

            entryPoints.render();
        });
        defineEntry('__sc4jDecide', function (kind, record) {
            const previous = local;

            local = false;

            entryPoints.decide(kind, record);

            local = previous;
        });
        defineEntry('__sc4jLocalInput', function (record, localFrameCount) {
            local = true;
            syncInputs(localFrameCount, false);

            const consumed = entryPoints.localInput(record);
            const index = addInput(toPlainRecord(record));

            waitingInputObjects[index] = freeze(record);

            return consumed;
        });
        defineEntry('__sc4jResetCalls', function () {
            registration = false;
            expectingModule = false;
            pendingFactory = undefined;
        });
        defineEntry('__sc4jEnterConsole', function (consoleLocal) {
            const before = {local: local, executionLocal: entryPoints.setLocal(consoleLocal === true)};

            localsBeforeConsole[localsBeforeConsole.length] = before;
            local = consoleLocal === true;

            return getConsoleScope();
        });
        defineEntry('__sc4jExitConsole', function () {
            if (localsBeforeConsole.length > 0) {
                const before = localsBeforeConsole[localsBeforeConsole.length - 1];

                localsBeforeConsole.length--;
                local = before.local;
                entryPoints.setLocal(before.executionLocal);
            }
        });
    }

    defineMember(global, '__sc4jDefineModule', defineModule);
    defineProperty(global, 'definePreludeArea', {value: definePreludeArea, writable: false, enumerable: false, configurable: true});
    defineProperty(global, '__sc4jFinishSetup', {value: finishSetup, writable: false, enumerable: false, configurable: true});
})(globalThis);
