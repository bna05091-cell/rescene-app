# 📱 RESCENE — 리센느 팬 아카이브 전용 Android 앱

`https://ji1313.pythonanywhere.com/` (RESCENE · PULSE 리센느 팬 아카이브)를 전용 앱처럼 열어 주는 안드로이드 WebView 앱입니다. 브라우저 주소창 없이 사이트가 화면을 꽉 채우고, 사이트의 라이트/다크 테마에 맞춰 상태바 색까지 자동으로 바뀝니다.

- **패키지명**: `com.yejun.rescene`
- **버전**: `versionCode 3` · `versionName "1.0.2"`
- **앱 이름 / 아이콘**: `RESCENE` · 커스텀 날개 로고 (어댑티브 아이콘 포함)
- **최소 사양**: Android 7.0 (API 24) 이상 · `compileSdk / targetSdk 34`
- **외부 라이브러리 없음**: 순수 Android framework (WebView, Notification, AlarmManager, JobScheduler, HttpURLConnection)

## ✨ 주요 기능

| 기능 | 설명 |
| --- | --- |
| **전용 앱 화면** | WebView가 화면 전체를 채우고 상단 주소창·툴바가 없습니다. 사이트 헤더의 🌙/☀️ 테마 전환을 감지해 상태바·내비게이션 바 색과 아이콘 밝기를 즉시 맞춥니다. |
| **부드러운 시작 화면** | 날개 로고 스플래시가 뜬 뒤 첫 화면이 준비되면 자연스럽게 사라집니다. |
| **WebView 설정** | JavaScript · DOM Storage · Database · 쿠키/세션 영구 유지(`CookieManager.setAcceptCookie`, `flush()`), `mediaPlaybackRequiresUserGesture=false`(배경음악 `bgm.mp3` 재생), `MIXED_CONTENT_COMPATIBILITY_MODE`, 파일 업로드(`onShowFileChooser`, 다중 선택 지원). |
| **당겨서 새로고침** | 페이지가 맨 위일 때만 아래로 당겨 새로고침(64dp 이상) — 사이트 스크롤과 충돌하지 않습니다. |
| **뒤로가기** | WebView 히스토리가 있으면 뒤로, 루트에서는 두 번 눌러 종료(토스트 안내). |
| **외부 링크** | `ji1313.pythonanywhere.com` 내부 링크(`/arcade/` 포함)는 앱 안에서, 유튜브·X·인스타·애플뮤직 등 외부 사이트는 시스템 브라우저/앱(`ACTION_VIEW`)으로 엽니다. `intent://` 딥링크와 `market://` 폴백 지원. |
| **JS 다이얼로그** | 사이트의 `alert` / `confirm` / `prompt`(신고 사유, 점검 모드 등)를 네이티브 다이얼로그로 띄워 정상 동작합니다. |
| **오프라인 안내** | 네트워크 오류·SSL 오류 시 한국어 안내 + `다시 시도` 버튼 화면. 사이트의 자체 점검(503) 화면은 가리지 않습니다. |
| **HTML5 전체화면** | 아케이드 게임·영상의 전체화면 요청을 가로 몰입 모드로 처리합니다. |
| **알림 — 오늘의 일정** | 매일 오전 8:30(KST, `setInexactRepeating`, 정확한 알람 권한 불필요) 홈페이지 HTML의 `FIXED_EVENTS`·`RECURRING_EVENTS`를 파싱해 오늘 일정이 있으면 알림: `📅 오늘의 리센느 일정` · `2건 · 20:50 2026 MBC 방송연예대상 외 1건`. 일정 없는 날은 조용히 스킵, 하루 1회만 발송. |
| **알림 — 새 공지 · 새 일정** | 약 6시간 간격 `JobScheduler`(네트워크 연결 시)가 일정 스냅샷과 공개 `/api/load` 공지 ID를 비교해 새 항목이 생겼을 때만 알림. 첫 실행은 기준점만 저장해 기존 데이터로 스팸 알림 없음. 부팅 후 `BootReceiver`가 재등록. |
| **알림 채널** | `rescene_schedule`(오늘의 일정 알림) · `rescene_updates`(새 공지 · 새 일정 소식), Android 13+ 첫 실행 시 알림 권한 요청. 알림을 탭하면 앱이 열리며 사이트로 이동. |
| **미니 벨 버튼** | 화면 오른쪽 가장자리의 반투명 벨 핸들(세로 드래그 가능, 위치 저장). 탭하면 **알림 설정** 다이얼로그: 오늘 일정 알림 ON/OFF, 새 소식 알림 ON/OFF, **🎧 백그라운드 재생 ON/OFF**, 권한 상태, `🔔 테스트 알림`, `🔄 업데이트 확인`, 다음 알림·마지막 확인 시각 표시. |
| **백그라운드 재생 (v1.0.1)** | 화면을 꺼도 배경음악(`bgm.mp3`)·트랙 미리듣기가 끊기지 않고 계속 재생됩니다. 재생 중에는 Foreground Service(`PlaybackService`, `foregroundServiceType="mediaPlayback"`) + `PARTIAL_WAKE_LOCK`이 유지되고, 소리·진동 없는 상단바 알림(`rescene_playback`, 중요도 LOW)에 **곡 제목 · 일시정지/재생 · 앱 열기 · 종료** 버튼이 표시됩니다. 페이지에 주입한 경량 JS 관찰자가 `<audio>` 상태를 `ResceneAudio` 브리지로 전달하고, 알림 버튼은 `window.__rescenePlayback.pause()/resume()/stop()`으로 사이트 오디오를 제어합니다. 전화·다른 앱 재생 시에는 자동 일시정지/재개(WebView 자체 오디오 포커스 처리 + 알림 ▶ 시 포커스 회수). ※ 유튜브 임베드 영상은 유튜브 정책상 백그라운드 재생이 제한될 수 있습니다. |
| **성능 최적화 (v1.0.2)** | WebView를 GPU 하드웨어 레이어(`LAYER_TYPE_HARDWARE`)로 합성하고, 렌더러 우선순위를 `RENDERER_PRIORITY_IMPORTANT`(Android 8.0+)로 유지하며, 오프스크린 프리래스터(`setOffscreenPreRaster(true)`, Android 6.0+)를 켜 스크롤 끊김을 줄였습니다. 주입된 JS 오디오 관찰자의 백업 폴링은 1초 → 3.5초로 완화(페이지가 숨겨져 있고 재생 중이 아닐 때는 생략)했고, 재생 감지는 기존 이벤트 기반이 담당합니다. UI·기능·알림·백그라운드 재생은 v1.0.1과 동일합니다. |
| **업데이트 확인 팝업** | 앱 시작 2.5초 뒤 GitHub Releases(`bna05091-cell/rescene-app`) 최신 릴리스를 조용히 확인. 새 버전이면 `✨ 새 버전이 나왔어요! (v1.0.2)` 팝업(변경 내역 400자 + `나중에` / `업데이트`). `나중에`를 누른 버전은 건너뛰고, 저장소가 없거나 오프라인이면 조용히 무시. `업데이트`는 APK 다운로드 URL을 시스템 브라우저로 엽니다. |

