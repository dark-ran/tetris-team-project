# 최종 평가 검증과 시연 준비

검증일: 2026-11-30. 기능·실행파일 기준 main `8802c988db5aa784cc904d26c88b729aff8090ae` (PR #40 병합). 이 문서의 후속 수정이 게임 코드에 영향을 주면 검증과 앱을 다시 생성한다. [요구사항 대응표](requirements.md) · [자체 아이템 명세](item-requirements.md) · [실행파일](distribution.md)

## 자동 검사와 배포

로컬 환경: macOS 26.6.2, Apple M2 Pro, 물리 RAM 16GiB, Temurin Java 21.0.12.1, Gradle Wrapper 8.14.4.

```bash
./gradlew --no-daemon clean check jacocoTestReport reviewWindowTest gameplayPerformanceTest packageMacos
```

| 항목 | 결과 |
|---|---|
| 단위·회귀 | 743개 통과 |
| 화면 없는 통합 | 1개 통과 |
| 실제 Swing 창 | 9개 통과 |
| 성능 검사 | 6개 통과 |
| 실패·오류·건너뛰기 | 각각 0개 |
| JaCoCo 전체 줄 | 4,164 / 4,383 = 95.00%; check에서 최소 70% 강제 |
| JaCoCo 전체 분기 | 1,541 / 1,841 = 83.70% |
| import 검사 | 176개 소스, 미사용 import 0개 |
| 세 OS CI | [Ubuntu·Windows·macOS 성공](https://github.com/dark-ran/tetris-team-project/actions/runs/46388286913) |
| 앱 패키지 | [Windows x64 성공](https://github.com/dark-ran/tetris-team-project/actions/runs/46388286937) · [macOS arm64 성공](https://github.com/dark-ran/tetris-team-project/actions/runs/46388286793) |

실행파일은 아이콘과 Java 런타임을 포함한다. 두 ZIP의 SHA-256, Windows 실행파일 아이콘 자원과 macOS 앱 아이콘, 동봉 클래스·글꼴을 검사했다. 다운로드한 macOS 앱도 서명 구조 검증을 통과했고 시작 후 5초간 실행 상태를 유지했으며 표준 오류 출력은 없었다. Windows 및 다른 Mac의 실제 첫 실행은 평가 장비에서 확인한다.

| 배포 ZIP | SHA-256 |
|---|---|
| Windows x64 | `27d89c8c0e9b191b4cc493423b40019a6f0da80d5123c215ddbaefb0071f7d30` |
| macOS arm64 | `c1183183f244a0979c002fa689864cf89b23968f4110bccdde989605c762067f` |

## 성능 측정과 한계

자동 성능 검사 6건은 창 크기 3종 × 일반·단색 표시에서 각각 준비 50회 후 300회씩 게임 행동 → 상태 조회 → 메모리 이미지 그리기를 측정한다. JVM 힙 상한은 256MiB다.

- 조합별 p95: **0.674~1.301ms**, 전체 최대 6.656ms.
- 측정 시 사용한 JVM 힙: 약 31.05~54.56MiB. 게임 화면 컴포넌트는 63개로 유지.
- macOS 앱 시작 5초 후 해당 프로세스의 RSS: 319,536KiB. 한 시점의 관찰값이며, JVM 힙·시스템 전체 메모리와 다르다.
- 앱의 실제 디스크 사용량은 로컬 빌드 약 79.5MiB다. 이 수치와 256MiB 힙 제한은 1GB 물리 RAM 장비 전체의 성능을 입증하지 않는다.

같은 Mac에서 두 P2P 인스턴스를 TCP 루프백으로 연결하고, Swing 키 동작 실행 시각부터 상대 화면에 전달된 보드 상태의 열이 바뀐 것을 검사할 때까지의 경과 시간을 관찰했다. 각 방향에서 준비 10회 후 100회, 상대 상태는 약 10ms 간격으로 확인했다. 이 시간에는 이벤트 스레드 스케줄링·네트워크 처리·상태 전달과 검사 지연이 포함된다.

| 방향 | 중앙값 | p95 | 최대 | 200ms 초과 |
|---|---:|---:|---:|---:|
| 서버 → 참가자 상태 | 48.73ms | 52.62ms | 63.96ms | 0/100 |
| 참가자 → 서버 상태 | 48.69ms | 51.31ms | 57.52ms | 0/100 |

이 검사는 **동일 Mac·같은 JVM의 루프백·화면 상태** 측정이다. 실제 키 스위치와 모니터 픽셀, 두 PC의 운영체제·네트워크·디스플레이 지연은 포함하지 않는다. 따라서 Req3의 실제 LAN 200ms 조건을 입증하지 않는다. 두 PC 측정은 [별도 절차](req3-lan-latency.md)에 따라 양방향 기록한다.

[200회 원시 측정값](measurements/loopback-20261130.csv)에는 준비 측정 10회씩을 제외한 값이 들어 있다. 측정에 사용한 임시 검사 소스와 전체 검사 보고서는 별도로 내려받은 발표용 폴더에 보관한다.

2026-11-30에는 동일 main과 PR #40에서 각각 로컬 대전 24개·루프백 P2P 24개 상황을 만들어 세 모드, 양방향, 1~4줄 삭제를 검사했다. 2줄 이상일 때 대기 줄과 상대 블록 고정 후 회색 줄이 전달되었고 1줄은 공격하지 않았다. 이 별도 검사는 테스트에서 보드와 블록을 준비한 후 실제 게임 입력 바인딩·스레드·TCP·화면 상태를 사용했다. 실제 두 PC 검사는 아니다.

## 코드 리뷰·리팩토링·버전관리

- [PR #38](https://github.com/dark-ran/tetris-team-project/pull/38): 팀원이 대전 컨트롤러와 플레이어 스레드 테스트 보강을 요청했고 후속 테스트를 추가했다.
- [PR #40](https://github.com/dark-ran/tetris-team-project/pull/40): 1인/P1/P2 키 설정 중복과 1인·대전 점수 계산 중복을 분리된 커밋으로 공통화하고 팀원 의견을 받았다. [키 설정 기록](work-items/settings-key-refactor.md) · [점수 계산 기록](work-items/score-progress-refactor.md)
- 과거 `a67f02d`는 블록 공급·이동·줄 삭제 효과를 분리했다. [구조 설명](architecture.md)과 아이템 테스트에서 확장 방법과 동작을 확인할 수 있다.
- [팀별 작업 이력](req2-team-plan.md)은 Req2까지의 PR 작성 계정을 기록한다. 이후 대전 관련 [이슈 #33](https://github.com/dark-ran/tetris-team-project/issues/33)과 [현장 확인 #36](https://github.com/dark-ran/tetris-team-project/issues/36)의 담당·체크 상태는 팀이 최신 상태로 정리해야 한다.

## 발표 전 직접 확인

- [ ] 최신 Windows 또는 Apple Silicon Mac ZIP을 평가용 PC에 미리 내려받고 압축을 푼다. 다른 Mac은 첫 실행 차단 여부를 확인한다.
- [ ] 1인 게임, 난이도·색각·키 변경, 점수 저장 후 재실행을 확인한다.
- [ ] 한 PC 대전에서 두 플레이어 조작, 2줄 공격 대기·회색 줄 반영, 일시정지·설정·재개를 시연한다.
- [ ] 같은 LAN 두 PC에서 서버 IP·TCP 50555, 양쪽 준비·양방향 입력·공격·연결 종료·재대전을 확인한다.
- [ ] 양방향 키 입력→상대 모니터 표시를 촬영하고 [기록표](req3-lan-latency.md)에 결과를 남긴다.
- [ ] 최소 사양 장비가 있으면 OS·CPU·물리 RAM·사용 가능 디스크·플레이 결과를 기록한다. 없으면 미검증으로 설명한다.
- [ ] P2P 종료 후 각자 ‘대기실로’를 눌러야 복귀하는 현재 방식이 9쪽의 대기 상태 복귀 요구와 맞는지 팀에서 확인한다.
- [ ] 네트워크가 불안정한 경우를 대비해 앱·문서·테스트 결과를 미리 내려받고 로컬 대전 시연을 준비한다.
