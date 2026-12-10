# Enhanced Script

[English](script.md) | **한국어**

SC:R Enhanced의 맵 스크립트를 쓰는 방법입니다. 전체 API 레퍼런스는 선언 파일 [`scr-enhanced.d.ts`](../src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/script/scr-enhanced.d.ts)와 [`core.d.ts`](../src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/script/core.d.ts)입니다. `init`이 새 스크립트 폴더마다 두 파일을 복사합니다.

- [1. 개요](#1-개요)
- [2. 시작하기](#2-시작하기)
- [3. 공유 코드와 로컬 코드](#3-공유-코드와-로컬-코드)
- [4. API 한눈에 보기](#4-api-한눈에-보기)
- [5. 예제](#5-예제)
- [6. 맵 보호](#6-맵-보호)
- [7. 제한](#7-제한)
- [8. 맵 호환성](#8-맵-호환성)

## 1. 개요

맵 스크립트는 맵 파일 안에 저장된 JavaScript입니다. SC:R Enhanced는 WebAssembly로 컴파일한 [QuickJS-ng](https://github.com/quickjs-ng/quickjs)로 ECMAScript 2023 수준에서 실행합니다. 제한은 7장에 있습니다.

- 맵 파일의 원래 데이터는 그대로 두고, 스크립트 패키지(매니페스트, 스크립트, `resources/`의 파일)를 그 뒤에 저장합니다.
- 스크립트는 모든 플레이어의 게임에서 락스텝으로 실행됩니다. 같은 코드가 같은 프레임에 같은 결과를 냅니다. 게임의 모든 플레이어가 SC:R Enhanced를 실행합니다.
- 리플레이는 스크립트를 담고 있어 다시 실행합니다. 리소스는 맵에서 읽으므로 맵을 `<install>/userdata/mods/scr-enhanced/maps/`에 두세요.

## 2. 시작하기

### 2.1 스크립트 도구

스크립트 도구는 모드 `scr-enhanced`의 도구 `script`입니다. SC4J 설치본의 시작 파일로 실행합니다. Windows에서는 `SC4J.bat`이나 콘솔 프로그램 `SC4J-cli.exe`, Linux와 macOS에서는 `SC4J`입니다.

```powershell
SC4J.bat tool scr-enhanced script <command> [arguments]
```

```sh
./SC4J tool scr-enhanced script <command> [arguments]
```

아래 예제는 `SC4J.bat`과 `.\gradlew.bat`을 씁니다. Linux와 macOS에서는 `./SC4J`(또는 설치본의 `SC4J` 경로)와 `./gradlew`로 바꿔 씁니다. 상대 경로는 현재 폴더 기준입니다.

| 명령 | 하는 일 |
|---|---|
| `init <folder>` | 새 스크립트 폴더를 만듦. 폴더는 없거나 비어 있어야 함 |
| `init <folder> --ts` | 새 TypeScript 프로젝트를 만듦(2.6절). 폴더는 없거나 비어 있어야 함 |
| `check <folder>` | 스크립트 폴더의 오류와 경고를 출력 |
| `run <map> --script <folder> [--melee] [--lan] [--watch] [--inspect[=<port>]] [--install <folder>]` | 폴더를 맵 복사본에 넣고 그 맵으로 SC:R Enhanced를 시작 |
| `pack <map> --script <folder> -o <output>` | 스크립트 패키지를 넣은 맵을 `<output>`에 씀. 이전 패키지는 교체 |
| `pack <map> --script <folder> -o <output> --protect` | 같은 일을 보호된 맵으로(6장) |
| `pack <map> --script <folder> -o <output> --compatibility <mark>` | 같은 일을 호환성 표시 `enhanced-only`, `compatible`, `auto` 중 하나로(8장) |
| `unpack <map> -o <folder>` | 맵의 스크립트 패키지를 없거나 빈 폴더에 씀 |
| `trace <source map> --at <script>:<line>` | 보호된 스크립트의 줄에 해당하는 원래 줄을 출력 |
| `trace <source map> --log <file>` | 로그 같은 파일을 원래 줄로 바꿔 출력 |

`run`은 맵 설정 사용 게임을, `--melee`를 주면 무작위 종족 컴퓨터 하나와 하는 밀리 게임을 시작합니다. `--lan`을 주면 게임을 UDP 6118 포트의 LAN 게임으로 열고 로비에서 저절로 시작하므로, 멀티플레이 게임의 규칙으로 진행됩니다(`game.settings.isMultiplayer()`, 일시 정지, 치트, 저장). 맵 복사본은 `<install>/userdata/mods/scr-enhanced/script-run/`에 놓이고 원본 맵은 그대로입니다. `--watch`를 주면 폴더가 바뀔 때 다시 넣고, 맵을 다시 시작하면 불러옵니다. `--inspect`를 주면 DevTools로 스크립트를 디버그할 수 있습니다(2.7절). `run`은 `--inspect`와 `--lan`을 함께 주면 거부합니다. `--install`은 다른 SC4J 설치본을 지정합니다. 게임이 끝나도 클라이언트는 열려 있고, 명령은 클라이언트가 닫히면 끝납니다. `--inspect`를 주면 DevTools는 그 클라이언트가 실행하는 다른 싱글 플레이 게임과 리플레이도 디버그합니다. 방금 한 게임의 리플레이가 그 예입니다.

이 저장소를 복제했다면 같은 명령을 Gradle로 실행할 수 있습니다. 경로는 저장소 루트 기준입니다.

```powershell
.\gradlew.bat runScriptTool --args="init my-map"
```

```sh
./gradlew runScriptTool --args="init my-map"
```

`runScriptTool`에는 이 플랫폼용 wasmtime 50.0.3 C API 릴리즈를 압축 해제한 폴더가 필요합니다. `-Psc4j.wasmtime.dir=<폴더>`나 환경 변수 `SC4J_WASMTIME_DIR`로 그 폴더를 지정합니다.

### 2.2 스크립트 폴더

```powershell
SC4J.bat tool scr-enhanced script init my-map
```

| 파일 | 내용 |
|---|---|
| `manifest.json` | `{"name": "my-map", "main": "main.js", "api": "1"}`: 패키지 이름(폴더 이름), 먼저 실행할 스크립트, 스크립트 API 버전. 선택으로 `"compatibility"`(8장) |
| `main.js` | 메인 스크립트. `onStart`와 `onFrame` 예제 |
| `jsconfig.json` | 편집기 설정. 선언 파일만 쓰고, 스크립트를 검사하고, 파일마다 별도 모듈 |
| `scr-enhanced.d.ts` | 상위 API, 런타임, 표준 객체의 선언 |
| `core.d.ts` | 하위 API `core`의 선언 |
| `resources/` | 스크립트가 읽는 파일: GRP, anim, PNG, DDS, WAV와 Ogg 소리, 그리고 텍스트나 JSON으로 읽는 모든 파일 |

맵에는 `manifest.json`, `resources/` 밖의 `.js` 파일, `resources/` 아래 파일만 들어갑니다. 이름이 `.`으로 시작하는 숨김 파일과 폴더(`.DS_Store`, `.git` 등)는 맵에 들어가지 않고, `init`과 `unpack`이 빈 폴더를 요구할 때도 세지 않습니다. tsc가 쓴 것처럼 소스 맵 파일을 가리키는 `.js` 파일은 그 소스 맵을 함께 가져갑니다(2.6절).

### 2.3 편집기 자동 완성

Visual Studio Code처럼 TypeScript 기반 JavaScript 지원이 있는 편집기로 폴더를 엽니다. `jsconfig.json` 덕분에 브라우저나 Node.js 전역 없이 `scr-enhanced.d.ts`와 `core.d.ts` 기준으로 자동 완성과 검사가 됩니다.

최상위 함수 훅의 매개변수 타입은 JSDoc으로 적습니다. `defineHooks`(3.1절)의 메서드는 JSDoc 없이 선언에서 타입을 받습니다.

```js
/** @param {UnitDiedEvent} event */
function onUnitDied(event) {
    log.info(event.getUnitType().getName());
}
```

### 2.4 모듈

`.js` 파일마다 자체 최상위 범위를 가진 모듈입니다. `require`는 다른 스크립트를 한 번 불러와 그 `module.exports`를 돌려줍니다. `./`와 `../`는 부르는 스크립트의 폴더 기준, 다른 id는 스크립트 폴더 기준이고, `.js`는 생략할 수 있습니다. `exports`에 속성을 더하거나, 다른 값을 내보내려면 `module.exports`에 대입합니다.

```js
// bonus.js
exports.give = function (player, amount) {
    player.addMinerals(amount);
};
```

```js
// main.js
const bonus = require('./bonus');

function onStart() {
    game.players.getHumans().forEach((player) => bonus.give(player, 100));
}
```

모든 모듈이 훅을 정의할 수 있습니다(3.1절). `require`는 공유 코드에서 부릅니다(3장). 로컬 코드는 새 모듈을 불러올 수 없습니다.

### 2.5 로그

`log.info`, `log.warn`, `log.error`는 모듈 이름을 앞에 붙여 SC:R Enhanced 로그 `<install>/userdata/logs/scr-enhanced/sc4j.log`에 씁니다. 스크립트 오류도 오류를 던진 스크립트 파일과 줄(`main.js:12`)과 함께 여기에 남습니다. API 호출이 던진 오류는 그 호출의 줄이 남습니다. TypeScript는 TypeScript 파일과 줄(`src/main.ts:12`)이 남습니다(2.6절).

### 2.6 TypeScript

스크립트를 TypeScript로 쓰고 `tsc`로 컴파일할 수 있습니다(TypeScript 5.9로 확인). 맵에는 컴파일한 JavaScript만 들어갑니다.

```powershell
SC4J.bat tool scr-enhanced script init my-map --ts
```

```text
my-map/                 TypeScript 프로젝트
  tsconfig.json         tsc 설정
  scr-enhanced.d.ts     상위 API, 런타임, 표준 객체의 선언
  core.d.ts             하위 API core의 선언
  src/main.ts           메인 소스. defineHooks 예제
  script/               팩할 스크립트 폴더. tsc가 채움
    manifest.json       {"name": "my-map", "main": "main.js", "api": "1"}
    resources/
```

`tsconfig.json`:

```json
{
    "compilerOptions": {
        "target": "ES5",
        "module": "commonjs",
        "moduleDetection": "force",
        "noLib": true,
        "types": [],
        "strict": true,
        "noImplicitReturns": true,
        "sourceMap": true,
        "rootDir": "src",
        "outDir": "script"
    },
    "files": ["scr-enhanced.d.ts", "core.d.ts"],
    "include": ["src/**/*.ts"]
}
```

- tsc는 `main.js`와 그 소스 맵 `main.js.map`을 `manifest.json` 옆에 쓰고, 다른 소스도 똑같이 씁니다. 다른 파일은 복사하지 않으므로 `manifest.json`과 `resources/`는 `script/`에 그대로 둡니다.
- `pack`과 `run`은 `script/`만 읽습니다. `.ts` 소스와 선언 파일은 그 밖에 있으므로 맵에 들어가지 않습니다. `.js.map` 파일 자체는 팩하지 않고, 그 `.js` 파일이 맵 안으로 가져갑니다.
- 훅은 `defineHooks`(3.1절)로 정의하세요. tsc가 매개변수 타입을 정하고 잘못 쓴 훅 이름을 알려 줍니다. tsc는 런타임이 최상위 함수 훅을 부른다는 것을 모르므로, `noUnusedLocals`가 그 훅을 보고하고 훅 이름을 잘못 써도 알 수 없습니다.
- 모듈은 상대 경로(`./bonus`)로 가져오세요.

```powershell
tsc -p my-map
SC4J.bat tool scr-enhanced script check my-map/script
SC4J.bat tool scr-enhanced script pack Map.scx --script my-map/script -o Out.scx
```

`tsc -w -p my-map`을 `run Map.scx --script my-map/script --watch`와 함께 쓰면 컴파일할 때마다 맵을 다시 시작할 때 불러옵니다. `--protect`도 출력에 그대로 쓸 수 있습니다.

```ts
// main.ts
import { give } from './bonus';

defineHooks({
    onStart() {
        game.players.getHumans().forEach((player) => give(player, 100));
    }
});
```

```ts
// bonus.ts
export function give(player: Player, amount: number): void {
    player.addMinerals(amount);
}
```

target ES5에서 되는 것(tsc가 각 파일에 도우미 함수를 넣습니다):

- 상속, `super`, getter, static 멤버가 있는 클래스
- 화살표 함수, 템플릿 문자열, 나머지 매개변수와 기본값 매개변수
- 반복문 안에서 클로저와 함께 쓰는 것을 포함한 `let`과 `const`
- 기본값과 나머지 요소가 있는 구조 분해
- 호출, 배열, 객체의 전개 구문
- 옵셔널 체이닝 `?.`과 `??`
- enum, const enum, namespace
- 제너레이터
- 런타임 `Promise` 위의 `async`와 `await`. 작업은 7장에서 말한 때에 실행됩니다.
- 배열에 대한 `for...of`. `Map`, `Set`, 문자열은 `"downlevelIteration": true`일 때
- 모듈 사이의 import, default import 포함

안 되는 것:

- `noEmitHelpers`는 도우미 함수를 빼므로 스크립트가 `ReferenceError`로 실패합니다. `importHelpers`는 도우미 함수를 `tslib` 모듈에서 불러오므로 npm 패키지 `tslib`의 `tslib.js`를 스크립트 폴더에 복사하세요.
- `commonjs`가 아닌 `module`, `import()`, 브라우저와 Node.js 라이브러리.

런타임은 ECMAScript 2023을 실행하므로, ES2023까지의 더 높은 target으로 컴파일한 출력도 소스를 더 많이 그대로 두고 실행됩니다. 이런 출력은 tsc가 ES5용으로 쓰는 헬퍼보다 스텝(7장)도 적게 씁니다. 새 프로젝트는 ES5를 씁니다.

로그의 오류는 `onFrame failed: Error: x (src/main.ts:12)`처럼 프로젝트 기준의 TypeScript 파일과 줄을 알려 줍니다. `"sourceMap": true`나 `"inlineSourceMap": true`가 필요하고, 소스 맵이 없으면 컴파일한 줄(`main.js:72`)을 알려 줍니다. 도우미 함수처럼 tsc가 스스로 넣은 줄에는 TypeScript 줄이 없으므로 그 오류도 컴파일한 줄을 알려 줍니다. `.js` 파일이 가리키는 소스 맵 파일이 없거나 깨졌으면 `check`가 알려 주고 `pack`은 거부합니다.

`pack`은 소스 맵마다 줄만 남깁니다. 줄마다 항목 하나만 두고 이름, 열, 소스 내용은 빼므로 맵과 리플레이가 작게 유지됩니다. `run`은 DevTools를 위해 소스 맵 전체를 둡니다. 보호된 맵에는 소스 맵이 없습니다. 그 오류는 보호된 줄을 알려 주고, `trace`가 그 줄의 TypeScript 줄을 알려 줍니다(6장).

`mapRoot`는 지원하지 않습니다. `.js.map` 파일은 그 `.js` 파일 옆에 두세요.

### 2.7 DevTools

Chrome이나 Edge의 DevTools로 실행 중인 게임의 스크립트를 디버그할 수 있습니다. 자동 완성, 객체 미리 보기, 스크립트 로그가 있는 콘솔, Sources 패널의 스크립트, 중단점과 단계 실행입니다.

DevTools는 `run`이 `--inspect`로 게임을 시작할 때만 켜집니다.

```powershell
SC4J.bat tool scr-enhanced script run Map.scx --script my-map --inspect
```

| 켜기 | 포트 |
|---|---|
| `run ... --inspect` | 9339 |
| `run ... --inspect=9340` | 9340 |

`run`은 `--inspect`와 `--lan`을 함께 주면 거부합니다.

`--inspect`를 주면 싱글 플레이 게임과 리플레이의 스크립트는 디버거가 있는 QuickJS 디버그 빌드에서 실행됩니다. 그 밖에는 일반 빌드에서 실행되고, 멀티플레이 게임은 항상 일반 빌드입니다. 디버그 빌드는 같은 스크립트를 같은 스텝으로 실행하고, 조금 느립니다. 연료 제한과 메모리 제한(7장) 가까이에서는 다른 지점에서 멈출 수 있습니다.

콘솔이 게임에 붙으면 메시지 영역에 `DevTools console: 127.0.0.1:9339, shared code`(리플레이에서는 `local code`)가 나옵니다.

`chrome://inspect`(Edge는 `edge://inspect`)를 열고 Configure에서 `127.0.0.1:9339`를 추가한 뒤, 대상 `SC:R Enhanced script` 아래의 inspect를 누르세요. 로그 `<install>/userdata/logs/scr-enhanced/sc4j.log`에도 DevTools 창 주소(`devtools://devtools/bundled/js_app.html?...`)가 있으니 주소창에 붙여 넣어 바로 열 수도 있습니다.

콘솔 코드는 프레임 사이, `onFrame` 다음의 프레임 시작에서 실행됩니다. 컨텍스트가 할 수 있는 일을 정합니다(3장). Console 패널 위쪽의 컨텍스트 메뉴에서 고르세요.

| 게임 | 컨텍스트 |
|---|---|
| 싱글 플레이, `--lan` 없는 `run`도 | `Shared code`(기본): 게임과 스크립트 변수를 바꿀 수 있음. `Local code` |
| 리플레이 | `Local code`만: 공유 코드 전용 함수가 예외를 던짐 |
| 멀티플레이 | 없음: DevTools가 게임에 붙지 않으므로 디버거가 플레이어들의 게임을 달라지게 할 수 없음 |

콘솔에 있는 것:

- 메인 스크립트의 최상위 이름, `require`, `log`, 전역. 콘솔에서 선언한 이름은 콘솔에만 남습니다.
- `$_`: 마지막 결과.
- `modules`: 불러온 모듈마다의 최상위, 파일 이름으로. 예: `modules['bonus.js'].count`.
- 스크립트의 최상위 이름에 대입하면(`score = 10`) 공유 코드에서는 바뀌고 로컬 코드에서는 `TypeError`를 던집니다.
- 객체를 펼칠 수 있습니다. 유닛, 플레이어, 타입, 위치는 이름(`Unit 12`, `Player 0`)과 `get`, `is`, `has` 메서드의 값을 보여 줍니다.
- `log.info`, `log.warn`, `log.error`와 스크립트 오류가 콘솔에 나옵니다. 오류는 파일과 줄과 함께 나옵니다. 오류 문구는 QuickJS의 문구입니다.
- 한 줄은 호출 하나의 스텝 제한을 씁니다(7장). 제한을 넘은 줄은 오류로 끝나고 스크립트는 계속 실행됩니다.

디버거:

- Sources 패널은 맵의 스크립트를 파일 이름으로 읽기 전용으로 보여 줍니다. TypeScript는 컴파일된 `.js` 파일로 보이고, DevTools는 각 파일의 소스 맵을 받습니다(2.6절). `tsconfig.json`에 `"inlineSources": true`를 주면 `run`의 소스 맵에 TypeScript 소스도 들어갑니다. `pack`은 그 소스를 빼고 맵에 넣습니다.
- 줄 중단점(조건도 가능), `debugger` 문, 예외에서 일시 정지. Pause on caught exceptions를 켜면 던진 오류마다 던진 곳에서 멈춥니다. 끄면 스크립트의 어떤 `catch`도 잡지 않는 오류만, 그 오류가 떠나는 마지막 스크립트 프레임에서 멈춥니다.
- 멈춘 동안: 호출 스택. 각 프레임의 변수(Local), 바깥 함수의 변수(Closure), 전역. Step over, into, out, Resume. 콘솔 코드는 고른 프레임에서 실행되고 그 변수를 바꿀 수 있지만 상수는 바꿀 수 없습니다.
- 멈추면 게임이 멈춥니다. Resume까지 게임과 창이 멈춥니다. 멈춘 동안에도 콘솔과 Scope 패널은 동작합니다.

없는 것:

- 열 단위 중단점, Restart frame, 스크립트 수정, 프로파일러는 없습니다.
- 게임이 프레임을 실행하지 않는 동안 콘솔 코드는 기다립니다. 게임 메뉴가 게임을 멈춘 동안, 리플레이가 일시 정지된 동안입니다. 5초 뒤 DevTools에 오류가 나옵니다. 디버거가 멈춘 동안에는 콘솔 코드가 바로 실행됩니다.
- 입력하는 동안 DevTools는 이름과 속성 읽기만 미리 보고 함수는 호출하지 않습니다.
- 로컬 코드에서 스크립트의 객체를 바꾸거나(`state.score = 1`) 그런 함수를 호출하는 것은 막지 않습니다. 로컬 훅처럼 공유 코드가 읽는 것은 바꾸지 마세요(3.3절).
- 콘솔이 게임을 바꾼 게임의 리플레이에는 그 변경이 없습니다.
- 런타임 자체의 코드인 프렐류드는 보이지 않고, 단계 실행도 그 안으로 들어가지 않습니다.

보안:

- 서버는 127.0.0.1에서만 받습니다.
- `Host` 헤더가 루프백 호스트가 아닌 요청과, `Origin` 헤더가 DevTools(`devtools://`)도 이 컴퓨터의 페이지(`http://127.0.0.1`이나 `http://localhost`, 모든 포트)도 아닌 요청을 거부합니다.

## 3. 공유 코드와 로컬 코드

| | 공유 코드 | 로컬 코드 |
|---|---|---|
| 위치 | 모듈 최상위, `onStart`, `onFrame`, 타이머, 이벤트 훅, 결정 훅, 채널 핸들러, 스크립트 버튼의 `onPressed` | `onLocalFrame`, `onRender`, `onLocal*` 입력 훅, 스크립트 버튼의 `onLocalPressed` |
| 실행 | 모든 플레이어의 게임과 모든 리플레이에서 똑같이 | 이 플레이어의 컴퓨터에서만 |
| 할 수 있음 | 게임 변경, 타이머 추가, 채널과 버튼 생성, 난수 뽑기, 모듈 불러오기 | 게임 읽기, `local` 사용, 그리기, 로컬 화면 이동, 로컬 카메라 입력 잠그기, 채널로 보내기 |
| 할 수 없음 | `local` 사용(`TypeError`) | 게임 변경, 타이머 추가와 취소, 채널 생성, 난수 뽑기, 모듈 불러오기(모두 `TypeError`) |

선언에 "Shared code only." 또는 "Local code only."가 붙은 멤버는 반대쪽에서 `TypeError`를 던지고, "Only in onRender."는 `onRender` 밖에서 던집니다.

### 3.1 훅

훅은 정해진 이름의 함수입니다. `defineHooks`에 넘긴 객체의 메서드나 최상위 함수로 정의합니다.

```js
defineHooks({
    onStart() {
        game.print('Defend the base.');
    },

    onFrame(frame) {
        if (frame === Time.fromMinutes(10)) {
            game.print('You won.');
        }
    }
});
```

```js
function onStart() {
    game.print('Defend the base.');
}
```

두 방식은 똑같이 실행됩니다. 그 훅이 있는 모든 모듈에서 불러온 순서대로, 같은 스텝 제한과 오류 처리로 실행됩니다. TypeScript에서는 `defineHooks`를 쓰세요(2.6절). JavaScript에서는 편집기가 매개변수 타입을 알게 해 주는 선택지입니다.

- `defineHooks`는 모듈을 불러오는 동안, 모듈 최상위에서 부릅니다. 훅이나 타이머에서 부르면 오류를 던집니다.
- 객체의 모든 속성은 훅 이름을 가진 함수여야 합니다. 다른 이름이 있으면 그 이름을 알려 주는 `TypeError`를 던지고, `check`도 알려 줍니다.
- 한 모듈에서 `defineHooks`를 다른 훅으로 여러 번 부를 수 있습니다. 한 모듈에서 같은 훅을 두 번 정의하면(두 번의 호출, 또는 호출과 최상위 함수) 오류를 던지고 모듈을 불러오지 못합니다.
- 메서드는 `this`가 그 객체인 채로, 최상위 함수는 `this`가 모듈 최상위인 채로 실행됩니다.
- 훅 이름을 가진 최상위 함수나 함수를 담은 변수는 내보내든 아니든 그 모듈의 훅입니다. 도우미 함수에는 다른 이름을 붙이세요. 다른 모듈이 매 프레임 부르는 도우미 `onLocalFrame`은 프레임마다 두 번 실행됩니다. `check`는 내보낸 훅 이름을 경고합니다.

| 훅 | 호출 시점 |
|---|---|
| `onStart()` | 첫 프레임에 한 번 |
| `onFrame(frame)` | 매 프레임, 트리거보다 먼저 |
| `onUnitCreated`, `onUnitCompleted`, `onUnitDied`, `onUnitDamaged`, `onOrderIssued`, `onTargetAcquired`, `onUnitTrained`, `onResearchCompleted`, `onUpgradeCompleted`, `onSpellCast`, `onBulletCreated`, `onBulletHit`, `onOwnerChanged`, `onUnitLoaded`, `onUnitUnloaded`, `onPlayerLeft`, `onPlayerResult` | 프레임의 이벤트마다 한 번 |
| `onBeforeDamage`, `onBeforeOrder`, `onBeforeTargetAcquired` | 결정. 게임 루틴 안에서, 게임은 읽기 전용. 결정만 바꿈 |
| `onLocalKeyDown`, `onLocalKeyUp`, `onLocalMouseDown`, `onLocalMouseUp`, `onLocalChat`, `onLocalButtonPressed`, `onLocalButtonTargeted` | 로컬 플레이어의 입력, 게임이 처리하기 전. 리플레이와 관전자에게는 없음. `game.pause()` 중의 키는 `local.setKeyInputWhilePaused(true)`일 때만(5.12절) |
| `onLocalFrame(frame)` | 이 컴퓨터가 프레임을 진행할 때마다 그 뒤에 |
| `onRender(screen)` | `onLocalFrame` 뒤, 그리기용 |

프레임 시작 시 트리거보다 먼저 `onStart`(첫 프레임만), 만기된 타이머, 채널 핸들러, 이벤트 훅, `onFrame` 순으로 실행됩니다.

`game.every(frames, callback)`과 `game.after(frames, callback)`은 타이머를 추가합니다. 프레임 수는 `Time.fromSeconds`, `Time.fromMinutes`, `Time.fromMilliseconds`로 구합니다. 둘 다 `cancel()`이 있는 `Timer`를 돌려줍니다.

로컬 입력 훅은 `event.consume()`으로 키, 마우스 버튼, 채팅 줄, 버튼 누름을 게임이 처리하지 않게 막을 수 있습니다.

`/`로 시작하는 채팅 줄은 그 이름의 명령이 없어도 클라이언트 명령으로 가고, `onLocalChat`에는 오지 않습니다.

결정 훅은 결정 객체를 바꿉니다. 피해는 `setAmount`나 `cancel`, 명령은 `setOrder`, `setTarget`, `reject`, 대상은 `setTarget`입니다.

명령은 유닛이 설 수 없는 땅에 찍힌 목표를 `onBeforeOrder`에 오기 전에 옮깁니다. `getTargetPosition()`은 유닛이 가는 곳, `getRequestedPosition()`은 플레이어가 클릭한 곳입니다.

`onBeforeOrder`는 게임 루틴이 유닛의 명령 큐에 직접 넣는 명령(`isInserted()`)도 받습니다. 컴퓨터 유닛이 경비 위치로 돌아가는 `ComputerReturn`이 그 예입니다. 거부한 삽입 명령은 큐에 들어가지 않고 `onOrderIssued`에도 오지 않습니다. 스크립트가 이끄는 컴퓨터 유닛이 되돌아가지 않게 하려면 `ComputerReturn`을 거부하세요.

훅이 피해량을 줄여도(0으로 줄여도) 한 번의 공격은 최소 체력 0.5를 깎습니다. 스타크래프트의 모든 무기 공격이 그렇습니다. 유닛에 아무 피해도 주지 않으려면 `cancel`을 쓰세요.

### 3.2 로컬 입력을 공유 코드로

로컬 코드는 게임을 바꿀 수 없습니다. 대신 채널로 값을 보내면, 게임이 그 명령을 실행하는 프레임에 채널 핸들러가 모든 플레이어의 게임에서 공유 코드로 실행됩니다. 리플레이에서도 실행됩니다.

```js
const votes = sync.createChannel((player, value, units) => {
    game.print(player.getName() + ' votes ' + value);
});

defineHooks({
    onLocalChat(event) {
        if (event.getText() === '-easy' || event.getText() === '-hard') {
            votes.send(event.getText().substring(1));
            event.consume();
        }
    }
});
```

- 채널은 공유 코드에서 모든 게임이 같은 순서로 만듭니다. 모듈 최상위나 `onStart`에서 만드세요.
- 핸들러는 보낸 플레이어, 값, 그 플레이어가 선택했던 살아 있는 유닛을 받습니다.
- 값은 `null`, 불리언, 숫자, 문자열, 또는 이것들로 된 배열이나 일반 객체입니다. 값은 다른 플레이어의 게임에서 오므로 쓰기 전에 종류를 확인하세요. 선언 파일은 값의 타입을 `unknown`으로 줍니다.
- 공유 코드에서 `send`하면 사람 플레이어의 게임마다 한 번씩 보냅니다.
- `sync.createPlayerValue(initial)`은 자체 채널로 플레이어마다 값 하나를 둡니다. `get(player)`, 보낸 플레이어의 `set(value)`, `set(player, value)`가 있습니다.

스크립트 버튼(5.2절)은 자체 채널을 쓰며 `onPressed`가 그 핸들러입니다.

### 3.3 결정성

공유 코드는 모든 게임에서 같은 결과를 내야 합니다. 그렇지 않으면 게임이 갈라집니다.

- 난수는 `random`(`next()`, `nextInt(bound)`, `chance(probability)`)을 씁니다. 게임 시드로 시작해 모든 게임에서 같습니다. `Math.random()`도 같은 난수를 씁니다. 둘 다 공유 코드 전용입니다.
- `Date`와 시계는 없습니다. 프레임으로 셉니다: `game.getFrame()`, `game.getElapsedTime()`, 타이머.
- 로컬 코드는 공유 코드가 읽는 변수를 바꾸면 안 됩니다. 로컬 입력은 채널로 공유 코드에 넘깁니다.
- 게임이 앞선 프레임으로 되돌아가면 그 뒤의 로컬 훅이 같은 순서로 다시 실행되어 로컬 변수가 되돌아옵니다. 로그, 채널 전송, 화면 이동, 일시 정지 요청은 반복되지 않습니다. `onRender`는 화면에 보인 프레임에서만 실행됩니다.
- 스프라이트와 이미지 슬롯은 플레이어마다 다를 수 있습니다. 각 플레이어가 전장의 안개 속에 기억하는 건물도 그 풀에 있기 때문입니다. 공유 코드는 스프라이트와 이미지를 보여 줄 수는 있지만 그 id로 게임을 결정하면 안 됩니다.
- `local.*`과 로컬 선택은 플레이어마다 다르므로 로컬 코드 전용입니다.
- `Math`는 모든 기기에서 같은 결과를 내고, 스텝 제한(7장)은 모든 기기에서 같은 스텝을 셉니다. 공유 호출은 모든 게임에서 같은 지점에서 제한에 닿습니다.
- 연료 제한과 메모리 제한(7장)은 그 경계 근처에서 기기마다 다를 수 있습니다. 공유 코드는 둘 다 넉넉히 밑돌게 쓰세요. 공유 호출이 어느 쪽이든 닿으면 스크립트가 멈춥니다.

### 3.4 오류

- 훅, 타이머, 핸들러가 잡지 않은 오류는 그 호출만 끝내고 `onFrame failed: TypeError: cannot read property 'x' of null (main.js:12)`처럼 호출, 오류, 줄과 함께 로그에 남습니다. 오류 문구는 QuickJS의 문구입니다.
- 공유 호출이 스텝 제한이나 연료 제한에 닿거나 메모리가 모자라면(7장) 그 게임이 끝날 때까지 스크립트가 멈춥니다: `onFrame reached the step limit; the script stopped.`
- 로컬 호출이 그중 하나에 닿으면 그 호출만 끝납니다. `onRender` 호출이 닿으면 아무것도 그리지 않습니다.
- 스택이 허용하는 것보다 깊은 재귀는 `RangeError`(`Maximum call stack size exceeded`)를 던지며, 스크립트가 잡을 수 있습니다.

## 4. API 한눈에 보기

상위 API는 유닛, 플레이어, 타입 같은 객체를 다루는 전역들입니다. 하위 API `core`는 id와 원시 값을 다룹니다. 상위 API는 하위 API 위에 만들어졌고, 스크립트는 둘 다 쓸 수 있습니다.

| 전역 | 내용 | 예 |
|---|---|---|
| `game` | 게임: 프레임, 타이머, 플레이어, 유닛, 맵, 스위치, 카운트다운, 리더보드, 설정, 시야, 전투 | `game.units.find({type: UnitType.TerranMarine, owner: player})` |
| `local` | 이 컴퓨터만 아는 것: 로컬 플레이어, 화면, 마우스, 카메라 잠금, 일시 정지 설정, 로컬 선택, 커맨드 카드 상태. 로컬 코드 전용 | `local.getPlayer()` |
| `display` | 표시: 콘솔, stat_txt 문자열, 메시지 줄, 소리, 이미지 그래픽, 커맨드 카드 | `display.messages.clear()` |
| `sync` | 게임 사이의 채널 | `sync.createChannel(handler)` |
| `random` | 스크립트 난수. 공유 코드 전용 | `random.nextInt(4)` |
| `log` | 모듈의 로그 | `log.info('frame', game.getFrame())` |
| `Position`, `Time` | 맵 픽셀 단위 위치, 프레임 단위 시간 | `Position.of(320, 640)`, `Time.fromSeconds(10)` |
| `UnitType`, `WeaponType`, `UpgradeType`, `TechType`, `Order`, `ImageType`, `SpriteType`, `FlingyType` | 게임 데이터 타입. id마다 객체 하나, DAT 값 포함 | `UnitType.ProtossZealot.getMaxHp()` |
| `Color`, `Font`, `Align`, `Key`, `MouseButton`, `Modifier`, `EventKind`, `ButtonCondition`, `ButtonAction`, ... | 상수 테이블 | `Color.fromRgb(255, 128, 0)` |
| `core` | 하위 API: id, 원시 값, 프레임 기록 | `core.player.getMinerals(0)` |

타입은 `===`로 비교합니다: `unit.getType() === UnitType.TerranMarine`. 테이블은 id로도 타입을 줍니다: `UnitType.get(0)`.

객체를 쓰는 예:

```js
const player = game.players.get(0);
const marines = player.units.count(UnitType.TerranMarine);
const spawn = game.map.locations.findByName('Spawn');

log.info(player.getName(), 'has', marines, 'Marines');

if (spawn !== null) {
    game.units.create(UnitType.TerranMarine, player, spawn.getCenter());
}

game.switches.set(3, true);
display.strings.setStatText(1, 'Marine');
```

멤버가 타일을 명시하지 않으면 위치는 맵 픽셀입니다. 플레이어 슬롯과 타입 id는 0부터 셉니다. 유닛, 스프라이트, 이미지, 총알 객체는 그 대상이 사라지면 `Error`를 던집니다. 확실하지 않으면 먼저 `exists()`를 확인하세요.

`game.map.findWalkablePosition(position, unit)`은 `position`으로 이동 명령을 내렸을 때 유닛이 가는 위치입니다. 그 위치 자체이거나, 유닛 쪽에서 가까운 걸을 수 있는 땅입니다. `game.map.isReachable(from, to)`와 `unit.canReach(position)`는 지상 유닛이 그곳까지 걸어갈 수 있는지 알려 줍니다.

`game.units.create`는 Create Unit 액션처럼 유닛을 만들지만, 만들지 못하면 메시지 없이 `null`을 돌려줍니다. `game.units.findPlacement(type, player, position)`은 `create`가 유닛을 놓을 위치를, 없으면 `null`을 줍니다.

트랩(Floor Gun Trap, Floor Missile Trap, 벽 트랩)은 장식물(doodad)입니다. 스타크래프트처럼 Create Unit은 트랩을 만들지 않습니다. 타입에 units.dat 플래그 Unit Listing이 없기 때문입니다. 트랩이 필요한 맵은 먼저 플래그를 켭니다: `UnitType.SpecialFloorGunTrap.setAvailabilityUnitListing(true)`. 트랩은 대상이 사거리에 들어올 때까지 클로킹 상태라서 주인과 디텍터가 있는 플레이어만 보고, 공격할 때 모습을 드러냅니다. 늘 보이는 포탑은 트랩이 아닌 유닛 타입으로 만드세요. 예를 들어 `setCanMove(false)`를 준 전투 유닛 타입입니다.

유닛은 살아 있는 동안 자기만의 능력치를 가질 수 있습니다: `unit.setMaxHp(hp)`(`null`이면 타입의 최대값으로 돌아감), `unit.setWeaponRangeBonus(pixels)`, `unit.setSpeedPercent(percent)`. 게임은 그 값을 읽는 모든 곳에서 씁니다. 체력은 수리, 치료, 재생, 비율, 화면 표시에, 사거리는 공격과 대상 탐색에, 속도는 이동과 가속에 씁니다.

## 5. 예제

### 5.1 미네랄을 주는 타이머

```js
const bonus = game.every(Time.fromSeconds(30), () => {
    game.players.getHumans().forEach((player) => {
        player.addMinerals(50);
        player.print('+50 minerals');
    });
});

game.after(Time.fromMinutes(10), () => bonus.cancel());
```

10분 동안 30초마다 사람 플레이어마다 미네랄 50을 줍니다.

### 5.2 커맨드 카드 버튼

```js
const COST = 100;

display.commandCard.createButton({
    unitType: UnitType.TerranCommandCenter,
    position: 9,
    icon: 0,
    text: 'Call a Marine (100)',
    hotkey: 'M',
    isEnabled: (unit) => unit.getOwner().getMinerals() >= COST,
    onPressed: (player, units) => {
        units.forEach((unit) => {
            if (player.getMinerals() >= COST) {
                player.subtractMinerals(COST);
                game.units.create(UnitType.TerranMarine, player, unit.getPosition());
            }
        });
    }
});
```

- `createButton`은 공유 코드입니다. 모듈 최상위나 `onStart`에서 부르세요.
- `position`은 카드 칸 1~9, `icon`은 cmdicons 프레임입니다.
- `isEnabled(unit)`은 `true`(활성), `false`(회색), `null`(숨김)을 돌려줍니다. 버튼이 눌리면 모든 게임이 다시 부르므로 `local`이 아닌 게임만 읽어야 합니다.
- 카드는 각 칸을 숨기지 않은 첫 버튼으로 채웁니다. 회색 버튼도 칸을 차지하고, 같은 칸의 두 번째로 보이는 버튼은 다음 칸으로 밀립니다. 한 칸에 스크립트 버튼이 여러 개면 하나를 뺀 나머지는 `false`가 아닌 `null`을 돌려줘야 합니다.
- 단축키는 카드 순서로 그 단축키를 가진 첫 활성 버튼을 누릅니다. 단축키가 M, S, A인 스크립트 버튼은 Move, Stop, Attack(1~3번 칸)이 활성인 동안 이들에게 밀립니다. 다른 글자를 쓰세요.
- `onPressed(player, units, target)`은 공유 코드이고, `units`는 선택한 유닛 중 `isEnabled`가 `true`를 돌려준 유닛입니다.
- `target: true`면 대상 버튼입니다. 플레이어가 유닛이나 지점을 고르고, `target`에 `position`과 `unit`이 들어옵니다.
- `onLocalPressed(event)`는 누른 컴퓨터에서 먼저 실행됩니다. 누를 때 불리고, 대상 버튼은 대상을 고를 때도 불립니다. 둘은 `event.getRecord().kind`(`InputKind.ButtonPressed`, `InputKind.ButtonTargeted`)로 구분합니다. `event.consume()`하면 아무것도 보내지 않고, 대상 버튼의 누름을 소비하면 대상 지정이 시작되지 않습니다.

### 5.3 화면 텍스트와 메시지

공유 코드는 메시지를 보여 줍니다.

```js
function onStart() {
    game.print('Defend the base for 10 minutes.');
    game.players.get(0).print('You are the defender.');
}
```

로컬 코드는 `onRender`에서 그립니다. 그린 것은 다음 호출까지 남습니다.

```js
function onRender(screen) {
    const seconds = game.getElapsedTime();
    const clock = Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0');

    screen.drawText(clock, screen.getWidth() / 2, 8, {font: Font.Large, color: Color.Yellow, align: Align.Center});

    const player = local.getPlayer();

    if (player !== null) {
        player.units.getAll().forEach((unit) => {
            if (unit.getType() === UnitType.TerranGhost) {
                screen.world.drawCircle(unit.getX(), unit.getY(), 24, {color: Color.Cyan});
            }
        });
    }
}
```

`screen`은 인터페이스 단위(높이 480, 너비 `screen.getWidth()`)로, `screen.world`는 유닛 위에 맵 픽셀로, `screen.ground`는 지형 위와 유닛 아래에 맵 픽셀로, `screen.minimap`은 미니맵에 맵 픽셀로 그립니다. `drawImage`는 `resources/`의 그림을 그립니다: `game.map.resources.getImage('logo.png')`. `source: {x, y, width, height}`를 주면 스프라이트 시트의 한 프레임처럼 그림의 일부만 그립니다.

### 5.4 유닛 죽음에 반응하기

```js
defineHooks({
    onUnitDied(event) {
        const killer = event.getKillerPlayer();

        if (event.getUnitType() === UnitType.ZergZergling && killer !== null) {
            killer.addMinerals(5);
        }
    }
});
```

이벤트에는 유닛이 죽은 순간의 값이 있습니다: `getUnit()`, `getUnitType()`, `getOwner()`, `getKiller()`, `getKillerPlayer()`, `getWeapon()`, `getPosition()`. 유닛은 이미 사라졌을 수 있습니다.

스크립트가 준 피해에도 출처를 붙일 수 있습니다. `unit.damage(hp, source)`는 방어력과 실드를 거친 공격처럼 체력을 깎고, `unit.kill(source)`는 같은 루틴으로 유닛을 죽입니다. 출처는 유닛(그 주인이 죽인 플레이어)이나 플레이어입니다. 죽음 이벤트에 출처가 남고 처치 수도 출처에 올라갑니다. 출처 없는 `unit.kill()`은 Kill Unit처럼 아무에게도 처치를 주지 않습니다.

`unit.damage`와 `unit.kill`은 준 체력만큼 정확히 깎습니다. 실드, 방어력, 피해 종류가 적용되지 않고 `onBeforeDamage`도 실행되지 않습니다. `unit.applyDamage(amount, source, options)`는 게임의 무기 피해 루틴으로 무기처럼 공격합니다. `onBeforeDamage`가 피해량을 정하고, 환영 배율, 산성 포자, 디펜시브 매트릭스, 실드, 방어력, 유닛 크기에 대한 피해 종류가 적용되며, 죽음과 처치 수는 출처에 올라갑니다.

```js
game.every(Time.fromSeconds(1), () => {
    game.units.find({type: UnitType.ZergZergling}).forEach((zergling) => {
        zergling.applyDamage(10, game.players.get(0), {damageType: DamageType.Explosive});
    });
});
```

- `source`는 유닛이나 플레이어이고 반드시 줘야 합니다. 무기 공격에는 항상 공격한 플레이어가 있습니다.
- `weapon: WeaponType.GaussRifle`은 `onBeforeDamage`, `onUnitDamaged`, `onUnitDied`에 무기를 남기고 그 피해 종류를 줍니다. 피해량은 무기 업그레이드 없이 준 값 그대로입니다.
- `damageType`은 `DamageType.Normal`, `Explosive`, `Concussive`, `IgnoreArmor`, `Independent`입니다. 기본값은 무기의 것이고, 무기가 없으면 `Normal`입니다.
- 한 번의 공격은 최소 체력 0.5를 깎고, 무적 유닛은 피해를 받지 않습니다. 공유 코드 전용입니다.

### 5.5 나만의 콘솔

로컬 코드는 화면 위치를 `screen`이 그리는 단위로 읽습니다. 인터페이스 크기와 확대 배율에 상관없이 맞습니다.

```js
const card = display.console.getControl(ConsoleControl.CommandCard);

defineHooks({
    onLocalMouseDown(event) {
        const pointer = local.getPointerPosition();
        const area = card.getRectangle();

        if (pointer !== null && area !== null && pointer.x >= area.x && pointer.x < area.x + area.width &&
            pointer.y >= area.y && pointer.y < area.y + area.height) {
            log.info('on the command card');
        }
    }
});
```

- `local.getPointerPosition()`은 포인터를 인터페이스 단위로 줍니다. `local.getInterfaceWidth()`와 `local.getInterfaceHeight()`는 `onRender` 밖에서도 인터페이스 크기를 줍니다.
- 콘솔 컨트롤의 `getRectangle()`과 그 안 컨트롤의 `getChildRectangle(id)`(명령 카드 버튼, 미니맵 영역)는 클라이언트가 마지막으로 그린 사각형을 줍니다. 숨겨져 있으면 `null`입니다. `display.console.getMinimapRectangle()`은 미니맵 영역을 줍니다.
- `ConsoleChild`는 `setChildVisible`, `setChildPosition`, `restoreChild`, `getChildRectangle`에 쓰는 콘솔 대화 상자 컨트롤의 이름입니다: `ConsoleChild.MinimapArea`, `MinimapTerrain`, `CommandCardButton1`~`CommandCardButton9`, `SelectionWireframe`, `ResourcesCountdown`, `MenuButton` 등. 전체 목록은 선언 파일에 있습니다.
- `setAnchor(ConsoleAnchor.Right)`를 쓰면 컨트롤의 위치가 인터페이스 오른쪽 가장자리를 기준으로 놓입니다. 640 단위에 맞춘 배치가 어떤 너비에서도 오른쪽 가장자리와 같은 거리에 있습니다. `Left`와 `Center`(기본값)도 같은 방식입니다.
- `ConsoleControl.GameTimer`, `ConsoleControl.Apm`, `ConsoleControl.Messages`는 게임 타이머, APM, 메시지 줄입니다. `getControl(control).setVisible(false)`는 플레이어 옵션이 켜져 있어도 숨기고, `setVisible(true)`는 플레이어 옵션대로 다시 보이게 합니다. 플레이어 설정은 바뀌지 않습니다. 숨긴 APM은 낮은 APM 알림도 내지 않습니다. 이 셋은 보이기와 숨기기만 됩니다. 다른 함수는 `RangeError`를 던집니다.
- `ConsoleControl.Art`는 콘솔 그림입니다: 테두리, 시간과 APM 판, 초상화 테두리입니다. 보이기와 숨기기만 됩니다. 숨기면 콘솔 자리로 맵이 보이고 맵 화면이 화면 높이 전체를 씁니다. 드래그 선택 상자, 포인터, 스크롤, 카메라 이동과 Center View가 화면 아래 끝까지 닿습니다. 콘솔 그림이 보이는 동안에는 다른 부분을 숨겨도 맵 화면이 콘솔 위에서 끝납니다.
- `display.console.setVisible(false)`는 콘솔 그림을 포함한 모든 콘솔 부분을 숨기고, `setVisible(true)`는 모든 부분을 다시 보이게 합니다. 모든 부분이 숨겨지면 콘솔은 메시지 줄과 채팅 입력 상자를 포함해 아무것도 그리지 않고 클릭도 받지 않습니다. `display.console.isVisible()`은 한 부분이라도 보이면 `true`입니다. 일부만 숨기려면 부분마다 숨깁니다.
- `ConsoleControl.TextBox`가 숨겨져 있으면 Enter를 눌러도 채팅 입력 상자가 열리지 않습니다.
- `display.console.setMinimapOnly(true)`는 더 이상 권장하지 않으며 0.3.0에서 없어집니다. 미니맵, 채팅 입력 상자, 메시지 줄을 보이게 하고 콘솔 그림과 나머지 부분을 모두 숨기며, `false`는 그 나머지 부분을 다시 보이게 합니다. `isMinimapOnly()`는 부분이 그렇게 설정되어 있는지 알려 줍니다.
- `display.console.setMinimapSize(size)`는 미니맵 영역을 128 대신 가로세로 `size` 단위로 그립니다. 클릭도 그 크기를 따릅니다. 미니맵 대화 상자도 함께 커져 가로 `10 + size`, 세로 `37 + size` 단위가 되고, 영역은 여전히 대화 상자 왼쪽 위에서 6, 33에 있습니다. 원래 자리에서는 대화 상자의 왼쪽 아래가 유지되어 영역이 화면 안에 남고, `setPosition`으로 놓은 대화 상자는 왼쪽 위가 유지됩니다.

```js
const SIZE = 160;
const minimap = display.console.getControl(ConsoleControl.Minimap);

display.console.setMinimapSize(SIZE);
minimap.setAnchor(ConsoleAnchor.Right);
minimap.setPosition(640 - (10 + SIZE), 480 - (37 + SIZE));
```

미니맵이 어떤 인터페이스 너비에서도 오른쪽 아래 구석에 놓입니다.

```js
display.console.getControl(ConsoleControl.GameTimer).setVisible(false);
display.console.getControl(ConsoleControl.Apm).setVisible(false);
```

게임 타이머와 APM이 숨겨지고, 메시지와 채팅은 그대로입니다.

```js
display.console.setVisible(false);
display.console.getControl(ConsoleControl.Minimap).setVisible(true);
```

미니맵만 보이고, 맵 화면이 화면 높이 전체를 씁니다.

### 5.6 데이터 파일

`game.map.resources.readText(name)`은 `resources/`의 아무 파일이나 UTF-8 텍스트로 읽고, `readJson(name)`은 JSON 파일을 파싱합니다.

```js
const heroes = game.map.resources.readJson('data/heroes.json');
```

`readJson`은 부를 때마다 새 값을 돌려줍니다. 공유 코드와 로컬 코드 모두에서 읽을 수 있습니다.

### 5.7 유닛 그래픽

- `game.createEffect(spriteType, position)`은 이미지 스크립트가 도는 동안 사는 스프라이트를 만듭니다. 반복하는 효과는 스스로 끝나지 않으므로 `sprite.remove()`로 효과의 스프라이트를 이미지부터 지웁니다. 유닛이나 총알의 스프라이트에는 `false`를 돌려줍니다. 공유 코드 전용입니다.
- `image.setFrame(frame)`은 이미지 자신의 프레임이 바뀔 때까지 그 프레임을 그리고, `image.holdFrame(frame)`은 iscript가 계속 돌아도 `holdFrame(null)`까지 그 프레임을 유지합니다. 둘 다 그리는 것만 바꿉니다. 프레임에는 방향(`image.getDirection()`)이 포함되고, 이미지 그래픽에 그 프레임이 있어야 합니다.
- `unit.playAnimation(Animation.CastSpell)`은 명령처럼 iscript 애니메이션을 그 안의 opcode와 함께 실행합니다. 공격 애니메이션은 유닛의 대상을 공격합니다. 끊으면 안 되는 구간을 실행 중인 스프라이트는 애니메이션을 유지하고, 유닛의 명령은 상태가 바뀌면 자기 애니메이션을 다시 실행합니다. `Init`과 `Death`는 거부됩니다. 공유 코드 전용입니다.
- 스프라이트 타입의 선택 원, 그 세로 오프셋, 체력 바 너비를 바꿀 수 있습니다: `spriteType.setSelectionCircle(size)`(0~9), `setSelectionCircleOffset(pixels)`, `setHealthBarWidth(pixels)`. 원은 보일 때, 바는 그릴 때 이 값을 씁니다. 공유 코드 전용입니다.

#### 그림을 그래픽으로

`game.map.resources.getSheet(name, layout)`은 PNG나 DDS 그림을 왼쪽 위부터 줄 단위로 같은 크기의 프레임으로 읽습니다:

```js
const palm = game.map.resources.getSheet('trees/palm.png', {frameWidth: 96, frameHeight: 128, anchorY: 120, shadow: 'trees/palm-shadow.png'});
```

- `frameWidth`, `frameHeight`: 그림 픽셀 단위의 프레임 크기. `frameCount`: 기본은 온전한 프레임 전부.
- `directions: 17`: 방향을 트는 이미지. 북쪽부터 시계 방향으로 남쪽까지이고, 서쪽 절반은 뒤집어 그립니다.
- `scale`: 맵 픽셀 하나당 그림 픽셀. 1(SD 크기), 2(HD2), 4(HD).
- `anchorX`, `anchorY`: 이미지 위치에 놓이는 픽셀. 기본은 프레임 중앙입니다. 스프라이트는 위치로 정렬되므로 나무 밑동에 기준점을 두면 밑동보다 북쪽에 선 유닛이 나무 뒤에 그려집니다.
- `teamColor`: 같은 크기의 그림. 알파가 픽셀이 소유자 색을 받는 세기입니다. `shadow`: 같은 크기의 그림. 알파가 그림자입니다.
- `sd`: 같은 프레임의 GRP. SD에서 타일셋 팔레트로 바꾼 그림 대신 그립니다.

시트는 GRP와 anim이 쓰이는 곳에 쓸 수 있습니다: `display.images.replace(type, {sheet: palm})`, `replaceUnit`, `image.replaceGraphics`. SD는 맵 타일셋 팔레트로 프레임을 그리고, HD와 HD2는 시트를 처음 그릴 때 만든 anim을 그립니다.

`frameSets`를 쓰면 시트가 자신보다 프레임 세트가 많은 스크립트를 따를 수 있습니다. 이미지의 iscript가 재생하는 프레임 세트마다 그것을 그릴 시트의 프레임 세트를 줍니다. 프레임 세트가 넷인 걷는 유닛 시트로 iscript가 열세 개를 재생하는 마린을 바꿀 수 있습니다:

```js
display.images.replaceUnit(marine, {sheet: soldier, frameSets: [0, 0, 1, 2, 3, 3, 3, 3, 3, 3, 3, 3, 3]});
```

`replace`와 `replaceUnit`은 그림자와 잔해의 옵션을 받습니다. `null`이면 아무것도 그리지 않습니다:

```js
display.images.replaceUnit(marine, {sheet: soldier}, {shadow: null, remains: null});
display.images.replace(UnitType.TerranMarine.getFlingyType().getSprite().getImage(), null, {remains: null});
```

- `shadow`: 스프라이트에서 그림자 그리기 함수로 그리는 이미지. iscript가 유닛 아래에 만드는 그림자가 이것입니다. 그림자 그림이 있는 시트는 이미 그 자리에 자신의 그림자를 그립니다.
- `remains`: 유닛이 죽으며 남기는 것. 죽은 뒤 스프라이트가 얻는 이미지(죽는 애니메이션)와 그 이미지가 만드는 스프라이트(바닥의 잔해)입니다. 그 스프라이트가 없어질 때까지 유지됩니다.
- `images`가 `null`이면 유닛 자신의 그래픽은 그대로입니다. 유닛의 옵션이 이미지 타입의 옵션보다 우선하고, `restore`와 `restoreUnit`은 셋 모두 되돌립니다.

`image.play({frameSets, frameTime, graphics, loop})`는 프레임 세트를 하나씩 `frameTime` 게임 프레임 동안 보여 준 뒤 이미지 자신의 프레임으로 돌아갑니다. 방향을 트는 이미지는 방향이 더해집니다. `image.stopPlaying()`으로 끝내고, `setFrame`과 `holdFrame`도 끝냅니다. 그리는 것만 바꾸며 공유 코드와 로컬 코드 모두에서 됩니다:

```js
hero.getSprite().getMainImage().play({graphics: {sheet: castSheet}, frameSets: [0, 1, 2], frameTime: 4});
```

#### 직접 만드는 타입

맵은 시트를 그리는 이미지, 스프라이트, 플링기 타입을 등록할 수 있습니다. 모듈 최상위나 `onStart`의 공유 코드에서 등록하세요. 같은 호출은 모든 게임과 리플레이에서 같은 타입을 줍니다.

```js
const palmImage = ImageType.create({sheet: palm, name: 'Palm'});
const palmSprite = SpriteType.create({image: palmImage, name: 'Palm'});

function onStart() {
    game.map.resources.readJson('data/palms.json').forEach((point) => game.createEffect(palmSprite, Position.of(point.x, point.y)));
}
```

- `ImageType.create({sheet, name, script, frameSets, animation, drawFunction})`: `script`는 `ImageScript.Still`(Death까지 프레임 0), `ImageScript.Projectile`(총알), `ImageScript.Unit`(소리 없는 유닛, 아래 참고), 또는 새 타입이 iscript, 그리기 함수, 오버레이, 플래그를 복사할 이미지 타입입니다. 복사한 유닛 스크립트는 그 유닛의 소리도 냅니다. `frameSets`는 스크립트가 재생하는 프레임 세트마다 그것을 그릴 시트의 프레임 세트입니다. `animation: {frameSets, frameTime}`은 그 타입의 모든 이미지에 프레임 세트를 반복해 보여 줍니다(표시 전용).
- `SpriteType.create({image, name, selectionCircle, selectionCircleOffset, healthBarWidth, visible})`.
- `FlingyType.create({sprite, name, base, topSpeed, acceleration, haltDistance, turnRate, movementControl})`: `base`의 이동 값에 준 값을 덮어씁니다.
- 게임은 등록한 이미지 타입의 프레임을 읽습니다. 그 타입의 스프라이트는 시트의 캔버스 크기를 가지며, 이것으로 보이는 곳과 클릭되는 곳이 정해집니다.
- 등록한 스프라이트 타입의 효과는 마법 스프라이트와 같습니다. 유닛과 함께 정렬되고, 덮은 타일의 안개를 따르고, 시트에 그림자가 있으면 그림자를 보입니다. `sprite.playAnimation(Animation.Death)`는 `Still` 스프라이트를 한 프레임 뒤에 끝냅니다.
- `UnitType.TerranMarine.setFlingyType(FlingyType.create({sprite, base: UnitType.TerranMarine.getFlingyType()}))`은 그 뒤에 만든 유닛에 새 모습을 줍니다. `script: ImageType.get(...)`이면 그 이미지처럼 걷고, 공격하고, 죽습니다. 초상화, 와이어프레임, 명령 아이콘은 유닛 타입의 것이 그대로입니다.
- `ImageScript.Unit`은 소리 없는 유닛의 스크립트입니다. 17방향 시트가 필요하고 프레임 세트 15개를 재생합니다: 0 서 있기, 1~8 걷기(프레임마다 하나), 9 조준과 10 발사(공격은 대상에 맞는 무기를 쏘고, 마법도 같은 방식으로 씁니다), 11~14 죽음(각각 두 프레임, 그다음 유닛이 사라짐). 프레임 세트가 적은 시트는 `frameSets`로 연결하세요. 유닛을 움직이지는 않으니, SCV처럼 flingy.dat로 움직이는 플링기 타입을 유닛에 주세요.

```js
const driller = ImageType.create({sheet: drillerSheet, script: ImageScript.Unit, frameSets: [0, 1, 2, 3, 4, 1, 2, 3, 4, 5, 6, 7, 7, 7, 7]});
const drillerSprite = SpriteType.create({image: driller, selectionCircle: 1, healthBarWidth: 24});

UnitType.TerranSCV.setFlingyType(FlingyType.create({sprite: drillerSprite, base: UnitType.TerranSCV.getFlingyType()}));
```

- `game.createBullet(weapon, source, position, {target, flingy, direction})`은 직접 만든 플링기 타입으로 유닛이나 위치를 향해 총알을 쏩니다. `bullet.detonate()`는 총알이 대상에 닿았을 때처럼 끝내고, 그 Death가 무기를 적용합니다.
- `bullet.setHeld(true)`는 다음 프레임부터 총알을 붙잡아 둡니다. 애니메이션, 이동, 남은 시간 감소, 명중, 지속 피해가 모두 멈추며, 붙잡힌 사이오닉 스톰은 피해를 주지 않고 끝나지도 않습니다. `bullet.setHeld(false)`는 총알을 다시 움직이게 하고, `bullet.isHeld()`는 어느 쪽인지 알려 줍니다.
- `setHeld`는 공유 코드 전용입니다. 새 총알은 풀린 상태로 시작합니다. 모든 총알을 붙잡으려면 `game.getBullets()`와 `onBulletCreated`에서 부르세요.
- 붙잡힌 사이에 대상이 죽으면, 다른 총알과 마찬가지로 총알이 다시 움직일 때 대상이 없습니다.

### 5.8 소리

`display.sound.playAt(sound, position)`은 `sfxdata.dat`의 소리를 id로, 또는 `resources/`의 소리 파일을 재생합니다.

```js
const alarm = game.map.resources.getSound('sounds/alarm.wav');

defineHooks({
    onUnitDied(event) {
        display.sound.playAt(alarm, event.getPosition());
    }
});
```

- `getSound`는 8비트, 16비트, 24비트 PCM의 모노나 스테레오 RIFF WAVE, 또는 Ogg Vorbis 파일을 읽습니다. 다른 파일은 `Error`를 던집니다.
- 소리 파일은 Play WAV의 채널에서 재생됩니다. 화면 안에서는 최대 음량이고, 화면 밖으로 512픽셀 멀어지면 소리가 없어집니다. 플레이어가 그 위치를 보는지와 상관없습니다.
- 공유 코드는 모든 플레이어의 게임에서 재생합니다. 로컬 코드는 이 컴퓨터에서만, 다음 프레임 시작의 소리와 함께 재생합니다.

### 5.9 지형

`game.map.terrain`은 공유 코드에서 맵의 타일을 바꿉니다. 바뀐 타일은 다음 트리거 단계에 함께 적용되고, 처음부터 그 타일이 있던 맵처럼 됩니다.

```js
const wall = game.map.tileset.getTile(12, 0);
const tiles = [];

for (let index = 0; index < 96 * 96; index++) {
    tiles.push(wall);
}

game.map.terrain.setTiles(0, 0, 96, 96, tiles);
game.map.terrain.fillTiles(10, 4, 3, 2, wall);
game.map.terrain.copyTiles(0, 0, 8, 8, 40, 40);
```

- `setTile(tileX, tileY, tile)`은 타일 하나를 바꿉니다. `setTiles(left, top, width, height, tiles)`는 Tile이나 타일 id를 위 행부터 차례로 받아 사각형을 한 번의 호출로 바꿉니다. 96x96 사각형도 호출 한 번입니다.
- `fillTiles`와 `copyTiles`는 로케이션이나 타일 사각형(`left, top, width, height`)을 받습니다. 맵을 벗어나는 사각형은 `RangeError`를 던지고 아무것도 바꾸지 않습니다.
- 걸을 수 없게 된 타일 위의 지상 유닛은 가장 가까운 빈 걸을 수 있는 땅으로 옮겨지고 현재 명령을 다시 시작합니다. 이동하던 유닛은 목표로 계속 이동합니다. 건물은 그대로 있습니다.
- `terrain.creep.fillTiles(left, top, width, height)`나 `fillTiles(location)`은 영역 안에서 크립을 받을 수 있는 모든 타일에, 완성된 건물이 자기 자리에 하듯 크립을 깔고 크립이 깔린 타일 수를 돌려줍니다.

`replaceTileImage(tile, image)`는 타일의 메가타일에 `resources/`의 그림을 줍니다. 모듈 최상위나 `onStart`에서 부릅니다.

```js
game.map.terrain.replaceTileImage(game.map.tileset.getTile(12, 0), game.map.resources.getImage('tiles/wall.png'));
```

- 같은 메가타일을 보이는 모든 타일이 그 그림을 보입니다. 맵의 다른 곳에서 쓰지 않는 타일을 골라 `setTile`로 놓으세요.
- 그림은 32, 64, 128픽셀 정사각형(32의 배수)입니다. HD와 HD2는 원래 타일 위에 그림을 알파와 함께 타일 크기로 늘려 그리고, SD는 불투명한 픽셀을 타일셋 팔레트로 그립니다.
- 그림은 보이는 것만 바꿉니다. 걸을 수 있는지, 지을 수 있는지, 시야는 타일의 것 그대로입니다.

### 5.10 시야와 어둠

빛만 시야를 주는 맵은 탐색한 타일을 검게 하고 유닛의 시야를 없앨 수 있습니다.

```js
game.vision.setExploredBrightness(0);
UnitType.TerranMarine.setSightless(true);

function onFrame() {
    game.vision.reveal(game.players.getHumans(), game.map.locations.findByName('Campfire').getCenter(), 4);
}
```

- `game.vision.setExploredBrightness(level)`은 탐색했지만 지금 보이지 않는 타일의 밝기를 0(아직 탐색하지 않은 타일처럼 검게)부터 255까지로 정합니다. `null`은 원래 밝기, 곧 `getFogBrightness()`의 절반으로 되돌립니다. 다른 값은 `RangeError`를 던집니다.
- 공유 코드는 모든 플레이어에게, 로컬 코드는 이 컴퓨터에만 정합니다. `setFogBrightness`와 같습니다. 월드 화면만 바뀌고 미니맵, 타일, 게임은 그대로입니다.
- `unitType.setSightless(true)`는 공유 코드에서 그 타입의 유닛이 아무것도 밝히지 않게 합니다. 핵미사일과 같습니다. 그러면 주인도 빛이나 다른 시야 밖에서는 그 유닛을 보지 못합니다.
- 시야 범위 0도 유닛 주변 타일을 밝힙니다. 시야를 아예 없애려면 `setSightless`를 쓰세요.

### 5.11 카메라 잠금

고정 카메라 맵은 플레이어의 카메라 입력을 잠그고 화면을 직접 둘 수 있습니다.

```js
const view = Position.of(1024, 768);

function onLocalFrame() {
    for (let id = 0; id < CameraInput.getCount(); id++) {
        local.setCameraInputEnabled(CameraInput.get(id), false);
    }

    local.setScreenPosition(view);
}
```

- `local.setCameraInputEnabled(input, enabled)`는 카메라 입력의 종류가 카메라를 움직이게 하거나 잠급니다. `CameraInput.EdgeScroll`(`/pan`의 드래그 이동 포함), `KeyScroll`, `Minimap`, `Hotkeys`(저장한 화면 위치, 마지막 알림, 활성 유닛, 부대, 초상화), `Zoom`이 있습니다. `local.isCameraInputEnabled(input)`은 어느 쪽인지 알려 줍니다.
- 로컬 코드 전용이며 이 컴퓨터의 카메라만 잠급니다. 모든 플레이어의 로컬 코드에서 부르면 모든 플레이어가 잠깁니다.
- 잠금은 스크립트가 멈춰도 마지막으로 정한 대로 남습니다. 리플레이에서도 잠기므로 리플레이 카메라를 풀어 두려면 `local.isReplay()`를 확인하세요.
- 트리거의 Center View와 `local.setScreenPosition`은 여전히 카메라를 움직입니다.
- 미니맵의 명령, 대상 지정, 핑은 그대로 동작합니다. Shift+F2~F4는 여전히 화면 위치를 저장하고, 부대도 여전히 선택됩니다.
- 플레이어의 스크롤 설정은 그대로입니다.

### 5.12 일시 정지

`game.pause()`는 Pause Game 액션처럼 게임을 멈추고, `game.resume()`은 다시 진행합니다. 이 예제에서는 플레이어가 Pause 키로 멈추고 다시 진행합니다.

```js
const toggle = sync.createChannel(() => {
    if (game.isPaused()) {
        game.resume();
    } else {
        game.pause();
    }
});

function onLocalFrame() {
    local.setKeyInputWhilePaused(true);
    local.setPointerRecentredAtResume(false);
}

function onLocalKeyDown(event) {
    if (event.getKey() === Key.Pause) {
        toggle.send(1);
        event.consume();
    }
}
```

- `game.pause()` 중에는 프레임이 진행되지 않아 프레임 번호, 유닛, 총알이 멈춥니다. `onFrame`, 트리거, 채널 핸들러는 계속 실행되므로 멈춘 동안 보낸 채널 값은 멈춘 동안 처리됩니다.
- `game.pause()`는 멀티플레이 게임에서는 아무것도 하지 않습니다.
- 스타크래프트처럼 멈춘 동안에는 `onLocalKeyDown`과 `onLocalKeyUp`에 키가 오지 않습니다. `local.setKeyInputWhilePaused(true)`로 키를 받을 수 있고, 맵의 Pause Game 액션으로 멈춘 동안에도 같습니다. 멈춘 동안에도 동작하는 키(Ctrl+M, Ctrl+S, F5, Alt+Enter, Alt+F1, Ctrl+Alt+F, 편집 키)와 Enter, F10은 게임이 처리합니다. 마우스 버튼은 멈춘 동안에도 `onLocalMouseDown`에 옵니다.
- 다시 진행할 때 스타크래프트처럼 포인터가 게임 화면 가운데로 옮겨집니다. `local.setPointerRecentredAtResume(false)`는 포인터를 그 자리에 둡니다.
- 두 설정은 로컬 코드 전용이고 이 컴퓨터에만 적용되며, 스크립트가 멈춰도 마지막으로 정한 대로 남습니다. `local.isKeyInputWhilePaused()`와 `local.isPointerRecentredAtResume()`은 어느 쪽인지 알려 줍니다.
- `local.requestPause()`는 게임 메뉴의 일시 정지입니다. 화면이 회색이 되고 누가 멈췄는지 보여 주며, 키는 로컬 입력 훅에 오고, 트리거, `onFrame`, 채널 핸들러는 다시 진행할 때까지 기다립니다. 멀티플레이 게임에서도 동작하며 플레이어의 일시 정지 횟수를 하나 씁니다.

## 6. 맵 보호

```powershell
SC4J.bat tool scr-enhanced script pack Map.scx --script my-map -o Protected.scx --protect
```

`--protect`가 하는 일:

- 스크립트마다 주석과 불필요한 공백을 없애고, 함수와 블록 안에서 선언한 이름을 짧은 이름으로 바꿉니다. 스크립트는 원본과 똑같이 실행됩니다.
- 보호된 스크립트의 각 줄은 원본의 한 줄에서 나오므로 오류 줄을 되짚을 수 있습니다.
- 맵에 보호 표시를 하고, 그 맵으로 한 게임의 리플레이도 표시를 유지합니다. `unpack`은 보호된 맵을 거부합니다.
- 소스 맵 `Protected.scx.sourcemap.json`을 출력 파일 옆에 씁니다. 맵에는 들어가지 않습니다. 직접 보관하세요.
- TypeScript는 스크립트의 tsc 소스 맵도 없앱니다. 대신 출력 파일 옆의 소스 맵이 TypeScript 줄을 담습니다.

하지 않는 일:

- 암호화하지 않습니다. 이름으로 찾는 이름은 그대로입니다: 모듈 최상위 함수와 변수, 훅, `module.exports`, `exports`, `require` id, 속성 이름, API, 문자열 내용.
- `resources/`의 파일은 그대로 저장됩니다.

보호된 맵의 오류는 소스 맵으로 위치를 되짚습니다.

```powershell
SC4J.bat tool scr-enhanced script trace Protected.scx.sourcemap.json --at main.js:3
SC4J.bat tool scr-enhanced script trace Protected.scx.sourcemap.json --log sc4j.log
```

`trace`는 `main.js:5`처럼 원래 위치를 출력합니다. TypeScript는 `src/main.ts:12`처럼 TypeScript 파일과 줄을, tsc가 스스로 넣은 줄은 컴파일한 줄을 출력합니다.

## 7. 제한

- 언어: ECMAScript 2023입니다. 클래스, `async`/`await`, 제너레이터, 구조 분해, 전개 구문, 옵셔널 체이닝, 모든 반복문의 `let`과 `const`를 쓸 수 있습니다. 각 스크립트는 모듈이 아닌 일반 스크립트이므로 `import`/`export`와 최상위 `await`가 없습니다. `require`와 `module.exports`를 쓰세요(2.4절).
- 선언하지 않은 이름: 모듈도 전역도 선언하지 않은 이름에 대입하면(`let`, `const`, `var` 없는 `count = 0`) 모듈 최상위의 `this`에 정한 속성처럼 그 모듈의 최상위 변수가 됩니다. 다른 모듈은 그 이름을 보지 못합니다. strict 코드에서는 대신 `ReferenceError`를 던집니다.
- 예약된 이름: `__sc4j`로 시작하는 이름은 런타임의 것입니다. 최상위에서 그런 이름을 선언하거나 선언 없이 대입하는 모듈은 불러오지 못하고, `check`가 알려 줍니다.
- Promise: `Promise`를 쓸 수 있습니다. 작업(`then`, `catch`, `finally`)은 그것을 대기열에 넣은 스크립트 호출(불러오기, 훅, 타이머, 채널 핸들러)이 끝날 때 같은 스텝 제한 안에서 실행됩니다. Promise는 시간을 기다리지 않으니 `game.after`를 쓰세요.
- 전역: `eval`, 문자열로 만드는 `Function`, `Date`, `WeakRef`와 `FinalizationRegistry`, `setTimeout` 같은 타이머가 없습니다. `Math`는 모든 기기에서 같은 결과를 냅니다.
- 스텝 제한: 스크립트 호출 하나(불러오기, 프레임, 결정, 로컬 입력, 로컬 프레임, 그리기)는 500,000스텝까지 쓸 수 있습니다. 스텝은 함수 호출 하나나 코드의 점프 하나(반복 조건 검사, 반복 본문의 끝, 분기), 또는 일부 내장 함수가 도는 원소 하나입니다. 짧은 반복은 한 번에 두 스텝을 씁니다. 이는 짧은 반복문 약 250,000회, 또는 작은 함수를 호출하는 반복문 약 160,000회입니다. 큰 맵의 모든 타일을 타일마다 함수를 호출하며 도는 작업은 한 프레임을 다 쓸 수 있습니다. 그런 작업에는 호출 대신 표를 쓰고, 긴 작업은 타이머로 여러 프레임에 나누세요. 아주 큰 배열의 정렬처럼 아주 오래 도는 내장 함수 호출 하나는 연료 제한에 닿아 같은 방식으로 끝납니다. 연료 제한은 그 경계 근처에서 기기마다 다를 수 있습니다.
- 무거운 호출: 스텝 제한이나 연료 제한의 절반 넘게 쓴 훅, 타이머, 핸들러, 불러오기는 모듈의 호출과 제한마다 240프레임(가장 빠름에서 10초)에 한 번까지 로그와 DevTools 콘솔에 경고를 남깁니다: `main.js: onFrame used 62% of the step limit.` 타이머와 채널 핸들러는 `timer spawnWave`처럼 함수 이름으로, 익명 함수는 `Timer (main.js:6)`처럼 줄로 나옵니다. 경고는 기록만 하니, 제한에 닿기 전에 그런 작업을 여러 프레임에 나누세요.
- 재귀: 일반 호출이든 `map`이나 `Reflect.apply` 같은 내장 함수를 거치는 호출이든 보통 함수는 적어도 10,000단계까지 중첩됩니다. 더 깊은 재귀는 `RangeError`를 던집니다.
- 메모리: 게임의 스크립트는 함께 64 MiB를 씁니다. 제한 근처에서는 쓰는 메모리가 기기마다 다를 수 있습니다. 이를 넘게 할당하는 공유 호출은 스크립트를 멈춥니다: `onFrame ran out of memory; the script stopped.` 이를 넘게 할당하는 로컬 호출은 `InternalError: out of memory`로 끝나고, 스크립트는 계속 실행됩니다. 스크립트는 이 오류를 잡을 수 없습니다.
- DevTools: `run --inspect`로 시작한 스크립트를 싱글 플레이와 리플레이에서만 디버그합니다(2.7절).
- 지형: 건물 아래 타일이 바뀌어도 건물은 그대로입니다. 스타크래프트에는 지형 변경이 없으므로, 건설할 수 없게 된 타일 위의 건물을 옮기거나 없애는 규칙이 없습니다.
- 스크립트 버튼: 게임마다 최대 256개.
- 직접 만드는 타입: 게임마다 이미지 타입 256개, 스프라이트 타입 256개, 플링기 타입 128개. 시트의 캔버스는 가로세로 최대 255 맵 픽셀, 그림은 가로세로 최대 4096 픽셀, 맵의 시트로 만든 그래픽은 합쳐서 최대 256 MiB입니다. 그래픽이 보여 주는 서로 다른 프레임마다 텍셀 하나, 레이어 하나당 1바이트로 세고, 어떤 그래픽도 보여 주지 않는 프레임은 세지 않습니다.
- 효과는 마법과 먼지도 쓰는 스프라이트, 이미지, 효과 슬롯을 차지합니다. 가득 차면 `createEffect`는 `null`을 돌려줍니다.
- 저장 게임: 스크립트가 있는 게임은 저장할 수 없습니다.
- 시작 유닛: 스타크래프트와 같이, 맵 설정 사용(Use Map Settings) 게임은 트리거가 있든 없든 맵에서 종족이 User Selectable인 플레이어에게 본진 건물과 일꾼 넷을 주고, 그 플레이어의 미리 놓인 유닛은 중립 유닛만 남깁니다. 맵에서 종족을 정해 두거나 `onStart`에서 유닛을 지우세요.

## 8. 맵 호환성

맵은 `enhanced-only` 또는 `compatible`입니다.

- `enhanced-only`: 스크립트가 게임을 바꾸므로 SC:R Enhanced에서만 맵이 제대로 플레이됩니다. `pack`은 이 맵을 확장자 `.sce`로 씁니다. `.scm`, `.scx`와 같은 MPQ 형식이고, 시나리오는 오리지널 또는 확장팩 버전을 그대로 유지합니다. 일반 SC:R은 `.sce` 파일을 목록에 보여 주지 않습니다.
- `compatible`: 스크립트가 일반 SC:R이 실행하지 않는 그래픽과 편의 기능만 더하므로 맵이 그곳에서도 똑같이 플레이됩니다. `.scm` 또는 `.scx`를 유지합니다.

표시는 `--compatibility`, 없으면 `manifest.json`의 `"compatibility"`에서 오고, 둘 다 없으면 `auto`입니다. `auto`이면 `pack`이 스크립트를 검사해 하나를 고릅니다. `pack`은 표시와 그 이유, 쓴 파일을 출력합니다.

```text
Packed 1 scripts and 0 resources into Out.sce.
The map is enhanced-only: the scripts change the game.
  main.js:12: Player.setMinerals
```

검사 규칙:

- 게임플레이 멤버는 선언에서 "Shared code only."로 표시되어 있고 게임을 바꾸는 멤버입니다. "works while the game is read-only"로 표시된 멤버는 게임을 바꾸지 않습니다. `print`, 소리, 화면 위치, 타이머, 채널, 스크립트 버튼, 유닛 찾기 검색이 그렇습니다. "Changes graphics only."로 표시된 멤버(`replaceTileImage` 등)도 게임을 바꾸지 않습니다.
- 결정 훅(`onBeforeDamage`, `onBeforeOrder`, `onBeforeTargetAcquired`)도 게임플레이 사용입니다.
- 검사는 전역, 훅 매개변수, `new Map()` 같은 선언된 객체, 리터럴, 멤버와 메서드 결과, 그리고 스크립트가 항상 같은 타입을 대입하는 변수와 속성으로 값의 타입을 따라갑니다. `player.deaths.set(...)`은 사용이고 `new Map().set(...)`은 아닙니다.
- 게임플레이 멤버만 가진 이름은 어떤 값에서든 사용으로 셉니다. 도우미 함수 안의 `unit.kill()`이 그렇습니다. 직접 만든 객체도 가진 이름(객체 리터럴 속성이나 `value.name = ...`)은 타입을 따라간 값에서만 셉니다.
- 다음은 판단할 수 없으므로 경고하고 `enhanced-only`를 고릅니다. 게임을 바꾸지 않는 선언에도 있는 이름(`set` 등)을 타입을 모르는 값에서 쓸 때, 게임플레이 멤버가 있는 객체의 계산된 멤버 `value[key]`, 타입을 모르는 값의 계산된 멤버 호출, `with`, 파싱되지 않는 스크립트.
- 검사가 틀리면 표시를 직접 정하세요. 스크립트가 게임을 바꾸는 것으로 보이는데 `compatible`로 표시한 맵에는 경고가 나옵니다.

출력 파일은 표시의 확장자를 받습니다. `enhanced-only` 맵은 `-o` 끝의 `.scm`, `.scx`, `.sce`를 `.sce`로 바꾸고, 확장자가 없는 이름에는 `.sce`를 붙입니다. `compatible` 맵은 `-o`의 `.scm` 또는 `.scx`를 유지하고, 없으면 입력 맵의 것을, 그것도 없으면 시나리오 버전에 맞는 것을 씁니다. 다루지 않는 경우: `.sce` 맵의 LAN 게임에 참가하는 일반 SC:R 클라이언트, 이름을 바꾼 파일, 표시를 남기지 않는 리플레이.
