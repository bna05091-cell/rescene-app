# RESCENE App v1.2.2 (Android APK — 오프라인 오류 근본 해결 · loadDataWithBaseURL)

리센느 팬 아카이브(`https://ji1313.pythonanywhere.com/`) 전용 안드로이드 앱입니다.
**v1.2.1에서도 오프라인일 때 안드로이드 기본 오류 화면(`웹페이지를 사용할 수 없음` / `net::ERR_INTERNET_DISCONNECTED`)이 다시 뜨던 문제를 근본적으로 고친 버전**입니다.
기존 기능(위젯·오늘 일정 알림·새 소식 알림·백그라운드 재생·MediaSession·갤러리 저장·앱 내 업데이트 팝업)은 그대로입니다.

## 다운로드
- `RESCENE-App-v1.2.2.apk` (debug 서명 — Android 7.0+ / minSdk 24 · **versionCode 7** · versionName `1.2.2`)
- v1.1.0·v1.2.0·v1.2.1과 **같은 서명 키**입니다 → 기존 앱 위에 덮어쓰기 업데이트(삭제 불필요).
- SHA-256: `f1406db4ea9d47305a41aed2be9f3cd22e3faeae1f2d149bd0840947298a77ba` (469,461 bytes)

## 🐞 v1.2.1에서도 뚫린 이유
1. **타이밍 버그**: `onReceivedError` → 스냅샷 재시도 후 Chromium이 오류 페이지(`chrome-error://chromewebdata`)를 그리며 `onPageStarted`를 다시 호출하면 `mainFrameFailed`가 `false`로 리셋되고, 이어지는 `onPageFinished`에서 `isInternalUrl(url)`이 통과해 **WebView가 다시 보이고 `offlineEvidence`까지 `false`로 꺼져 배너가 사라졌습니다**.
2. **`shouldInterceptRequest` 의존**: 일부 WebView 버전·타이밍에서 메인 프레임 인터셉트가 실패하면 다시 네트워크 경로로 떨어져 같은 오류 페이지가 나왔습니다.

## ✅ v1.2.2 변경 사항
- **`loadDataWithBaseURL` 직접 주입**: 저장된 HTML(`filesDir/offline_page.html`)을 `webView.loadDataWithBaseURL(savedUrl, html, "text/html", "UTF-8", savedUrl)`로 바로 넣습니다. **네트워크 요청 0회** → `ERR_INTERNET_DISCONNECTED` 원천 차단. `baseUrl`·`historyUrl`이 실제 사이트 주소라 origin·localStorage·상대경로·뒤로가기가 그대로 동작합니다. `shouldInterceptRequest` 오버라이드 삭제.
- **오류 페이지 이중 차단 가드**:
  - `onPageStarted`: `chrome-error://` URL·오프라인 스냅샷 로드·오프라인 폴백 화면 표시 중에는 `mainFrameFailed`를 리셋하지 않음(온라인 재시도는 `loadUrl` 직전에 직접 초기화).
  - `onPageFinished`: ① URL이 `chrome-error://`/`chrome://chromewebdata`, ② `view.getTitle()`이 `웹페이지를 사용할 수 없음`/`Webpage not available`/`This site can't be reached`, ③ JS 평가로 `document.body.innerText`(4,000자 이하)에 `ERR_`/`웹페이지를 사용할 수 없음`이 보이면 **절대 `View.VISIBLE` 하지 않고** 즉시 WebView를 숨기고 `showOfflineFallback()` + 배너 ON. 스냅샷 로드는 `lastLoadFromSnapshot`으로 명확히 구분하며, 오류 페이지가 아님이 확인된 뒤에만 WebView를 보여 줍니다.
  - 스냅샷 로컬 로드가 3.5초 안에 끝나지 않으면 오프라인 일정 화면으로 폴백(워치독).
