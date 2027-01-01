# GlassOS 런처 (GlassOS Launcher) v1.1.6

아이폰(iOS 18 / iOS 26 **리퀴드 글래스**) 스타일의 안드로이드 커스텀 홈 런처.
Today View · 홈(유리 폴더) · 앱 보관함 3단 구조, 실제 알림 배지, AssistiveTouch, 업그레이드된 제어 센터,
전원 버튼 잠금화면, 커스텀 UI 편집기까지 들어간 100% 오프라인 런처입니다.

> **100% 오프라인 작동 (데이터/와이파이 없이 실행)** — 비행기 모드에서도 모든 기능이 똑같이 동작해요. 네트워크 코드 0줄.

## ⬇️ 다운로드
- **APK (v1.1.6)**: https://github.com/bna05091-cell/glass-os-launcher/releases/download/v1.1.6/GlassOS-Launcher-v1.1.6.apk
- **Release 페이지**: https://github.com/bna05091-cell/glass-os-launcher/releases/tag/v1.1.6
- **패키지명**: `com.yejun.glasslauncher`
- **버전**: `versionCode 8` / `versionName 1.1.6`
- **최소 사양**: Android 7.0 (API 24) 이상 · `compileSdk / targetSdk 34`
- **서명**: 기존과 동일한 debug 키(`SHA-256 c4f880be…f543`) · **v1(JAR) + v2 + v3 서명 모두 포함** → 덮어쓰기 업데이트 가능

## 🗑️ v1.1.6 변경 — GlassOS 런처 자체 삭제 버튼 · 100% 오프라인 명시

| 영역 | 내용 |
|---|---|
| 🗑️ 자체 삭제 버튼 | 앱이 스스로를 지울 수 있는 **`GlassOS 런처 삭제`** 버튼을 3곳에 추가했어요. 누르면 확인 다이얼로그 → Android 기본 삭제 창(`Intent.ACTION_DELETE`, `package:com.yejun.glasslauncher`)이 뜨고, 그 창을 열 수 없으면 **앱 정보 화면(설정 → 애플리케이션 → GlassOS 런처)으로 폴백**해 거기서 [삭제]를 누르게 안내해요. |
| 🏠 기본 홈 앱일 때 안내 | 지금 GlassOS가 **기본 홈 앱**이면 다이얼로그에 **“기본 홈 앱을 다른 런처(One UI 홈 등)로 바꾼 뒤 삭제하면 안전해요”** 안내와 함께 **[기본 홈 바꾸기] / [바로 삭제] / [취소]** 세 선택을 보여줘요. [기본 홈 바꾸기]는 시스템 홈 앱 선택 화면(`ACTION_HOME_SETTINGS`)을 열고, 다른 런처를 고른 뒤 GlassOS를 다시 열면 **삭제 확인을 이어서** 진행해요(대기 상태는 SharedPreferences에 저장되어 프로세스가 꺼져도 유지). [바로 삭제]는 그대로 Android 삭제 창을 띄워요. |
| 1️⃣ 권한 게이트 하단 | `PermissionSheet` 시작 게이트 맨 아래에 조용한 빨간 **`GlassOS 런처 삭제`** 링크 — 13개 권한을 다 켜고 싶지 않을 때 바로 지울 수 있어요. |
| 2️⃣ 편집기 맨 아래 | `EditSheetView` 맨 아래 **`앱 정보 · 관리`** 섹션 — `100% 오프라인 작동 (데이터/와이파이 없이 실행)` 한 줄 + `버전 1.1.6 (8) · com.yejun.glasslauncher` + **[앱 정보 열기]** + 빨간 글씨 **[GlassOS 런처 삭제]** 버튼. |
| 3️⃣ 제어 센터 맨 아래 | `ControlCenterOverlay` 맨 아래(권한 카드 다음)에 조용한 빨간 **`GlassOS 런처 삭제`** 텍스트 버튼. 스크롤뷰가 **내비게이션 바 인셋 + 28dp** 하단 패딩을 그대로 이고 있어(`clipToPadding=false`) 삼성 3버튼 내비바 위로 스크롤할 수 있어요. |
| 📴 오프라인 확인 · 명시 | 전 소스 다시 확인 — **외부 네트워크/HTTP 호출 0줄**(`java.net`·`HttpURLConnection`·`WebView`·소켓·다운로더 없음), `INTERNET`/`ACCESS_NETWORK_STATE`는 선언만 있고 사용 코드 없음. 게이트·편집기·README에 **“100% 오프라인 작동 (데이터/와이파이 없이 실행)”** 한 줄 명시. |
| 🧪 로직 | `LauncherLogic`에 순수 Java 셀프 삭제 로직 추가(`OFFLINE_GUARANTEE` · `uninstallPackageUri` · `uninstallResumeAfterHomeChange` · `uninstallDialogMessage`) + JVM 테스트 19개 추가. |

