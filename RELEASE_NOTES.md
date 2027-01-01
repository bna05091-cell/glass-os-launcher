# GlassOS 런처 v1.1.0 — 릴리스 노트

`com.yejun.glasslauncher` · `versionCode 2` · `versionName 1.1.0` · minSdk 24 / targetSdk 34
v1.0.0과 동일한 debug 서명 키 → 덮어쓰기 업데이트 가능. 앱 배치·폴더·설정은 그대로 보존됩니다.

## 🛠 실기기 피드백 전면 수정
- **다이나믹 아일랜드 겹침 제거**: 절대 배치 → 홈 콘텐츠 인플로우(상태바 아래)로 이동, 상단 버튼은 좌우 원형 아이콘 버튼.
- **시계 디자인**: 굵은 `오후 3:00` → 날짜 작게 + 얇은 숫자 `3:00`(+작은 오전/오후). 잠금화면은 iOS 26 길쭉한 반투명 글래스 숫자.
- **홈 화면 여백**: 큰 위젯 4개는 Today View로 이동. 홈 첫 화면은 상단 2칸 정사각 위젯 + 4열 아이콘 그리드 + 아담한 가운데 `검색` 캡슐(88×30dp) + 32dp 라운드 유리 독(92dp).
- **앱 로딩 멈춤**: 첫 프레임부터 PackageManager를 동기 스캔해 아이콘·독이 즉시 표시. 실패 시 이유를 화면에 표시하고, 백그라운드 재스캔은 패키지 변경 시에만.
- **하단 바 정렬**: 좌우 weight 1 대칭 셀로 가운데 검색 캡슐 정확히 중앙 정렬, 앱 보관함은 우측 소형 원형 버튼.
- **유리(GlassView) 재질**: 0.5dp 헤어라인(`#26FFFFFF`), 딥 글래스 틴트(#1B~#29 수준), 과한 상단 흰 선 제거, 미세한 광택만.
- **배경**: 1080×2400 무손실 PNG 월페이퍼 10종(실크 리본 파동·빛 번짐·그레인) 내장 + Android 13+ AGSL 실시간 오로라/리퀴드 글래스 셰이더.

## 💥 크래시 전수 감사 · 근본 수정
- **LockScreenService**: 이미 실행 중이면 `startForegroundService` 재호출 금지, `onStartCommand`마다 `startForeground` 재확인, 실패 시 조용히 `stopSelf` → Android 14의 5초 FGS 타임아웃 크래시(“가만히 있으면 튕김”) 제거.
- **AssistiveTouchService**: 동일한 FGS 가드 + `BAD_TOKEN`/권한 실패 시 안전 종료.
- **Android 14 `RECEIVER_NOT_EXPORTED`**: 배터리·패키지·화면 ON/OFF·잠금화면 배터리 리시버 전부 `Ui.safeRegisterReceiver`(API 33+ 플래그 + try-catch)로 통일. 스티키 배터리 조회도 동일.
- **RenderEffect/AGSL**: 반지름 1~60px 클램프, `SDK_INT >= 31/33` 가드, 모든 셰이더 생성·적용 try-catch(실패 시 자동 폴백).
- **앱 로딩/뷰 생성**: `applyAppsList`·`rebuildHome`·페이지 빌드·배지·아이콘 로드 전 구간 개별 try-catch 격리, 실패 시 안전 화면 + [다시 시도].
- **CrashReporter**: `GlassApp`(Application)에서 미처리 예외 핸들러 설치 → `files/last_crash.txt`에 시간·기기·버전·스택 저장 → 다음 실행 시 다이얼로그 + [복사].
- **타이머/null**: ticker·배터리·저장공간·아날로그 시계는 detach 시 정지되고 null/파괴 상태를 확인.

## ✨ 신규 기능
- 3단 페이지(Today View / 홈 / 앱 보관함) + 도트 인디케이터(오늘 위젯 아이콘 · 홈 도트 · 보관함 아이콘).
- iOS 유리 폴더(2×2 미니 미리보기, 스프링 확대, 이름 수정, 꺼내기/넣기/해체, JSON 마이그레이션).
- 실제 알림 배지(NotificationListenerService + BadgeStore, 1~99/99+, 폴더 합산).
- 아이콘 스타일 4종(기본/다크/틴트/클리어) + 이름 숨김 시 아이콘 12% 확대.
- AssistiveTouch + GlassAccessibilityService(전역 액션 전용, 내용 읽기 없음).
- 제어 센터 업그레이드(연결 그룹·미디어 키·캡슐 슬라이더·4원형 퀵 버튼·시스템 내비).
- Dynamic Island 충전 링/미디어 컨트롤/빠른 실행 확장.
- 잠금화면 미니 위젯 3칸(날씨/배터리 링/시간·알람).
- 흔들기 편집 모드(±2.0~2.5° 지글 + 회색 유리 `–` + [완료]).
- 권한 체크리스트 13종(알림 접근·접근성·캘린더·카메라·Wi‑Fi·블루투스·방해금지 추가).
- 월페이퍼 10종 + 편집기 썸네일 그리드.

## ⚠️ 미검증 (정직하게)
- 빌드 환경에 실기기가 없어 컴파일·JVM 457검사·APK 정적 검증(aapt2/apksigner, 서명 일치)까지만 확인했습니다. 실기기에서 AGSL 셰이더/블러 성능, 알림 접근·접근성 서비스 권한 흐름, AssistiveTouch 오버레이, 캘린더 권한은 사용자 기기에서 최종 확인이 필요합니다.