- **버전 표시**: 오프라인 배너와 오프라인 일정 화면 하단에 설치된 앱 버전(`v1.2.2`)을 아주 작게 표시(`BuildConfig.VERSION_NAME`).
- **당겨서 새로고침**: 스냅샷/오프라인 화면 위에서 당기면 페이지를 다시 로드하지 않고 재연결을 시도.
- `ConnectivityManager`가 오프라인인 동안에는 내부 URL의 `onPageFinished`를 라이브 성공으로 처리하지 않음(배너가 실수로 꺼지지 않음).
- UA `RESCENE-App/1.2.2`(HttpFetcher) · `RESCENEApp/1.2.2`(WebView) · `versionCode 7` · `versionName "1.2.2"`
- JVM 단위 테스트 25개 추가 — **180 passed / 0 failed**

---

# RESCENE App v1.2.1 (Android APK — 오프라인 핫픽스)

리센느 팬 아카이브(`https://ji1313.pythonanywhere.com/`) 전용 안드로이드 앱입니다.
**오프라인에서 앱을 열면 안드로이드 기본 오류 화면(`웹페이지를 사용할 수 없음` / `net::ERR_INTERNET_DISCONNECTED`)이 뜨던 v1.2.0 버그를 고친 핫픽스**입니다.
기존 기능(위젯·오늘 일정 알림·새 소식 알림·백그라운드 재생·MediaSession·갤러리 저장·앱 내 업데이트 팝업)은 그대로입니다.

## 다운로드
- `RESCENE-App-v1.2.1.apk` (debug 서명 — Android 7.0+ / minSdk 24 · **versionCode 6** · versionName `1.2.1`)
- v1.1.0·v1.2.0과 **같은 서명 키**입니다 → 기존 앱 위에 덮어쓰기 업데이트(삭제 불필요).

## 🐞 v1.2.0에서 왜 그대로 떴났나
1. 사이트가 홈페이지를 `Cache-Control: no-store, no-cache, must-revalidate, max-age=0`으로 보내서 WebView의 디스크 캐시에 페이지가 **전혀 저장되지 않았습니다**. → `LOAD_CACHE_ELSE_NETWORK` 재시도는 항상 실패.
2. WebView는 자체 오류 페이지(`chrome-error://chromewebdata`)를 띄울 때도 `onPageFinished`를 호출합니다. v1.2.0은 그것을 성공으로 착각해 `hideOfflineFallback()`·`hideError()`로 오프라인 화면을 다시 숨기고 `triedCacheFallback`을 리셋(무한 재시도 루프)했으며 배너 상태까지 다시 계산해 꺼 버렸습니다.
3. 배너 표시가 `ConnectivityManager` 판단(online 여부)에만 묶여 있어, 실제 로드가 실패했어도 바로 오프라인 증거로 받아들이지 않았습니다.
4. 오프라인 시작 시 스플래시 뒤에서 배너가 가려지고, 실패 시 WebView를 숨기는 처리가 없어 Chromium 오류 화면이 한 프레임 이상 그대로 노출됐습니다.

## ✅ v1.2.1 변경 사항
- **HTML 스냅샷 직접 저장**: 온라인 로드가 성공하면 그 HTML을 앱 내부 `filesDir/offline_page.html`에 원자적으로 저장(2KB~4MB 가드, 10분 지나면 다음 로드 때 최신으로 교체, WebView 쿠키 포함 다운로드).
- **스냅샷을 실제 주소 그대로 되돌려 주기**: `shouldInterceptRequest`(메인 프레임)로 저장된 HTML을 200 `text/html`로 응답 → 진짜 `https://ji1313.pythonanywhere.com/` origin 유지(localStorage·뒤로가기·기록 정상). 서버 `no-store` 헤더와 무관.
- **오류 화면 절대 노출 금지**: 메인 프레임 `onReceivedError`가 오면 즉시 WebView를 `INVISIBLE`로 숨기고(스냅샷 로드가 끝나기 전까지 유지) 바로 배너를 켲니다. 스냅샷이 있으면 그 스냅샷으로 1회 재시도, 없으면 다크·보라 오프라인 일정 화면을 즉시 표시.
- **오프라인 시작**: `isNetworkAvailable()==false`면 네트워크 요청 자체를 하지 않고 스냅샷 → 없으면 오프라인 일정 화면을 바로 표시(스플래시 즉시 숨김).
- **`onPageFinished` 오류 페이지 오인 방지**: 실패한 내비게이션의 `onPageFinished`는 성공 처리하지 않고 오프라인 화면·배너를 유지. 캐시 재시도 루프 제거.
- **배너**: 로드 실패 자체도 오프라인 증거로 판정. `fitsSystemWindows`로 상태바 아래 항상 표시, WebView는 배너 실제 높이만큼 아래로 밀어 사이트 헤더를 가리지 않음.
- **다시 연결**: 배너/오프라인 화면 버튼·자동 복구 시 스냅샷·오프라인 화면을 유지한 채 온라인 로드 → 성공하면 배너가 사라지고 최신 페이지로 교체. 오프라인 중 당겨서 새로고침은 재연결 시도로 동작.
- SSL 인증서 오류는 기존 전용 안내 화면 유지, 서버 점검(503) 페이지는 가리지 않음.
- UA `RESCENE-App/1.2.1`(HttpFetcher) · `RESCENEApp/1.2.1`(WebView) · `versionCode 6` · `versionName "1.2.1"`
- JVM 단위 테스트 34개 추가 — **155 passed / 0 failed**