## 🔒 v1.1.5 변경 — 필수 권한 시작 게이트 (권한 다 허용하기 전엔 시작 불가!)

| 영역 | 내용 |
|---|---|
| 🔒 시작 게이트 | `MainActivity` 실행 시(`onCreate` · `onResume` · `onWindowFocusChanged`) 13개 권한이 하나라도 빠져 있으면 **홈 화면으로 들어가지 않고 풀스크린 권한 게이트**를 띄워요. `homeContent`는 게이트 뒤에서 숨겨지고, **뒤로가기·바깥 터치·딤 탭으로 절대 닫히지 않아요**(`onBackPressed` → "모든 권한을 허용해야 시작할 수 있어요" 토스트 + 햅틱). |
| 📊 진행률 | 게이트 상단 카드에 **`N / 13 허용됨`** 큰 카운터 · `%` · 굵직한 진행률 바(애니메이션) · 남은 개수 안내. 권한을 허용하고 돌아오면 **`onResume`/`onWindowFocusChanged`마다 즉시 재검사**해서 파랑/초록으로 실시간 반영. |
| ✅ 13개 전부 표시 | 아직 필요한 권한을 큰 카드로 먼저(기본 홈 앱 카드가 맨 위), 허용된 권한은 초록 체크 컴팩트 행으로. **새로 허용된 항목은 스프링 애니메이션**으로 체크 표시. |
| 🟢 [GlassOS 시작하기] | 모든 권한이 허용되면 하단 버튼이 **초록색으로 활성화 + 살짝 햅틱 + 팝 애니메이션**. 그 전엔 `N개 남음` 비활성 스타일로 보이고, 누르면 남은 개수를 알려줘요. 게이트를 통과하면 홈 화면이 나타나고 "모든 권한 허용 완료 · GlassOS를 시작합니다" 토스트. |
| 🧭 [허용하러 가기] | 각 카드에 **정확한 삼성 설정 경로 + [허용하러 가기] 버튼**(기본 홈 앱은 `RoleManager.ROLE_HOME` 원터치 팝업, 런타임 권한은 시스템 허용 창, 그 외는 해당 설정 화면) + [앱 정보 열기] 탈출구. **영구 거절("다시 묻지 않음")**된 런타임 권한은 시스템 창이 안 뜨므로 **바로 앱 정보 → 권한으로 이동**해요. |
| 🧩 기기 호환성 | 카메라·블루투스·Wi-Fi 하드웨어가 없는 기기는 해당 권한을 **`해당 기기 없음 · 자동 통과`**로 처리해 영원히 갈히지 않아요. Android 14+ **`선택한 사진만 허용`(부분 사진 접근)도 허용으로 인정**, API<33 알림은 앱 알림 설정으로, API≥31 블루투스는 `BLUETOOTH_CONNECT`로 처리. |
| 🆘 제한된 설정 안내 | 하단 **`권한이 안 켜지나요? 제한된 설정 해제 안내 ›`** 링크 → Android 13+ 사이드로딩 APK의 삼성 `제한된 설정`(앱 정보 → ⋮ → 제한된 설정 허용) · `제한된 설정으로 인해…` 창 → 설정으로 이동 · 영구 거절 → 앱 정보 → 권한 · 설정 화면이 안 열림 → 수동 경로까지 단계별로 안내(다이얼로그에 [앱 정보 열기] 버튼 포함). |
| ☑️ 일반 권한 시트 | 제어 센터·편집기에서 여는 기존 [완료] 시트는 그대로 유지(게이트 중에는 게이트만 열림). 사진 권한에 `READ_MEDIA_VISUAL_USER_SELECTED` 선언 추가. |

