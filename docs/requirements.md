# 요구사항과 구현·검증 연결

기본 게임(Req1), 난이도·아이템(Req2), 로컬·LAN 대전(Req3)의 구현과 검증을 연결한다. 사용 방법은 [게임 안내](game-guide.md), 구조는 [구조 설명](architecture.md), 최신 기준과 실측 범위는 [최종 평가 검증](final-evaluation.md)에 정리한다. [중간 검증](verification.md)은 당시 기록이다.

## Req1 · 기본 게임

| ID | 요구 내용 | 구현과 확인 방법 |
|---|---|---|
| R1-01 | 게임 이름, 시작·설정·점수판·종료 메뉴, 키보드 이동·선택 | StartMenu, SwingKeyBindings. MenuSettingsRestartTest·ReviewWindowTest |
| R1-02 | 20×10 보드와 7종 기본 블록, 균등 선택 | Board, Tetromino, PieceQueue. NORMAL에서 각 1/7. BoardTest·TetrominoTest·DifficultyGenerationTest |
| R1-03 | 다음 블록과 실시간 점수 | GameScreen·NextPiecePreview가 같은 GameState를 사용. EngineBoardRenderingTest·AppApiConnectionTest |
| R1-04 | 초기 1초 낙하, 진행에 따른 가속 | GameLoop·SpeedSystem. 생성 수·삭제 수 중 높은 진행값 사용. DifficultySpeedTest·ReviewWindowTest |
| R1-05 | 좌우·아래 이동, 90도 회전, 즉시 낙하, 충돌 방지 | GameEngine·PieceMovement. GameEngineTest·GameMenuFlowTest |
| R1-06 | 반복 입력, 일시정지·재개, 게임 내부 종료 | InputHandler·GameMenuOverlay·AppController. 입력·루프 테스트와 실제 창 테스트 |
| R1-07 | 서로 다른 색, 유사 모양 구분, 색각 대응 | 색각 모드 5종과 독립 패턴, 대비되는 아이템 문자. ColorVisionRenderingTest 및 아이템별 RenderingTest |
| R1-08 | 칸당 점수, 가속 추가 점수, 자체 추가 점수 | 기본 1점·가속 2점, 1~4줄 100/300/500/800점. RuleSystemsTest·GoldenScoreTest |
| R1-09 | 크기 3종, 키 설정, 점수 초기화, 기본값, 설정 유지 | SettingsScreen·SettingsService·SettingsRepository. SettingsRecoveryTest·WindowSizeSettingsTest·ScoreboardResetTest |
| R1-10 | 게임오버, 이름 등록, 새 기록 강조, 메뉴 복귀 | AppController·GameOverScreen·ScoreboardScreen. AppControllerTest·GameOverRegistrationTest·ModeScoreboardScreenTest |
| R1-11 | 점수 내림차순 상위 10개, 종료 후 유지 | 모드별 Top 10, 동점은 기존 기록 우선. ScoreBoardTest·ModeScoreBoardTest·DifficultyScoreBoardTest |
| R1-12 | Java 21, 지원 OS, 성능·용량 | Java 21로 빌드, macOS 26.6.2 arm64에서 실행 확인. 256MiB 힙 성능 검사 6건. Windows 자동 빌드·테스트·패키지 확인 |
| R1-13 | VCS, 이슈와 업무 이력 | GitHub Issue·기능별 PR·커밋, [작업 현황](req2-team-plan.md) |
| R1-14 | 단위·비기능 검사, 커버리지, 반복 실행 체계 | JUnit 5·JaCoCo·3 OS CI. 최종 평가 기준으로 build에서 전체 70%와 핵심 클래스별 70% 검사 |
| R1-15 | 아이콘과 더블클릭 실행파일, 재생성 체계 | Gradle packageMacos·packageWindows, Java 동봉. [배포 안내](distribution.md) |

화면은 Swing으로 구성하고 보드의 칸·아이템 문자를 직접 그린다. 실행 환경은 macOS를 실기 검증 대상으로 삼았다. Windows는 추가 배포 대상이며 실제 PC 조작 확인은 별도로 기록한다. 256MiB 힙 측정은 1GB 물리 RAM 기기의 직접 검증과 구분한다.

## Req2 · 난이도와 아이템