---

# RESCENE App v1.2.0 (Android APK — 홈 화면 일정 위젯 · 오프라인 모드)

리센느 팬 아카이브(`https://ji1313.pythonanywhere.com/`) 전용 안드로이드 앱입니다.
**홈 화면 일정 위젯**과 **오프라인에서도 열리는 앱**을 추가한 업데이트입니다.
기존 기능(날개 아이콘·오늘 일정 알림·새 소식 알림·백그라운드 재생·MediaSession·갤러리 저장·앱 내 업데이트 팝업)은 그대로 유지했습니다.

## 다운로드
- `RESCENE-App-v1.2.0.apk` (debug 서명 — Android 7.0+ / minSdk 24 · **versionCode 5** · versionName `1.2.0`)
- v1.1.0과 **같은 서명 키**입니다 → 기존 앱 위에 덮어쓰기 업데이트(삭제 불필요).

## 📲 홈 화면 일정 위젯 (신규)
- **카드형 4×3 위젯**(리사이즈 가능) — 다크·보라 배경 + 골드 포인트, `RESCENE` 헤더, 오늘 날짜·업데이트 시각, 우측 상단 `↻` 새로고침 버튼.
- **오늘(KST) 일정**을 `오늘` 배지로 맨 위에 강조(없으면 `오늘은 예정된 공식 일정이 없어요`) + **다가오는 일정 3건**을 `D-N · MM/DD(요일) · 제목`으로 표시.
- **데이터**: 서버 수정 없이 앱이 홈페이지(`FIXED_EVENTS`/`RECURRING_EVENTS`)와 `/api/load`의 `config.custom_events`를 읽어 사이트 달력과 같은 규칙(관리자 일정·`hidden_default` 포함)으로 계산 → `SharedPreferences`에 캐시. 홈페이지는 gzip으로 받아 약 190KB입니다.
- **자동 갱신**: `updatePeriodMillis` 30분 + 위젯 추가 시 + 앱을 열거나 포그라운드로 돌아올 때(3분 이상 지났으면).
- **탭 동작**: 위젯 본문 탭 → 앱이 열리며 일정(달력) 탭으로 이동. `↻` 탭 → 즉시 백그라운드 새로고침 후 토스트(`일정을 새로고침했어요`).
- **오프라인 표시**: 새로고침이 실패하면 기존 캐시 일정을 유지한 채 헤더 시각 옆에 작은 `오프라인` 태그를 남기고 `오프라인 상태예요 · 저장된 일정을 표시해요` 토스트를 띄웁니다. 다시 성공하면 태그가 사라집니다.
- `PendingIntent`는 모두 `FLAG_IMMUTABLE`(Android 12+ 안전), 리시버는 `exported="false"` + `android.appwidget.provider` 메타데이터로 등록.

