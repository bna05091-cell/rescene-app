# RESCENE App v1.0.1 (Android APK — 백그라운드 재생 추가)

리센느 팬 아카이브(`https://ji1313.pythonanywhere.com/`) 전용 안드로이드 앱입니다.
v1.0.0에서 **"백그라운드 노래안나와"** 피드백을 받아 **화면을 꺼도 음악이 계속 재생**되도록 수정했습니다.

## 다운로드
- `RESCENE-App-v1.0.1.apk` (debug 서명 — Android 7.0+ / minSdk 24 · versionCode 2)

## ✨ 새 기능 — 백그라운드 재생
- **화면 꺼짐 · 다른 앱 전환에도 끊기지 않아요**: 사이트 배경음악(`bgm.mp3`)과 트랙 미리듣기(30초)가 앱을 나가도 계속 재생됩니다.
  (v1.0.0은 화면이 꺼지거나 앱을 나가면 WebView가 일시정지되어 소리가 멈췄습니다.)
- **상단바 미디어 컨트롤**: 재생 중에는 소리·진동 없는 조용한 알림으로 **곡 제목 · 일시정지/재생 · 앱 열기 · 종료** 버튼이 표시됩니다.
  알림의 일시정지/재생 버튼은 사이트에서 재생 중인 오디오를 그대로 제어합니다.
- **전화 · 다른 앱 방해 처리**: 전화가 오거나 다른 앱이 소리를 크게 틀면 일시정지되고, 통화가 끝나면 이어서 재생됩니다.
  다른 음악 앱이 재생 중일 때 알림의 ▶ 재생을 누르면 오디오 포커스를 되찾아 다시 재생합니다.
- **잠금화면에서도 컨트롤 표시** — 알림 채널 `rescene_playback` (중요도 LOW, 무음, 배지 없음)
- **설정 토글**: 오른쪽 미니 🔔 설정 다이얼로그 → **🎧 백그라운드 재생 ON/OFF** (기본 ON)
- 참고: 유튜브 임베드 영상은 유튜브 정책상 화면을 끄거나 앱을 나가면 재생이 제한될 수 있어요.

## 🔧 내부 변경
- `PlaybackService` 추가 — Foreground Service(`foregroundServiceType="mediaPlayback"`) + `PARTIAL_WAKE_LOCK`로 화면이 꺼져도 CPU가 오디오 버퍼를 계속 공급합니다.
- 권한 추가: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK`
- 페이지에 경량 JS 관찰자 주입(`<audio>` play/pause/ended 감지 + 1초 폴링) → `ResceneAudio` 브리지로 곡 제목·재생 상태를 서비스에 전달 (사이트·서버는 변경 없음, APK 안에서 해결)
- Android 14 대응: `startForeground(id, notification, FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)` + `ForegroundServiceStartNotAllowedException` 등 예외 방어
- `onPause()`에서 재생 중에는 `webView.onPause()`를 호출하지 않음 (`pauseTimers()` 미호출, 정리는 `onDestroy()`에서만)
- 기존 기능(오늘의 일정 알림, 새 공지·새 일정 알림, 테마 동기화, 당겨서 새로고침, 전체화면, 업데이트 확인 팝업)은 그대로입니다.
- **업데이트 방법**: v1.0.0 앱을 열면 2.5초 뒤 `✨ 새 버전이 나왔어요! (v1.0.1)` 팝업이 뜨고, `업데이트`를 누르면 이 APK를 내려받습니다.

---

## 이전 버전 — v1.0.0 (첫 릴리스)
- 전용 WebView 앱(주소창 없는 전체 화면, 날개 로고 스플래시, 다크/라이트 상태바 자동 동기화), 당겨서 새로고침, 뒤로가기 두 번 종료, 오프라인/SSL 안내, HTML5 전체화면
- JS `alert`/`confirm`/`prompt` 네이티브 다이얼로그, 관리자 갤러리 사진 업로드, 쿠키·localStorage 영구 유지
- 자체 알림: `rescene_schedule`(매일 오전 8:30 오늘의 리센느 일정) · `rescene_updates`(약 6시간마다 새 일정·새 공지)
- 오른쪽 미니 🔔 설정 다이얼로그(알림 ON/OFF, 테스트 알림, 업데이트 확인)
- GitHub Releases 기반 업데이트 확인 팝업
