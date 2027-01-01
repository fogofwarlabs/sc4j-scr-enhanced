<h1 align="center">
  <img src="https://raw.githubusercontent.com/fogofwarlabs/sc4j-scr-enhanced/main/docs/branding/icon.svg" alt="SC:R Enhanced 로고" width="160">
  <br>
  SC:R Enhanced
</h1>

<p align="center">편의 기능과 확장 기능을 더한 SC:R 모드.</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-blue" alt="License: Apache-2.0"></a>
</p>

<p align="center"><a href="README.md">English</a> | <b>한국어</b></p>

---

SC:R Enhanced는 [SC:R 모드](https://github.com/fogofwarlabs/sc4j-scr)를 패치해 만든 [SC4J](https://github.com/fogofwarlabs/sc4j) 모드입니다(id `scr-enhanced`, jar `scr-enhanced.jar`). 게임 데이터는 플레이어 본인의 스타크래프트: 리마스터 설치본에서 읽습니다.

- [기능](#기능)
- [설치](#설치)
- [빌드](#빌드)
- [문서](#문서)
- [라이선스](#라이선스)

## 기능

### 네트워크 플레이

Beacon.Link 방과 게임은 SC4J 엔진의 로비, 네트워크 프로토콜, 맵 전송으로 돌아갑니다. Beacon.Link 게임은 지연 모드나 롤백 모드로 실행됩니다. 롤백 모드에서는 다른 플레이어의 커맨드를 예측하고, 예측이 틀리면 되돌립니다.

LAN 방은 스타크래프트: 리마스터의 로비, 프로토콜, 맵 전송을 쓰되 자체 참가 버전을 씁니다. 두 방 모두 SC:R Enhanced 플레이어만 받습니다.

사람이 둘 이상인 네트워크 게임에서 플레이어는 몇 번이든 일시 정지할 수 있지만, 자기의 마지막 일시 정지가 끝나고 30초 동안 플레이한 뒤에만 다시 할 수 있습니다. 일시 정지한 플레이어는 언제든, 다른 플레이어는 10초 뒤에 재개할 수 있고, 60초가 지나면 게임이 스스로 재개합니다.

플레이어 대기 대화 상자는 기다리는 플레이어마다 연결 상태를 보여 주고, 게임 나가기 버튼으로 언제든 게임을 나갈 수 있습니다.

### 대용량 맵

스타크래프트: 리마스터는 `scenario.chk`가 256 MiB보다 큰 맵을 거부합니다. SC:R Enhanced는 2 GiB까지 읽으므로 EUD GRP와 anim을 많이 담은 맵도 플레이할 수 있고, Beacon.Link 방은 이런 맵도 보냅니다.

### EUD GRP

![메모리에 쓴 GRP를 그리는 1.16 EUD 맵](docs/images/eud-grp.webp)

스타크래프트 1.16처럼 EUD 맵이 메모리에 쓴 GRP를 그립니다. GRP 주소를 이미지 GRP 테이블(`0x51CED0 + 4 * 이미지 id`)이나 이미지의 GRP 포인터(`+0x2C`)에 씁니다. 이미지 N의 테이블 항목을 복사하면 이미지 N의 설치된 그래픽을 그립니다.

맵이 메모리에 쓴 자원 아이콘, 지형 그림, 게임 화면 픽셀도 그립니다. 콘솔은 맵이 바꾼 대화 상자와 컨트롤 배치, 투명도를 따릅니다.

### EUD ANIM

![마린의 HD 그래픽을 anim으로 바꾼 EUD 맵](docs/images/eud-anim.webp)

EUD 맵이 HD와 HD2 그래픽을 스타크래프트: 리마스터 anim으로 바꿀 수 있습니다. EUD GRP에서 GRP 주소를 쓰는 곳에 anim 주소를 씁니다.

| 부분 | 값 |
|---|---|
| 헤더 | `ANIM` |
| 항목 | 하나, 배율 4(HD) 또는 2(HD2), anim 캔버스에 놓인 프레임 |
| `diffuse` 레이어 | DXT1, DXT3, DXT5 중 하나 |
| `teamcolor`와 조명 레이어 | 선택 |

SD용 GRP도 주려면 GRP 주소를 쓰고 GRP 바로 앞 12바이트에 `HDAN`, HD anim과 HD2 anim의 GRP 기준 오프셋(없으면 `0`)을 둡니다. HD는 HD anim을, 없으면 HD2 anim을 그립니다. HD2는 HD2 anim을, 없으면 HD anim을 절반 크기로 그립니다. 프레임 번호는 GRP의 번호입니다.

스타크래프트: 리마스터와 SC:R 모드는 이 쓰기를 무시하고 설치된 그래픽을 그립니다.

### Enhanced Script

맵에 JavaScript나 JavaScript로 컴파일한 TypeScript를 담아 모든 플레이어의 게임에서 락스텝으로 실행할 수 있습니다. 프레임, 이벤트, 입력 훅, 타이머, 화면 그리기, 커맨드 카드 버튼, 유닛과 플레이어와 게임 데이터 접근을 제공합니다.

![영웅 선택, 스킬 버튼, 조준 스킬과 새로 꾸민 콘솔을 가진 맵 스크립트](docs/images/enhanced-script.webp)

```js
game.every(Time.fromSeconds(30), () => {
    game.players.getHumans().forEach((player) => player.addMinerals(50));
});

/** @param {UnitDiedEvent} event */
function onUnitDied(event) {
    game.print(event.getUnitType().getName() + ' died.');
}
```

### 번역

다른 플레이어의 채팅과 맵의 텍스트를 SC4J 엔진의 번역기로 번역해 텍스트 언어로 보여 줍니다. 모드 설정 `채팅 번역`과 `맵 텍스트 번역`으로 켜고 끕니다.

요청마다 채팅인지 맵 텍스트인지 알리고 용어집을 함께 보냅니다. 용어집은 설치본에 있는 모든 게임 언어의 유닛, 건물, 업그레이드, 기술 이름과 자주 쓰는 플레이어 용어([`slang.json`](src/mod/resources/org/fogofwarlabs/sc4j/screnhanced/translation/slang.json))입니다.

채팅 줄이 닫혀 있을 때 `1` 왼쪽 키를 누르고 있으면 원문을 보여 줍니다.

### 사람 슬롯의 컴퓨터

유즈맵 세팅 게임에서 맵이 사람에게 맡긴 플레이어 슬롯에도 컴퓨터를 넣을 수 있습니다. LAN이나 Beacon.Link 방의 호스트는 밀리 방처럼 추가하고, 싱글 플레이 게임 설정은 나머지 슬롯에 컴퓨터를 고를 수 있게 합니다.

이 컴퓨터는 슬롯의 맵 종족을 가집니다. 맵이 종족 선택을 허용하면 랜덤으로 시작하고 종족을 바꿀 수 있습니다. 자체 AI는 없고 맵의 트리거(Run AI Script 등)로만 움직입니다.

### 채팅 줄 키

게임 중 채팅 줄에서 왼쪽/오른쪽 화살표는 커서를 옮기고, Home과 End는 처음과 끝으로 가며, Shift는 선택을 넓힙니다. 채팅 줄이 받은 이 키는 맵을 스크롤하지 않습니다.

### 리플레이 이어서 하기

리플레이에서 `/save <플레이어> <이름>`을 입력하면 그 순간의 게임을 저장합니다. 게임 불러오기에서 `1`부터 `8`까지의 그 플레이어로 이어서 합니다. 리플레이는 계속 재생됩니다.

## 설치

1. [SC4J](https://github.com/fogofwarlabs/sc4j)를 설치합니다.
2. 런처에서 모드를 열고 모드 설치를 눌러 SC:R Enhanced를 고르거나 `fogofwarlabs/sc4j-scr-enhanced`를 입력합니다.
3. 런처는 시스템에서 흔히 쓰는 위치에서 스타크래프트: 리마스터를 찾습니다. 찾지 못하면 모드 설정의 `스타크래프트: 리마스터 폴더`를 지정합니다.
4. 처음 시작할 때 SC:R Enhanced가 스타크래프트: 리마스터 폴더를 읽도록 허용합니다.

SC:R Enhanced는 `scr.jar` 없이 실행됩니다. 스타크래프트: 리마스터 폴더 설정은 SC:R 모드와 함께 쓰고, 설정, 저장 파일, 로그, 런처 그림([브랜딩](docs/branding/README.ko.md))은 따로 가집니다.

## 빌드

JDK 25가 필요합니다. 명령은 저장소 루트에서 실행합니다. Linux와 macOS에서는 `.\gradlew.bat` 대신 `./gradlew`를 쓰고 경로에 `/`를 씁니다.

```powershell
git clone --recurse-submodules https://github.com/fogofwarlabs/sc4j-scr-enhanced.git
cd sc4j-scr-enhanced
.\gradlew.bat build
```

엔진 버전은 `scr/gradle.properties`의 `sc4jVersion`이고, Maven Central에서 받습니다. `../sc4j`(또는 `-Psc4j.engine.dir=<폴더>`)에 엔진 체크아웃이 있으면 그것을 쓰고, `-Psc4j.engine.local=false`로 끕니다.

엔진 체크아웃을 쓸 때 `build`, `test`와 도구(`run --args="--tool ..."`)에는 이 플랫폼용 wasmtime 50.0.3 C API 릴리즈를 압축 해제한 폴더가 필요합니다. `-Psc4j.wasmtime.dir=<폴더>`나 환경 변수 `SC4J_WASMTIME_DIR`로 그 폴더를 지정합니다.

| 명령 | 하는 일 |
|---|---|
| `.\gradlew.bat jar` | `build/libs/scr-enhanced.jar` 빌드 |
| `.\gradlew.bat test` | 설치본이 필요 없는 테스트 실행 |
| `.\gradlew.bat integrationTest` | 설치본이 필요한 테스트 실행(Gradle 속성 `sc4j.data`, [SC:R 모드](https://github.com/fogofwarlabs/sc4j-scr) 참고) |
| `..\sc4j\gradlew.bat -p ..\sc4j devInstall` | 엔진 개발용 설치본 `../sc4j/build/dev-install/` 빌드 |
| `.\gradlew.bat installMod` | jar를 개발용 설치본의 `mods/`에, 개발용 설치본이 없으면 `-Psc4j.install=<폴더>`의 `mods/`에 복사 |
| `.\gradlew.bat run` | 그 설치본의 사용자 데이터로 jar 실행 |
| `..\sc4j\gradlew.bat -p ..\sc4j runDevLauncher` | 개발용 설치본의 런처 열기 |
| `.\gradlew.bat run --args="--tool <명령> -- <인자>"` | 맵 스크립트 도구 실행([Enhanced Script](docs/script.ko.md)) |

### 구성

| 경로 | 내용 |
|---|---|
| `scr/` | SC:R 모드, [sc4j-scr](https://github.com/fogofwarlabs/sc4j-scr)의 git 서브모듈 |
| `overlay/` | 복제한 소스를 대신하거나 더하는 파일(`overlay/<module>/src/main/...`) |
| `overlay.lock`, `overlay-base/` | 오버레이 파일의 기준인 SC:R 모드 파일 각각의 SHA-256과 복사본 |
| `src/mod` | 모드 자체의 클래스와 리소스 |
| `src/test` | 테스트, 빌드한 jar를 읽음 |

### 복제와 오버레이

SC:R 모드의 Gradle 플러그인 `org.fogofwarlabs.sc4j.scr.patch`(`scr/build-logic`)에 있는 태스크입니다.

| 태스크 | 하는 일 |
|---|---|
| `cloneScrMod` | `overlay.lock`을 확인하고, SC:R 모드 모듈마다 `src/main`을 `build/clone`에 복사한 뒤 `overlay/`를 덮어씀 |
| `overlayDiff` | SC:R 모드 파일이 바뀐 오버레이 파일마다 SC:R 모드의 변경과 오버레이의 변경을 보여 줌 |
| `acceptOverlay` | 오버레이 파일마다 지금의 SC:R 모드 파일을 `overlay.lock`과 `overlay-base/`에 기록 |

오버레이가 대신하는 파일을 SC:R 모드가 바꾸면 빌드가 멈추고 그 파일을 알려 줍니다. `overlayDiff`를 실행하고, 변경을 오버레이 파일에 병합한 뒤 `acceptOverlay`를 실행합니다.

SC:R 모드를 갱신하려면 `git submodule update --remote scr`를 실행하고, 빌드하고, 빌드가 알려 준 오버레이 파일을 병합하고, `scr`를 `overlay/`, `overlay.lock`, `overlay-base/`와 함께 커밋합니다.

## 문서

- [Enhanced Script](docs/script.ko.md): 맵 스크립트 작성, 검사, 패킹.
- [Enhanced Script API](docs/script-api.ko.md): 스크립트 API의 전역과 인터페이스.
- [브랜딩](docs/branding/README.ko.md): 런처 그림.

## 라이선스

[Apache License 2.0](LICENSE). 서드파티 자료: [NOTICE](NOTICE).

StarCraft는 Blizzard Entertainment, Inc.의 상표입니다. SC4J는 Blizzard Entertainment와 제휴하거나 승인받지 않았습니다.
