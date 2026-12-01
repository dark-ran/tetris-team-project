# Tetris

Java와 Swing으로 만든 테트리스 게임입니다. 혼자 플레이하거나, 한 컴퓨터에서 두 명이 대전할 수 있습니다. 같은 네트워크에 있는 두 컴퓨터를 연결하는 P2P 대전도 지원합니다.

![일반 게임, 아이템 모드, 대전 메뉴가 있는 시작 화면](docs/images/start-menu.png)

## 다운로드

| 운영체제 | 파일 | 실행 방법 |
|---|---|---|
| Windows x64 | [Windows 패키지](https://github.com/dark-ran/tetris-team-project/actions/runs/46432918782/artifacts/15386586013) | 압축을 풀고 `Tetris/Tetris.exe` 실행 |
| macOS Apple Silicon | [macOS 패키지](https://github.com/dark-ran/tetris-team-project/actions/runs/46432918786/artifacts/15386450974) | 압축을 풀고 `Tetris.app` 실행 |

두 패키지에는 Java가 포함되어 있습니다. GitHub 로그인 후 Artifact를 내려받아 바깥 ZIP과 그 안의 게임 ZIP을 모두 풀어 주세요. Windows에서는 실행 파일만 옮기지 말고 `Tetris` 폴더 전체를 유지해야 합니다.

위 파일은 선택 목록 수정이 포함된 PR #44의 `4e622b1` 검증 빌드입니다. 이후 문서 수정에서는 게임 코드를 변경하지 않았습니다. Artifact는 보관 기간이 있으므로 미리 내려받아 두는 것이 좋습니다. 최신 빌드와 macOS 첫 실행 방법은 [배포 안내](docs/distribution.md)를 참고하세요.

## 게임 모드

| 모드 | 설명 |
|---|---|
| 일반 모드 | 기본 블록으로 줄을 지우고 점수를 얻습니다. |
| 아이템 모드 | 일반 모드에 다섯 가지 특수 블록이 추가됩니다. |
| 한 PC 대전 | 두 사람이 한 키보드로 대전합니다. |
| P2P 대전 | 같은 네트워크의 두 컴퓨터에서 대전합니다. |

대전에서는 일반, 아이템, 시간제한 규칙을 고를 수 있습니다. 시간제한 대전은 2분 뒤 점수가 높은 쪽이 이깁니다. 대전 점수는 개인 순위표에 기록되지 않습니다.

![두 플레이어의 보드가 나란히 보이는 일반 대전 화면](docs/images/battle-mode.png)

### 기본 조작

| 동작 | 1인 게임과 P2P | 한 PC 대전 P1 | 한 PC 대전 P2 |
|---|---|---|---|
| 좌우 이동 | ← / → | A / D | ← / → |
| 아래로 이동 | ↓ | S | ↓ |
| 시계방향 회전 | ↑ | W | ↑ |
| 즉시 낙하 | Space | F | Enter |

게임 중 `Esc`를 누르면 게임 메뉴가 열립니다. 조작 키는 설정에서 바꿀 수 있습니다. P2P 연결과 재대전 방법은 [게임 안내](docs/game-guide.md#공격과-p2p)에 정리했습니다.

### 공격

한 번에 두 줄 이상 지우면, 지워진 줄에서 마지막으로 놓은 블록의 칸을 뺀 모양이 상대에게 전달됩니다. 예를 들어 O 블록으로 두 줄을 완성하면 O 블록이 있던 자리가 빈칸인 공격 줄 두 개가 만들어집니다. 상대가 현재 블록을 고정하면 대기 중인 공격 줄이 회색 줄로 보드 아래에 추가됩니다. 대기 줄은 최대 10줄입니다.

## 아이템

아이템 모드에서는 누적 10줄을 지울 때마다 다음 블록에 아이템이 지급됩니다. 다섯 종류의 등장 확률은 각각 20%입니다.

![L, W, B, G, 1 아이템의 모양](docs/images/items-overview.png)

| 표시 | 아이템 | 효과 |
|---|---|---|
| L | 줄 삭제 | 고정할 때 L이 붙은 행을 지웁니다. |
| W | 무게추 | 아래 블록을 지우며 내려가 바닥에 고정됩니다. |
| B | 폭탄 | 고정 위치 주변의 최대 5×5 영역을 지웁니다. |
| G | 황금 블록 | G가 포함된 줄을 지우면 해당 줄 삭제 점수가 5배입니다. |
| 1 | 한 칸 블록 | 한 칸을 채우는 작은 블록입니다. |

상세한 동작과 점수 계산은 [아이템 사용 안내](docs/game-guide.md#아이템-등장)와 [아이템 요구사항 명세](docs/item-requirements.md)에서 확인할 수 있습니다.

## 설정과 기록

화면 크기, 난이도, 조작 키, 색각 모드와 블록 패턴을 바꿀 수 있습니다. 난이도 변경은 다음 게임부터 적용됩니다. 1인 게임의 점수는 일반·아이템 모드별로 상위 10개까지 저장됩니다.

설정은 사용자 홈의 `.tetris/settings.properties`에, 점수는 `.tetris-team-project/scores.tsv`에 저장됩니다. 전체 조작과 규칙은 [게임 안내](docs/game-guide.md)를 참고하세요.

## 소스 빌드와 검사

JDK 21이 필요합니다. Gradle Wrapper가 저장소에 포함되어 있습니다.

```bash
./gradlew run
./gradlew --no-daemon clean check jacocoTestReport
```

Windows에서는 `./gradlew` 대신 `.\gradlew.bat`을 사용합니다. 각 OS에서 실행할 수 있는 앱을 만드는 방법은 [배포 안내](docs/distribution.md#패키지-다시-만들기)에 있습니다.

2026년 11월 30일 게임 코드 `8802c98` 기준으로 단위·회귀 검사 743개, 통합 검사 1개, 실제 창 검사 9개, 성능 검사 6개가 통과했습니다. 전체 줄 커버리지는 95.00%입니다. 실행 환경과 측정 범위는 [최종 평가 검증](docs/final-evaluation.md)에 기록했습니다.

## 프로젝트 문서

- [게임 안내](docs/game-guide.md) — 모드, 조작, 아이템과 점수 규칙
- [배포 안내](docs/distribution.md) — 실행 파일 다운로드와 빌드
- [요구사항 대응표](docs/requirements.md) — Req1~Req3의 구현과 검증
- [자체 아이템 명세](docs/item-requirements.md) — B·G·1의 동작과 테스트
- [최종 평가 검증](docs/final-evaluation.md) — 검사 결과와 남은 확인 사항
- [구조와 개발 안내](docs/architecture.md) — 코드 구조와 확장 방법
- [작업 이력](docs/req2-team-plan.md) — 팀 작업과 관련 PR
