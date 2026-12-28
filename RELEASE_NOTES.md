# RESCENE App v1.1.0 (Android APK — 전수 감사 업그레이드)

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
