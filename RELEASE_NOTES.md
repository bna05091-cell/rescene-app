# RESCENE App v1.0.2 (Android APK — 성능 최적화)

리센느 팬 아카이브(`https://ji1313.pythonanywhere.com/`) 전용 안드로이드 앱입니다.
v1.0.1에서 **"근데 약간 버벅임있어"** 피드백을 받아 **WebView GPU 가속·렌더링 최적화 + 불필요한 JS 폴링 경량화**를 적용했습니다.
화면·기능·알림·백그라운드 재생·업데이트 팝업·사이트 표시 방식 등 앱의 기본은 v1.0.1과 똑같습니다.

## 다운로드
- `RESCENE-App-v1.0.2.apk` (debug 서명 — Android 7.0+ / minSdk 24 · versionCode 3)

## ⚡ 성능 최적화 (보이지 않는 내부 변경만)
- **하드웨어 가속 레이어**: WebView에 `LAYER_TYPE_HARDWARE`를 명시해 GPU 합성으로 그립니다.
- **렌더러 우선순위 유지 (Android 8.0+)**: `RENDERER_PRIORITY_IMPORTANT`로 렌더러 프로세스가 백그라운드/저우선순위로 떨어지지 않게 유지합니다.
- **스크롤 프리래스터 (Android 6.0+)**: `setOffscreenPreRaster(true)`로 스크롤 시 타일 빈칸·끊김을 줄입니다.
- **JS 오디오 폴링 경량화**: 1초마다 돌던 백그라운드 폴링을 **3.5초**로 줄이고, 화면이 숨겨져 있고 재생 중이 아닐 때는 건너뜁니다. 재생/일시정지 감지는 기존 이벤트 기반(`play`/`playing`/`pause`/`ended`)이 그대로 담당합니다.
- 캐시 모드(`LOAD_DEFAULT`)·오버스크롤(`OVER_SCROLL_NEVER`)은 기존 설정 그대로 확인만 했습니다.

## 🔧 기타
- UA: `RESCENEApp/1.0.2` · `versionCode 3` · `versionName "1.0.2"`
- 기존 기능(백그라운드 재생 `PlaybackService`, 미디어 알림, 오늘의 일정·새 소식 알림, 당겨서 새로고침, 전체화면, 테마 동기화, 업데이트 확인 팝업)은 그대로 유지 — 회귀 없음.
- **업데이트 방법**: v1.0.1 앱을 열면 2.5초 뒤 `✨ 새 버전이 나왔어요! (v1.0.2)` 팝업이 뜨고, `업데이트`를 누르면 이 APK를 내려받습니다.

---

## 이전 버전 — v1.0.1 (백그라운드 재생 추가)

v1.0.0에서 **"백그라운드 노래안나와"** 피드백을 받아 **화면을 꺼도 음악이 계속 재생**되도록 수정했습니다.

- **화면 꺼짐 · 다른 앱 전환에도 끊기지 않아요**: 사이트 배경음악(`bgm.mp3`)과 트랙 미리듣기(30초)가 앱을 나가도 계속 재생됩니다.
  (v1.0.0은 화면이 꺼지거나 앱을 나가면 WebView가 일시정지되어 소리가 멈췄습니다.)
- **상단바 미디어 컨트롤**: 재생 중에는 소리·진동 없는 조용한 알림으로 **곡 제목 · 일시정지/재생 · 앱 열기 · 종료** 버튼이 표시됩니다.
  알림의 일시정지/재생 버튼은 사이트에서 재생 중인 오디오를 그대로 제어합니다.
- **전화 · 다른 앱 방해 처리**: 전화가 오거나 다른 앱이 소리를 크게 틀면 일시정지되고, 통화가 끝나면 이어서 재생됩니다.
  다른 음악 앱이 재생 중일 때 알림의 ▶ 재생을 누르면 오디오 포커스를 되찾아 다시 재생합니다.
- **잠금화면에서도 컨트롤 표시** — 알림 채널 `rescene_playback` (중요도 LOW, 무음, 배지 없음)
- **설정 토글**: 오른쪽 미니 🔔 설정 다이얼로그 → **🎧 백그라운드 재생 ON/OFF** (기본 ON)
- 참고: 유튜브 임베드 영상은 유튜브 정책상 화면을 끄거나 앱을 나가면 재생이 제한될 수 있어요.
- 내부 변경: `PlaybackService` Foreground Service(`foregroundServiceType="mediaPlayback"`) + `PARTIAL_WAKE_LOCK`, 권한 `FOREGROUND_SERVICE`·`FOREGROUND_SERVICE_MEDIA_PLAYBACK`·`WAKE_LOCK`, 페이지 경량 JS 오디오 관찰자(`ResceneAudio` 브리지), Android 14 대응 `startForeground(id, notification, FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)`, `onPause()`에서 재생 중에는 `webView.onPause()` 미호출.

---

## 이전 버전 — v1.0.0 (첫 릴리스)
- 전용 WebView 앱(주소창 없는 전체 화면, 날개 로고 스플래시, 다크/라이트 상태바 자동 동기화), 당겨서 새로고침, 뒤로가기 두 번 종료, 오프라인/SSL 안내, HTML5 전체화면
- JS `alert`/`confirm`/`prompt` 네이티브 다이얼로그, 관리자 갤러리 사진 업로드, 쿠키·localStorage 영구 유지
- 자체 알림: `rescene_schedule`(매일 오전 8:30 오늘의 리센느 일정) · `rescene_updates`(약 6시간마다 새 일정·새 공지)
- 오른쪽 미니 🔔 설정 다이얼로그(알림 ON/OFF, 테스트 알림, 업데이트 확인)
- GitHub Releases 기반 업데이트 확인 팝업