## 📡 오프라인 모드 (신규)
- **온라인/오프라인 실시간 감지**(`ConnectivityManager.registerDefaultNetworkCallback`): 온라인이면 `LOAD_DEFAULT`, 오프라인이면 `LOAD_CACHE_ELSE_NETWORK`로 전환해 마지막으로 본 리센느 사이트가 캐시에서 바로 열립니다.
- **페이지 로드 실패 시**: 바로 에러 화면을 띄우지 않고 **캐시에서 한 번 더 시도** → 캐시도 없으면 **다크·보라 테마의 오프라인 전용 화면**으로 폴백합니다.
  - 오프라인 화면: `오프라인 모드 · 마지막 저장된 일정 표시 중` 배지, 저장된 **오늘 일정 + 다가오는 일정 3건**, 마지막 저장 시각, `다시 연결` 버튼.
  - 첫 설치 직후처럼 캐시가 비어 있어도 `assets/offline_schedule.txt`에 내장된 기본 일정 스냅샷을 보여 줍니다.
- **오프라인 배너**: 캐시로 사이트가 열렸을 때·오프라인 화면·오프라인 중 어느 화면에서든 상단에 `📡 오프라인 상태 · 저장된 화면을 표시 중` + `↻ 다시 연결` 배너가 항상 표시됩니다(사이트 헤더를 가리지 않도록 웹뷰를 아래로 밀어 줌).
- **자동 해제**: 다시 연결되면 배너가 자동으로 사라지고, 캐시/오프라인 화면으로 보고 있었다면 최신 페이지로 **자동 새로고침** + `다시 연결됐어요` 토스트. 배너의 `↻ 다시 연결`을 직접 눌러도 즉시 재연결을 시도합니다.
- SSL 인증서 오류는 기존 전용 안내 화면을 유지하고, 사이트의 자체 점검(503) 페이지도 가리지 않습니다.

## 🔧 기타
- UA: `RESCENE-App/1.2.0`(HttpFetcher) · `RESCENEApp/1.2.0`(WebView) · `versionCode 5` · `versionName "1.2.0"`
- 신규 클래스: `WidgetData`(순수 Java — 위젯·오프라인 스냅샷 로직), `WidgetUpdater`, `ScheduleWidgetProvider`
- JVM 단위 테스트: WidgetData 테스트 24개 추가 — **121 passed / 0 failed**
- 업데이트 방법: v1.1.0 앱을 열면 2.5초 뒤 `✨ 새 버전이 나왔어요! (v1.2.0)` 팝업 → `업데이트`를 누르면 앱 안에서 APK를 받아 설치 화면으로 이어집니다.

---

## 이전 버전 — v1.1.0 (전수 감사 업그레이드)

리센느 팬 아카이브(`https://ji1313.pythonanywhere.com/`) 전용 안드로이드 앱입니다.
전수 감사(`rescene-audit/AUDIT_REPORT.md`)에서 나온 앱 항목을 **전부** 적용한 업그레이드입니다.
기존 기능(날개 아이콘·오늘 일정 알림·새 소식 알림·백그라운드 재생·성능 설정·테마 동기화)은 그대로 유지했습니다.

## 다운로드
- `RESCENE-App-v1.1.0.apk` (debug 서명 — Android 7.0+ / minSdk 24 · **versionCode 4** · versionName `1.1.0`)

## 🟡 감사 지적 사항 수정
- **당겨서 새로고침 실패 시 인디케이터 고정 버그 수정** — 새로고침이 실패해 오프라인/오류 화면으로 갈 때 `showError()`가 새로고침 상태를 끄고 인디케이터(스피너·당김 말풍선)를 즉시 숨깁니다.
- **진짜 네이티브 `MediaSession`** — `PlaybackService`가 `android.media.session.MediaSession`을 만들고 곡 제목·부제·길이·**앨범아트 Bitmap**(페이지가 알려 준 커버 URL을 백그라운드에서 내려받아 300px로 줄여 적용, 로딩 전/커버 없음은 날개 로고)과 `PlaybackState`(재생/일시정지·현재 위치·속도 + `ACTION_PLAY/PAUSE/PLAY_PAUSE/STOP/SEEK_TO`)을 게시합니다.
  - 알림 `Notification.MediaStyle().setMediaSession(...)` 연결 → **잠금화면·빠른 설정 미디어 플레이어에 앨범아트·진행바·시크 슬라이더**가 표시됩니다.
  - 페이지 관찰자(`AUDIO_OBSERVER_JS`)가 `currentTime`·`duration`·`art`(커버 이미지 URL)도 함께 전달(기존 3.5초 저부하 폴링·`play/pause/ended` 이벤트 유지, `seeked`·`durationchange`·`loadedmetadata` 추가, 같은 상태는 다시 보내지 않도록 중복 방지).
  - 잠금화면 시크(`MediaSession.Callback.onSeekTo`) → `window.__rescenePlayback.seek(초)`로 페이지 오디오 위치 이동.
