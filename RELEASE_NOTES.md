# GlassOS 런처 v1.1.2 — 흰 박스 셰이더 버그·권한 시트·도트 핫픽스

`com.yejun.glasslauncher` · `versionCode 4` · `versionName 1.1.2` · minSdk 24 / targetSdk 34
기존 debug 서명 키 그대로(`SHA-256 c4f880be5b660664a88118cf07ebcfe14e5c0ab27921579db140e0041aa2f543`) · v1 + v2 + v3 3중 서명 → 덮어쓰기 업데이트 가능. 앱 배치·폴더·설정 보존.

## 🔴 1. 흰 박스 렌더링 버그 (전부 `#FFFFFF`로 덮이던 문제)
- **원인**: Android AGSL(`RuntimeShader`) 출력은 premultiplied alpha여야 하는데 `glass_sheen.agsl`이 `half4(1,1,1, a)`를 반환 → Skia가 흰색을 그대로 더해 `GlassView` 전체가 새하얀 불투명 박스로 덮였습니다. `aurora_flow.agsl`도 동일.
- **수정**:
  - `glass_sheen.agsl`: `a = clamp(rim+sweep+focal+drift, 0, 0.18)` → `half4(a, a, a, a)` (premultiplied).
  - `aurora_flow.agsl`: `a = clamp(band*sky*intensity, 0, 0.85)` → `half4(rgb * a, a)`.
  - `liquid_glass.agsl`: `alpha = clamp(mid.a,0,1)` 유지, 굴절/밝기 완화 후 `rgb = clamp(rgb,0,1) * alpha; a = alpha`.
  - `GlassView.dispatchDraw()`: **슬라이스 → 틴트·광택·셰이더 → 자식(아이콘·글씨)** 순서로 변경. `liquidPaint.setAlpha(255)`·`setXfermode(null)` 명시, 셰이더 실패 시 조용히 스킵.
- **흰 화면/거대 흰 알약의 두 번째 원인**: `BackdropView.onMeasure`가 `AT_MOST`에서 화면 전체 크기를 반환해, WRAP_CONTENT `GlassView`(잠금화면 알약·오버레이 패널)가 화면 전체로 부풀었습니다. `EXACTLY`일 때만 크기를 받도록 수정해 잠금화면·권한 시트·환영 창이 정상 크기로 표시됩니다.
- `themes.xml` / `colors.xml` / 매니페스트: 모든 창 배경을 `#0B0E17`, `windowSplashScreenBackground`까지 다크로 명시 → 콜드 스타트·전환 시 흰 번쩍임 없음.

## 🟠 2. 권한 시트 ("허용했는데 계속 떠 있고" + 기본 홈 앱 설정)
- `PermissionSheet` 전면 개편:
  - **기본 홈 앱** 카드를 맨 위 대표 카드로. `RoleManager.isRoleHeld(ROLE_HOME)` + `resolveActivity(ACTION_MAIN/CATEGORY_HOME)` 교차 판정.
  - `requestDefaultHome()`: 이미 설정됨 → 토스트, 아니면 Android 10+ `RoleManager.ROLE_HOME` 원터치 팝업, 불가 시 기본 앱 설정으로 폴백 + 카드에 "기본 앱 설정 열기" 보조 버튼.
  - 허용된 권한은 **초록 체크 컴팩트 행**으로 접고, 아직 필요한 권한만 카드로 표시(진행률 바 포함).
  - 우상단 **[완료]** 버튼 항상 표시. `onResume` + `onWindowFocusChanged`마다 상태 즉시 재확인(스크롤 위치 유지).
  - 첫 실행 환영 창/배너는 한 번 닫으면 다시 뜨지 않음(뒤로가기로 닫아도 `welcome_done`·`onboarding_done` 기록, 권한 시트 완료 시 배너 숨김 저장).

## 🟡 3. 페이지 도트 13개 → 최대 7개 슬라이딩 + 겹침 제거
- `LauncherLogic.dotWindow` / `dotEdgeScale` 추가: 현재 페이지 중심 최대 7개만 표시, 숨은 페이지 쪽 양 끝 도트는 작아지고 흐려짐.
- 고정 16dp 슬롯 + Today(26dp)·앱 보관함(26dp) 아이콘으로 간격 확보 — 왼쪽 파란 아이콘과 도트가 절대 겹치지 않음.

