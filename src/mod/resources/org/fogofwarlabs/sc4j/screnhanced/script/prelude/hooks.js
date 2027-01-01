// The hooks of the upper API and the entry points the runtime calls. The hooks are the top-level functions of the modules with a known
// name and the hooks the modules defined with defineHooks, collected per module once it has loaded; a hook runs in every module that has it,
// in load order. The event objects wrap the records of core.events.getFrameEvents, the decision objects the records of the decide entry point
// and the local input objects the records of the localInput entry point; each object's getRecord() returns its record.
//
// The entry points: frame(frame) writes the cheat bits game.setCheatEnabled keeps, calls onStart at the first frame, then the due timers, the
// channel handlers of the frame's commands, the event hooks of the frame's events and onFrame; decide(kind, record) calls the decision hooks;
// localFrame(frame), render() and localInput(record) call the local hooks, and localInput returns true when a hook consumed the input. localFrame
// first sets the states of the script buttons, and localInput hands a command card button input that no hook consumed to the script buttons.
// updateModules() collects the hooks of the modules that loaded since the last collection; frame and decide end with it, and the runtime
// calls it after loading, so that local code never collects hooks. The runtime's host runs each call of a hook, timer or handler (host.call),
// with the module of a timer, handler or button function found by host.findModule and the usage name stored with a timer or handler, lists
// the loaded modules (host.getModules), learns which decisions have hooks (host.setDecisionHooks) and receives the decision and input records
// after each hook that changed them (host.reportDecision, host.reportInput).
definePreludeArea(function (core, prelude) {
    'use strict';

    var RAW_SCALE = prelude.RAW_SCALE;
    var NONE = prelude.NONE;
    var VictoryState = prelude.VictoryState;
    var execution = prelude.execution;
    var createObject = prelude.createObject;
    var isObjectOf = prelude.isObjectOf;
    var requireObject = prelude.requireObject;
    var positionPrototype = prelude.positionPrototype;
    var createPosition = prelude.createPosition;
    var UnitType = prelude.UnitType;
    var WeaponType = prelude.WeaponType;
    var TechType = prelude.TechType;
    var UpgradeType = prelude.UpgradeType;
    var Order = prelude.Order;
    var Key = prelude.Key;
    var MouseButton = prelude.MouseButton;
    var Modifier = prelude.Modifier;
    var EventKind = prelude.EventKind;
    var InputKind = prelude.InputKind;
    var DecisionKind = prelude.DecisionKind;
    var orderPrototype = prelude.orderPrototype;
    var unitPrototype = prelude.unitPrototype;
    var getPlayer = prelude.getPlayer;
    var getUnit = prelude.getUnit;
    var getCapturedUnit = prelude.getCapturedUnit;
    var getCapturedBullet = prelude.getCapturedBullet;
    var applyKeptCheats = prelude.applyKeptCheats;
    var requireUnitId = prelude.requireUnitId;
    var pollDueTimer = prelude.pollDueTimer;
    var TIMER_CALL = prelude.TIMER_CALL;
    var CHANNEL_CALL = prelude.CHANNEL_CALL;
    var hasChannels = prelude.hasChannels;
    var readChannelMessage = prelude.readChannelMessage;
    var screen = prelude.screen;
    var ButtonCondition = prelude.ButtonCondition;
    var ButtonAction = prelude.ButtonAction;
    var getButtonSet = prelude.getButtonSet;
    var createButtonObject = prelude.createButtonObject;
    var updateScriptButtons = prelude.updateScriptButtons;
    var handleScriptButtonInput = prelude.handleScriptButtonInput;

    var freeze = Object.freeze;
    var hasOwnProperty = Object.prototype.hasOwnProperty;

    var MAXIMUM_RAW_AMOUNT = 2147483647;
    var START_HOOK = 'onStart';
    var FRAME_HOOK = 'onFrame';
    var LOCAL_FRAME_HOOK = 'onLocalFrame';
    var RENDER_HOOK = 'onRender';
    var EVENT_HOOK_PREFIX = 'on';
    var INPUT_HOOK_PREFIX = 'onLocal';
    var DECISION_HOOK_PREFIX = 'onBefore';
    var BOOLEAN_FIELDS = {queued: true, inserted: true, missed: true, hotkey: true};
    var UNIT_FIELDS = ['frame', 'unit', 'unitType', 'owner'];
    var BULLET_FIELDS = ['frame', 'bullet', 'weapon', 'player', 'source', 'target', 'targetPosition'];
    var LOCAL_KEY_FIELDS = ['key', 'modifiers', 'mousePosition'];
    var LOCAL_BUTTON_FIELDS = ['button', 'modifiers', 'mousePosition'];
    var LOCAL_WHEEL_FIELDS = ['delta', 'modifiers', 'mousePosition'];
    var COMMAND_BUTTON_FIELDS = ['buttonSet', 'button', 'position', 'condition', 'conditionValue', 'action', 'actionValue', 'queued', 'hotkey'];

    // Copies methods onto a prototype.
    function addMethods(prototype, methods) {
        for (var name in methods) {
            prototype[name] = methods[name];
        }

        return prototype;
    }

    // Creates the prototype of an object over a record: a getter per field (is* for the boolean fields) and getRecord().
    function createPrototype(fields) {
        var prototype = {
            getRecord: function () {
                return this.record;
            }
        };

        fields.forEach(function (field) {
            var name = (BOOLEAN_FIELDS[field] ? 'is' : 'get') + field.charAt(0).toUpperCase() + field.substring(1);

            prototype[name] = function () {
                return this[field];
            };
        });

        return prototype;
    }

    // Reads the fields every unit event has: the frame, the unit, its type and its owner.
    function readUnitFields(record) {
        return {
            frame: record.frame,
            unit: getCapturedUnit(record.unit, record.unitGeneration),
            unitType: UnitType.get(record.unitType),
            owner: getPlayer(record.owner)
        };
    }

    // Reads the unit fields and one more captured unit.
    function readUnitFieldsWith(name) {
        return function (record) {
            var fields = readUnitFields(record);

            fields[name] = getCapturedUnit(record[name], record[name + 'Generation']);

            return fields;
        };
    }

    // Reads the fields of a bullet event.
    function readBulletFields(record) {
        return {
            frame: record.frame,
            bullet: getCapturedBullet(record.bullet, record.bulletGeneration),
            weapon: WeaponType.get(record.weapon),
            player: getPlayer(record.player),
            source: getCapturedUnit(record.source, record.sourceGeneration),
            target: getCapturedUnit(record.target, record.targetGeneration),
            targetPosition: createPosition(record.targetX, record.targetY),
            missed: record.missed === true
        };
    }

    // The events by the names of their kinds: the fields of their objects and the reading of the fields from a record.
    var EVENTS = {
        UnitCreated: {fields: UNIT_FIELDS, read: readUnitFields},
        UnitCompleted: {fields: UNIT_FIELDS, read: readUnitFields},
        UnitDied: {
            fields: UNIT_FIELDS.concat(['killer', 'killerPlayer', 'weapon', 'position']),
            read: function (record) {
                var fields = readUnitFieldsWith('killer')(record);

                fields.killerPlayer = getPlayer(record.killerPlayer);
                fields.weapon = WeaponType.get(record.weapon);
                fields.position = createPosition(record.x, record.y);

                return fields;
            }
        },
        UnitDamaged: {
            fields: UNIT_FIELDS.concat(['source', 'sourcePlayer', 'weapon', 'amount']),
            read: function (record) {
                var fields = readUnitFieldsWith('source')(record);

                fields.sourcePlayer = getPlayer(record.sourcePlayer);
                fields.weapon = WeaponType.get(record.weapon);
                fields.amount = record.amount / RAW_SCALE;

                return fields;
            }
        },
        OrderIssued: {
            fields: UNIT_FIELDS.concat(['order', 'target', 'targetPosition', 'buildType', 'queued']),
            read: function (record) {
                var fields = readUnitFieldsWith('target')(record);

                fields.order = Order.get(record.order);
                fields.targetPosition = createPosition(record.targetX, record.targetY);
                fields.buildType = UnitType.get(record.buildType);
                fields.queued = record.queued;

                return fields;
            }
        },
        TargetAcquired: {fields: UNIT_FIELDS.concat(['target']), read: readUnitFieldsWith('target')},
        UnitTrained: {fields: UNIT_FIELDS.concat(['producer']), read: readUnitFieldsWith('producer')},
        ResearchCompleted: {
            fields: UNIT_FIELDS.concat(['tech']),
            read: function (record) {
                var fields = readUnitFields(record);

                fields.tech = TechType.get(record.tech);

                return fields;
            }
        },
        UpgradeCompleted: {
            fields: UNIT_FIELDS.concat(['upgrade', 'level']),
            read: function (record) {
                var fields = readUnitFields(record);

                fields.upgrade = UpgradeType.get(record.upgrade);
                fields.level = record.level;

                return fields;
            }
        },
        SpellCast: {
            fields: UNIT_FIELDS.concat(['tech', 'target', 'targetPosition']),
            read: function (record) {
                var fields = readUnitFieldsWith('target')(record);

                fields.tech = TechType.get(record.tech);
                fields.targetPosition = createPosition(record.targetX, record.targetY);

                return fields;
            }
        },
        OwnerChanged: {
            fields: UNIT_FIELDS.concat(['previousOwner']),
            read: function (record) {
                var fields = readUnitFields(record);

                fields.previousOwner = getPlayer(record.previousOwner);

                return fields;
            }
        },
        UnitLoaded: {fields: UNIT_FIELDS.concat(['transport']), read: readUnitFieldsWith('transport')},
        UnitUnloaded: {fields: UNIT_FIELDS.concat(['transport']), read: readUnitFieldsWith('transport')},
        BulletCreated: {fields: BULLET_FIELDS, read: readBulletFields},
        BulletHit: {fields: BULLET_FIELDS.concat(['missed']), read: readBulletFields},
        PlayerLeft: {
            fields: ['frame', 'player', 'reason'],
            read: function (record) {
                return {frame: record.frame, player: getPlayer(record.player), reason: record.reason};
            }
        },
        PlayerResult: {
            fields: ['frame', 'player', 'result'],
            read: function (record) {
                return {frame: record.frame, player: getPlayer(record.player), result: record.result};
            },
            methods: {
                isVictory: function () {
                    return this.result === VictoryState.Victory || this.result === VictoryState.Secured;
                },
                isDefeat: function () {
                    return this.result === VictoryState.Defeat;
                },
                isDraw: function () {
                    return this.result === VictoryState.Draw;
                },
                isDropped: function () {
                    return this.result === VictoryState.Dropped;
                }
            }
        },
        GameSaved: {
            fields: ['frame'],
            read: function (record) {
                return {frame: record.frame};
            }
        }
    };

    // The local inputs: the key, button or wheel turn, the modifier mask and the map position under the pointer, or null while unknown; the chat
    // line. consume() keeps the press, the turn or the chat line from the game: it marks the record consumed, which the entry point returns.
    var consumeMethods = {
        consume: function () {
            this.record.consumed = true;
        },
        isConsumed: function () {
            return this.record.consumed === true;
        }
    };
    var modifierMethods = {
        isShift: function () {
            return (this.modifiers & Modifier.Shift) !== 0;
        },
        isControl: function () {
            return (this.modifiers & Modifier.Control) !== 0;
        },
        isAlt: function () {
            return (this.modifiers & Modifier.Alt) !== 0;
        }
    };

    function readInputFields(record) {
        return {
            modifiers: record.modifiers,
            mousePosition: record.positioned ? createPosition(record.x, record.y) : null
        };
    }

    function readKeyFields(record) {
        var fields = readInputFields(record);

        fields.key = Key.get(record.key);

        return fields;
    }

    function readButtonFields(record) {
        var fields = readInputFields(record);

        fields.button = MouseButton.get(record.button);

        return fields;
    }

    function readWheelFields(record) {
        var fields = readInputFields(record);

        fields.delta = record.delta;

        return fields;
    }

    // The command card button of a press or a target: its set, the button of the set's table (null for none), its position, condition and
    // action with their values, and whether Shift was held and a hotkey pressed it; a target also has the targeted unit (null for the
    // ground) and the targeted map position.
    function readCommandButtonFields(record) {
        return {
            buttonSet: getButtonSet(record.set),
            button: record.button === NONE ? null : createButtonObject(record.set, record.button),
            position: record.position,
            condition: ButtonCondition.get(record.condition),
            conditionValue: record.conditionValue,
            action: ButtonAction.get(record.action),
            actionValue: record.actionValue,
            queued: record.queued,
            hotkey: record.hotkey
        };
    }

    var INPUTS = {
        KeyDown: {fields: LOCAL_KEY_FIELDS, read: readKeyFields, methods: modifierMethods},
        KeyUp: {fields: LOCAL_KEY_FIELDS, read: readKeyFields, methods: modifierMethods},
        MouseDown: {fields: LOCAL_BUTTON_FIELDS, read: readButtonFields, methods: modifierMethods},
        MouseUp: {fields: LOCAL_BUTTON_FIELDS, read: readButtonFields, methods: modifierMethods},
        MouseWheel: {fields: LOCAL_WHEEL_FIELDS, read: readWheelFields, methods: modifierMethods},
        Chat: {
            fields: ['text'],
            read: function (record) {
                return {text: String(record.text)};
            }
        },
        ButtonPressed: {fields: COMMAND_BUTTON_FIELDS, read: readCommandButtonFields},
        ButtonTargeted: {
            fields: COMMAND_BUTTON_FIELDS.concat(['target', 'targetPosition']),
            read: function (record) {
                var fields = readCommandButtonFields(record);

                fields.target = getCapturedUnit(record.target, record.targetGeneration);
                fields.targetPosition = createPosition(record.x, record.y);

                return fields;
            }
        }
    };

    // The decisions: the read-only fields of their objects, the methods over the fields a hook may change in the record, and the fields that
    // a hook that returns hands to the next hook and to the game.
    var DECISIONS = {
        Damage: {
            fields: ['target', 'targetType', 'targetOwner', 'source', 'sourcePlayer', 'weapon'],
            read: function (record) {
                return {
                    target: getCapturedUnit(record.unit, record.unitGeneration),
                    targetType: UnitType.get(record.unitType),
                    targetOwner: getPlayer(record.owner),
                    source: getCapturedUnit(record.source, record.sourceGeneration),
                    sourcePlayer: getPlayer(record.sourcePlayer),
                    weapon: WeaponType.get(record.weapon)
                };
            },
            methods: {
                // The damage in shown hit points; setAmount takes a shown amount of at least 0 and throws a RangeError otherwise.
                getAmount: function () {
                    return this.record.amount / RAW_SCALE;
                },
                setAmount: function (amount) {
                    var raw = Math.round(amount * RAW_SCALE);

                    if (!(raw >= 0 && raw <= MAXIMUM_RAW_AMOUNT)) {
                        throw new RangeError('The damage ' + amount + ' is not a damage amount.');
                    }

                    this.record.amount = raw;
                },
                // Cancels the damage: the hit deals none.
                cancel: function () {
                    this.record.cancelled = true;
                },
                isCancelled: function () {
                    return this.record.cancelled;
                }
            },
            changes: ['amount', 'cancelled']
        },
        Order: {
            fields: ['unit', 'unitType', 'owner', 'buildType', 'queued', 'inserted', 'requestedPosition'],
            read: function (record) {
                var fields = readUnitFields(record);

                delete fields.frame;
                fields.buildType = UnitType.get(record.buildType);
                fields.queued = record.queued;
                fields.inserted = record.inserted;
                fields.requestedPosition = createPosition(record.requestedX, record.requestedY);

                return fields;
            },
            methods: {
                getOrder: function () {
                    return Order.get(this.record.order);
                },
                setOrder: function (order) {
                    this.record.order = requireObject(order, orderPrototype, 'An order').id;
                },
                getTarget: function () {
                    return getCapturedUnit(this.record.target, this.record.targetGeneration);
                },
                getTargetPosition: function () {
                    return createPosition(this.record.targetX, this.record.targetY);
                },
                // Sets a target unit (and its position), a position without a target unit, or no target unit for null.
                setTarget: function (target) {
                    if (target === null || target === undefined) {
                        this.record.target = NONE;
                        this.record.targetGeneration = NONE;
                    } else if (isObjectOf(target, unitPrototype)) {
                        var id = requireUnitId(target);

                        this.record.target = id;
                        this.record.targetGeneration = target.generation;
                        this.record.targetX = core.unit.getX(id);
                        this.record.targetY = core.unit.getY(id);
                    } else {
                        requireObject(target, positionPrototype, 'A unit or a position');

                        this.record.target = NONE;
                        this.record.targetGeneration = NONE;
                        this.record.targetX = target.x;
                        this.record.targetY = target.y;
                    }
                },
                // Rejects the order: the unit does not take it.
                reject: function () {
                    this.record.rejected = true;
                },
                isRejected: function () {
                    return this.record.rejected;
                }
            },
            changes: ['order', 'target', 'targetGeneration', 'targetX', 'targetY', 'rejected']
        },
        TargetAcquired: {
            fields: ['unit', 'unitType', 'owner'],
            read: function (record) {
                var fields = readUnitFields(record);

                delete fields.frame;

                return fields;
            },
            methods: {
                getTarget: function () {
                    return getCapturedUnit(this.record.target, this.record.targetGeneration);
                },
                // Sets the target unit, or no target for null.
                setTarget: function (target) {
                    var unit = target === null || target === undefined ? null : getUnit(requireUnitId(target));

                    this.record.target = unit === null ? NONE : unit.id;
                    this.record.targetGeneration = unit === null ? NONE : unit.generation;
                }
            },
            changes: ['target', 'targetGeneration']
        }
    };

    // Lists the kinds of a constant table by id with the hook name, the prototype, the field reading and the changed fields of each kind
    // that has a definition.
    function createKinds(table, definitions, hookPrefix, extraMethods) {
        var kinds = [];

        for (var id = 0; id < table.getCount(); id++) {
            var name = table.get(id).getName();
            var definition = definitions[name];

            if (definition === undefined) {
                continue;
            }

            var prototype = createPrototype(definition.fields);

            addMethods(prototype, definition.methods || {});
            addMethods(prototype, extraMethods);
            kinds[id] = {hookName: hookPrefix + name, prototype: freeze(prototype), read: definition.read, changes: definition.changes};
        }

        return kinds;
    }

    var eventKinds = createKinds(EventKind, EVENTS, EVENT_HOOK_PREFIX, {});
    var inputKinds = createKinds(InputKind, INPUTS, INPUT_HOOK_PREFIX, consumeMethods);
    var decisionKinds = createKinds(DecisionKind, DECISIONS, DECISION_HOOK_PREFIX, {});

    // The names of every hook, in the order the runtime knows them.
    function collectHookNames() {
        var names = [START_HOOK, FRAME_HOOK];

        [eventKinds, inputKinds].forEach(function (kinds) {
            kinds.forEach(function (kind) {
                names.push(kind.hookName);
            });
        });
        names.push(LOCAL_FRAME_HOOK, RENDER_HOOK);
        decisionKinds.forEach(function (kind) {
            names.push(kind.hookName);
        });

        return names;
    }

    var HOOK_NAMES = collectHookNames();

    // Creates the object over a record of a kind, with the record as its hidden field.
    function createKindObject(kind, record) {
        var fields = kind.read(record);

        fields.record = record;

        return freeze(createObject(kind.prototype, fields));
    }

    // Creates the event, local input and decision objects of records.
    function createEvent(record) {
        return createKindObject(eventKinds[record.kind], record);
    }

    function createInputEvent(record) {
        return createKindObject(inputKinds[record.kind], record);
    }

    function createDecision(kind, record) {
        return createKindObject(decisionKinds[kind], record);
    }

    // Collects the hooks of a module: those it defined with defineHooks and its own top-level functions with a hook name.
    function collectHooks(module) {
        var hooks = {};
        var defined = module.definedHooks;
        var topLevel = module.topLevelHooks;

        HOOK_NAMES.forEach(function (name) {
            if (hasOwnProperty.call(defined, name)) {
                hooks[name] = defined[name];
            } else if (hasOwnProperty.call(topLevel, name)) {
                hooks[name] = topLevel[name];
            }
        });

        return hooks;
    }

    // Copies the own fields of a record into a new object.
    function copyRecord(record) {
        var copy = {};

        for (var key in record) {
            copy[key] = record[key];
        }

        return copy;
    }

    // Creates the entry points over the runtime's host.
    function createEntryPoints(host) {
        var modules = [];
        var hooked = {};
        var eventHooked = false;
        var started = false;

        // Returns the loaded modules in load order, with their hooks; when a module has loaded since the last call, collects its hooks and
        // tells the host which decisions have hooks.
        function getModules() {
            var current = host.getModules();

            if (current === modules) {
                return modules;
            }

            modules = current;
            hooked = {};

            for (var index = 0; index < modules.length; index++) {
                var module = modules[index];

                if (module.hooks === undefined) {
                    module.hooks = collectHooks(module);
                }

                for (var name in module.hooks) {
                    hooked[name] = true;
                }
            }

            eventHooked = eventKinds.some(function (kind) {
                return hooked[kind.hookName] === true;
            });
            host.setDecisionHooks(decisionKinds.map(function (kind) {
                return hooked[kind.hookName] === true;
            }));

            return modules;
        }

        // Calls a hook in every module that has it, in load order, and then the given function after each call; a module that loads during
        // the calls joins from the next call.
        function callHooks(name, argumentList, afterCall) {
            var current = getModules();

            if (hooked[name] !== true) {
                return;
            }

            for (var index = 0; index < current.length; index++) {
                var hook = current[index].hooks[name];

                if (hook !== undefined) {
                    host.call(name, hook, argumentList, current[index]);

                    if (afterCall !== undefined) {
                        afterCall();
                    }
                }
            }
        }

        // The frame start in shared code: the kept cheats, onStart, the due timers, the channel handlers, the event hooks and onFrame.
        function frame(frameNumber) {
            execution.local = false;

            applyKeptCheats();

            if (!started) {
                started = true;
                callHooks(START_HOOK, []);
            }

            for (var timer = pollDueTimer(frameNumber); timer !== null; timer = pollDueTimer(frameNumber)) {
                host.call(TIMER_CALL, timer.callback, [], host.findModule(timer.callback), timer.usageName);
            }

            if (hasChannels()) {
                var commands = core.command.getExecuted();

                for (var commandIndex = 0; commandIndex < commands.length; commandIndex++) {
                    var message = readChannelMessage(commands[commandIndex]);

                    if (message !== null) {
                        host.call(CHANNEL_CALL, message.handler, [message.player, message.value, message.units], host.findModule(message.handler),
                                  message.usageName);
                    }
                }
            }

            getModules();

            if (eventHooked) {
                var records = core.events.getFrameEvents();

                for (var eventIndex = 0; eventIndex < records.length; eventIndex++) {
                    var kind = eventKinds[records[eventIndex].kind];

                    if (kind !== undefined && hooked[kind.hookName] === true) {
                        callHooks(kind.hookName, [createEvent(records[eventIndex])]);
                    }
                }
            }

            callHooks(FRAME_HOOK, [frameNumber]);
            getModules();
        }

        // Calls the decision hooks in load order, each with a decision object over a copy of the record; the changes of a hook that returns
        // go into the record, which the next hook and the game read.
        function decide(kind, record) {
            execution.local = false;

            var decisionKind = decisionKinds[kind];
            var current = getModules();

            if (decisionKind === undefined || hooked[decisionKind.hookName] !== true) {
                return;
            }

            for (var index = 0; index < current.length; index++) {
                var hook = current[index].hooks[decisionKind.hookName];

                if (hook === undefined) {
                    continue;
                }

                var working = copyRecord(record);

                if (host.call(decisionKind.hookName, hook, [createDecision(kind, working)], current[index])) {
                    decisionKind.changes.forEach(function (field) {
                        record[field] = working[field];
                    });
                    host.reportDecision(record);
                }
            }

            getModules();
        }

        // Runs a guarded call of a function and returns its value, undefined when it threw.
        function callForValue(name, callback, argumentList) {
            var result;

            host.call(name, function () {
                result = callback.apply(null, argumentList);
            }, [], host.findModule(callback));

            return result;
        }

        // Local code after a played frame: the script button states, then onLocalFrame.
        function localFrame(frameNumber) {
            execution.local = true;
            updateScriptButtons(callForValue);
            callHooks(LOCAL_FRAME_HOOK, [frameNumber]);
        }

        // Local code: onRender with the screen object.
        function render() {
            execution.local = true;
            callHooks(RENDER_HOOK, [screen]);
        }

        // Local code: the hook of a local input, then the script buttons; returns true when the input was consumed.
        function localInput(record) {
            execution.local = true;

            var inputKind = inputKinds[record.kind];
            var event = inputKind === undefined ? null : createInputEvent(record);

            getModules();

            if (inputKind !== undefined && hooked[inputKind.hookName] === true) {
                callHooks(inputKind.hookName, [event], function () {
                    host.reportInput(record);
                });
            }

            // A script button sees the press or target after the hooks, unless one consumed it.
            if (event !== null) {
                handleScriptButtonInput(record, event, callForValue);
            }

            return record.consumed === true;
        }

        // Sets whether local code runs, for the console of DevTools; returns whether it ran before.
        function setLocal(local) {
            var previous = execution.local;

            execution.local = local;

            return previous;
        }

        return freeze({
                          frame: frame, localFrame: localFrame, render: render, decide: decide, localInput: localInput, updateModules: getModules,
                          setLocal: setLocal
                      });
    }

    return {
        exports: {},
        shared: {
            hookNames: freeze(HOOK_NAMES.slice()),
            createEvent: createEvent,
            createInputEvent: createInputEvent,
            createDecision: createDecision,
            createEntryPoints: createEntryPoints
        }
    };
});