## 🆕 v1.1.4 변경 (핫픽스)

| 영역 | 내용 |
|---|---|
| 🔴 블러 안 사라지는 버그 | `animateHomeBlur`에 `AnimatorListenerAdapter` 추가(목표 0이면 취소·종료 여부와 무관하게 `homeBlurCurrent=0`, `Ui.setBlur(homeContent, 0f)` = `setRenderEffect(null)`), 새 `clearHomeBlur()` 추가. `MainActivity.closeOverlay()`에서 오버레이 스택이 비면 즉시 `clearHomeBlur()`(뒤로가기·바깥 탭·X 모두 한 경로), `onResume()`·`closePermissionSheet()`·모든 오버레이(`ControlCenter`·`Spotlight`·`Folder`·`EditSheet`·`PermissionSheet`·`QuickMenu`) 닫기에서 `clearHomeBlurIfNoOverlays()`. 뒤로가기로 닫을 때도 각 오버레이 `close()`를 타게 수정 |
| 🟠 제어 센터 아이콘 가독성 | 밝기(해)·볼륨(스피커) 캡슐의 흰 채움이 아이콘을 덮으면 아이콘을 **#1C1C1E(다크 차콜)**로 자동 반전, 내려가면 #FFFFFF |
| 🟠 하단 4칸 타일 정렬 | `화면 회전`/`방해금지`/`기본 홈 앱`/`설정`의 제목·부제를 타일 전체 폭 + `CENTER_HORIZONTAL` 중앙 정렬(제목 1줄·부제 최대 2줄, 말줄임) |
| 🟠 알림 아이콘 | `시스템 제어`의 `알림`이 초승달(🌙)로 나오던 것 → 새 **`GlyphView.BELL`(종)** 글리프로 교체(AssistiveTouch `알림`도 동일) |
| 🟠 내비바 겹침 | 제어 센터 `ScrollView`에 **내비게이션 바 인셋 + 28dp** 하단 패딩(`clipToPadding=false`, `navigation_bar_height` 폴백) → 맨 아래 `잠금화면 서비스 끄기`가 삼성 3버튼 내비바 위로 올라옴 |
| 🟠 밝기·볼륨 위아래 슬라이드 | `CapsuleSliderView`가 `ACTION_DOWN`/`ACTION_MOVE`에서 `requestDisallowInterceptTouchEvent(true)`로 스크롤뷰 가로채기를 차단, Y 위치 비율로 실시간 조절(10% 햅틱), 탭도 지원, UP/CANCEL에서 해제 |
| 🟢 전수 점검 수정 | 스포트라이트 뒤로가기 시 IME 잔존 수정 · Dynamic Island 중복 확장 가드 · `PermissionSheet` 중복 방지 · 퀵 메뉴 위치 루프 무한 재게시 수정 · AssistiveTouch `snapToEdge` 애니메이터 취소 |

## 📱 v1.1.3 변경 (핫픽스)

| 영역 | 내용 |
|---|---|
| 🔴 편집 모드 → 뒤로가기 크래시 | `SnapPager.setPages`에서 **null·중복 인스턴스 제거 + 붙이기 전에 기존 부모에서 `removeView`** 처리. 재빌드마다 재사용되는 `AppLibraryPage`가 이전 페이지의 strip에 붙은 채 새 pager로 넘어가 `IllegalStateException: The specified child already has a parent`로 튕기던 문제 해결. `MainActivity.buildPages`도 페이지 중복·잔여 부모를 미리 분리 |
| 🟠 아이폰식 앱 꾹 누르기 퀵 메뉴 | `QuickMenu` 신규: 길게 누르면 아이콘 옆에 **작은 유리 카드가 톡(230ms 오버슈트)** 뜸 — 앱 아이콘·이름 헤더 + **앱 삭제(빨간 글씨)** · **앱 숨기기** · **앱 정보** · **홈 화면 편집** + 취소. 기존 폴더·독·순서 정리는 `폴더·독·순서 정리…`로 그대로 유지 |
| 🟡 흔들기(Jiggle) 모드 | 퀵 메뉴의 **홈 화면 편집** 또는 **홈 빈 공간 꾹 누르기**로 진입 — **홈 그리드 + 독 아이콘 전부**가 ±2.0~2.5° 위상차로 계속 흔들림. 각 앱 왼쪽 위 **– 배지를 탭하면 [홈 화면에서 제거 / 앱 삭제] 확인 메뉴**(제거는 독에서도 함께 빠지고 앱 보관함에 유지, 삭제는 Android 확인 창). 우상단 **[완료]** 또는 뒤로가기로 안전하게 종료 |

