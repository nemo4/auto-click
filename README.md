# 자동 클릭

정해 둔 위치를 정해 둔 간격으로 누르는 개인용 안드로이드 앱입니다. 루팅 없이 접근성 서비스로 동작합니다. Android 8.0(API 26) 이상을 지원합니다.

- 탭, 길게 누르기, 스와이프, 대기를 순서대로 실행하고 횟수·시간·무한으로 반복
- 화면 위 컨트롤러에서 번호 마커를 끌어 위치 지정
- **녹화**: 직접 누른 탭·길게 누르기·스와이프와 그 사이 시간을 단계로 기록하고 자동 저장
- 스크립트 저장, 복제, 삭제
- 실행 중 누르는 위치를 주황색 원으로 표시
- 정지: 정지 버튼, 볼륨 키, 화면 꺼짐, 대상 앱 이탈, 화면 회전, 최대 실행 시간(기본 30분)

앱을 켤 때 GitHub Releases에서 새 버전을 확인합니다. 인터넷은 이때와 새 버전을 받을 때만 씁니다. 저장소가 공개 상태여야 동작합니다.

화면 인식은 이 버전에 없습니다.

## 설치 (휴대폰)

1. 휴대폰 브라우저로 아래 주소를 열어 APK를 받습니다. (항상 최신 버전)
   - https://github.com/nemo4/auto-click/releases/latest/download/nemo-auto-click.apk
2. 처음 한 번은 "출처를 알 수 없는 앱 설치"를 허용합니다.
3. 앱 안내에 따라 접근성 서비스를 켭니다.
4. 새 버전이 나오면 앱 첫 화면에 안내가 뜹니다. **업데이트**를 누르면 받고, **설치**를 누르면 덮어 설치합니다. (처음 한 번은 설치 허용을 켜야 함, 스크립트와 설정은 유지)

## 쓰는 법

1. 새 스크립트를 만들고 **컨트롤러 열기**를 누릅니다.
2. 누를 앱으로 이동해 **추가**를 누르고, 마커 가운데 점을 원하는 위치에 맞춥니다.
3. **저장** 후 **시작**을 누릅니다. 멈출 때는 **정지**나 볼륨 키를 누릅니다.

**녹화**를 누르면 빨간 테두리가 생기고, 그때부터 누른 동작이 기존 단계 뒤에 추가됩니다. **녹화 끝**이나 볼륨 키를 누르면 저장됩니다.

- 손을 뗀 뒤 같은 동작을 아래 앱에 대신 보내므로 반응이 조금 늦습니다. 화면이 반응한 뒤 다음을 눌러야 빠지지 않습니다.
- 스와이프는 시작점과 끝점을 잇는 직선으로 기록됩니다. 두 손가락 동작은 기록되지 않습니다.

스크립트는 만든 화면 방향(가로·세로)에서만 실행됩니다. 다른 방향에서 **녹화**나 **추가**를 누르면 기존 것은 그대로 두고 그 방향용 스크립트를 새로 만듭니다.

스와이프, 길게 누르기, 대기는 편집 화면에서 직접 넣을 수도 있습니다. 위치 오차와 간격은 **터치 테스트** 화면에서 잴 수 있습니다.

## 구조

```text
app/src/main/java/io/github/nemo4/autoclick/
├── App.kt                    # 앱 전체에서 쓰는 저장소·설정
├── Settings.kt               # 안전 설정 (최소 간격, 최대 실행 시간)
├── Screen.kt                 # 화면 크기, 비율 좌표 ↔ 픽셀 변환
├── Script.kt                 # 스크립트 모델 (@SerialName은 저장 형식이라 바꾸지 말 것)
├── ScriptStore.kt            # 스크립트 저장 (이 기기, 스크립트마다 JSON 파일 하나)
├── ScriptEngine.kt           # 단계를 순서대로 실행하고 반복
├── ScriptRunner.kt           # 시작·정지와 정지 사유
├── ClickService.kt           # 접근성 서비스 (볼륨 키, 화면 꺼짐, 대상 앱 이탈 감지)
├── ServiceGestureExecutor.kt # 실제 터치 보내기
├── OverlayController.kt      # 화면 위 컨트롤러
├── MarkerView.kt             # 위치 마커
├── RecordView.kt             # 녹화 중 손가락 터치 받기
├── StepRecorder.kt           # 받은 터치를 단계와 대기 시간으로 바꾸기
├── TouchIndicatorView.kt     # 실행 중 누르는 위치 표시
├── MainActivity.kt           # 앱 화면의 시작점과 화면 이동 (Compose)
├── OnboardingScreens.kt      # 권한 안내 화면
├── ScriptListScreen.kt       # 스크립트 목록, 안전 설정 화면
├── EditScreen.kt             # 편집 화면
├── TouchTestScreen.kt        # 터치 테스트 화면
├── UpdateChecker.kt          # 앱 안 업데이트 (최신 릴리스 확인 → APK 받기 → 설치 화면)
├── UpdateCard.kt             # 새 버전 안내
└── Common.kt                 # 화면 공통 부품
app/src/test/                 # 단위 테스트 (실행 엔진, 저장, 버전 비교)
app/src/androidTest/          # 기기 테스트 (에뮬레이터에서 실제 터치와 정지)
.github/workflows/build.yml   # 검사 → APK 빌드 → Releases 업로드
```

## 빌드 (PC에 안드로이드 SDK 없이)

- `main`에 푸시하면 GitHub Actions가 단위 테스트, 린트, 기기 테스트(Android 8.0·11·16)를 돌리고, 모두 통과하면 APK를 Releases에 `v1.0.<실행 번호>`로 올립니다. 버전 번호(versionCode)도 실행 번호를 씁니다.
- 서명 키는 저장소 비밀값 `AUTOCLICK_KEYSTORE_B64`(PKCS12 파일을 base64로), `AUTOCLICK_KEYSTORE_PASSWORD`에 넣습니다. 키 별칭은 `autoclick`입니다.
- **서명 키 원본 파일은 PC에 따로 보관합니다. 잃어버리면 새 키로 만든 앱은 덮어 설치가 안 되어 앱을 지우고 다시 설치해야 합니다.**

## 기술

Kotlin, Jetpack Compose, AccessibilityService, minSdk 26(Android 8.0), targetSdk 36
