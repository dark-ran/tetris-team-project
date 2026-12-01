# 화면 이미지

`start-menu.png`, `item-mode.png`, `battle-mode.png`, `p2p-lobby.png`, `pause-menu.png`, `settings.png`, `game-over.png`, `scoreboard.png`는 2026-11-30에 게임 코드 `8802c98`과 선택 목록 표시 수정 `9024587`을 기준으로 다시 만들었다. 실제 Swing 화면과 게임 엔진의 예시 상태를 메모리 이미지에 그린 것이다. 창 장식과 운영체제별 UI 모양은 실제 실행 화면과 다를 수 있다.

P2P 화면의 `192.0.2.10`은 설명용 주소다. 점수판의 PLAYER와 DEMO는 예시 기록이다. 어느 쪽도 사용자 데이터가 아니다.

JDK 21에서 다음 명령으로 화면을 다시 만들 수 있다.

```bash
./gradlew classes
mkdir -p /tmp/tetris-doc-render-classes
javac -encoding UTF-8 -cp build/classes/java/main -d /tmp/tetris-doc-render-classes tools/documentation/RenderScreens.java
java -Djava.awt.headless=true -cp /tmp/tetris-doc-render-classes:build/classes/java/main:build/resources/main RenderScreens
```

위 클래스 경로의 `:` 구분자는 macOS와 Linux용이다. Windows에서는 `;`를 사용한다.

| 파일 | 내용 |
|---|---|
| start-menu.png | 일반·아이템 모드와 대전 메뉴 |
| item-mode.png | 아이템 모드의 게임 화면 예시 |
| battle-mode.png | 한 PC에서 두 명이 대전하는 화면 예시 |
| p2p-lobby.png | P2P 서버·클라이언트 연결 화면 |
| pause-menu.png | 게임 중 Esc 메뉴 |
| settings.png | 창 크기·난이도·색각·키 설정 |
| game-over.png | 최종 점수와 이름 등록 화면 |
| scoreboard.png | 예시 점수 두 개가 있는 순위표 |
| items-overview.png | 게임의 블록 그리기 코드로 만든 아이템 5종 도감 |
| line-item-variants.png | 일반 블록 7종에 L이 붙는 위치 |
| item-mode-shapes.png | 초기 L·무게추 설명 그림. 50% 표기는 당시 규칙 |
| item-mode-bomb-golden.png | 초기 폭탄·황금 설명 그림. 25% 표기는 당시 규칙 |

현재 아이템 다섯 종류의 등장 확률은 각각 20%다. 아이템 도감 재생성 방법은 [개발 안내](../development.md#아이템-설명-이미지-재생성)에 있다.