## 📱 v1.1.2 변경 (핫픽스)

| 영역 | 내용 |
|---|---|
| 🔴 흰 박스 렌더링 버그 | AGSL(`RuntimeShader`) 출력이 **premultiplied alpha** 규칙을 어겨 `GlassView` 전체가 `#FFFFFF` 불투명 박스로 덮이던 치명 버그 수정 — `glass_sheen.agsl`(rgb=a), `aurora_flow.agsl`(rgb×a), `liquid_glass.agsl`(rgb×alpha·과한 밝기/굴절 완화). `GlassView.dispatchDraw()`도 **슬라이스 → 유리 장식(틴트·광택·셰이더) → 아이콘/글씨** 순서로 수정해 셰이더가 절대 자식 위를 덮지 않음 |
| 🔴 흰 화면·거대 흰 알약 | `BackdropView.onMeasure`가 `AT_MOST`에서 화면 전체 크기를 반환해 WRAP_CONTENT `GlassView`가 거대해지던 문제 수정(잠금화면 알약·오버레이 흰 화면의 원인). 테마·액티비티 배경을 `#0B0E17`로 명시하고 `windowSplashScreenBackground`까지 다크로 지정해 콜드 스타트 흰 번쩍임 제거 |
| 🟠 권한 시트 | 허용한 항목은 **초록 체크 컴팩트 행**으로 접힘, 미허용 항목만 카드로 표시. **기본 홈 앱** 카드를 맨 위 대표 카드로 배치하고 `RoleManager.isRoleHeld` + `resolveActivity` 교차 판정. 우상단 **[완료]** 버튼 항상 표시, `onResume`·`onWindowFocusChanged`마다 즉시 재확인. 첫 실행 환영/배너는 한 번 닫으면 다시 뜨지 않음(뒤로가기로 닫아도 기록) |
| 🟡 페이지 도트 | 13개 나열 → **최대 7개 iOS식 슬라이딩 도트**(현재 페이지 중심, 숨은 페이지 쪽 양 끝은 작아짐). Today/앱 보관함 아이콘과 고정 슬롯으로 겹침 방지 |
| 🟡 제스처·앱 보관함 | 좌·중단 **아래로 스와이프 → 스포트라이트 검색**(Today View는 맨 위일 때), **우상단 영역 아래로 스와이프 또는 원형 버튼 탭 → 제어 센터**, 홈에서 위로 스와이프·하단 원형 버튼·도트 우측 아이콘 → **어느 페이지에서나 앱 보관함 즉시 이동** |
| 🟢 잠금화면 퀄리티 | 깔끔한 중간 굵기 날짜 + 부드러운 그림자, **iOS 26 길쭉한 반투명 유리 시계 알약**(은은한 외곽 하이라이트·드롭 섀도우), 3칸 미니 위젯(날씨·배터리 링·알람) 균형 정리, 하단 **50dp 원형 손전등·카메라 유리 버튼** + 중앙 얇은 홈 바 |
| 🟢 Edge-to-Edge 풀스크린 | 상하좌우 베젤 끝까지 배경 풀블리드(`setDecorFitsSystemWindows(false)`, 투명 시스템 바, 대비 강제 해제, `SHORT_EDGES` 컷아웃, 내비게이션 바 뒤까지 월페이퍼). 내부 UI만 인셋 패딩으로 안전 배치 |
| 🎵 실시간 미디어 연동 | `MediaMonitor`가 `MediaSessionManager.getActiveSessions()`(알림 접근 권한)로 **유튜브 뮤직·스포티파이·멜론·삼성 뮤직 등** 현재 재생 세션의 곡 제목·아티스트·앨범아트·재생 상태를 읽어 **다이나믹 아일랜드(썸네일 + 움직이는 컬러 파형)**, **잠금화면 미디어 카드**, **제어 센터 미디어 카드**에 표시. 이전·재생/일시정지·다음 버튼은 글로벌 미디어 키로 동작. 권한 없음·세션 없음·예외 시에는 조용히 기본 상태 유지(오프라인·저장 없음) |

