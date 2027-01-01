# 📱 GlassOS 런처 (GlassOS Launcher)

아이폰(iOS 26 **리퀴드 글래스**) 스타일의 안드로이드 커스텀 홈 런처.
홈 화면·독·위젯·스포트라이트·제어 센터·앱 보관함·잠금화면·커스텀 UI 편집기까지 예준님이 직접 만드는 홈 화면 앱입니다.

## ⬇️ 다운로드
- **APK (v1.0.0)**: https://github.com/bna05091-cell/glass-os-launcher/releases/download/v1.0.0/GlassOS-Launcher-v1.0.0.apk
- **Release 페이지**: https://github.com/bna05091-cell/glass-os-launcher/releases/tag/v1.0.0
- 크기 `392,691 B` · SHA-256 `5e2b384256e23bb138a04b79159718514b5f8d0d076709b8dfac864332d8f1ad`

- **패키지명**: `com.yejun.glasslauncher`
- **버전**: `versionCode 1` / `versionName 1.0.0`
- **최소 사양**: Android 7.0 (API 24) 이상 · `compileSdk / targetSdk 34`
- **APK**: debug 서명(v2 서명 검증 완료), 사이드로드용

## ✨ 기능 요약

| 영역 | 내용 |
|---|---|
| 진짜 홈 런처 | `ACTION_MAIN` + `CATEGORY_HOME` + `CATEGORY_DEFAULT` + `CATEGORY_LAUNCHER` |
| 앱 위치 영구 고정 | 순서·페이지·독 자리·숨김을 **패키지명 기준 JSON**으로 영구 저장. 테마/유리 변경·편집 취소·재실행에도 절대 초기화·혼섞임 없음. 새 앱은 맨 뒤 빈 슬롯에만 추가, 삭제 앱만 제거 |
| 리퀴드 글래스 | 배경 프리셋 5종 + 갤러리 사진 + 블러 강도, API 31+ `RenderEffect` 진짜 유리 블러(배경 슬라이스), 1dp 스펙큘러 테두리·반사광, 스쿼클 아이콘 |
| 홈 | 큰 유리 시계 3종(미니멀/볼드/클래식), 배터리 링·저장공간·빠른 메모·디데이 위젯, 다이나믹 아일랜드, 검색 알약, 플로팅 글래스 독(4·5개) |
| 제스처 | ↓ 스포트라이트(초성 검색·최근 앱) · ↑/버튼 앱 보관함(오른쪽 끝 페이지) · 빈 곳 길게 → 편집 · 시계 탭 → 잠금화면 미리보기 |
| 앱 보관함 | 오른쪽 끝 페이지. `추천/최근 · SNS·소통 · 미디어·엔터 · 유틸리티·도구 · 게임 · 기타` 유리 폴더 카드, 큰 아이콘 바로 실행, 묶음 타일/제목 → 카테고리 전체 유리 시트, 상단 빠른 검색, 숨긴 앱도 여기서 실행 |
| 제어 센터 | 밝기·볼륨 세로 유리 캡슐 슬라이더, 손전등, Wi-Fi/블루투스/비행기모드/화면 회전/방해금지/기본 홈/설정, 잠금화면 서비스 제어 |
| 커스텀 UI 편집기 | 배경·글래스 효과·레이아웃·시계·포인트 컬러·위젯 ON/OFF, 실시간 미리보기, 되돌리기(Undo, 영구 저장), 초기값 복원, **임시저장 → [적용]/[취소]**, 편집 모드 아이콘 지글 + `–` 숨김 배지 |
| 잠금화면(기본 ON) | 전원 버튼으로 화면 켜기 → `LockScreenService`가 감지해 iOS 리퀴드 글래스 `LockScreenActivity` 실행. 위로 밀어 해제(스프링), 더블탭·홈으로 버튼·뒤로가기 안전 탈출, 손전등/카메라 퀵 버튼, 배터리 알약, 알림 유리 카드 |
| 권한 안내 | 첫 실행 · 편집기 · 제어 센터에서 글래스 체크리스트(이유 + 삼성/일반 설정 경로 + [바로 이동], 실패 시 앱 정보로 폴백) |
| 햅틱/애니메이션 | 0.92f 눌림 + OvershootInterpolator 스프링, 제어 센터 스태거 등장, 스포트라이트 블러 전환, 도트 모핑, 앱 실행 스케일/페이드 |

## 📲 설치 & 첫 설정
1. Releases의 `GlassOS-Launcher-v1.0.0.apk` 설치 (출처를 알 수 없는 앱 허용)
2. 앱을 열면 **환영 시트**가 뜹니다 → `[권한 한 번에 확인]`
3. 체크리스트에서 각 카드의 **이유 · 설정 경로**를 보고 `[바로 이동]`으로 하나씩 허용:
   - 기본 홈 앱: `설정 → 애플리케이션 → 기본 앱 선택 → 홈 앱 → GlassOS 런처`
   - 다른 앱 위에 표시: `설정 → 애플리케이션 → GlassOS 런처 → 다른 앱 위에 표시 → 허용`
   - 배터리 제한 없음: `설정 → 애플리케이션 → GlassOS 런처 → 배터리 → 제한 없음`
   - 시스템 설정 변경(밝기): `설정 → 애플리케이션 → GlassOS 런처 → 시스템 설정 변경 → 허용`
   - 알림 허용: `설정 → 애플리케이션 → GlassOS 런처 → 알림 → 허용`
   - 사진 및 동영상: `설정 → 애플리케이션 → GlassOS 런처 → 권한 → 사진 및 동영상 → 허용`
