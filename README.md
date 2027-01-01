# GlassOS 런처 (GlassOS Launcher) v1.1.1

아이폰(iOS 18 / iOS 26 **리퀴드 글래스**) 스타일의 안드로이드 커스텀 홈 런처.
Today View · 홈(유리 폴더) · 앱 보관함 3단 구조, 실제 알림 배지, AssistiveTouch, 업그레이드된 제어 센터,
전원 버튼 잠금화면, 커스텀 UI 편집기까지 들어간 100% 오프라인 런처입니다.

## ⬇️ 다운로드
- **APK (v1.1.1)**: https://github.com/bna05091-cell/glass-os-launcher/releases/download/v1.1.1/GlassOS-Launcher-v1.1.1.apk
- **Release 페이지**: https://github.com/bna05091-cell/glass-os-launcher/releases/tag/v1.1.1
- **패키지명**: `com.yejun.glasslauncher`
- **버전**: `versionCode 3` / `versionName 1.1.1`
- **최소 사양**: Android 7.0 (API 24) 이상 · `compileSdk / targetSdk 34`
- **서명**: v1.0.0/v1.1.0과 동일한 debug 키(`SHA-256 c4f880be…f543`) · **v1(JAR) + v2 + v3 서명 모두 포함** → 덮어쓰기 업데이트 가능

## 🆕 v1.1.1 변경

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
- 코드에 네트워크 통신 코드가 **한 줄도 없습니다** (광고·추적·외부 전송 0). `INTERNET`/`ACCESS_NETWORK_STATE`는 선언만.
- 알림 접근: 알림의 **패키지 이름과 개수만** 셉니다(제목·내용·텍스트 미읽음).
- 접근성 서비스: 전역 액션 실행만 하며 `canRetrieveWindowContent=false`.
- 캘린더: 기기 안에서 다음 일정 1건만 읽어 Today View에 표시.
- 앱 위치(순서·독·숨김·폴더)는 패키지명 기준 JSON으로 영구 저장되어 업데이트해도 그대로 유지됩니다.

## 🧪 테스트 & 빌드
```bash
./jvm-tests/run-tests.sh          # 순수 Java 로직 JVM 테스트 457/457
cd glass-os-launcher
JAVA_HOME=/workspace/.tmp/toolchain/jdk-17.0.21.1+2 \
ANDROID_HOME=/workspace/.tmp/toolchain/android-sdk \
GRADLE_USER_HOME=/workspace/.tmp/gradle-home \
/workspace/.tmp/toolchain/gradle-8.7/bin/gradle --no-daemon --offline assembleDebug
python3 tools/generate_wallpapers.py   # 월페이퍼 10종 재렌더
```