## 📱 v1.1.1 변경

| 영역 | 내용 |
|---|---|
| 인증서 오류 수정 | v1.1.0까지 빠져 있던 **v1(JAR) 서명 + v3 서명**을 켜서 v1+v2+v3 3중 서명으로 빌드 (`META-INF/MANIFEST.MF`·`CERT.SF`·`CERT.RSA` 포함). 일부 삼성/설치기에서 뜨던 “인증서를 찾을 수 없습니다” 오류 해결 |
| 기본 홈 앱 원터치 팝업 | Android 10+(API 29+)에서 **`RoleManager.ROLE_HOME` 시스템 팝업**(“기본 홈 앱으로 설정하시겠습니까?”)을 바로 띄움. API < 29·실패 시 기존 `ACTION_HOME_SETTINGS`로 폴백. **첫 실행 환영 창 · 권한 체크리스트 · 편집기 · 제어 센터**의 홈 설정 버튼에 연결 |

## 📱 v1.1.0 핵심

| 영역 | 내용 |
|---|---|
| 3단 페이지 | **왼쪽 Today View**(스포트라이트 검색·큰 시계/날짜 유리 카드·배터리/저장공간 링·이번 달 미니 달력·다음 일정 카드·아날로그 시계·빠른 메모/디데이·최근 앱 4개) → **가운데 홈**(상단 2칸 정사각 위젯 + 4열 스쿼클 그리드 + 유리 폴더) → **오른쪽 앱 보관함** |
| 홈 상단 위젯 | 기본 ON: 딥블루 유리 **배터리/저장공간 위젯** + **다크 달력**(오늘 빨간 원) 또는 **아날로그 시계** 위젯(편집기에서 선택). 큰 위젯 카드들은 Today View로 이동 |
| iOS 유리 폴더 | `AppLayout.folders`(폴더 ID·이름·패키지·홈 슬롯 토큰 `folder:<id>`), 2×2 미니 미리보기 스쿼클, 탭 시 스프링 확대 오버레이, 폴더명 바로 수정, 길게 눌러 `폴더에서 꺼내기`, 앱 메뉴의 `폴더로 묶기·폴더에 넣기…`, `폴더 해체` |
| 진짜 빨간 알림 배지 | `BadgeNotificationListener`(NotificationListenerService)가 **패키지 이름만** 세어 `BadgeStore`에 저장 → 홈·독·폴더·보관함·Today View 아이콘 우상단 빨간 배지(1~99, `99+`), 폴더는 내부 앱 합산 배지 |
| 아이콘 스타일 4종 | `기본` / `다크`(어두운 유리 타일 + 대비 강조) / `틴트`(포인트 컬러 리퀴드 글래스) / `클리어`(반투명 유리). 앱 이름 숨김 시 아이콘 자동 12% 확대 |
| AssistiveTouch | `AssistiveTouchService`(SYSTEM_ALERT_WINDOW, 편집기 ON/OFF·기본 OFF): 가장자리 반투명 유리 원형 버튼, 드래그+가장자리 스냅, 3초 비활성 시 투명화, 탭 시 3×3 유리 메뉴(홈/최근 앱/뒤로 · 제어 센터/잠금화면/알림 · 스포트라이트/앱 보관함/소리 모드) |
| 시스템 제어(접근성) | `GlassAccessibilityService` — **전역 액션만 실행**(뒤로·홈·최근 앱·알림창·화면 잠금). `canRetrieveWindowContent=false`, 텍스트/화면 읽기·저장·전송 없음 |
| 업그레이드 제어 센터 | 2×2 연결 그룹(비행기/모바일 데이터/Wi‑Fi/블루투스) + 밝기·볼륨 캡슐 슬라이더 + 미디어 컨트롤(`AudioManager.dispatchMediaKeyEvent`) + 4원형 퀵 버튼(손전등/타이머/계산기/카메라) + 회전/방해금지/홈/설정 타일 + 시스템 제어(접근성) + 잠금화면/권한 카드 |
| Dynamic Island | 상태바 아래 **인플로우** 배치(겹침 없음). 충전 중에는 초록 번개 + `충전 중` + 초록 배터리 링, 탭 시 스프링 확장(배터리 링·이전/재생/다음·검색·제어 센터·편집) |
| 잠금화면 | 전원 ON → iOS 26 리퀴드 글래스 숫자 시계(길쭉한 반투명 화이트 + 스트로크/광택), 날짜, 미니 위젯 3칸(날씨/원형 배터리 링/시간·알람), 위로 밀어 해제, 손전등/카메라 유리 버튼 (기본 ON) |
| GPU 그래픽 | **Android 13+ AGSL RuntimeShader**: `liquid_glass`(굴절·색분산·스페큘러·림), `glass_sheen`(유리 광택), `aurora_flow`(실시간 오로라 빛흐름). Android 12는 `RenderEffect.createBlurEffect`, Android 11 이하는 고해상도 월페이퍼 + 다층 반투명 폴백. 모든 효과 `SDK_INT` 가드 + try-catch |
| 월페이퍼 10종 | 1080×2400 무손실 PNG를 Python/PIL+numpy로 직접 렌더(Fluid OS풍 실크 리본 파동·빛 번짐·필름 그레인). 편집기에서 실제 썸네일 그리드로 선택 |
| 커스텀 편집기 | iOS 그룹 인셋 리스트 스타일. 월페이퍼 썸네일 그리드·사진·블러·아이콘 스타일 4종·글래스·레이아웃·시계/포인트 컬러·위젯/홈 상단 위젯·AssistiveTouch. 실시간 미리보기·Undo(영구)·초기값·임시저장→적용 |
| 흔들기 편집 | 앱 길게 누르기 → `홈 화면 편집 (흔들기)` → 홈·독 아이콘 ±2.0~2.5° 위상 지글 + 회색 유리 `–` 배지, 우상단 `완료`로 종료 |
| 권한 체크리스트 | 13개 카드: 기본 홈 앱 / 다른 앱 위에 표시 / 배터리 제한 없음 / 시스템 설정 변경 / 알림 허용 / 사진 / **알림 접근** / **접근성 서비스** / **캘린더** / **카메라** / **Wi‑Fi 상태** / **블루투스 상태** / **방해금지 모드 접근** — 이유 + 삼성 설정 경로 + [바로 이동] |
| 크래시 방지 | `CrashReporter`(미처리 예외 기록 → 다음 실행 시 [복사] 다이얼로그), FGS 시작 가드(중복 startForegroundService 5초 타임아웃 크래시 수정), Android 14 `RECEIVER_NOT_EXPORTED` 일괄 적용, 동기 앱 로딩(첫 프레임부터 아이콘·독 표시), 전 구간 try-catch 격리 |