4. 언제든 **삼성 One UI 홈으로 되돌리기**: `설정 → 애플리케이션 → 기본 앱 선택 → 홈 앱 → One UI 홈` (또는 제어 센터 → 기본 홈 앱)

## 🔐 권한 목록과 이유
| 권한 | 이유 |
|---|---|
| `QUERY_ALL_PACKAGES` | 앱 서랍·보관함·홈 그리드에 설치 앱 표시 |
| `REQUEST_DELETE_PACKAGES` | 앱 길게 누르기 → 시스템 제거 확인 창 |
| `WRITE_SETTINGS` | 제어 센터 화면 밝기 슬라이더·자동 회전 토글 |
| `SYSTEM_ALERT_WINDOW` | 화면 켤 때 잠금화면을 바로 위에 띄움 (Android 10+ 백그라운드 실행 제한 대응) |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 잠금화면 서비스가 절전으로 꺼지지 않게 |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | 조용한 잠금화면 감지 서비스 (`IMPORTANCE_MIN` 알림) |
| `RECEIVE_BOOT_COMPLETED` | 재부팅 후 서비스 자동 복구 |
| `POST_NOTIFICATIONS` | Android 13+ 포그라운드 서비스 알림 |
| `VIBRATE` | iOS식 햅틱 피드백 |
| `READ_MEDIA_IMAGES` / `READ_EXTERNAL_STORAGE(max 32)` | 갤러리 사진을 배경으로 선택 |
| `INTERNET`, `ACCESS_NETWORK_STATE` | **선언만** 해 둠 — v1.0.0에는 네트워크 코드가 한 줄도 없음 (추후 날씨/검색 위젯 확장용) |

## 🧪 테스트 & 빌드

```bash
# 순수 Java 로직 JVM 단위 테스트 (335개 검사)
./jvm-tests/run-tests.sh

# APK 빌드 (로컬 툴체인 예시)
cd glass-os-launcher
JAVA_HOME=/workspace/.tmp/toolchain/jdk-17.0.21.1+2 \
ANDROID_HOME=/workspace/.tmp/toolchain/android-sdk \
GRADLE_USER_HOME=/workspace/.tmp/gradle-home \
/workspace/.tmp/toolchain/gradle-8.7/bin/gradle --no-daemon --offline assembleDebug
```

### 순수 Java 로직 (`app/src/main/java/com/yejun/glasslauncher/`)
- `MiniJson.java` — 의존성 없는 JSON 파서/직렬화기
- `LauncherConfig.java` — 설정 모델(테마·글래스·레이아웃·시계·위젯), JSON 직렬화, 클램프/검증, 기본값, 초기값 복원(내용 보존)
- `LauncherLogic.java` — 초성/부분 검색 랭킹, 페이지 분할, 기본 독, 바이트 포맷, 시계/날짜/D-day 계산, 카테고리 분류, 가시 앱 재정렬, UndoStack, 글래스 알파 곡선
- `AppLayout.java` — 패키지명 기준 홈 순서·독 슬롯·숨김 상태, `reconcile()`(새 앱은 맨 뒤 추가 / 삭제 앱만 제거 / 기존 위치 불변), JSON 영속화

### Android UI (`app/src/main/java/com/yejun/glasslauncher/`)
- `MainActivity.java` — 홈 런처 본체(그리드·독·위젯·제스처·오버레이·런처 동작)
- `LockScreenActivity.java`, `LockScreenService.java`, `BootReceiver.java` — 잠금화면 & 전원 감지 서비스
- `GlassView.java`, `BackdropView.java`, `BackdropLoader.java`, `ThemePresets.java`, `Ui.java`, `GlyphView.java`, `SquircleIconView.java`, `RingView.java`, `CapsuleSliderView.java`, `SnapPager.java`, `DynamicIslandView.java`
- `EditSheetView.java`(편집기), `SpotlightOverlay.java`, `ControlCenterOverlay.java`, `AppLibraryPage.java`, `CategorySheet.java`, `PermissionSheet.java`, `ActionSheet.java`
- `AppEntry.java`, `AppRepository.java`, `LauncherStore.java`(SharedPreferences + JSON)
- `tools/generate_icons.py` — 런처 아이콘 PNG 생성(적응형 벡터와 동일한 디자인)

## ⚠️ 알려진 한계
- **실기기/에뮬레이터 E2E 미검증** (빌드 환경에 기기 없음) — 컴파일·JVM 335검사·APK 정적 검증(aapt2/apksigner)까지만 확인
- OS의 실제 시스템 잠금화면 자체는 안드로이드 보안상 교체할 수 없음 → GlassOS 잠금화면은 `showWhenLocked`로 덮는 방식이며 해제 시 원래 지문/PIN 보안 화면·홈으로 자연스럽게 돌아감
- 삼성 One UI 홈의 기존 앱 배치 좌표는 보안상 읽어올 수 없음(처음엔 이름순 시작, 이후 사용자 배치는 패키지명으로 영구 유지)
- Android 10+ 제한으로 '다른 앱 위에 표시' 권한 필요, 배터리 최적화 예외 권장
- Wi-Fi·블루투스·비행기모드는 Android 10+에서 직접 토글이 막혀 설정 패널/화면으로 연결