- **갤러리 사진 "저장" 실제 동작** — WebView에 `DownloadListener` 등록. `data:`·`blob:`·`https:` 이미지를 실제로 저장합니다.
  - Android 10(API 29)+: `MediaStore.Images.Media` (`Pictures/RESCENE`)에 **권한 없이** 저장 → `"갤러리에 저장됐어요!"`
  - Android 7.0~9(API 24~28): 저장 권한이 있으면 `Pictures/RESCENE` + 미디어 스캔, 없으면 앱 전용 사진 폴더에 안전하게 저장 + 토스트 안내.
  - `blob:` URL은 페이지 안에서 `FileReader`로 `data:`로 바꿔 `ResceneDownload` 브리지로 전달합니다.
- **`HttpFetcher` gzip 지원** — `Accept-Encoding: gzip` 요청 + `Content-Encoding: gzip`이면 `GZIPInputStream`으로 해제(홈 540KB → 약 120KB), UA `RESCENE-App/1.1.0`, 기본 타임아웃 10초로 확대.
- **앱 안에서 바로 APK 다운로드 + 설치 화면** — 업데이트 팝업의 `업데이트`를 누르면 `DownloadManager`가 앱 전용 다운로드 폴더로 APK를 받고, 완료되면 `ApkFileProvider`(파일 경로는 `res/xml/file_paths.xml`와 동일한 `Download/` 하나만 노출)의 `content://` URI + `FLAG_GRANT_READ_URI_PERMISSION`으로 시스템 설치 화면을 자동으로 엽니다. "출처를 알 수 없는 앱 설치"가 꺼져 있으면 해당 설정으로 안내하고, 돌아오면 설치 화면이 자동으로 열립니다. 다운로드·인텐트가 실패하면 기존처럼 브라우저로 여는 폴백이 동작합니다. `나중에`/`업데이트` UX는 그대로입니다.

## 🟢 안정성 · 보안 · UX
- **렌더러 크래시 복구**: `onRenderProcessGone`에서 죽은 WebView를 제거·`destroy()`한 뒤 같은 자리에 새 WebView를 만들어 마지막 주소를 다시 불러옵니다(액티비티 전체 재시작 대신).
- **재생 유지**: `onDestroy`에서 `PlaybackService.release()`를 **`isFinishing()`일 때만** 호출 — 화면 회전·구성 변경·시스템 재생성 때 노래가 끊기지 않습니다.
- **보안 강화**: `android:allowBackup="false"`(쿠키·관리자 세션 백업 차단), WebView `MIXED_CONTENT_NEVER_ALLOW`(사이트·아케이드 전수 확인 결과 `http://` 리소스 0건이라 안전).
- **다크모드 다이얼로그**: 사이트 테마가 다크이거나 기기 다크모드이면 알림 설정·업데이트·JS alert/confirm/prompt 다이얼로그가 다크 스타일(`DialogThemeDark`)로 표시되고, 설정 다이얼로그 내용(텍스트·구분선·버튼·스위치)도 어둡게 맞춰집니다.
- **가벼운 햅틱 피드백**: 미니 벨 탭(`KEYBOARD_TAP`), 다시 시도·설정 버튼(`VIRTUAL_KEY`), 설정 스위치(`KEYBOARD_TAP`).
- **백그라운드 새 소식 확인(`UpdatesJobService`)**: 네트워크가 없으면 조용히 반환하고 마지막 성공 확인 시각·스냅샷을 건드리지 않으며, 시도 시각과 결과(`ok`/`offline`/`error`)를 안전하게 기록합니다.

## 🔧 기타
- UA: `RESCENE-App/1.1.0`(HttpFetcher) · `RESCENEApp/1.1.0`(WebView) · `versionCode 4` · `versionName "1.1.0"`
- 새 테스트: `HttpFetcher` gzip 해제·`PlaybackLogic`(MediaSession 헬퍼) 단위 테스트 추가 — **96 passed / 0 failed**
- **업데이트 방법**: v1.0.2 앱을 열면 2.5초 뒤 `✨ 새 버전이 나왔어요! (v1.1.0)` 팝업이 뜨고, `업데이트`를 누르면 앱 안에서 APK를 받아 바로 설치 화면으로 이어집니다.

