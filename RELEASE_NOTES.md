# GlassOS 런처 v1.1.3 — SnapPager 크래시 핫픽스 · 아이폰식 앱 꾹 누르기 퀵 메뉴 · 흔들기(Jiggle)

`com.yejun.glasslauncher` · `versionCode 5` · `versionName 1.1.3` · minSdk 24 / targetSdk 34
기존 debug 서명 키 그대로(`SHA-256 c4f880be5b660664a88118cf07ebcfe14e5c0ab27921579db140e0041aa2f543`) · v1 + v2 + v3 3중 서명 → 덮어쓰기 업데이트 가능. 앱 배치·폴더·설정 보존.

## 🔴 1. 편집 모드 → 뒤로가기 크래시 (SnapPager `IllegalStateException`)

예준님이 보내 주신 실제 스택트레이스:
```
java.lang.IllegalStateException: The specified child already has a parent. You must call removeView() on the child's parent first.
    at com.yejun.glasslauncher.SnapPager.setPages(SnapPager.java:54)
    at com.yejun.glasslauncher.MainActivity.buildPages(MainActivity.java:1216)
    at com.yejun.glasslauncher.MainActivity.rebuildHomeInternal(MainActivity.java:640)
    at com.yejun.glasslauncher.MainActivity.rebuildHome(MainActivity.java:514)
    at com.yejun.glasslauncher.MainActivity.endEditMode(MainActivity.java:1938)
    at com.yejun.glasslauncher.MainActivity.onBackPressed(MainActivity.java:2785)
```

- **원인**: 앱 보관함 페이지(`AppLibraryPage`)는 한 번 만들어 두고 모든 홈 재빌드에 재사용되는데, 이전 `SnapPager`의 strip이 아직 그 페이지를 자식으로 들고 있는데도 새 pager의 `strip.addView(p, lp)`를 호출 → Android가 "이미 부모가 있다"며 예외. 편집 모드에서 뒤로가기를 누르면 `endEditMode() → rebuildHome() → buildPages()`가 즉시 실행되면서 100% 재현됐습니다.
- **수정**:
  - `SnapPager.setPages()`: null과 **동일 View 인스턴스 중복을 제거**(`LauncherLogic.uniqueNonNull`)하고, `strip.addView()` 전에 **`if (p.getParent() instanceof ViewGroup) ((ViewGroup) p.getParent()).removeView(p)`** 로 기존 부모에서 반드시 분리. 분리가 불가능한 이상 상태면 그 페이지만 건너뛰어 절대 크래시하지 않음.
  - `MainActivity.buildPages()`: 페이지를 추가할 때 `addPageView()`로 중복·null을 막고 이전 부모에서 미리 분리(`libraryPage` 포함)한 뒤, `pager.setPages(LauncherLogic.uniqueNonNull(pageViews))`로 넘김.
  - 앱 전체 `addView` 재사용 지점 점검: `island`(이미 `removeView` 후 재부착), `dock`·`todayPage`·`folderOverlay`는 매번 새로 생성, `AppLibraryPage.refresh()`·`PermissionSheet`·`SpotlightOverlay`·`FolderOverlay.rebuild()`는 `removeAllViews()` 후 새 뷰만 추가 — 추가 위험 지점 없음.

## 🟠 2. 아이폰식 "앱 꾹 누르기" 유리 퀵 메뉴

- `QuickMenu.java` 신규: 앱을 길게 누르면 화면 하단의 큰 시트 대신 **누른 아이콘 바로 위(공간 없으면 아래)에 작은 리퀴드 글래스 카드가 톡! 하고 튀어나옵니다**(아이콘 중심 피벗, 230ms 오버슈트 스케일, 0.72→1.0).
- 구성: 상단에 앱 아이콘(28dp)+이름 헤더 → **앱 삭제(빨간 글씨 #FF453A, 휴지통 글리프)** · **앱 숨기기** · **앱 정보** · **홈 화면 편집** → 얇은 구분선 → 취소. 바깥을 탭하거나 뒤로가기로 닫힘.
- `앱 삭제`는 Android 시스템 삭제 확인 창(`ACTION_DELETE`)을 띄웁니다(최종 확인은 Android가 담당).
- 기존의 폴더 묶기·독 넣기·순서 이동 같은 고급 정리는 메뉴 맨 아래 **`폴더·독·순서 정리…`** 로 그대로 열 수 있어 기능이 사라지지 않습니다.
- 새 글리프 3종을 `GlyphView`에 추가: `TRASH`(휴지통) · `EYE_OFF`(숨기기) · `INFO`(정보).
- 홈·독 아이콘 모두, 앱 보관함·Today View·카테고리 시트의 길게 누르기에도 동일 적용.

## 🟡 3. 흔들기(Jiggle) 모드 — 홈 + 독 전부, – 배지 확인 메뉴

- **진입**: 퀵 메뉴의 `홈 화면 편집` 을 누르거나, 홈의 **빈 공간을 길게 누르면** 즉시 흔들기 모드(전에는 무거운 설정 편집기가 열렸음). 상단 우측 **[완료]** 버튼이 표시됩니다.
- **흔들림**: 홈 그리드의 모든 앱·폴더 + **독 아이콘까지** ±2.0~2.48°로 좌우로 계속 흔들림(아이콘마다 위상·주기를 살짝 다르게 해서 자연스럽게). 이전에는 `buildPages()`가 `jiggleViews.clear()`를 호출해 독 아이콘이 흔들리지 않던 문제도 `dockJiggleViews` 분리로 수정.
- **– 배지**: 탭하면 바로 숨기지 않고 작은 유리 확인 메뉴 **`홈 화면에서 제거` / `앱 삭제(빨간 글씨)`** 가 뜹니다.
  - `홈 화면에서 제거`: 홈 그리드에서 숨기고(독에 있으면 독 슬롯도 비움) 앱 보관함에는 그대로 유지.
  - `앱 삭제`: Android 삭제 확인 창.
- 흔들기 모드에서 아이콘을 탭하면 같은 퀵 메뉴가 열립니다(홈·독 동일).
- **종료**: 우상단 **[완료]** 또는 뒤로가기 → `stopJiggle()`로 애니메이션 정리 후 안전 복귀. SnapPager 크래시가 고쳐져 뒤로가기로도 절대 튕기지 않습니다.

## ✅ 검증
- JVM 로직 테스트: **477/477 통과** (`LauncherLogic.uniqueNonNull` 페이지 목록 정리 테스트 5개 추가).
- APK: `aapt2` → `versionCode 5`, `versionName 1.1.3`, minSdk 24 / targetSdk 34.
- `apksigner verify --min-sdk-version 23`: **v1=true, v2=true, v3=true**, 인증서 SHA-256 `c4f880be…f543` 동일, `zipalign -c 4` 정상, `META-INF/CERT.RSA·CERT.SF·MANIFEST.MF` 포함.

## ⚠️ 실기기 확인이 필요한 부분 (빌드 환경에 실기기 없음)
- 편집(흔들기) 모드에서 뒤로가기·[완료]로 홈 복귀 시 크래시 없이 돌아오는지.
- 앱 꾹 누르기 → 퀵 메뉴가 누른 아이콘 위에 톡 뜨는 위치·애니메이션, 앱 삭제/숨기기/정보/홈 화면 편집 동작.
- 흔들기 모드에서 홈·독 아이콘 모두 흔들리는지, – 배지 → [홈 화면에서 제거]·[앱 삭제] 확인 메뉴 동작.