## 🟡 4. 제스처·앱 보관함 접근
- 좌·중단 스와이프 다운 → **스포트라이트 검색**(Today View는 맨 위일 때).
- **우상단 영역 스와이프 다운** → 제어 센터(우상단 원형 버튼 탭도 동일).
- 홈에서 위로 스와이프 / 하단 바 원형 앱 보관함 버튼(36dp·4칸 그리드 아이콘 17dp 선명) / 도트 우측 앱 보관함 아이콘 탭 → **어느 페이지에서나 앱 보관함 즉시 이동**.

## 🟢 5. 잠금화면 퀄리티 업
- 날짜: 중간 굵기(`sans-serif-medium`) + 부드러운 그림자.
- **iOS 26 길쭉한 반투명 유리 시계**: `GlassView` 캡슐(라운드 46dp, 은은한 외곽 하이라이트, 블러 슬라이스, 드롭 섀도우) 안에 얇은 유리 숫자.
- 시계 아래 3칸 미니 위젯(날씨·원형 배터리 링·알람) 아이콘 선명하게·간격 균형.
- 하단 좌/우 **50dp 원형 유리 손전등·카메라 버튼**(광택 림·탭 햅틱·실제 동작) + 중앙 얇은 홈 바(위로 밀어 해제 힌트).

## 🟢 6. Edge-to-Edge 풀스크린 (상하좌우)
- `MainActivity`·`LockScreenActivity`: `setDecorFitsSystemWindows(false)`(API 30+), 상태바·내비바 투명, `setStatusBarContrastEnforced(false)` / `setNavigationBarContrastEnforced(false)`(API 29+), `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`(API 28+), `windowLightStatusBar/NavigationBar=false`.
- `BackdropView` 월페이퍼는 베젤 끝까지 full-bleed. 상단 툴바·하단 독만 `systemBars | displayCutout | ime` 인셋 패딩으로 안전 배치.

## 🎵 7. 실시간 미디어 연동 (다이나믹 아일랜드·잠금화면·제어 센터)
- `MediaMonitor`: `MediaSessionManager.getActiveSessions()`로 활성 미디어 세션(유튜브 뮤직·스포티파이·멜론·삼성 뮤직 등)을 읽어 제목·아티스트·앨범아트·재생 중 여부를 0.5초 캐시로 공급. 알림 접근 권한 미허용·세션 없음·예외 시 즉시 `null`로 조용히 숨김(오프라인, 아무것도 저장·전송하지 않음).
- **다이나믹 아일랜드**: 재생 중에는 컴팩트 아일랜드가 작은 앨범 썸네일 + 움직이는 컬러 파형(4바) + 곡 제목으로 전환. 탭하면 펼쳐지는 패널에 앨범아트·제목·아티스트·이전/재생·일시정지/다음 버튼(재생 상태에 따라 아이콘 전환). 충전 중에는 기존 충전 표시 우선.
- **잠금화면**: 재생 세션이 있으면 하단에 유리 미디어 카드(앨범아트·곡명·아티스트·이전/재생·일시정지/다음)가 나타나고, 없으면 숨김.
- **제어 센터**: 기존 버튼만 있던 미디어 카드를 앨범아트·곡명·아티스트·이전/재생·일시정지/다음이 실시간 갱신되는 카드로 교체.
- 모든 재생 제어는 `AudioManager.dispatchMediaKeyEvent` 글로벌 미디어 키 사용.

## 🧪 검증
- JVM 로직 테스트 **472/472 통과** (도트 슬라이딩 윈도우·엣지 스케일 테스트 추가).
- `aapt2 dump badging`: `versionCode='4' versionName='1.1.2'`, minSdk 24, targetSdk 34.
- `apksigner verify --min-sdk-version 23`: **v1=true, v2=true, v3=true**, 인증서 SHA-256 `c4f880be…f543` 일치, `META-INF/CERT.RSA`·`CERT.SF`·`MANIFEST.MF` 포함.
- `zipalign -c 4`: 정상.
- APK 내 `res/raw/glass_sheen.agsl`·`aurora_flow.agsl`·`liquid_glass.agsl`이 premultiplied 버전으로 패키징된 것 확인.
- 빌드 환경에 실기기가 없어 삼성 기기에서의 실제 화면(흰 박스 제거·기본 홈 팝업·잠금화면 유리 알약)은 실기기 확인이 필요합니다.