| ID | 요구 내용 | 구현과 확인 방법 | 작업 |
|---|---|---|---|
| R2-01 | EASY·NORMAL·HARD 설정과 저장 | Difficulty·GameSettings, 다음 게임부터 적용. DifficultySettingsTest·DifficultyFlowTest | #22, #28 |
| R2-02 | I 가중치 12/10/8, 나머지 각 10 | PieceQueue의 누적 가중치 추첨. 모든 추첨 구간과 실제 생성 분포 검사 | #22, #26 |
| R2-03 | 난이도에 따른 속도 증가량 ±20% | 레벨당 80/100/120ms 감소, 최소 100ms. DifficultySpeedTest | #22 |
| R2-04 | 점수 기록에서 획득 난이도 구분 | 파일 v3와 표의 난이도 열, 구형 파일 호환. DifficultyScoreBoardTest·ModeScoreboardScreenTest | #28, #29 |
| R2-05 | 삭제되는 줄의 애니메이션 | 350ms 반짝임·400ms 진행 보류, 화면 이탈·재시작 정리, G 문자 보존. BoardPreviewAnimationTest | #24, #25 |
| R2-06 | 실제 생성 코드 1,000회 이상·오차 ±5% | 난이도별 100,000회에서 기대 횟수 대비 상대오차 ≤5%, 별도 1,000회 보조 검사 | #26 |
| R2-07 | 시작 메뉴의 아이템 모드와 모드별 기록 | 두 시작 경로, 모드별 Top 10. ItemModeConnectionTest·ModeScoreBoardTest | #21, #28 |
| R2-08 | 매 10줄 보상, 새 미리보기와 실제 생성 일치 | 누적 줄 수·예약 아이템·Tetromino 전체 정보 전달. 아이템별 ConnectionTest | #21, #23, #28 |
| R2-09 | L의 무작위 부착, 고정 행 삭제, 일반 점수 | 네 위치 각 25%, 회전 반영, 빈칸이 있어도 해당 행 삭제. LineClearItemEngineTest | #21 |
| R2-10 | 너비 4 무게추, 아래 제거, 첫 접촉 후 좌우 금지 | W 고정 후 완성 행 즉시 삭제·남은 칸 유지·점수 0. WeightItemEngineTest·WeightItemConnectionTest | #21 |
| R2-11 | 자체 아이템 최소 3종 | B 폭탄·G 황금·1칸 블록을 모두 10줄 보상에 연결. 각 기능·화면·연결 테스트 | #23, #28 |
| R2-12 | 문자 구분·색각 설정·쉬운 확장·명세 | L/W/B/G/1과 공통 PieceRules·모양 정보, [자체 아이템 요구사항](item-requirements.md) | #21, #23, #28 |
| R2-13 | 작업 배정·진척·브랜치·PR·이슈 추적 | [대표 이슈 #19](https://github.com/dark-ran/tetris-team-project/issues/19), PR 작성·병합 이력, [작업 현황](req2-team-plan.md) | #19 |
| R2-14 | 중간 줄 커버리지 50% | UI·Main 포함 전체 2,229/2,384줄 = 93.50%. 3 OS CI에서 자동 검사 | #20, #26 |

PR 번호는 [저장소 Pull requests](https://github.com/dark-ran/tetris-team-project/pulls?q=is%3Apr+is%3Aclosed)에서 확인한다. 요구사항의 구현 상태와 실제 OS 확인 범위는 분리하여 기록한다.

## Req3 · 로컬·P2P 대전

| ID | 쪽 | 요구 내용 | 구현과 검증·남은 확인 |
|---|---:|---|---|
| R3-01 | 2–3 | 로컬·P2P와 일반·아이템·시간제한 | BattleMode·BattleController·LanLobby. BattleControllerTest·LanLobbyTest |
| R3-02 | 4–6 | 2줄 이상 공격, 마지막 블록이 차지한 칸 제외, 대기열·회색 줄·10줄 제한 | BattleRules·AttackQueue·GameEngine. BattleAttackEngineTest·AttackQueueTest, 양방향 공격 시나리오 검사 |
| R3-03 | 3, 5 | 승패·시간 제한·대전 순위 미기록 | BattleRules·BattleScreen·ScoreModeCompatibilityTest |
| R3-04 | 7 | 양쪽 보드 입력 | BattleScreen 키 바인딩, PlayerGameThread. LocalModifierBattleCompatibilityTest |
| R3-05 | 8 | 서버·IP·클라이언트·대기·서버 모드 선택·양쪽 준비 | LanLobby·LanLink. LanLobbyTest의 TCP 루프백 검사; 두 PC 현장 확인 필요 |
| R3-06 | 9 | 양쪽 화면과 같은 LAN에서 입력→표시 ≤200ms | 보드 스냅샷 전송 구현·루프백 검증. 실제 두 PC 입력→모니터 지연은 [실측 대기](req3-lan-latency.md) |
| R3-07 | 9 | 종료 후 대기 및 재대전 | 결과 화면에서 각자 ‘대기실로’를 선택해 복귀하고 다시 준비. 자동 복귀 해석 여부 평가 전 확인 |
| R3-08 | 10 | 랙·연결 끊김·최근 IP·진행 메시지·자동 접속 테스트 | 200ms 초과 RTT 3회 경고, 5초 응답 없음 연결 해제, IP 저장. LanLobbyTest |
| R3-09 | 12 | 도전 과제 | 선택 사항. main에 포함할 필수 기능이 아님 |
| R3-10 | 13 | 전체 줄 커버리지 ≥70%, 리뷰·리팩토링·버전관리, 자체 아이템 명세 | check에서 70% 강제, PR #38·#40 및 [작업 기록](work-items/README.md), [아이템 명세](item-requirements.md) |
| R3-11 | 14 | Req1–3 전체 검증, 현장 네트워크 대비 | [최종 평가 검증](final-evaluation.md). 평가 기기 첫 실행과 실제 LAN 검증은 별도 |