## 🔒 개인정보
- **100% 오프라인 작동 (데이터/와이파이 없이 실행)** — 코드에 네트워크 통신 코드가 **한 줄도 없습니다** (광고·추적·외부 전송 0). `INTERNET`/`ACCESS_NETWORK_STATE`는 선언만 되어 있고 어디에서도 사용하지 않으며, 와이파이/모바일 데이터를 꺼도 모든 기능이 동일하게 동작합니다.
- 알림 접근: 알림의 **패키지 이름과 개수만** 셉니다(제목·내용·텍스트 미읽음).
- 접근성 서비스: 전역 액션 실행만 하며 `canRetrieveWindowContent=false`.
- 캘린더: 기기 안에서 다음 일정 1건만 읽어 Today View에 표시.
- 앱 위치(순서·독·숨김·폴더)는 패키지명 기준 JSON으로 영구 저장되어 업데이트해도 그대로 유지됩니다.

## 🧪 테스트 & 빌드
```bash
./jvm-tests/run-tests.sh          # 순수 Java 로직 JVM 테스트 533/533
cd glass-os-launcher
JAVA_HOME=/workspace/.tmp/toolchain/jdk-17.0.21.1+2 \
ANDROID_HOME=/workspace/.tmp/toolchain/android-sdk \
GRADLE_USER_HOME=/workspace/.tmp/gradle-home \
/workspace/.tmp/toolchain/gradle-8.7/bin/gradle --no-daemon --offline assembleDebug
python3 tools/generate_wallpapers.py   # 월페이퍼 10종 재렌더
```