---

## 이전 버전 — v1.0.2 (성능 최적화)

v1.0.1에서 **"근데 약간 버벅임있어"** 피드백을 받아 **WebView GPU 가속·렌더링 최적화 + 불필요한 JS 폴링 경량화**를 적용했습니다.
화면·기능·알림·백그라운드 재생·업데이트 팝업·사이트 표시 방식 등 앱의 기본은 v1.0.1과 똑같습니다.

- **하드웨어 가속 레이어**: WebView에 `LAYER_TYPE_HARDWARE`를 명시해 GPU 합성으로 그립니다.
- **렌더러 우선순위 유지 (Android 8.0+)**: `RENDERER_PRIORITY_IMPORTANT`로 렌더러 프로세스가 백그라운드/저우선순위로 떨어지지 않게 유지합니다.
- **스크롤 프리래스터 (Android 6.0+)**: `setOffscreenPreRaster(true)`로 스크롤 시 타일 빈칸·끊김을 줄입니다.
- **JS 오디오 폴링 경량화**: 1초마다 돌던 백그라운드 폴링을 **3.5초**로 줄이고, 화면이 숨겨져 있고 재생 중이 아닐 때는 건너뜁니다.
- UA: `RESCENEApp/1.0.2` · `versionCode 3` · `versionName "1.0.2"`

---

## 이전 버전 — v1.0.1 (백그라운드 재생 추가)

v1.0.0에서 **"백그라운드 노래안나와"** 피드백을 받아 **화면을 꺼도 음악이 계속 재생**되도록 수정했습니다.

- **화면 꺼짐 · 다른 앱 전환에도 끊기지 않아요**: 사이트 배경음악(`bgm.mp3`)과 트랙 미리듣기(30초)가 앱을 나가도 계속 재생됩니다.
- **상단바 미디어 컨트롤**: 재생 중에는 소리·진동 없는 조용한 알림으로 **곡 제목 · 일시정지/재생 · 앱 열기 · 종료** 버튼이 표시됩니다.
- **전화 · 다른 앱 방해 처리**: 전화가 오거나 다른 앱이 소리를 크게 틀면 일시정지되고, 통화가 끝나면 이어서 재생됩니다.
- **잠금화면에서도 컨트롤 표시** — 알림 채널 `rescene_playback` (중요도 LOW, 무음, 배지 없음)
- **설정 토글**: 오른쪽 미니 🔔 설정 다이얼로그 → **🎧 백그라운드 재생 ON/OFF** (기본 ON)
- 내부 변경: `PlaybackService` Foreground Service(`foregroundServiceType="mediaPlayback"`) + `PARTIAL_WAKE_LOCK`, 권한 `FOREGROUND_SERVICE`·`FOREGROUND_SERVICE_MEDIA_PLAYBACK`·`WAKE_LOCK`, 페이지 경량 JS 오디오 관찰자(`ResceneAudio` 브리지), Android 14 대응 `startForeground(id, notification, FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)`, `onPause()`에서 재생 중에는 `webView.onPause()` 미호출.

---

## 이전 버전 — v1.0.0 (첫 릴리스)
- 전용 WebView 앱(주소창 없는 전체 화면, 날개 로고 스플래시, 다크/라이트 상태바 자동 동기화), 당겨서 새로고침, 뒤로가기 두 번 종료, 오프라인/SSL 안내, HTML5 전체화면
- JS `alert`/`confirm`/`prompt` 네이티브 다이얼로그, 관리자 갤러리 사진 업로드, 쿠키·localStorage 영구 유지
- 자체 알림: `rescene_schedule`(매일 오전 8:30 오늘의 리센느 일정) · `rescene_updates`(약 6시간마다 새 일정·새 공지)
- 오른쪽 미니 🔔 설정 다이얼로그(알림 ON/OFF, 테스트 알림, 업데이트 확인)
- GitHub Releases 기반 업데이트 확인 팝업
