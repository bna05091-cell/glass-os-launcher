# GlassOS 런처 v1.1.5 — 🔒 필수 권한 시작 게이트 (권한 다 허용하기 전엔 시작 불가!)

`com.yejun.glasslauncher` · `versionCode 7` · `versionName 1.1.5` · minSdk 24 / targetSdk 34
기존 debug 서명 키 그대로(`SHA-256 c4f880be5b660664a88118cf07ebcfe14e5c0ab27921579db140e0041aa2f543`) · v1 + v2 + v3 3중 서명 → 덮어쓰기 업데이트 가능. 앱 배치·폴더·설정 보존.

예준님 요청: **"그리고 저 권한허용다 안하면 시작안되게 ㄱ"**

## 🔒 1. 필수 권한을 다 허용하기 전에는 홈 화면으로 못 들어감 (`PermissionSheet` 게이트 모드 + `MainActivity`)

- `PermissionSheet`를 **풀스크린 필수 권한 게이트 모드**(`new PermissionSheet(host, true)`)로 확장했습니다.
- `MainActivity`의 **`onCreate` · `onResume` · `onWindowFocusChanged`마다** `enforcePermissionGate()`를 실행 — 현재 `PermissionSheet`에 있는 **13개 권한 중 하나라도 빠져 있으면**(또는 이 기기에 해당 하드웨어가 없으면 자동 통과) 홈 화면으로 들어가지 않고 풀스크린 게이트를 띄웁니다. 게이트가 떠 있는 동안 `homeContent`는 `INVISIBLE`로 숨겨지고, 게이트 뒤의 홈·오버레이는 아무것도 열려 있지 않습니다.
- **뒤로가기로 절대 닫히지 않음**: `onBackPressed()` 맨 앞에서 게이트를 가로채 “모든 권한을 허용해야 시작할 수 있어요” 토스트 + 햅틱만 하고 리턴. 바깥 터치·딤 탭도 없음(게이트 전체가 화면을 덮음). `closePermissionSheet()`도 게이트 시트는 무시하고 `refresh()`만 합니다.
- 게이트 중에는 AssistiveTouch 액션 인텐트(`handleActionIntent`)·제어 센터·스포트라이트·편집기·환영 창·권한 시트 중복 열기(`openPermissionSheet`)가 모두 막힙니다.

## 📊 2. 진행률 · 실시간 체크 표시

- 상단 진행 카드: **큰 `N / 13` 카운터 + `허용됨` 라벨 + `%` + 굵직한 진행률 바**(폭이 부드럽게 애니메이션) + `아직 N개 권한이 남아 있어요 · 카드의 [허용하러 가기]를 눌러 주세요` 안내.
- **13개 항목 전부 표시**: 아직 필요한 권한은 큰 카드로 먼저(**기본 홈 앱 카드가 맨 위**), 허용 완료된 권한은 초록 체크 컴팩트 행으로 정리. 게이트에서는 미허용 항목의 배지가 모두 **`필수`**.
- `onResume` / `onWindowFocusChanged`(설정에서 돌아올 때)뿐 아니라 `onRequestPermissionsResult` · `onActivityResult(REQ_HOME_ROLE)`마다 즉시 재검사. 상태가 바뀌면 목록을 다시 그리고 **새로 허용된 항목은 스프링 애니메이션**으로 체크 표시가 톡 나타납니다. 스크롤 위치는 유지.
- 상태가 그대로면 목록을 다시 그리지 않아 깜빡임이 없습니다.

## 🟢 3. [GlassOS 시작하기] 버튼

- 하단 고정 버튼: 아직 남은 권한이 있으면 `GlassOS 시작하기 · N개 남음`(어두운 비활성 스타일), 누르면 남은 개수를 알려주고 맨 위로 스크롤 + 살짝 흔들림.
- **모두 허용되면 초록색으로 활성화** + 살짝 햅틱 + 버튼 팝 애니메이션, 진행 바·카운터도 초록으로. 누르면 `MainActivity.onPermissionGatePassed()`가 **다시 한 번 권한 상태를 확인한 뒤** 게이트를 닫고 홈 화면을 보여주며 “모든 권한 허용 완료 · GlassOS를 시작합니다” 토스트. (환영 창·온보딩 플래그도 함께 완료 처리)

## 🧭 4. [허용하러 가기] · 런타임 권한 영구 거절 대응

- 각 권한 카드에 **정확한 삼성 설정 경로 + [허용하러 가기]** 버튼(+ 보조 [앱 정보 열기]).
  - **기본 홈 앱** → `RoleManager.ROLE_HOME` 원터치 팝업(실패 시 홈 설정 폴백) + [기본 앱 설정 열기] 탈출구.
  - **알림 · 사진 · 캘린더 · 카메라 · 블루투스(API 31+)** → 시스템 런타임 허용 창.
  - **다른 앱 위에 표시 · 배터리 · 시스템 설정 변경 · 알림 접근 · 접근성 · 방해금지 · Wi-Fi** → 해당 설정 화면.
