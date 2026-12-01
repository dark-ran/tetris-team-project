# 배포와 실행

배포 패키지에는 Java 실행 환경과 게임 아이콘이 포함되어 있다. 파일을 내려받아 압축을 풀면 별도로 Java를 설치하지 않고 실행할 수 있다.

## 파일 받기

| 운영체제 | 패키지 | 압축을 푼 후 실행할 파일 |
|---|---|---|
| Windows x64 | [Tetris-windows-x64](https://github.com/dark-ran/tetris-team-project/actions/runs/46432918782/artifacts/15386586013) | `Tetris/Tetris.exe` |
| macOS Apple Silicon | [Tetris-macos-ARM64](https://github.com/dark-ran/tetris-team-project/actions/runs/46432918786/artifacts/15386450974) | `Tetris.app` |

위 패키지는 선택 목록 수정이 포함된 PR #44의 `4e622b1` 검증 빌드다. 이후 문서 수정에서는 게임 코드를 변경하지 않았다. GitHub에 로그인해 Artifact를 받은 뒤 바깥 ZIP과 그 안의 게임 ZIP을 모두 푼다. Windows에서는 `Tetris.exe`만 옮기지 말고 함께 압축을 푼 폴더 전체를 유지한다.

Artifact는 보관 기간이 있다. 최신 생성 결과는 [Windows 패키지 작업](https://github.com/dark-ran/tetris-team-project/actions/workflows/package-windows.yml) 또는 [macOS 패키지 작업](https://github.com/dark-ran/tetris-team-project/actions/workflows/package-macos.yml)에서 확인할 수 있다. 다운로드 전 작업의 브랜치와 커밋, 성공 여부를 확인한다.

macOS arm64의 앱 실행과 조작은 `8802c98` 기준으로 확인했다. 위 PR 패키지는 CI에서 생성했으며 평가 장비에서 첫 실행을 확인해야 한다. Windows 역시 자동 검사와 패키지 생성 후 실제 평가 PC에서 확인이 필요하다. Intel Mac에서는 Intel용 패키지를 만들어야 한다.

## macOS 첫 실행이 차단될 때

앱이 Apple 개발자 인증 서명과 공증을 받지 않아, 인터넷에서 받은 앱은 첫 실행이 차단될 수 있다. 신뢰할 수 있는 저장소의 배포 파일인지 확인한 뒤 다음 순서로 연다.

1. 경고 창에서 **완료**를 누른다.
2. **시스템 설정 → 개인정보 보호 및 보안**을 연다.
3. 아래쪽 보안 영역에서 Tetris의 **그래도 열기**를 선택한다.
4. 인증 후 다시 나타나는 창에서 **열기**를 누른다.

자세한 내용은 [macOS 안내](macos-distribution.md#첫-실행이-차단될-때)와 [Apple 안내](https://support.apple.com/ko-kr/102445)를 참고한다.

## 패키지 다시 만들기

JDK 21이 필요하며 각 운영체제에서 해당 패키지를 만든다.

```bash
# macOS
./gradlew --no-daemon clean build jacocoTestReport packageMacos
```

```powershell
# Windows x64
.\gradlew.bat --no-daemon clean build jacocoTestReport packageWindows
```

| 결과물 | 위치 |
|---|---|
| macOS 앱과 ZIP | `build/macos/` |
| Windows 실행 폴더와 ZIP | `build/windows/` |
| ZIP 확인값 | 각 ZIP 옆의 `.sha256` 파일 |

`build/`는 생성물이다. `clean`을 실행하면 지워지므로 필요할 때 다시 빌드한다. 앱 교체와 별개로 설정과 점수는 사용자 홈 디렉터리에 보관된다.

## 발표 전 확인

- 평가 장비의 OS와 CPU에 맞는 파일을 내려받아 압축을 푼다.
- 아이콘으로 앱을 실행하고 이동, 회전, 즉시 낙하, 일시정지를 확인한다.
- 설정과 점수를 저장한 뒤 재실행해 유지되는지 확인한다.
- P2P 대전은 같은 네트워크의 두 기기에서 별도로 연결해 본다.

확인한 장비와 결과는 [이슈 #19](https://github.com/dark-ran/tetris-team-project/issues/19)에 기록한다. 배포 파일의 확인값과 기존 검사 결과는 [최종 평가 검증](final-evaluation.md)에 있다.
