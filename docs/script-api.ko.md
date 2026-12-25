# Enhanced Script API

[English](script-api.md) | **한국어**

SC:R Enhanced 스크립트 API의 전역과 인터페이스를 한 줄씩, 멤버의 표시와 함께 정리합니다. 멤버, 매개변수, 오류는 [`scr-enhanced.d.ts`](../src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/script/scr-enhanced.d.ts)와 [`core.d.ts`](../src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/script/core.d.ts)에 선언되어 있습니다. 스크립트를 쓰는 방법은 [Enhanced Script](script.ko.md)에 있습니다.

- [1. 표기 규칙](#1-표기-규칙)
- [2. 런타임](#2-런타임)
- [3. 훅](#3-훅)
- [4. 게임](#4-게임)
- [5. 플레이어](#5-플레이어)
- [6. 유닛, 스프라이트, 이미지, 총알](#6-유닛-스프라이트-이미지-총알)
- [7. 게임 데이터 타입](#7-게임-데이터-타입)
- [8. 맵 파일과 지형](#8-맵-파일과-지형)
- [9. 채널](#9-채널)
- [10. 로컬](#10-로컬)
- [11. 그리기](#11-그리기)
- [12. 표시와 콘솔](#12-표시와-콘솔)
- [13. 커맨드 카드](#13-커맨드-카드)
- [14. 이벤트와 결정](#14-이벤트와-결정)
- [15. 상수](#15-상수)
- [16. 하위 API: core](#16-하위-api-core)
- [17. 표준 객체](#17-표준-객체)

## 1. 표기 규칙

### 1.1 상위 API와 core

상위 API는 유닛, 플레이어, 타입 같은 객체를 다루는 전역들입니다. 하위 API `core`는 id와 원시 값을 다룹니다. 상위 API는 하위 API 위에 만들어졌고, 스크립트는 둘 다 쓸 수 있습니다.

| 전역 | 담는 것 | 예 |
|---|---|---|
| `game` | 게임: 프레임, 타이머, 플레이어, 유닛, 맵, 스위치, 카운트다운, 리더보드, 설정, 시야, 전투 | `game.units.find({type: UnitType.TerranMarine, owner: player})` |
| `local` | 이 컴퓨터만 아는 것: 로컬 플레이어, 화면, 마우스, 확대, 카메라 잠금, 일시 정지 설정, 로컬 선택, 커맨드 카드 상태 | `local.getPlayer()` |
| `display` | 표시: 콘솔, stat_txt 문자열, 메시지 줄, 소리, 이미지 그래픽, 커맨드 카드 | `display.messages.clear()` |
| `sync` | 게임 사이의 채널 | `sync.createChannel(handler)` |
| `random` | 스크립트 난수 | `random.nextInt(4)` |
| `log` | 모듈의 로그 | `log.info('frame', game.getFrame())` |
| `Position`, `Time` | 맵 픽셀 단위의 위치, 프레임 단위의 시간 | `Position.of(320, 640)`, `Time.fromSeconds(10)` |
| `UnitType`, `WeaponType`, `UpgradeType`, `TechType`, `Order`, `ImageType`, `SpriteType`, `FlingyType` | 게임 데이터 타입. id마다 객체 하나와 DAT 값 | `UnitType.ProtossZealot.getMaxHp()` |
| `Color`, `Font`, `Align`, `Key`, `MouseButton`, `Modifier`, `EventKind`, `ButtonCondition`, `ButtonAction`, ... | 상수 테이블 | `Color.fromRgb(255, 128, 0)` |
| `core` | 하위 API: id, 원시 값, 프레임 기록 | `core.player.getMinerals(0)` |

### 1.2 표시

선언의 멤버 문서가 그 멤버가 동작하는 곳을 알려 줍니다. 아래 표의 표시 열은 이 문구를 그대로 옮깁니다.

| 표시 | 뜻 |
|---|---|
| `Shared code only` | 로컬 코드에서 `TypeError`를 던짐. 아래 표시가 함께 없으면 게임을 바꿈 |
| `works while the game is read-only` | 공유 코드 전용. 게임 상태를 바꾸지 않고 결정 훅 안에서도 동작 |
| `Changes graphics only` | 공유 코드 전용. 그리는 것만 바꿈 |
| set functions: shared code only | 인터페이스 문서가 set 함수는 게임을 바꾸고 공유 코드에서만 동작한다고 말함 |
| `Local code only` | 공유 코드에서 `TypeError`를 던짐 |
| `Only in onRender` | `onRender` 밖에서 `TypeError`를 던짐 |
| - | 공유 코드와 로컬 코드 모두에서 동작 |

- 게임을 바꾸는 멤버는 게임이 읽기 전용인 결정 훅 안에서도 `TypeError`를 던집니다.
- `pack`은 `Shared code only`로 표시된 멤버를 게임플레이 멤버로 봅니다. `works while the game is read-only`나 `Changes graphics only`도 표시된 멤버는 예외입니다([script.ko.md 9장](script.ko.md#9-맵-호환성)).
- 표에서 `works while the game is read-only`로 표시된 멤버는 그 표시 아래에만 적습니다.

### 1.3 단위, id, 오류

- 위치와 거리는 멤버가 타일(32픽셀)을 말하지 않으면 맵 픽셀입니다.
- 플레이어 슬롯과 타입 id는 0부터 셉니다. `core`에서 id는 슬롯이나 테이블 인덱스이고, -1은 없음입니다.
- 타입은 `===`로 비교합니다: `unit.getType() === UnitType.TerranMarine`. 테이블은 id로도 타입을 줍니다: `UnitType.get(0)`.
- 유닛, 스프라이트, 이미지, 총알에 붙은 객체는 그것이 사라지면 `Error`를 던집니다. 확실하지 않으면 먼저 `exists()`를 확인하세요.
- 범위를 벗어난 값은 `RangeError`를, 종류가 틀린 인수는 `TypeError`를 던집니다. `core`의 정수 인수는 부호 있는 32비트 범위 안의 정수여야 합니다.
- `core`는 원시 값을 읽고 씁니다. 체력, 실드, 에너지, 피해는 1/256 단위, 보급은 반 단위, DAT 값은 테이블에 있는 그대로입니다.

### 1.4 예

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

## 2. 런타임

| 이름 | 설명 | 표시 |
|---|---|---|
| `module`, `Module` | 스크립트의 모듈 객체. 각 스크립트는 자체 최상위 범위에서 한 번 실행되고 `module.exports`로 값을 공유함 | - |
| `exports` | `module.exports`의 첫 값. 여기에 더한 속성이 내보내짐 | - |
| `require` | 패키지의 스크립트를 모듈로 불러와 그 `module.exports`를 돌려줌. 로컬 코드는 불러온 스크립트만 받고 새 스크립트는 불러오지 않음 | - |
| `log`, `Log` | 모듈 이름을 앞에 붙여 SC:R Enhanced 로그에 줄을 씀 | - |
| `random`, `Random` | 스크립트 난수. 게임 시드로 시작해 모든 플레이어의 게임에서 같고, 게임 자체의 난수와는 별개 | `Shared code only` (인터페이스) |

## 3. 훅

| 이름 | 설명 | 표시 |
|---|---|---|
| `defineHooks` | 객체의 메서드로 이 모듈의 훅을 정의함. 모듈을 불러오는 동안 부름 | - |
| `Hooks` | 스크립트가 정의할 수 있는 훅: `onStart`, `onFrame`, 이벤트 훅 17개, 결정 훅 3개(`onBefore...`), 로컬 입력 훅 7개(`onLocal...`), `onLocalFrame`, `onRender` | `onLocal...` 훅과 `onRender`는 로컬 코드, 나머지는 공유 코드 |

훅과 그 순서, 실행되는 쪽은 [script.ko.md 4.1절](script.ko.md#41-훅과-프레임)에 있습니다.

## 4. 게임

| 이름 | 설명 | 표시 |
|---|---|---|
| `game`, `Game` | 모든 플레이어의 게임에서 같은 게임: 프레임, 일시 정지, 타이머, 치트, 효과, 총알, 아래 그룹 | `Shared code only`: pause, resume, setCheatEnabled, createEffect, createBullet; `works while the game is read-only`: print, every, after |
| `GameMap` | 맵: 크기, 걸을 수 있는 위치와 도달 가능 여부, 타일셋, 지형, 로케이션, 리소스 파일 | - |
| `Locations` | 맵의 로케이션, id나 이름으로 | - |
| `Location` | 0부터 세는 인덱스의 맵 로케이션. 경계는 맵 픽셀 | `Shared code only`: setBounds, setCenter, setFlag |
| `Players` | 슬롯 0~11의 플레이어와 사람 플레이어 | - |
| `Units` | 게임의 유닛: 찾기, 세기, 검색, 만들기 | `Shared code only`: create; `works while the game is read-only`: findInRectangle, findInRadius, findPlacement |
| `UnitFilter` | 유닛 필터: 함수, 또는 유닛 타입과 주인(각각 선택) | - |
| `Switches` | 트리거 상태의 스위치 0~255 | `Shared code only`: set, toggle |
| `Countdown` | 트리거 상태의 카운트다운 타이머. 트리거 시계의 초 단위 | `Shared code only`: set, add, subtract, pause, resume |
| `Leaderboard` | 리더보드 액션의 리더보드와 텍스트 라벨 | `Shared code only`: showControl, showResources, showKills, showPoints, showGreed, setComputersIncluded |
| `LeaderboardOptions` | 리더보드의 옵션: 목표 | - |
| `ControlLeaderboardOptions` | 컨트롤 리더보드의 옵션: 목표와 로케이션 | - |
| `GameSettings` | 게임이 시작할 때의 설정 | `Shared code only`: setExpansion |
| `GameVision` | 플레이어의 시야: 밝히기, 안개 밝기, 탐색한 타일 밝기 | `Shared code only`: reveal |
| `RevealOptions` | `GameVision.reveal`의 옵션 | - |
| `GameCombat` | 전투 테이블: 도주 거리 | `Shared code only`: setFleeDistances |
| `Timer` | `game.every`나 `game.after`의 타이머 | `works while the game is read-only`: cancel |
| `Position`, `PositionStatic` | 픽셀 단위의 바뀌지 않는 맵 위치. `Position.of(x, y)`로 만듦 | - |
| `Time`, `TimeStatic` | 초, 분, 밀리초를 프레임으로 바꿈 | - |

## 5. 플레이어

| 이름 | 설명 | 표시 |
|---|---|---|
| `Player` | 슬롯 0(게임의 플레이어 1)~11의 플레이어. 슬롯마다 객체 하나 | `Shared code only`: setMinerals, addMinerals, subtractMinerals, setGas, addGas, subtractGas, win, lose, draw, setAlliance, runAiScript, setMissionObjectives, setSelection, setGatheredMinerals, setGatheredGas, setPausesLeft, setStartLocation; `works while the game is read-only`: print, pingMinimap, playSound, showTalkingPortrait, setUnitSpeechMuted, centerView |
| `PlayerVision` | 플레이어의 시야: 공유 시야와 탐색한 타일 | `Shared code only`: setSharedWith, shareWith, setExplored |
| `PlayerUpgrades` | 플레이어의 업그레이드 레벨 | `Shared code only`: setLevel, setMaxLevel |
| `PlayerTechs` | 플레이어의 기술 | `Shared code only`: setResearched, setAvailable |
| `PlayerUnits` | 플레이어의 유닛: 개수, 죽이기, 없애기, 사용 가능 여부 | `Shared code only`: kill, remove, setAvailable |
| `PlayerDeaths` | 유닛 타입이나 유닛 그룹별 플레이어의 죽음 카운터 | `Shared code only`: set, add, subtract |
| `PlayerKills` | 유닛 타입이나 유닛 그룹별 플레이어의 처치 카운터 | - |
| `PlayerScore` | 점수 종류별 플레이어의 점수 | `Shared code only`: set, add, subtract |
| `UnitCountOptions` | 유닛 개수 세기의 옵션 | - |
| `UnitRemovalOptions` | 유닛 없애기의 옵션 | - |

## 6. 유닛, 스프라이트, 이미지, 총알

| 이름 | 설명 | 표시 |
|---|---|---|
| `Unit` | 유닛. 유닛이 살아 있는 동안 객체 하나. 체력, 실드, 에너지는 보이는 값 | `Shared code only`: 모든 set 함수, enableDoodad, disableDoodad, addHangarCount, kill, damage, applyDamage, remove, issueOrder, useWeapon, playAnimation |
| `IssueOrderOptions` | `Unit.issueOrder`의 옵션 | - |
| `QueuedOrder` | 유닛의 큐에서 기다리는 명령 | - |
| `UnitTimers` | 유닛의 상태 타이머와 마법 타이머 | set functions: shared code only |
| `DamageOptions` | `Unit.applyDamage`의 옵션: 무기와 피해 종류 | - |
| `EffectOptions` | `Game.createEffect`의 옵션: 주인과 고도 | - |
| `Sprite` | 스프라이트 풀의 스프라이트. 객체는 그 스프라이트에 붙어 있음 | `Shared code only`: remove, playAnimation |
| `SpriteImage` | 이미지 풀의 이미지. 프레임, 그리기 함수, 그래픽은 그리는 것만 바꿈 | - |
| `PlayOptions` | `SpriteImage.play`의 옵션 | - |
| `Bullet` | 총알 테이블의 총알. 만들어질 때부터 죽은 뒤 해제될 때까지 | `Shared code only`: setTarget, setRemainingTime, setHeld, detonate |
| `BulletOptions` | `Game.createBullet`의 옵션: 대상, 플링기 타입, 방향 | - |

## 7. 게임 데이터 타입

| 이름 | 설명 | 표시 |
|---|---|---|
| `GameType` | 게임 데이터의 타입이나 상수. id마다 객체 하나이므로 `===`로 비교 | - |
| `ConstantTable` | id별 상수 테이블. 이름 있는 상수는 그 속성이기도 함 | - |
| `UnitType`, `UnitTypeTable` | units.dat의 유닛 타입. 원래 이름의 식별자(`TerranMarine`)로 | `Shared code only`: setMaxHp, setMaxShields, setAiStrength, setSightless |
| `WeaponType`, `WeaponTypeTable` | weapons.dat의 무기 타입 | - |
| `FlingyType`, `FlingyTypeNames`, `FlingyTypeTable`, `FlingyTypeOptions` | flingy.dat의 플링기 타입(스프라이트 타입의 이름)과 스크립트가 등록하는 플링기 타입 | `Shared code only`: create |
| `SpriteType`, `SpriteTypeNames`, `SpriteTypeTable`, `SpriteTypeOptions` | sprites.dat의 스프라이트 타입(이미지 타입의 이름)과 스크립트가 등록하는 스프라이트 타입 | `Shared code only`: create |
| `UpgradeType`, `UpgradeTypeTable` | upgrades.dat의 업그레이드 타입 | - |
| `TechType`, `TechTypeTable` | techdata.dat의 기술 | - |
| `Order`, `OrderTable` | orders.dat의 명령 | - |
| `ImageType`, `ImageTypeNames`, `ImageTypeTable`, `ImageTypeOptions` | images.dat의 이미지 타입(GRP 경로의 이름)과 스크립트가 등록하는 이미지 타입 | `Shared code only`: setDamageOverlayCount, create |
| `ImageScript`, `ImageScriptTable` | 등록한 이미지 타입의 범용 iscript 스크립트: `Still`, `Projectile`, `Unit` | - |
| `UnitTypeData`, `WeaponTypeData`, `FlingyTypeData`, `SpriteTypeData`, `ImageTypeData`, `UpgradeTypeData`, `TechTypeData`, `OrderData` | 각 타입의 DAT 값. 현재 게임의 원시 값 | set functions: shared code only |

## 8. 맵 파일과 지형

| 이름 | 설명 | 표시 |
|---|---|---|
| `Resources` | 맵 리소스 폴더의 파일. 파일은 한 번만 읽음 | - |
| `Resource` | 리소스 폴더의 파일. `resources/` 기준 경로가 이름 | - |
| `Grp` | 리소스 폴더의 SD GRP 파일 | - |
| `Anim` | 리소스 폴더의 항목 하나짜리 HD나 HD2 anim 파일 | - |
| `Image` | 그리거나 콘솔에 보일 리소스 폴더의 PNG나 DDS 그림 | - |
| `Sound` | 위치에서 재생할 리소스 폴더의 소리 파일 | - |
| `Sheet` | 프레임으로 읽은 PNG나 DDS 그림. GRP와 HD나 HD2 anim으로 그려짐 | - |
| `SheetLayout` | 시트의 프레임 배치: 프레임 크기, 방향, 배율, 기준점, 팀 색, 그림자 | - |
| `ImageGraphics` | 바꿀 그래픽: SD GRP, HD anim, HD2 anim, 또는 시트 하나 | - |
| `Tile` | 맵 타일셋의 타일: CV5 그룹과 0~15의 인덱스 | - |
| `Tileset` | 맵의 타일셋과 그 타일 | - |
| `Terrain` | 타일 좌표의 맵 타일. 변경은 다음 트리거 단계에 함께 적용 | `Shared code only`: setTile, fillTiles, copyTiles, setTiles; `Changes graphics only`: replaceTileImage |
| `Creep` | 타일 좌표의 맵 크립 | `Shared code only`: fill, spread, fillTiles, remove, recede |

## 9. 채널

| 이름 | 설명 | 표시 |
|---|---|---|
| `sync`, `Sync` | 채널을 만듦. 모든 플레이어의 게임이 같은 채널을 같은 순서로 만듦 | `works while the game is read-only`: createChannel, createPlayerValue |
| `Channel` | 채널. 한 플레이어가 보낸 값이 모든 플레이어의 게임과 모든 리플레이의 핸들러에 닿음 | - |
| `PlayerValue` | 자체 채널을 가진 플레이어별 값 | - |

## 10. 로컬

| 이름 | 설명 | 표시 |
|---|---|---|
| `local`, `Local` | 이 플레이어의 컴퓨터만 아는 것: 로컬 플레이어, 화면, 포인터, 확대, 카메라 잠금, 일시 정지 설정, 로컬 선택, 커맨드 카드 상태 | `Local code only` (모든 멤버) |
| `ScreenPoint` | 인터페이스 단위의 점 | - |
| `CameraInput`, `CameraInputTable` | 로컬 코드가 잠글 수 있는 로컬 플레이어의 카메라 입력 종류 | - |

## 11. 그리기

| 이름 | 설명 | 표시 |
|---|---|---|
| `Screen` | `onRender`가 받는 게임 화면. 인터페이스 단위이며 공간 `world`, `ground`, `minimap`이 있음 | `Local code only`: getWidth, getHeight, getScale, getGraphics, snap |
| `Drawing` | 한 공간에 그림: 사각형, 원, 선, 점, 텍스트, 그림 | `Only in onRender`: fillRectangle, drawRectangle, fillCircle, drawCircle, drawLine, drawPoint, drawText, drawImage; `Local code only`: measureText |
| `LineOptions` | 테두리나 선의 옵션: 색과 굵기 | - |
| `TextOptions` | 텍스트의 옵션: 글꼴, 색, 정렬 | - |
| `ImageRegion` | 그림 픽셀 단위의 그림 속 사각형 | - |
| `ImageOptions` | 그리는 그림의 옵션 | - |
| `Color`, `ColorStatic` | 0xAARRGGBB로 묶은 색, 그리고 색 상수와 생성 함수 | - |
| `Font`, `FontTable` | 게임 인터페이스의 글꼴 | - |
| `Align`, `AlignTable` | 텍스트 정렬 | - |
| `Graphics`, `GraphicsKind`, `GraphicsTable` | 이 컴퓨터가 그리는 그래픽 세트 | - |

## 12. 표시와 콘솔

| 이름 | 설명 | 표시 |
|---|---|---|
| `display`, `Display` | 바뀔 때까지 남는 표시: 콘솔, 문자열, 메시지, 소리, 이미지 그래픽, 커맨드 카드. 공유 코드는 모든 플레이어의 게임에서, 로컬 코드는 이 컴퓨터에서만 바꿈 | - |
| `Console` | 콘솔: 부분, 콘솔 그림 파일, 미니맵 크기, 자원 아이콘 | `Local code only`: getMinimapRectangle |
| `ConsoleControlHandle` | 콘솔 부분 하나: 위치, 보이기, 기준 가장자리, 대화 상자의 컨트롤 | `Local code only`: getRectangle, getChildRectangle |
| `ConsoleControl`, `ConsoleControlTable` | 콘솔 부분: 대화 상자, 표시 GameTimer, Apm, Messages, 콘솔 그림 | - |
| `ConsoleImage`, `ConsoleImageTable` | 그림으로 바꿀 수 있는, 보이는 종족 콘솔의 그림 파일 | - |
| `ConsoleAnchor`, `ConsoleAnchorTable` | 콘솔 대화 상자의 위치가 기준으로 삼는 인터페이스 가장자리 | - |
| `ConsoleChild`, `ConsoleChildTable` | 콘솔 대화 상자의 잘 알려진 컨트롤의 식별자 | - |
| `ScreenRectangle` | 인터페이스 단위의 사각형 | - |
| `Strings` | stat_txt 문자열 | - |
| `Messages` | 화면의 메시지 줄 0~12 | - |
| `DisplaySound` | 게임 소리: sfxdata.dat의 소리나 위치에서 재생하는 소리 파일 | - |
| `DisplayImages` | 게임 이미지의 그래픽. 이미지 타입별이나 유닛별 | - |
| `ImagePartOptions` | `DisplayImages.replace`의 그림자와 잔해 그래픽 | - |
| `UnitImageOptions` | `DisplayImages.replaceUnit`의 옵션 | - |

## 13. 커맨드 카드

| 이름 | 설명 | 표시 |
|---|---|---|
| `CommandCard` | 커맨드 카드: 버튼 세트와 스크립트 버튼 | `works while the game is read-only`: createButton |
| `ScriptButtonOptions` | 스크립트 버튼의 옵션: 세트, 칸, 모습, `isEnabled`, `onLocalPressed`, `onPressed` | - |
| `ScriptButton` | 스크립트 버튼. id가 조건 값이자 액션 값 | - |
| `ButtonTarget` | `onPressed`가 받는 스크립트 대상 버튼의 대상 | - |
| `ButtonSet` | 커맨드 카드 테이블의 버튼 세트 0~249. 공유 코드는 모든 플레이어의 게임에서, 로컬 코드는 이 컴퓨터에서만 바꿈 | - |
| `Button` | 인덱스로 정한 세트의 버튼 | - |
| `ButtonOptions` | 버튼 세트에 넣는 버튼의 옵션 | - |
| `ButtonCondition`, `ButtonConditionTable` | 원래 목록의 버튼 조건. `Script`는 조건 값의 로컬 상태를 줌 | - |
| `ButtonAction`, `ButtonActionTable` | 원래 목록의 버튼 액션. `Script`와 `ScriptTarget`은 커맨드를 보내지 않음 | - |
| `ButtonState`, `ButtonStateTable` | `Script` 버튼 조건의 상태 | - |
| `ButtonKind`, `ButtonKindTable` | 버튼 텍스트의 종류. 툴팁이 보이는 비용을 정함 | - |

## 14. 이벤트와 결정

| 이름 | 설명 | 표시 |
|---|---|---|
| `UnitEvent` | 유닛의 이벤트. 일어난 순간의 값을 가짐 | - |
| `UnitCreatedEvent` | 만들어진 유닛(`onUnitCreated`) | - |
| `UnitCompletedEvent` | 건설, 생산, 변태가 끝난 유닛(`onUnitCompleted`) | - |
| `UnitDiedEvent` | 죽기 시작한 유닛과 죽인 유닛, 무기(`onUnitDied`) | - |
| `UnitDamagedEvent` | 유닛이 받은 체력 피해(`onUnitDamaged`) | - |
| `OrderIssuedEvent` | 유닛에 내린 명령(`onOrderIssued`) | - |
| `TargetAcquiredEvent` | 자동 대상 탐색이 찾은 대상(`onTargetAcquired`) | - |
| `UnitTrainedEvent` | 생산 건물이 생산한 유닛(`onUnitTrained`) | - |
| `ResearchCompletedEvent` | 유닛이 연구를 마친 기술(`onResearchCompleted`) | - |
| `UpgradeCompletedEvent` | 유닛이 마친 업그레이드 레벨(`onUpgradeCompleted`) | - |
| `SpellCastEvent` | 유닛이 쓴 마법(`onSpellCast`) | - |
| `OwnerChangedEvent` | 주인이 바뀐 유닛(`onOwnerChanged`) | - |
| `UnitLoadedEvent` | 수송선이나 벙커에 들어간 유닛(`onUnitLoaded`) | - |
| `UnitUnloadedEvent` | 수송선이나 벙커에서 나온 유닛(`onUnitUnloaded`) | - |
| `BulletEvent` | 총알의 이벤트. 일어난 순간의 값을 가짐 | - |
| `BulletCreatedEvent` | 만들어진 총알(`onBulletCreated`) | - |
| `BulletHitEvent` | 맞거나 빗나간 총알(`onBulletHit`) | - |
| `PlayerLeftEvent` | 게임을 나갔거나 끊긴 플레이어(`onPlayerLeft`) | - |
| `PlayerResultEvent` | 플레이어가 받은 결과(`onPlayerResult`) | - |
| `GameSavedEvent` | 게임 저장(`onGameSaved`) | - |
| `LocalEvent` | 로컬 입력 훅이 받는 로컬 플레이어의 입력. 소비하면 게임에 가지 않음 | - |
| `LocalInputEvent` | 로컬 플레이어의 키나 마우스 버튼 입력. 조합 키와 맵 위치를 가짐 | - |
| `LocalKeyEvent` | 로컬 플레이어가 누르거나 뗀 키(`onLocalKeyDown`, `onLocalKeyUp`) | - |
| `LocalMouseButtonEvent` | 로컬 플레이어가 누르거나 뗀 마우스 버튼(`onLocalMouseDown`, `onLocalMouseUp`) | - |
| `LocalChatEvent` | 로컬 플레이어의 채팅 줄(`onLocalChat`) | - |
| `LocalButtonPressedEvent` | 로컬 플레이어가 누른 커맨드 카드 버튼(`onLocalButtonPressed`) | - |
| `LocalButtonTargetedEvent` | `ScriptTarget` 버튼의 대상(`onLocalButtonTargeted`) | - |
| `DamageDecision` | 무기 공격의 피해(`onBeforeDamage`) | - |
| `OrderDecision` | 유닛이 받는 명령(`onBeforeOrder`) | - |
| `TargetAcquisitionDecision` | 자동 대상 탐색이 찾은 대상(`onBeforeTargetAcquired`) | - |

## 15. 상수

| 이름 | 설명 | 표시 |
|---|---|---|
| `EventKind`, `EventKindTable` | 프레임 기록의 이벤트 종류. 종류의 훅은 `on`과 그 이름 | - |
| `InputKind`, `InputKindTable` | 로컬 입력 기록의 입력 종류. 종류의 훅은 `onLocal`과 그 이름 | - |
| `DecisionKind`, `DecisionKindTable` | 결정 종류. 종류의 훅은 `onBefore`와 그 이름 | - |
| `Modifier`, `ModifierTable` | 키나 마우스 버튼 입력의 조합 키 마스크 비트 | - |
| `Key`, `KeyTable` | Windows 가상 키 코드 0~255의 키 | - |
| `MouseButton`, `MouseButtonTable` | 마우스 버튼: 0 왼쪽, 1 오른쪽, 2 가운데 | - |
| `UnitGroup`, `UnitGroupTable` | 트리거의 유닛 그룹: 모든 유닛, 병력, 건물, 생산 건물 | - |
| `ScoreType`, `ScoreTypeTable` | 트리거의 점수 종류 0(합계)~7(사용자 지정) | - |
| `ResourceType`, `ResourceTypeTable` | 자원 종류: 미네랄, 가스, 둘 다, 보급 | - |
| `Alliance`, `AllianceTable` | 두 플레이어 사이의 동맹 상태 | - |
| `GameSpeed`, `GameSpeedTable` | 가장 느림부터 가장 빠름까지의 게임 속도와 프레임 길이 | `Shared code only`: setFrameDuration |
| `Cheat`, `CheatTable` | 치트. 각각 치트 플래그의 비트를 가짐 | - |
| `GameMode`, `GameModeTable` | 게임 헤더의 게임 종류(Melee, Use Map Settings, ...) | - |
| `UnitSize`, `UnitSizeTable` | units.dat의 유닛 크기 | - |
| `DamageType`, `DamageTypeTable` | weapons.dat의 피해 종류와 배율 | `Shared code only`: setMultiplier |
| `LocationFlag`, `LocationFlagTable` | 로케이션의 고도 플래그 | - |
| `DrawFunction`, `DrawFunctionTable` | images.dat의 그리기 함수 0~17 | - |
| `BulletState`, `BulletStateTable` | 총알의 명령 상태 | - |
| `Animation`, `AnimationTable` | iscript 애니메이션. iscript 항목의 애니메이션 테이블 순서 | - |

## 16. 하위 API: core

`core`는 id, 원시 값, 일반 기록을 다룹니다. 콜백을 받는 함수는 없습니다.

| 이름 | 설명 | 표시 |
|---|---|---|
| `core`, `Core` | 하위 API. 네임스페이스 `game`, `player`, `unit`, `location`, `terrain`, `creep`, `sprite`, `image`, `bullet`, `vision`, `leaderboard`, `combat`, `ai`, `requirements`, `unitType`, `weaponType`, `flingyType`, `spriteType`, `imageType`, `upgradeType`, `techType`, `orderType`, `dat`, `events`, `command`, `resources`, `graphics`, `local`, `screen`, `world`, `ground`, `minimap`, `console`, `strings`, `messages`, `sound`, `buttons` | - |
| `CoreEventRecord` | 프레임의 이벤트. 읽기 전용 | - |
| `CoreDecisionRecord` | 결정 훅이 결정 객체로 받는 결정 | - |
| `CoreInputRecord` | 로컬 입력. 게임에 간 뒤에는 읽기 전용 | - |
| `CoreCommandRecord` | 실행된 스크립트 커맨드 | - |
| `CoreOrderRecord` | 유닛의 큐에서 기다리는 명령 | - |
| `CoreDat`, `CoreDatUnits`, `CoreDatWeapons`, `CoreDatFlingy`, `CoreDatSprites`, `CoreDatImages`, `CoreDatUpgrades`, `CoreDatTechdata`, `CoreDatOrders` | 현재 게임의 DAT 테이블(`core.dat`), 열별로 | set functions: shared code only |
| `CoreGame` | 게임 상태, 트리거 상태, 게임 설정(`core.game`) | `Shared code only`: setSwitch, toggleSwitch, setCountdownTimer, addCountdownTimer, subtractCountdownTimer, setCountdownTimerPaused, pause, resume, setSpeedDuration, setExpansion, setCheatFlags, applyCheats; `works while the game is read-only`: print |
| `CorePlayer` | 슬롯 id 0~11의 플레이어(`core.player`) | `Shared code only`: setUnitColor와 setMinimapColor를 뺀 모든 set 함수, addMinerals, subtractMinerals, addGas, subtractGas, endGame, addDeaths, subtractDeaths, addScore, subtractScore, killUnits, removeUnits, runAiScript, runAiScriptAt; `works while the game is read-only`: print, pingMinimap, playSound, showTalkingPortrait, setUnitSpeechMuted, centerView |
| `CoreUnit` | 슬롯 id의 유닛(`core.unit`) | `Shared code only`: 모든 set 함수, enableDoodad, disableDoodad, addHangarCount, create, kill, damage, applyDamage, remove, move, give, issueOrder, useWeapon, playAnimation; `works while the game is read-only`: findPlacement, findInRectangle, findAtPoint |
| `CoreLocation` | id의 맵 로케이션(`core.location`) | `Shared code only`: setBounds, setCenter, setFlags |
| `CoreTerrain` | MTXM 값으로 된 맵 타일(`core.terrain`) | `Shared code only`: setTile, fillTiles, copyTiles, setTiles; `Changes graphics only`: replaceTileImage |
| `CoreCreep` | 크립을 더하고 없애는 게임 루틴(`core.creep`) | `Shared code only`: fill, spread, fillTiles, removeTile, recede |
| `CoreSprite` | 슬롯의 스프라이트 풀 스프라이트(`core.sprite`) | `Shared code only`: createEffect, remove, playAnimation |
| `CoreImage` | 슬롯의 이미지 풀 이미지(`core.image`) | - |
| `CoreBullet` | 항목의 총알 테이블 총알(`core.bullet`) | `Shared code only`: setTarget, setTargetPosition, setRemainingTime, setHeld, create, detonate |
| `CoreVision` | 맵에서 플레이어의 시야(`core.vision`) | `Shared code only`: setTileVisibility, reveal |
| `CoreCombat` | 피해 배율과 도주 거리(`core.combat`) | `Shared code only`: setDamageMultiplier, setFleeDistance |
| `CoreRequirements` | 요구 조건 스크립트와 원래의 요구 조건 검사(`core.requirements`) | `Shared code only`: setScriptWord |
| `CoreAi` | 컴퓨터 플레이어의 상태(`core.ai`) | `Shared code only`: setUnitStrength |
| `CoreLeaderboard` | 트리거의 리더보드(`core.leaderboard`) | `Shared code only`: show, showAt, showGreed, setComputersIncluded |
| `CoreTypes` | 인덱스로 정한 DAT 파일 항목과 그 이름: `core.weaponType`, `core.upgradeType`, `core.techType`, `core.orderType`, 그리고 다른 타입 네임스페이스의 바탕 | - |
| `CoreUnitTypes` | 유닛 타입과 그 시야(`core.unitType`) | `Shared code only`: setSightless |
| `CoreFlingyTypes` | 플링기 타입과 스크립트가 등록하는 플링기 타입(`core.flingyType`) | `Shared code only`: create |
| `CoreSpriteTypes` | 스프라이트 타입과 스크립트가 등록하는 스프라이트 타입(`core.spriteType`) | `Shared code only`: create |
| `CoreImageTypes` | 이미지 타입과 HD anim, 피해 오버레이, 스크립트가 등록하는 이미지 타입(`core.imageType`) | `Shared code only`: create, setDamageOverlayCount |
| `CoreResources` | 맵 리소스의 GRP, anim, 그림, 소리(`core.resources`) | - |
| `CoreGraphics` | 이미지가 그리는 그래픽의 교체(`core.graphics`) | - |
| `CoreEvents` | 시뮬레이션에서 일어난 일. 일어난 뒤의 프레임 시작에 전달(`core.events`) | `works while the game is read-only`: getFrameEvents |
| `CoreCommand` | 한 플레이어의 값 하나를 모든 플레이어의 게임의 스크립트로 나르는 스크립트 커맨드(`core.command`) | `works while the game is read-only`: getExecuted |
| `CoreLocal` | 이 컴퓨터만 가진 정보(`core.local`) | `Local code only` (모든 멤버) |
| `CoreButtons` | 커맨드 카드의 버튼 세트 테이블(`core.buttons`) | - |
| `CoreDrawing` | 한 공간을 숫자로 그리기(`core.screen`, `core.world`, `core.ground`, `core.minimap`) | `Only in onRender`: drawImageRegion을 포함한 그리기 함수; `Local code only`: measureText |
| `CoreScreen` | 숫자로 다루는 게임 화면과 원래의 640x480 팔레트 화면(`core.screen`) | `Local code only`: getWidth, getHeight, getScale, getGraphics |
| `CoreConsole` | 숫자로 다루는 콘솔(`core.console`) | `Local code only`: getDialogRectangle, getControlRectangle, getMinimapRectangle |
| `CoreStrings` | 게임 문자열(`core.strings`) | - |
| `CoreMessages` | 화면의 메시지 줄(`core.messages`) | - |
| `CoreSound` | 게임 소리(`core.sound`) | - |

## 17. 표준 객체

| 이름 | 설명 | 표시 |
|---|---|---|
| `Object`, `Function`, `String`, `Boolean`, `Number`, `Symbol`, `BigInt`, `Array`, 형식화 배열, `ArrayBuffer`, `DataView`, `Map`, `Set`, `WeakMap`, `WeakSet`, `Promise`, `JSON`, `Reflect`, `Proxy`, `RegExp`, 오류, 반복자와 제너레이터, 유틸리티 타입, 전역 함수 | ECMAScript 2023 표준 객체와 `Math.f16round`, `Math.sumPrecise`. `scr-enhanced.d.ts` 앞부분에 선언 | - |
| `Math` | 모든 기기에서 같은 결과를 내는 표준 `Math`. `Math.random`은 `random`에서 뽑음 | - |

스크립트에는 `eval`, 문자열로 만드는 `Function`, `Date`, `WeakRef`와 `FinalizationRegistry`, `setTimeout` 같은 타이머, Java 접근이 없습니다.
