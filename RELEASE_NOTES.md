# GlassOS 런처 v1.1.4 — 블러 안 사라지는 버그 핫픽스 · 제어 센터 디테일 4종 · 밝기/볼륨 위아래 슬라이드 · 전수 버그 점검

`com.yejun.glasslauncher` · `versionCode 6` · `versionName 1.1.4` · minSdk 24 / targetSdk 34
기존 debug 서명 키 그대로(`SHA-256 c4f880be5b660664a88118cf07ebcfe14e5c0ab27921579db140e0041aa2f543`) · v1 + v2 + v3 3중 서명 → 덮어쓰기 업데이트 가능. 앱 배치·폴더·설정 보존.

## 🔴 1. 블러가 안 사라지던 버그 (`MainActivity.animateHomeBlur` / `clearHomeBlur`)

예준님이 보내 주신 제어 센터 스크린샷에서 확인된 문제: 제어 센터/스포트라이트를 닫아도 홈 화면에 블러가 그대로 남아 있는 경우가 있었습니다.

- **원인 1 — 뒤로가기로 닫으면 블러 해제 애니메이션 자체를 안 탐**: `MainActivity.onBackPressed()`가 `closeOverlay(top)`만 호출해 `ControlCenterOverlay.close()` / `SpotlightOverlay.close()`의 `animateHomeBlur(0f, 220)`이 실행되지 않았습니다. → 뒤로가기로 닫으면 블러(12~16dp)가 그대로 고정.
- **원인 2 — 애니메이터 취소 시 0으로 안 내려감**: `ValueAnimator`가 중간에 `cancel()`되면(다른 오버레이 열기·종료 등) 마지막 `onAnimationUpdate` 값에서 멈춰 블러가 남았습니다.
- **수정**:
  - `animateHomeBlur(targetPx, duration)`에 **`AnimatorListenerAdapter` 추가** — `targetPx <= 0.1f`이면 **취소/종료 여부와 무관하게** `homeBlurCurrent = 0f; Ui.setBlur(homeContent, 0f);`(= `setRenderEffect(null)`).
  - 새 `clearHomeBlur()` — 애니메이터 취소·상태 초기화·`Ui.setBlur(homeContent, 0f)`를 무조건 수행(멱등·예외 없음).
  - `MainActivity.closeOverlay(v)`에서 **오버레이 스택이 비면 즉시 `clearHomeBlur()`** — X 버튼·바깥 탭·뒤로가기·액션 등 모든 닫기 경로가 이 함수 하나로 모이므로 어떤 경로로 닫아도 블러가 남지 않습니다.
  - `MainActivity.onResume()`에서도 열린 오버레이가 없으면 `clearHomeBlur()`.
  - `closePermissionSheet()` / 뒤로가기 처리 뒤에도 `clearHomeBlurIfNoOverlays()`.
  - 모든 오버레이 닫기 경로에 명시 호출: `ControlCenterOverlay.close()`, `SpotlightOverlay.close()/closeThenLaunch()`, `FolderOverlay.close()/closeThenLaunch()`, `EditSheetView.apply()/cancel()/saveDraftAndClose()`, `MainActivity.closePermissionSheet()`, `QuickMenu` 닫기.
  - 뒤로가기로 제어 센터/스포트라이트를 닫을 때도 각 오버레이의 `close()`(슬라이드 아웃 + 블러 페이드아웃)를 타도록 `onBackPressed()` 수정.

## 🟠 2. 제어 센터 스크린샷에서 찾은 UI 디테일 4종 (`ControlCenterOverlay`)

1. **밝기(해)·볼륨(스피커) 캡슐 아이콘 가독성**: 흰색 채움 막대가 아이콘 위치까지 올라오면 흰 아이콘이 묻혀 거의 안 보이던 문제 → **채움 상단이 아이콘 위쪽 끝(14dp 여백 + 24dp 글리프)을 넘는 순간 아이콘 색을 `#1C1C1E`(다크 차콜)로 자동 반전**, 내려가면 `#FFFFFF`로 복귀. 밝기·볼륨 동일.
2. **하단 4칸 타일(`화면 회전`/`방해금지`/`기본 홈 앱`/`설정`) 부제 정렬**: 부제가 왼쪽으로 쏠리고(폭 초과 시 왼쪽이 잘림) `열기`만 왼쪽에 붙어 있던 문제 → **제목·부제 모두 타일 전체 폭 + `Gravity.CENTER_HORIZONTAL`**, 제목은 1줄 말줄임, 부제는 **최대 2줄 중앙 정렬 + 말줄임**(`자동 회전` / `꺼짐` 처럼 자연스럽게 두 줄). 아이콘도 `CENTER_HORIZONTAL` 명시.
3. **`시스템 제어` 안의 `알림` 아이콘 오표시**: 초승달(🌙)로 나오던 것을 **새 `GlyphView.BELL`(종) 글리프**로 교체(돔형 몸통 + 윗 고리 + 아래 흔들쇠). AssistiveTouch 메뉴의 `알림`도 같은 종 아이콘으로 통일.
4. **맨 아래 `잠금화면 서비스 끄기` ↔ 삼성 3버튼 내비바 겹침**: 제어 센터 `ScrollView` 자체에 **내비게이션 바 인셋 + 28dp 하단 패딩**을 주고 `clipToPadding=false`(내용은 유리 뒤로 지나가되 끝까지 스크롤하면 내비바 위로 완전히 올라옴). 창 인셋이 아직 안 들어온 경우를 대비해 `navigation_bar_height` 리소스로 폴백(`Math.max(insetBottom, navBarHeight)`). 내부 컬럼 하단 패딩은 8dp로 정리.

