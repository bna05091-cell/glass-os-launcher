# GlassOS 런처 v1.1.6 — 🗑️ GlassOS 런처 자체 삭제 버튼 · 📴 100% 오프라인 명시

`com.yejun.glasslauncher` · `versionCode 8` · `versionName 1.1.6` · minSdk 24 / targetSdk 34
기존 debug 서명 키 그대로(`SHA-256 c4f880be5b660664a88118cf07ebcfe14e5c0ab27921579db140e0041aa2f543`) · v1 + v2 + v3 3중 서명 → 덮어쓰기 업데이트 가능. 앱 배치 · 폴더 · 설정 그대로 유지.

예준님 요청: **"이앱 지우는 버튼추가 그리고오프라인이여도되게"**

## 🗑️ 1. `GlassOS 런처 삭제` 버튼 — 3곳에 배치

| 위치 | 모습 |
|---|---|
| **권한 게이트 하단** (`PermissionSheet`) | 13개 권한을 다 켜고 싶지 않을 때 바로 지울 수 있게, 게이트 맨 아래 조용한 빨간 **`GlassOS 런처 삭제`** 링크 (제한된 설정 안내 링크 아래) |
| **편집기 맨 아래** (`EditSheetView`) | 새 **`앱 정보 · 관리`** 섹션 — `100% 오프라인 작동 (데이터/와이파이 없이 실행)` 한 줄 · `버전 1.1.6 (8) · com.yejun.glasslauncher` · **[앱 정보 열기]** · 빨간 글씨 **[GlassOS 런처 삭제]** 버튼 |
| **제어 센터 맨 아래** (`ControlCenterOverlay`) | 권한 카드 다음, 맨 아래에 조용한 빨간 **`GlassOS 런처 삭제`** 텍스트 버튼. 스크롤뷰가 **내비게이션 바 인셋 + 28dp** 하단 패딩을 그대로 유지(`clipToPadding=false`)해서 삼성 3버튼 내비바 위로 스크롤돼요 |

## 🏠 2. 공통 헬퍼 `MainActivity.confirmUninstallSelf()`

1. **확인 다이얼로그** (`GlassAlert` 테마) — `LauncherLogic.uninstallDialogMessage()`
   - **GlassOS가 지금 기본 홈 앱이 아닐 때**: “GlassOS 런처를 삭제할까요? 홈 화면 배치 · 폴더 · 잠금화면 설정이 모두 사라져요. (사진 · 연락처 등 다른 데이터는 그대로예요)” → **[삭제]** / **[취소]**
   - **지금 기본 홈 앱일 때**: “지금 GlassOS가 기본 홈 앱으로 설정되어 있어요. **기본 홈 앱을 다른 런처(One UI 홈 등)로 바꾼 뒤 삭제하면 안전해요.**” →
     - **[기본 홈 바꾸기]** — `Settings.ACTION_HOME_SETTINGS`(폴백 `ACTION_MANAGE_DEFAULT_APPS_SETTINGS`)로 홈 앱 선택 화면을 열고, “다른 런처를 고른 뒤 GlassOS를 다시 열면 삭제를 이어서 할 수 있어요” 토스트. 대기 플래그(`uninstall_pending_home_change`)를 SharedPreferences에 저장해 두고, **기본 홈이 실제로 바뀐 상태로 GlassOS가 다시 뜨면(`onResume`) 삭제 확인을 자동으로 이어서** 띄워요 (프로세스가 꺼져도 유지).
     - **[바로 삭제]** — 경고를 건너뛰고 바로 Android 삭제 창
     - **[취소]**
2. **삭제 실행 `MainActivity.requestSelfUninstall()`**
   - `Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName()))` → Android 기본 삭제 확인 창
   - 그 창을 열 수 없으면(인텐트 실패) **앱 정보 화면으로 폴백** (`ACTION_APPLICATION_DETAILS_SETTINGS`, “앱 정보 화면에서 [삭제]를 눌러 주세요”), 그것도 안 되면 “설정 → 애플리케이션 → GlassOS 런처 → [삭제]” 토스트 안내

## 📴 3. 100% 오프라인 작동 확인 & 명시

- 전 소스 재점검: `java.net` · `HttpURLConnection` · `okhttp` · 소켓 · `WebView` · `DownloadManager` · `http(s)://` 호출 **0줄**. `INTERNET` / `ACCESS_NETWORK_STATE`는 매니페스트에 **선언만** 있고 사용하는 코드가 없어요 (와이파이/모바일 데이터를 꺼도, 비행기 모드에서도 동일하게 동작).
- **권한 게이트**(진행 카드 아래) · **편집기**(`앱 정보 · 관리` 섹션) · **README**에 **“100% 오프라인 작동 (데이터/와이파이 없이 실행)”** 한 줄 명시 (`LauncherLogic.OFFLINE_GUARANTEE`).

## 🧪 4. 로직 · 검증

- `LauncherLogic` 순수 Java 추가: `OFFLINE_GUARANTEE` · `uninstallPackageUri(pkg)` · `uninstallResumeAfterHomeChange(pending, defaultHomeHeld)` · `uninstallDialogMessage(defaultHomeHeld)`
- `LauncherStore`: `isUninstallPendingHomeChange()` / `setUninstallPendingHomeChange(boolean)`
- JVM 테스트: **533/533 통과** (`jvm-tests/run-tests.sh`, 셀프 삭제 · 오프라인 로직 테스트 19개 추가 — 기존 514)
- APK: `aapt2 dump badging` → `versionCode 8`, `versionName 1.1.6`, `sdkVersion 24`, `targetSdkVersion 34`
- `apksigner verify --min-sdk-version 23`: **v1=true, v2=true, v3=true**, 인증서 SHA-256 `c4f880be…f543` 동일, `zipalign -c 4` 정상, `META-INF/CERT.RSA·CERT.SF·MANIFEST.MF` 포함

## ⚠️ 실기기 확인이 필요한 부분 (빌드 환경에 실기기 없음)

- 게이트 하단 · 편집기 맨 아래 · 제어 센터 맨 아래의 `GlassOS 런처 삭제` 링크가 잘 보이고 눌리는지
- 기본 홈 앱 상태에서 [바로 삭제] → Android 삭제 창이 뜨고 확인 시 실제로 삭제되는지 (삭제 후 시스템이 새 홈 앱을 묻는지)
- [기본 홈 바꾸기] → 홈 앱 선택 화면에서 One UI 홈 선택 → GlassOS를 다시 열면 삭제 확인이 이어서 뜨는지
