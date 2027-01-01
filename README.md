# 📱 RESCENE — 리센느 팬 아카이브 전용 Android 앱

`https://ji1313.pythonanywhere.com/` (RESCENE · PULSE 리센느 팬 아카이브)를 전용 앱처럼 열어 주는 안드로이드 WebView 앱입니다. 브라우저 주소창 없이 사이트가 화면을 꽉 채우고, 사이트의 라이트/다크 테마에 맞춰 상태바 색까지 자동으로 바뀝니다.

- **패키지명**: `com.yejun.rescene`
- **버전**: `versionCode 8` · `versionName "1.2.3"`
- **앱 이름 / 아이콘**: `RESCENE` · 커스텀 날개 로고 (어댑티브 아이콘 포함)
- **최소 사양**: Android 7.0 (API 24) 이상 · `compileSdk / targetSdk 34`
- **외부 라이브러리 없음**: 순수 Android framework (WebView, MediaSession, Notification, AlarmManager, JobScheduler, DownloadManager, HttpURLConnection)

## ✨ 주요 기능

| 기능 | 설명 |
| --- | --- |
| **홈 화면 일정 위젯 (v1.2.0)** | 홈 화면에 추가하는 카드형(4×3, 리사이즈 가능) RESCENE 일정 위젯. 다크·보라/골드 테마에 `RESCENE` 헤더·오늘 날짜·새로고침(↻) 버튼을 갖췄고, **오늘(KST) 일정**을 맨 위 `오늘` 배지로 강조한 뒤 **다가오는 일정 3건**을 `D-N · MM/DD(요일) · 제목`으로 보여줍니다. 데이터는 홈페이지의 `FIXED_EVENTS`/`RECURRING_EVENTS`와 `/api/load`의 `config.custom_events`를 합쳐 사이트 달력과 같은 순서로 계산하며, 30분마다 자동 갱신 + 앱을 열 때/돌아올 때도 갱신합니다. `SharedPreferences`에 마지막 일정을 캐시해 **오프라인에서도 저장된 일정**을 보여 줍니다. **v1.2.3**: 헤더의 작은 `오프라인` 태그는 **기기 자체가 정말 네트워크에 연결돼 있지 않을 때만**(`ConnectivityManager`의 `NET_CAPABILITY_INTERNET`, `VALIDATED` 불요) 표시합니다 — 온라인인데 요청이 실패(타임아웃·서버 오류·백그라운드 데이터 제한)한 경우는 오프라인으로 표시하지 않고 저장된 일정과 `HH:mm 기준` 시각만 유지하며, 빠른 실패는 1회 즉시 재시도합니다. 네트워크가 다시 잡히면(`ConnectivityManager` PendingIntent 콜백, API 26+ / API 24~25는 `CONNECTIVITY_CHANGE`) 30분을 기다리지 않고 자동 새로고침되고, 앱을 온라인으로 열어 페이지가 뜨면 남아 있던 오프라인 표시가 즉시 지워집니다. 위젯 본문을 탭하면 앱이 열리며 **일정(달력) 탭**으로 이동합니다. |
| **오프라인 모드 (v1.2.2 근본 해결)** | 서버가 홈페이지를 `Cache-Control: no-store`로 보내 WebView 캐시에는 페이지가 남지 않습니다. 그래서 온라인으로 페이지를 불러오면 앱이 그 HTML을 내부 저장소 `filesDir/offline_page.html`에 직접 저장(`OfflinePageStore`, 10분 지나면 다시 받음)해 두고, 오프라인 시작·로드 실패 시 **`webView.loadDataWithBaseURL(저장된 사이트 URL, HTML, "text/html", "UTF-8", 같은 URL)`로 직접 주입**합니다(네트워크 요청 0회 → `ERR_INTERNET_DISCONNECTED` 원천 차단, 실제 origin·localStorage·상대경로·뒤로가기 유지). 실패한 로드는 WebView를 즉시 숨기고, `onPageStarted`(chrome-error:// 가드) + `onPageFinished`(URL·제목·`document.body.innerText`의 `ERR_`/`웹페이지를 사용할 수 없음` 검사) 이중 가드로 Chromium 오류 화면은 단 1프레임도 보이지 않습니다. 스냅샷이 없으면 **다크·보라 테마 오프라인 일정 화면**(`SharedPreferences` 캐시, 첫 설치라면 `assets/offline_schedule.txt`)을 바로 보여 줍니다. 상단 **`📡 오프라인 상태 · 저장된 화면을 표시 중` + `↻ 다시 연결` 네이티브 배너**와 오프라인 일정 화면 하단에 설치된 앱 버전(`v1.2.3`)이 작게 표시됩니다. 다시 연결되면 배너가 자동으로 사라지며 최신 페이지로 자동 새로고침됩니다. |
| **전용 앱 화면** | WebView가 화면 전체를 채우고 상단 주소창·툴바가 없습니다. 사이트 헤더의 🌙/☀️ 테마 전환을 감지해 상태바·내비게이션 바 색과 아이콘 밝기를 즉시 맞춥니다. |
| **부드러운 시작 화면** | 날개 로고 스플래시가 뜬 뒤 첫 화면이 준비되면 자연스럽게 사라집니다. |
| **WebView 설정** | JavaScript · DOM Storage · Database · 쿠키/세션 영구 유지(`CookieManager.setAcceptCookie`, `flush()`), `mediaPlaybackRequiresUserGesture=false`(배경음악 `bgm.mp3` 재생), `MIXED_CONTENT_NEVER_ALLOW`(사이트·아케이드 전수 확인 결과 `http://` 리소스 0건), 파일 업로드(`onShowFileChooser`, 다중 선택 지원). |
| **당겨서 새로고침** | 페이지가 맨 위일 때만 아래로 당겨 새로고침(64dp 이상) — 사이트 스크롤과 충돌하지 않습니다. 새로고침이 실패해 오류 화면으로 가면 인디케이터가 즉시 사라집니다(v1.1.0 버그 수정). |
| **뒤로가기** | WebView 히스토리가 있으면 뒤로, 루트에서는 두 번 눌러 종료(토스트 안내). |
| **외부 링크** | `ji1313.pythonanywhere.com` 내부 링크(`/arcade/` 포함)는 앱 안에서, 유튜브·X·인스타·애플뮤직 등 외부 사이트는 시스템 브라우저/앱(`ACTION_VIEW`)으로 엽니다. `intent://` 딥링크와 `market://` 폴백 지원. |
| **갤러리 사진 저장 (v1.1.0)** | WebView `DownloadListener`가 사진 갤러리의 `<a download>` "저장" 링크(`https:`·`data:`·`blob:`)를 실제로 저장합니다. Android 10+는 `MediaStore`의 `Pictures/RESCENE`에 권한 없이 저장(`"갤러리에 저장됐어요!"`), Android 7~9는 저장 권한이 있으면 `Pictures/RESCENE`+미디어 스캔, 없으면 앱 전용 사진 폴더에 안전하게 저장합니다. APK·문서 등 다른 파일은 기존처럼 외부 브라우저로 넘깁니다. |
| **JS 다이얼로그** | 사이트의 `alert` / `confirm` / `prompt`(신고 사유, 점검 모드 등)를 네이티브 다이얼로그로 띄워 정상 동작합니다. 사이트·기기 다크모드에서는 다크 스타일(`DialogThemeDark`)로 표시합니다. |
| **오프라인 안내** | 네트워크 오류·SSL 오류 시 한국어 안내 + `다시 시도` 버튼 화면. 사이트의 자체 점검(503) 화면은 가리지 않습니다. |
| **렌더러 크래시 복구 (v1.1.0)** | `onRenderProcessGone`에서 죽은 WebView를 `destroy()`하고 같은 자리에 새 WebView를 만들어 마지막 주소를 다시 불러옵니다. |
| **HTML5 전체화면** | 아케이드 게임·영상의 전체화면 요청을 가로 몰입 모드로 처리합니다. |
| **알림 — 오늘의 일정** | 매일 오전 8:30(KST, `setInexactRepeating`, 정확한 알람 권한 불필요) 홈페이지 HTML의 `FIXED_EVENTS`·`RECURRING_EVENTS`를 파싱해 오늘 일정이 있으면 알림: `📅 오늘의 리센느 일정` · `2건 · 20:50 2026 MBC 방송연예대상 외 1건`. 일정 없는 날은 조용히 스킵, 하루 1회만 발송. |
| **알림 — 새 공지 · 새 일정** | 약 6시간 간격 `JobScheduler`(네트워크 연결 시)가 일정 스냅샷과 공개 `/api/load` 공지 ID를 비교해 새 항목이 생겼을 때만 알림. 첫 실행은 기준점만 저장해 기존 데이터로 스팸 알림 없음. 오프라인이면 조용히 건너뛰고 마지막 성공 확인 시각을 유지하며, 시도 시각·결과(`ok`/`offline`/`error`)를 안전하게 기록합니다. 부팅 후 `BootReceiver`가 재등록. |
| **알림 채널** | `rescene_schedule`(오늘의 일정 알림) · `rescene_updates`(새 공지 · 새 일정 소식) · `rescene_playback`(백그라운드 재생), Android 13+ 첫 실행 시 알림 권한 요청. 알림을 탭하면 앱이 열리며 사이트로 이동. |
| **미니 벨 버튼** | 화면 오른쪽 가장자리의 반투명 벨 핸들(세로 드래그 가능, 위치 저장). 탭하면 가벼운 햅틱과 함께 **알림 설정** 다이얼로그: 오늘 일정 알림 ON/OFF, 새 소식 알림 ON/OFF, **🎧 백그라운드 재생 ON/OFF**, 권한 상태, `🔔 테스트 알림`, `🔄 업데이트 확인`, 다음 알림·마지막 확인 시각 표시. |
| **백그라운드 재생 + MediaSession (v1.1.0)** | 화면을 꺼도 배경음악(`bgm.mp3`)·트랙 미리듣기가 끊기지 않고 계속 재생됩니다. `PlaybackService`(Foreground Service, `foregroundServiceType="mediaPlayback"`, `PARTIAL_WAKE_LOCK`)가 **네이티브 `MediaSession`**을 게시합니다 — 곡 제목·부제·길이·앨범아트 Bitmap(페이지가 알려 준 커버 URL을 비동기로 받아 300px로 줄여 적용, 없으면 날개 로고)·`PlaybackState`(재생/일시정지·위치·속도 + `ACTION_PLAY/PAUSE/PLAY_PAUSE/STOP/SEEK_TO`) → 잠금화면·빠른 설정 미디어 플레이어의 **앨범아트·진행바·시크 슬라이더**가 동작합니다. 알림은 `Notification.MediaStyle().setMediaSession(token)`으로 연결되며 `곡 제목 · 일시정지/재생 · 앱 열기 · 종료` 버튼은 그대로입니다. 페이지 JS 관찰자가 `currentTime`·`duration`·`art`까지 `ResceneAudio` 브리지로 전달(3.5초 백업 폴링 유지·이벤트 기반·중복 전송 방지)하고, 알림/잠금화면 조작은 `window.__rescenePlayback.pause()/resume()/stop()/seek(초)`로 전달됩니다. 전화·다른 앱 재생 시 자동 일시정지/재개. ※ 유튜브 임베드 영상은 유튜브 정책상 백그라운드 재생이 제한될 수 있습니다. |
| **성능 최적화 (v1.0.2 유지)** | WebView를 GPU 하드웨어 레이어(`LAYER_TYPE_HARDWARE`)로 합성하고, 렌더러 우선순위를 `RENDERER_PRIORITY_IMPORTANT`(Android 8.0+)로 유지하며, 오프스크린 프리래스터(`setOffscreenPreRaster(true)`, Android 6.0+)를 켜 스크롤 끊김을 줄였습니다. JS 오디오 관찰자의 백업 폴링은 3.5초이며 페이지가 숨겨져 있고 재생 중이 아닐 때는 생략합니다. |
| **앱 내 업데이트 다운로드·설치 (v1.1.0)** | 앱 시작 2.5초 뒤 GitHub Releases(`bna05091-cell/rescene-app`) 최신 릴리스를 조용히 확인. 새 버전이면 `✨ 새 버전이 나왔어요! (v1.1.0)` 팝업(`나중에` / `업데이트`). `업데이트`를 누르면 `DownloadManager`가 앱 전용 `Download/` 폴더에 APK를 받고, 완료 시 `ApkFileProvider`(`res/xml/file_paths.xml`의 `Download/`만 노출, `content://com.yejun.rescene.fileprovider/download/...` + `FLAG_GRANT_READ_URI_PERMISSION`)로 시스템 설치 화면을 자동 호출합니다. "출처를 알 수 없는 앱 설치"가 꺼져 있으면 설정으로 안내하고 돌아오면 자동으로 설치 화면이 열립니다. 실패·예외 시 브라우저 `ACTION_VIEW` 폴백. `HttpFetcher`는 `Accept-Encoding: gzip`으로 홈을 540KB → 약 120KB로 받고 UA는 `RESCENE-App/1.1.0`, 기본 타임아웃 10초입니다. |
| **보안·UX 디테일 (v1.1.0)** | `android:allowBackup="false"`(쿠키·관리자 세션 백업 차단), `MIXED_CONTENT_NEVER_ALLOW`, `onDestroy`에서 **`isFinishing()`일 때만** `PlaybackService.release()`(구성 변경 시 재생 유지), 다크모드 다이얼로그, 미니 벨·주요 버튼 가벼운 햅틱 피드백. |

## 📲 설치 방법

1. `RESCENE-App-v1.2.3.apk`를 폰으로 다운로드합니다.
2. 파일을 탭 → **출처를 알 수 없는 앱 허용** → **설치**.
3. 홈 화면의 **RESCENE** 아이콘을 엽니다.
4. 첫 실행 때 뜨는 알림 권한을 허용하면 매일 아침 일정 알림과 새 소식 알림을 받을 수 있습니다.
5. 오른쪽 가장자리 벨 아이콘을 탭해 `🔔 테스트 알림`으로 알림을 바로 확인해 볼 수 있습니다.

## 🧪 테스트

```bash
# 순수 Java 로직 JVM 단위 테스트 (FIXED_EVENTS 파싱·스냅샷·공지 diff·버전 비교·gzip 해제·PlaybackLogic)
./jvm-tests/run-tests.sh

# APK 빌드 (로컬 툴체인 예시)
JAVA_HOME=/workspace/.tmp/toolchain/jdk-17.0.21.1+2 \
ANDROID_HOME=/workspace/.tmp/toolchain/android-sdk \
GRADLE_USER_HOME=/workspace/.tmp/gradle-home \
/workspace/.tmp/toolchain/gradle-8.7/bin/gradle --no-daemon --offline assembleDebug
```

- `ReleaseLogic.java` — `isNewerVersion(current, latest)` semver 숫자 비교, `parseLatestRelease(json)` 파싱
- `WidgetData.java` — v1.2.0 위젯 데이터(오늘·다가오는 일정 계산, `custom_events` 병합, 스냅샷 인코딩/디코딩, D-day·날짜 포맷, 오프라인 폴백 모델)
- `PlaybackLogic.java` — v1.1.0 MediaSession 헬퍼(위치 보정·속도·시크 명령 왕복·메타데이터/상태 중복 방지 키)
- `OfflineLogic.java` — v1.2.1 오프라인 스냅샷 규칙(캐시 가능한 페이지 URL 판별, HTML 문서 검사, 10분 갱신 규칙, 스냅샷 1회 재시도 조건, 배너 표시 규칙) + v1.2.2 Chromium 오류 페이지 판별(`isChromiumErrorUrl`·`isChromiumErrorTitle`·`looksLikeChromiumErrorBody`)
- `OfflinePageStore.java` — v1.2.1 `filesDir/offline_page.html` 원자적 저장·읽기(임시 파일 → rename, 크기 가드 2KB~4MB)
- `HttpFetcher.java` — v1.1.0 gzip 해제(`maybeGunzip`)·`readAll`·`getBytes`, v1.2.1 Cookie 헤더 오버로드·UA `RESCENE-App/1.2.3`, 10초 타임아웃
- `WidgetLogic.java` — v1.2.3 위젯 온라인/오프라인 판정 규칙(요청 실패 vs 진짜 오프라인 구분, 오프라인 태그 표시 조건, 빠른 실패 1회 재시도, 앱 리줌·네트워크 복구 시 재시도 주기, ↻ 토스트 문구)
- `PlaybackService.java` — v1.0.1 백그라운드 재생 Foreground Service + v1.1.0 네이티브 `MediaSession`(MediaMetadata·PlaybackState·콜백)
- `UpdateChecker.java` / `ApkFileProvider.java` — v1.1.0 `DownloadManager` 앱 내 APK 다운로드 + `content://` 설치 화면 호출, 브라우저 폴백
- `MainActivity.java` — v1.0.2 성능 최적화 유지 + v1.1.0 `DownloadListener`(사진 저장)·렌더러 크래시 복구·다크 다이얼로그·햅틱·`MediaSession` 시크 연결
- `ResceneData.java` — `FIXED_EVENTS` / `RECURRING_EVENTS` 추출, 오늘 일정, 스냅샷 해시·diff, `/api/load` 공지 diff, 알림 문구 포맷
- `MiniJson.java` — 의존성 없는 초소형 JSON 파서
- `tools/generate_icons.py` — 날개 로고에서 런처·어댑티브·상태바 아이콘 생성

## 🏗️ 빌드 구성

- AGP `8.5.2` / Gradle `8.7` / JDK 17 / `compileSdk 34` · `minSdk 24` · `targetSdk 34`
- debug 서명 APK (`assembleDebug`), v2 서명
- GitHub Actions로 빌드하려면 저장소 루트의 `github-actions-build-apk.yml` 본문을 `.github/workflows/build-apk.yml`로 옮겨 주세요.