## 📲 설치 방법

1. `RESCENE-App-v1.0.2.apk`를 폰으로 다운로드합니다.
2. 파일을 탭 → **출처를 알 수 없는 앱 허용** → **설치**.
3. 홈 화면의 **RESCENE** 아이콘을 엽니다.
4. 첫 실행 때 뜨는 알림 권한을 허용하면 매일 아침 일정 알림과 새 소식 알림을 받을 수 있습니다.
5. 오른쪽 가장자리 벨 아이콘을 탭해 `🔔 테스트 알림`으로 알림을 바로 확인해 볼 수 있습니다.

## 🧪 테스트

```bash
# 순수 Java 로직 JVM 단위 테스트 (FIXED_EVENTS 파싱·스냅샷·공지 diff·버전 비교)
./jvm-tests/run-tests.sh

# APK 빌드 (로컬 툴체인 예시)
JAVA_HOME=/workspace/.tmp/toolchain/jdk-17.0.21.1+2 \
ANDROID_HOME=/workspace/.tmp/toolchain/android-sdk \
GRADLE_USER_HOME=/workspace/.tmp/gradle-home \
/workspace/.tmp/toolchain/gradle-8.7/bin/gradle --no-daemon --offline assembleDebug
```

- `ReleaseLogic.java` — `isNewerVersion(current, latest)` semver 숫자 비교, `parseLatestRelease(json)` 파싱
- `PlaybackService.java` — v1.0.1 백그라운드 재생 Foreground Service(미디어 알림, `PARTIAL_WAKE_LOCK`, 가드된 `AudioFocusRequest`)
- `MainActivity.java` — v1.0.2 성능 최적화(하드웨어 레이어·렌더러 우선순위·프리래스터·3.5초 저부하 폴링)
- `ResceneData.java` — `FIXED_EVENTS` / `RECURRING_EVENTS` 추출, 오늘 일정, 스냅샷 해시·diff, `/api/load` 공지 diff, 알림 문구 포맷
- `MiniJson.java` — 의존성 없는 초소형 JSON 파서
- `tools/generate_icons.py` — 날개 로고에서 런처·어댑티브·상태바 아이콘 생성

## 🏗️ 빌드 구성

- AGP `8.5.2` / Gradle `8.7` / JDK 17 / `compileSdk 34` · `minSdk 24` · `targetSdk 34`
- debug 서명 APK (`assembleDebug`), v2 서명
- GitHub Actions로 빌드하려면 저장소 루트의 `github-actions-build-apk.yml` 본문을 `.github/workflows/build-apk.yml`로 옮겨 주세요.
