# GlassOS 런처 v1.1.1 — 릴리스 노트

`com.yejun.glasslauncher` · `versionCode 3` · `versionName 1.1.1` · minSdk 24 / targetSdk 34
v1.0.0·v1.1.0과 동일한 debug 서명 키(`SHA-256 c4f880be5b660664a88118cf07ebcfe14e5c0ab27921579db140e0041aa2f543`) → 덮어쓰기 업데이트 가능. 앱 배치·폴더·설정은 그대로 보존됩니다.

## 🔐 “인증서를 찾을 수 없습니다” 오류 수정
- v1.1.0 APK는 **v2 서명만** 켜져 있었고 v1(JAR)·v3 서명이 빠져 있어 일부 삼성/설치기에서 `NO_CERTIFICATES` 오류가 났습니다.
- 이번 빌드는 `signingConfigs.debug`에서 **`enableV1Signing`·`enableV2Signing`·`enableV3Signing` 모두 `true`**로 설정해 **v1 + v2 + v3 3중 서명**으로 빌드했습니다.
- APK 안에 `META-INF/MANIFEST.MF` · `META-INF/CERT.SF` · `META-INF/CERT.RSA`가 실제로 포함됐고, `jarsigner -verify`와 `apksigner verify --min-sdk-version 23`에서 **v1=true, v2=true, v3=true**로 검증됐습니다.
- 서명 인증서는 기존과 완전히 동일합니다: `CN=Android Debug`, `SHA-256 c4f880be5b660664a88118cf07ebcfe14e5c0ab27921579db140e0041aa2f543` (새 키를 만들지 않음).
- 참고: `apksigner verify --verbose --print-certs`를 옵션 없이 실행하면 APK의 `minSdkVersion 24` 때문에 apksigner가 v2/v3가 있을 때 v1(JAR) 검증을 건너뛰어 `v1: false`로 표시합니다(APK에 v1 서명이 없다는 뜻이 아님). v1 포함 여부는 `--min-sdk-version 23`으로 확인할 수 있습니다.

## 🏠 기본 홈 앱 원터치 설정 (Android 10+)
- 첫 실행 환영 창의 **[기본 홈 앱으로 설정]**, 권한 체크리스트의 **기본 홈 앱 [기본 홈 앱 설정]**, 편집기 **[기본 홈 앱 설정]**, 제어 센터 **기본 홈 앱** 타일이 모두 `MainActivity.requestDefaultHome()`을 호출합니다.
- Android 10+(API 29+)에서는 `RoleManager.ROLE_HOME`의 **시스템 원터치 팝업**(“기본 홈 앱으로 설정하시겠습니까?”)을 `startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_HOME_ROLE)`로 바로 띄웁니다. (`isRoleAvailable` && `!isRoleHeld`일 때)
- API < 29이거나 RoleManager를 쓸 수 없으면 기존 `Settings.ACTION_HOME_SETTINGS`(→ 기본 앱 설정)로 자동 폴백합니다.
- 설정 완료(`RESULT_OK`) 시 “기본 홈 앱으로 설정했어요” 토스트를 보여주고 권한 체크리스트를 갱신합니다.

## 🧪 검증
- JVM 로직 테스트 457/457 통과.
- `aapt2 dump badging`: `versionCode='3' versionName='1.1.1'`, `minSdk 24`, `targetSdk 34`, 런처 권한 구성 기존과 동일.
- `zipalign -c 4`: 정렬 정상.
- 빌드 환경에 실기기가 없어 **시스템 기본 홈 팝업이 실제 삼성 기기에서 뜨는 모습은 실기기 확인이 필요**합니다. 코드는 API 29+ 가드 + try-catch + 설정 화면 폴백으로 감쌌습니다.