- **영구 거절(“다시 묻지 않음”)** 대응: 요청한 적이 있고(`perm_asked_*` 저장) · 거절 상태 · `shouldShowRequestPermissionRationale`가 false면 시스템 창이 다시 뜨지 않으므로 **바로 앱 정보 → 권한 화면으로 이동**하고 “앱 정보 → 권한에서 'OO' 항목을 허용해 주세요”를 안내합니다.

## 🧩 5. 기기 호환성 — 갇히지 않게

- 카메라(`FEATURE_CAMERA_ANY`) · 블루투스(`FEATURE_BLUETOOTH`) · Wi-Fi(`FEATURE_WIFI`) 하드웨어가 없는 기기(일부 태블릿·에뮬레이터)는 그 권한을 **`해당 기기 없음 · 자동 통과`** 행으로 표시하고 통과로 카운트합니다.
- **Android 14+ “선택한 사진만 허용”(부분 사진 접근)**도 허용으로 인정 — `READ_MEDIA_VISUAL_USER_SELECTED`를 매니페스트에 추가하고 API 34+에서는 `READ_MEDIA_IMAGES`와 함께 요청합니다.
- Android 12 이하 블루투스는 일반 권한(`BLUETOOTH`), Android 12 이하는 알림 설정 화면으로 각각 분기.

## 🆘 6. `제한된 설정 해제 안내`

- 게이트 하단 **`권한이 안 켜지나요? 제한된 설정 해제 안내 ›`** 링크 → 다이얼로그로 단계별 안내:
  1. 설정 → 애플리케이션 → GlassOS 런처 → 맨 아래 [제한된 설정] → [제한된 설정 허용] (또는 앱 정보 오른쪽 위 ⋮ → [제한된 설정 허용])
  2. “이 앱은 제한된 설정을 사용할 수 없습니다” 창이 뜨면 → [설정으로 이동] → [제한된 설정 허용]
  3. 그다음 접근성 / 알림 접근에서 GlassOS 런처를 켜기
  4. 허용 창이 다시 안 뜨면 → 앱 정보 → 권한에서 직접 허용
  5. 설정 화면이 안 열리면 카드의 [앱 정보 열기] 또는 삼성 설정에서 수동 경로
- 다이얼로그에 **[앱 정보 열기]**(`ACTION_APPLICATION_DETAILS_SETTINGS`) 버튼 포함.

## ☑️ 7. 기타

- 일반(비게이트) 권한 시트는 제어 센터·편집기에서 그대로 사용 가능하며, 안내 문구를 v1.1.5 규칙에 맞게 수정. 게이트 중에는 게이트만 열립니다.
- 게이트 배경은 홈과 같은 월페이퍼/사진 백드롭 + 어두운 스크림, 헤더에 자물쇠 글리프, 풀스크린 인셋(상태바·내비바·컷아웃) 대응(`OnApplyWindowInsetsListener`로 첫 인셋 도착 시 패딩 갱신).
- `LauncherLogic`에 순수 Java 게이트 로직 추가: `gateSlotState` · `gateSlotPassed` · `gatePassedCount` · `gateRemainingCount` · `gateAllPassed` · `gatePercent` · `gateProgressShort` · `gateProgressLabel` · `gateHintText` · `isPermanentlyDenied`.

## ✅ 검증
- JVM 로직 테스트: **514/514 통과** (`jvm-tests/run-tests.sh`, 게이트 로직 테스트 37개 추가).
- APK: `aapt2 dump badging` → `versionCode 7`, `versionName 1.1.5`, `sdkVersion 24`, `targetSdkVersion 34`.
- `apksigner verify --min-sdk-version 23`: **v1=true, v2=true, v3=true**, 인증서 SHA-256 `c4f880be…f543` 동일, `zipalign -c 4` 정상, `META-INF/CERT.RSA·CERT.SF·MANIFEST.MF` 포함.

## ⚠️ 실기기 확인이 필요한 부분 (빌드 환경에 실기기 없음)
- 첫 실행 · 업데이트 후 필요한 권한이 남아 있으면 풀스크린 게이트가 뜨고, 뒤로가기로 닫히지 않는지.
- 카드의 [허용하러 가기] → 설정에서 허용 → 돌아오면 진행률(bar · N/13)과 체크가 즉시 갱신되고, 13/13이 되면 [GlassOS 시작하기]가 초록색으로 활성화되는지.
- 삼성 One UI 6/7(Android 14/15)에서 접근성 · 알림 접근이 `제한된 설정`으로 막혀 있을 때 안내 링크의 순서대로 풀리는지.
- 카메라/블루투스가 없는 기기에서 `해당 기기 없음 · 자동 통과`로 처리되는지.
