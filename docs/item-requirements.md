# 팀 자체 아이템 요구사항 명세

기준: main `8802c98`, 2026-11-30. B·G·1은 팀이 추가로 설계한 세 아이템이다. 필수 아이템 L·W는 [L 명세](contracts/line-clear-item.md)와 [W 명세](contracts/weight-item.md)에 있다. 아래 요구사항은 사용자가 관찰할 동작과 검증 결과를 기준으로 하며, 경계 상황과 구현은 [상세 계약](contracts/README.md)에 기록한다.

## 아이템 5종

![아이템 5종의 실제 그리기 예시](images/items-overview.png)

7종 모양에 L이 붙는 28가지 위치는 [L 부착 위치 그림](images/line-item-variants.png)에 있다. 두 그림은 실제 `Tetromino`와 `PieceStyle`로 그린 현재 기준 이미지이며 [재생성 방법](development.md#아이템-설명-이미지-재생성)을 따른다.

## 공통 요구사항

| ID | 조건과 기대 동작 | 확인 방법 |
|---|---|---|
| ITEM-C01 | 아이템 모드에서 누적 10줄마다 L·W·B·G·1 중 하나를 선택한다. 각 종류의 확률은 20%다. 일반 모드에는 보상이 없다. | ItemModeConnectionTest, 아이템 생성 분포 검사 |
| ITEM-C02 | 보상은 새 미리보기 슬롯에 표시하며 이미 표시한 다음 블록은 바꾸지 않는다. 미리 본 모양과 아이템 정보가 그대로 생성된다. | BombItemConnectionTest·GoldenItemConnectionTest·SingleItemConnectionTest |
| ITEM-C03 | 문자와 모양은 색각 모드·패턴 설정에서도 구분할 수 있다. 재시작 시 보상 대기와 보드를 초기화한다. | 각 RenderingTest 및 ConnectionTest |
| ITEM-C04 | 아이템 대전에서도 같은 이동·고정·점수 규칙을 사용한다. 2줄 이상 공격 여부는 [대전 규칙](game-guide.md)을 따른다. | PlayerSessionTest·ScoreModeCompatibilityTest·LanLobbyTest |

## B · 폭탄

목적: 쌓인 칸을 국소적으로 제거할 선택지를 제공한다. 모양은 가로 세 칸이며 가운데에 B를 표시한다.

| ID | 조건과 기대 동작 | 확인 방법 |
|---|---|---|
| ITEM-B01 | 좌우 이동·자동 낙하·즉시 낙하가 가능하고 회전하지 않는다. 어느 한 칸이라도 아래가 막히면 관통하지 않는다. | BombItemEngineTest·BombItemRenderingTest |
| ITEM-B02 | 고정 시 접촉 위치를 중심으로 최대 5×5의 고정 칸을 제거한다. 보드 밖은 제외하며 나머지 칸은 움직이지 않는다. | BombEffectTest의 접촉·경계 사례 |
| ITEM-B03 | 폭탄은 남지 않으며 낙하·폭발 점수와 대전 공격은 0이다. 개별 칸 제거는 삭제 줄 수에 포함하지 않는다. | BombItemConnectionTest·BattleAttackEngineTest |
| ITEM-B04 | 착지 예상 위치에 효과 중심을 표시하며 조회나 일시정지만으로 폭발하지 않는다. | BombItemRenderingTest·BombItemEngineTest |

[B 상세 규칙](contracts/bomb-item.md)

## G · 황금 블록

목적: 황금 칸을 줄 삭제에 활용하도록 점수 선택지를 제공한다. 기본 블록 7종 모양을 사용하며 네 칸 모두 G를 표시한다.

| ID | 조건과 기대 동작 | 확인 방법 |
|---|---|---|
| ITEM-G01 | 기본 블록처럼 이동·회전·고정한다. 고정 및 줄 이동 뒤에도 남은 칸은 G 속성을 보존한다. | GoldenItemTest·GoldenBoardTest·GoldenItemRenderingTest |
| ITEM-G02 | 삭제 대상 줄 중 G 칸이 하나 이상이면 그 처리의 줄 삭제 점수를 5배로 한다. 여러 G가 있어도 배율은 한 번만 적용한다. | GoldenItemConnectionTest·GoldenScoreTest |
| ITEM-G03 | 낙하 점수와 누적 삭제 줄 수에는 배율을 적용하지 않는다. L이 G 줄을 삭제할 때도 줄 점수 5배를 적용한다. | GoldenItemConnectionTest |
| ITEM-G04 | 폭탄·무게추가 G 칸을 개별 제거해도 해당 제거 점수는 0이다. G 블록 자체가 완성한 줄은 대전 공격으로 보내지 않는다. | GoldenItemConnectionTest·BattleAttackEngineTest |

[G 상세 규칙](contracts/golden-item.md)

## 1 · 한 칸 블록

목적: 좁은 빈칸을 채울 수 있는 선택지를 제공한다. 한 칸에 숫자 1을 표시한다.

| ID | 조건과 기대 동작 | 확인 방법 |
|---|---|---|
| ITEM-1-01 | 자동 낙하·좌우·아래·즉시 낙하가 가능하다. 회전해도 모양은 한 칸이다. | SinglePieceTest·SingleItemConnectionTest |
| ITEM-1-02 | 바닥이나 블록에 닿으면 일반 규칙으로 고정한다. 완성 줄과 낙하에는 일반 점수를 적용한다. | SingleItemConnectionTest의 빈칸 채우기·점수 검사 |
| ITEM-1-03 | 현재 구조에서는 한 번에 최대 한 줄만 완성하므로 2줄 이상을 필요로 하는 대전 공격을 생성하지 않는다. | BattleRules·SinglePieceTest |

[1 상세 규칙](contracts/single-item.md)

평가자는 각 테스트를 `./gradlew test --tests 'tetris.app.BombItemConnectionTest'`처럼 클래스별로 실행할 수 있다. 요구사항을 바꿀 때 이 문서와 상세 계약, 연결 테스트를 함께 갱신한다.

## 이전 자료와 규칙 변경 이력

아이템 설명은 개발 중에 PR 본문과 그림으로 먼저 정리했고, 이후 저장소 문서가 현재 규칙을 담았다. 아래 PR 본문과 그림은 작성 시점의 기록이다. 현재 규칙은 이 문서와 [게임 안내](game-guide.md#아이템-등장)를 기준으로 한다.

| 자료 | 작성 시점의 내용 | 현재 규칙 |
|---|---|---|
| [PR #21](https://github.com/dark-ran/tetris-team-project/pull/21) 본문과 `images/item-mode-shapes.png` | 보상은 L과 W가 각 50%. 무게추는 바닥에 도달하면 사라짐 | 보상은 L·W·B·G·1이 각 20%. 무게추는 바닥에 W 모양으로 남고 완성한 행을 즉시 삭제한다 (2026-11-29 수정, [PR #38](https://github.com/dark-ran/tetris-team-project/pull/38)) |
| [PR #23](https://github.com/dark-ran/tetris-team-project/pull/23) 본문과 `images/item-mode-bomb-golden.png` | 보상은 L·W·B·G가 각 25% | 1칸 블록을 보상에 연결한 뒤 5종이 각 20% ([PR #28](https://github.com/dark-ran/tetris-team-project/pull/28)) |
| [PR #22](https://github.com/dark-ran/tetris-team-project/pull/22) 본문 | 한 칸 SINGLE 블록 추가 | 문자 1로 표시하고 10줄 보상에 연결 (PR #28) |

PR #21 본문의 그림 링크는 삭제된 브랜치를 가리켜 표시되지 않는다. 같은 그림은 저장소의 `docs/images/item-mode-shapes.png`에 있다.