## 🟠 3. 밝기·볼륨 — "눌러서 변경"이 아니라 **위아래로 슬라이드** (`CapsuleSliderView`)

- 제어 센터 세로 `ScrollView`가 몇 px만 움직여도 터치를 가로채 슬라이더가 따라오지 못하던 문제를 수정.
- **`ACTION_DOWN`·`ACTION_MOVE`에서 `getParent().requestDisallowInterceptTouchEvent(true)`** → 스크롤뷰가 터치를 뺏지 못합니다. `ACTION_UP`·`ACTION_CANCEL`에서 `false`로 해제.
- `y` 위치 비율(아래 0% ~ 위 100%, 6dp 여유)로 **손가락을 따라 실시간 부드럽게** 조절, 10% 단위마다 가벼운 햅틱. 드래그 중 캡슐은 살짝 커지고 놓으면 스프링 복귀.
- **캡슐을 톡 탭해도** 그 위치 값으로 변경 가능(주 조작은 위아래 슬라이드).

## 🟢 4. v1.1.4 전수 버그 점검에서 함께 고친 것

| 영역 | 내용 |
|---|---|
| 스포트라이트 뒤로가기 시 키보드 잔존 | `onBackPressed → closeOverlay`로 닫히면 IME가 안 내려가 홈 위에 키보드가 남던 문제 → `SpotlightOverlay.hideKeyboard()`를 `closeOverlay`에서도 호출 |
| Dynamic Island 빠른 두 번 탭 | 확장 패널이 오버레이 스택에 2개 쌓이던 문제 → `expand()`에 `host.hasOverlay()` 가드 |
| 권한 체크리스트 중복 | 제어 센터 위에서 두 번 탭하면 `PermissionSheet`가 2장 쌓이던 문제 → 이미 열려 있으면 새로 만들지 않고 `refresh()`만 |
| 퀵 메뉴 위치 잡기 루프 | 메뉴가 측정되기 전에 닫히면 `place` Runnable이 16ms마다 영원히 재게시되던 루프 → 부모 이탈 시 중단 + 최대 40회 제한 |
| AssistiveTouch `snapToEdge` 애니메이터 | 서비스 파괴 시 진행 중인 `ValueAnimator` 취소(서비스 참조 누수 방지) |

## ✅ 검증
- JVM 로직 테스트: **477/477 통과** (`jvm-tests/run-tests.sh`).
- APK: `aapt2 dump badging` → `versionCode 6`, `versionName 1.1.4`, `sdkVersion 24`, `targetSdkVersion 34`.
- `apksigner verify --min-sdk-version 23`: **v1=true, v2=true, v3=true**, 인증서 SHA-256 `c4f880be…f543` 동일, `zipalign -c 4` 정상, `META-INF/CERT.RSA·CERT.SF·MANIFEST.MF` 포함.
- SHA-256(v1.1.4 APK): `95c729ae4e8e1b11f2b62c0d643665560f0029e4ed7a7e315e0c5355c537a1f5`

## ⚠️ 실기기 확인이 필요한 부분 (빌드 환경에 실기기 없음)
- 제어 센터를 X·바깥 탭·**뒤로가기** 어느 쪽으로 닫아도 홈 블러가 즉시 사라지는지.
- 밝기·볼륨 캡슐을 **위/아래로 드래그**했을 때 스크롤뷰에 뺏기지 않고 값이 따라 움직이는지, 탭도 되는지, 채움이 아이콘을 덮을 때 아이콘이 다크 차콜로 보이는지.
- 하단 4칸 타일 제목·부제가 정중앙에 예쁘게(2줄 포함) 보이는지, `시스템 제어`의 `알림`이 종 모양인지.
- 제어 센터를 맨 아래까지 스크롤했을 때 `잠금화면 서비스 끄기`가 삼성 3버튼 내비바 위로 완전히 올라오는지.
