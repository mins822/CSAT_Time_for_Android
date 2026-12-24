package com.example.alarm

/**
 * 개발자 로그 수집 항목의 대분류 그룹.
 * 앱에서 수집하는 모든 이벤트와 시스템 Logcat 스트림을 누락 없이 분류합니다.
 */
enum class LogCategoryGroup(
    val titleKo: String,
    val titleEn: String,
    val descriptionKo: String,
    val descriptionEn: String
) {
    LIFECYCLE_AND_SYSTEM(
        titleKo = "앱 생명주기 및 시스템 리소스",
        titleEn = "App Lifecycle & System Resources",
        descriptionKo = "앱 실행, 권한, 기기 프로필, 스레드, 메모리 및 저장공간 관리 로그",
        descriptionEn = "App startup, permissions, device profile, threads, RAM, and storage logs"
    ),
    SCHEDULE_AND_AUDIO(
        titleKo = "예약 실행 및 오디오 재생",
        titleEn = "Schedules & Audio Playback",
        descriptionKo = "알람 트리거, 접근 알림, 미루기, 종료, 오디오 재생/미리듣기, 출력 기기 및 예약 편집",
        descriptionEn = "Alarm triggers, approach alerts, snooze, stop/finish, playback, previews, output routing, and edits"
    ),
    TIMER_AND_LIVE_UPDATE(
        titleKo = "타이머·스톱워치 및 실시간 알림",
        titleEn = "Timer, Stopwatch & Live Updates",
        descriptionKo = "실시간 타이머/스톱워치, Android Live Update 승격 점검, 삼성 One UI Now Bar 정책 진단",
        descriptionEn = "Timer/stopwatch state, Android Live Update promotion checks, and Samsung One UI Now Bar diagnostics"
    ),
    UI_AND_INTERACTION(
        titleKo = "UI 조작 및 탭 로딩",
        titleEn = "UI Interaction & Tab Loading",
        descriptionKo = "버튼·설정 조작, 사운드 탭 로딩, 이미지 로딩 및 스크롤 동작",
        descriptionEn = "General UI taps, settings changes, sound tab loading, image loading, and scrolling"
    ),
    RENDER_PHYSICS_GESTURE(
        titleKo = "렌더링·물리 엔진 및 제스처",
        titleEn = "Rendering, Physics & Gestures",
        descriptionKo = "화면 렌더링/레이아웃, Cloth 표면, 물리 모션, 드래그 정렬 및 다중 선택 스윕",
        descriptionEn = "Rendering/layout, cloth surface, physics motion, drag reorder, and multi-select sweep"
    ),
    ACTIVITY_TELEMETRY(
        titleKo = "액티비티별 세부 계측 (터치·생명주기·리소스·오디오·파일·백업)",
        titleEn = "Per-Activity Telemetry (Touch, Lifecycle, Resources, Audio, File, Backup)",
        descriptionKo = "모든 액티비티에서 자동 수집되는 화면 눌림, 생명주기, 콜드 스타트, 메모리/프레임, 오디오 기기·스피커, 파일 I/O, 백업·불러오기 상세",
        descriptionEn = "Automatically collected touches, lifecycle, cold start, memory/frames, audio devices, file I/O, and backup/restore details for every Activity"
    ),
    PERFORMANCE_AND_LOGCAT(
        titleKo = "성능 분석·시스템 Logcat 및 기타",
        titleEn = "Performance, System Logcat & General",
        descriptionKo = "Recomposition, 무거운 연산, 앱/시스템/Now Bar Logcat 스트림 및 기타 일반 로그",
        descriptionEn = "Recompositions, heavy computations, app/system/Now Bar Logcat streams, and uncategorized logs"
    );

    fun localizedTitle(isKorean: Boolean): String = if (isKorean) titleKo else titleEn
    fun localizedDescription(isKorean: Boolean): String = if (isKorean) descriptionKo else descriptionEn
}

/**
 * 앱 로그 파일에 기록되는 모든 개별 데이터 분류 항목.
 * 기존 19개 SharedPreferences 키(`log_category_*`)를 그대로 보존하여 기존 설정과 완벽히 호환됩니다.
 */
enum class LogCategory(
    val group: LogCategoryGroup,
    val prefKey: String,
    val titleKo: String,
    val titleEn: String,
    val descriptionKo: String,
    val descriptionEn: String,
    val defaultEnabled: Boolean = true
) {
    // 1. 앱 생명주기 및 시스템 리소스
    APP_LIFECYCLE(
        group = LogCategoryGroup.LIFECYCLE_AND_SYSTEM,
        prefKey = "log_category_app_lifecycle",
        titleKo = "앱 시작·생명주기·인텐트·권한",
        titleEn = "App Startup, Lifecycle, Intents & Permissions",
        descriptionKo = "앱 프로세스 시작, 생명주기(Resume/Pause), 인텐트/파일 열기, 권한 결과, 세션 시작",
        descriptionEn = "Process start, lifecycle transitions, intent/file open, permission results, session start"
    ),
    DEVICE_PROFILE(
        group = LogCategoryGroup.LIFECYCLE_AND_SYSTEM,
        prefKey = "log_category_device_profile",
        titleKo = "기기·OS·One UI 시스템 프로필",
        titleEn = "Device, OS & One UI System Profile",
        descriptionKo = "제조사, 모델, Android SDK_INT_FULL 및 One UI 버전 요약 프로필",
        descriptionEn = "Manufacturer, model, Android SDK_INT_FULL, and One UI version profile"
    ),
    DEVICE_MODE(
        group = LogCategoryGroup.LIFECYCLE_AND_SYSTEM,
        prefKey = "log_category_device_mode",
        titleKo = "디바이스 화면 모드 (스마트폰 vs 태블릿)",
        titleEn = "Device Screen Mode (Phone vs Tablet)",
        descriptionKo = "실행 시 화면 크기 클래스 및 태블릿 렌더 프로필 전환",
        descriptionEn = "Screen form-factor detection and tablet render profile updates"
    ),
    THREAD_LAUNCH(
        group = LogCategoryGroup.LIFECYCLE_AND_SYSTEM,
        prefKey = "log_category_thread_launch",
        titleKo = "코루틴 비동기 작업 및 스레드 스위칭",
        titleEn = "Coroutine Async Tasks & Thread Switching",
        descriptionKo = "초기 로딩 및 백그라운드 코루틴/스레드 실행 추적",
        descriptionEn = "Initial loading and background coroutine/thread dispatch tracking"
    ),
    RAM_USAGE(
        group = LogCategoryGroup.LIFECYCLE_AND_SYSTEM,
        prefKey = "log_category_ram_usage",
        titleKo = "초기 데이터 로드 시 RAM 사용량",
        titleEn = "RAM Usage During Data Load",
        descriptionKo = "목록/엔티티 로드 시 추정 힙 메모리 점유량 기록",
        descriptionEn = "Estimated heap memory footprint during initial entity loads"
    ),
    DATA_SIZE(
        group = LogCategoryGroup.LIFECYCLE_AND_SYSTEM,
        prefKey = "log_category_data_size",
        titleKo = "데이터 용량 및 메모리 점유율",
        titleEn = "Data Footprint & System Memory",
        descriptionKo = "알람/그룹/음원 데이터 크기 및 JVM 사용/최대 메모리 요약",
        descriptionEn = "Schedule/group/sound data sizes and JVM used/max memory summaries"
    ),
    STORAGE_RESTORE(
        group = LogCategoryGroup.LIFECYCLE_AND_SYSTEM,
        prefKey = "log_category_storage_restore",
        titleKo = "데이터 백업·복원 저장공간 사용량",
        titleEn = "Backup & Restore Storage Usage",
        descriptionKo = "백업/복원 시 DB 레코드 및 추출 파일 스토리지 크기 기록",
        descriptionEn = "DB record and extracted media file sizes during backup and restore"
    ),
    STORAGE_CLEANUP(
        group = LogCategoryGroup.LIFECYCLE_AND_SYSTEM,
        prefKey = "log_category_storage_cleanup",
        titleKo = "음원·이미지 즉시 삭제 및 저장공간 정리",
        titleEn = "Immediate Media Deletion & Storage Cleanup",
        descriptionKo = "음원/이미지 삭제 시 실제 파일 제거, 중복 제거 및 고아 파일 정리 결과",
        descriptionEn = "Physical file deletion, deduplication, and orphaned file sweep results"
    ),

    // 2. 예약 실행 및 오디오 재생
    REALTIME(
        group = LogCategoryGroup.SCHEDULE_AND_AUDIO,
        prefKey = "log_category_realtime",
        titleKo = "실시간 예약 도착·트리거·재예약",
        titleEn = "Real-Time Schedule Arrival & Trigger",
        descriptionKo = "예약 브로드캐스트 수신, 트리거, 시작, 재예약 및 타종 예약 자동 시작",
        descriptionEn = "Alarm broadcast receipt, trigger, start, reschedule, and bell auto-start"
    ),
    APPROACH(
        group = LogCategoryGroup.SCHEDULE_AND_AUDIO,
        prefKey = "log_category_approach",
        titleKo = "예약 접근 알림 (30분/1분 전)",
        titleEn = "Approaching Notification (30m/1m Before)",
        descriptionKo = "예약 시각 30분/1분 전 사전 접근 알림 동작 로그",
        descriptionEn = "30-minute and 1-minute pre-alarm approaching notification logs"
    ),
    SNOOZE(
        group = LogCategoryGroup.SCHEDULE_AND_AUDIO,
        prefKey = "log_category_snooze",
        titleKo = "미루기(스누즈) 상세 로그",
        titleEn = "Detailed Snooze Logs",
        descriptionKo = "알람 미루기 요청 및 재울림 스케줄링 기록",
        descriptionEn = "Alarm snooze actions and deferred trigger scheduling"
    ),
    STOP_FINISH(
        group = LogCategoryGroup.SCHEDULE_AND_AUDIO,
        prefKey = "log_category_stop_finish",
        titleKo = "재생 중단 및 종료 상세 로그",
        titleEn = "Playback Stop & Finish Logs",
        descriptionKo = "사용자 중단, 사전 중단, 정상 재생 완료 및 서비스 종료 흐름",
        descriptionEn = "User stop, pre-stop, natural completion, and service shutdown flow"
    ),
    PLAYBACK(
        group = LogCategoryGroup.SCHEDULE_AND_AUDIO,
        prefKey = "log_category_playback",
        titleKo = "알람 오디오 재생·볼륨·포커스·진동·WakeLock",
        titleEn = "Alarm Audio Playback, Volume, Focus & WakeLock",
        descriptionKo = "MediaPlayer 준비/성공/실패, 폴백, 오디오 포커스, 볼륨 조절, 진동 및 WakeLock",
        descriptionEn = "MediaPlayer prepare/success/error, fallback, audio focus, volume, vibrator, and WakeLock"
    ),
    TEST_SOUND(
        group = LogCategoryGroup.SCHEDULE_AND_AUDIO,
        prefKey = "log_category_test_sound",
        titleKo = "사운드 미리듣기 (테스트 재생)",
        titleEn = "Sound Preview (Test Playback)",
        descriptionKo = "사운드 라이브러리/편집창 미리듣기 데이터소스 검증 및 재생 상태",
        descriptionEn = "Preview playback datasource preflight checks and player lifecycle"
    ),
    DEVICE(
        group = LogCategoryGroup.SCHEDULE_AND_AUDIO,
        prefKey = "log_category_device",
        titleKo = "오디오 출력 기기 라우팅·블루투스·스트림 정책",
        titleEn = "Audio Output Routing, Bluetooth & Stream Policy",
        descriptionKo = "스피커/이어폰/블루투스 출력 기기 결정 및 오디오 스트림 정책 변경",
        descriptionEn = "Speaker/headset/Bluetooth output device resolution and stream usage policy"
    ),
    ALARM_EDIT(
        group = LogCategoryGroup.SCHEDULE_AND_AUDIO,
        prefKey = "log_category_alarm_edit",
        titleKo = "예약 추가/편집 항목 변경 상세",
        titleEn = "Schedule Add/Edit Field Changes",
        descriptionKo = "예약 편집 시 시간·요일·음원·옵션 변경 상세 기록",
        descriptionEn = "Field-level schedule creation and edit changes"
    ),

    // 3. 타이머·스톱워치 및 실시간 알림
    TIMER_STOPWATCH(
        group = LogCategoryGroup.TIMER_AND_LIVE_UPDATE,
        prefKey = "log_category_timer_stopwatch",
        titleKo = "실시간 타이머·스톱워치 및 코디네이터",
        titleEn = "Timer, Stopwatch & Coordinators",
        descriptionKo = "타이머/스톱워치 시작·일시정지·재개·리셋 및 수능/일반 코디네이터 명령",
        descriptionEn = "Timer/stopwatch start, pause, resume, reset, and coordinator commands"
    ),
    LIVE_UPDATE(
        group = LogCategoryGroup.TIMER_AND_LIVE_UPDATE,
        prefKey = "log_category_live_update",
        titleKo = "Android Live Update 승격·요건·지연 점검",
        titleEn = "Android Live Update Promotion & Diagnostics",
        descriptionKo = "승격 요건 검증, FLAG_PROMOTED_ONGOING 지연 재확인, 리디렉션 차단",
        descriptionEn = "Promotable characteristics check, delayed FLAG_PROMOTED_ONGOING verification, redirect blocks"
    ),
    SAMSUNG_NOW_BAR(
        group = LogCategoryGroup.TIMER_AND_LIVE_UPDATE,
        prefKey = "log_category_samsung_now_bar",
        titleKo = "삼성 One UI Now Bar 정책·상태 진단",
        titleEn = "Samsung One UI Now Bar Policy Diagnostics",
        descriptionKo = "One UI 8.0/8.5/9.0 판정, 삼성 전용 지연 재확인 및 설정 이동 결과",
        descriptionEn = "One UI 8.0/8.5/9.0 tier evaluation, Samsung delayed checks, and settings launch"
    ),

    // 4. UI 조작 및 탭 로딩
    UI_INTERACTION(
        group = LogCategoryGroup.UI_AND_INTERACTION,
        prefKey = "log_category_ui_interaction",
        titleKo = "UI 일반 조작 및 설정 변경",
        titleEn = "General UI Interactions & Settings",
        descriptionKo = "버튼 탭, 설정 토글, 정렬 변경 및 테스트 그룹 관리 동작",
        descriptionEn = "Button clicks, settings changes, sort mode changes, and test group actions"
    ),
    SOUND_TAB_LOAD(
        group = LogCategoryGroup.UI_AND_INTERACTION,
        prefKey = "log_category_sound_tab_load",
        titleKo = "사운드 탭 데이터 로딩 및 배치",
        titleEn = "Sound Tab Data Loading & Layout",
        descriptionKo = "사운드 탭 진입 시 목록 준비, 초기 바인딩 및 배치 완료 시간",
        descriptionEn = "Sound tab initial data hydration, binding, and layout timings"
    ),
    IMAGE_LOAD(
        group = LogCategoryGroup.UI_AND_INTERACTION,
        prefKey = "log_category_image_load",
        titleKo = "이미지 불러오기 작업",
        titleEn = "Image Loading Tasks",
        descriptionKo = "그룹/알람 카드 배경 이미지 디코딩 및 로딩 상태",
        descriptionEn = "Group and schedule card background image decode and load events"
    ),
    SCROLL(
        group = LogCategoryGroup.UI_AND_INTERACTION,
        prefKey = "log_category_scroll",
        titleKo = "목록 스크롤 및 첫 스크롤 쟁크",
        titleEn = "List Scrolling & First-Scroll Jank",
        descriptionKo = "사운드 목록 스크롤 이벤트 및 첫 스크롤 프레임 드롭 측정",
        descriptionEn = "Sound list scroll telemetry and first-scroll jank diagnostics"
    ),

    // 6. 렌더링·물리 엔진 및 제스처
    RENDER_LAYOUT(
        group = LogCategoryGroup.RENDER_PHYSICS_GESTURE,
        prefKey = "log_category_render_layout",
        titleKo = "렌더링·레이아웃·카드 최초 표시·Vulkan",
        titleEn = "Rendering, Layout, First Draw & Vulkan",
        descriptionKo = "카드 최초 컴포지션/레이아웃/드로우/노출, 렌더 지표 및 Vulkan 파이프라인",
        descriptionEn = "Card first composition/layout/draw/visible, render metrics, and Vulkan pipeline init"
    ),
    CLOTH_LAYER(
        group = LogCategoryGroup.RENDER_PHYSICS_GESTURE,
        prefKey = "log_category_cloth_layer",
        titleKo = "Cloth 표면·캐시·프리워밍 텔레메트리",
        titleEn = "Cloth Surface, Cache & Prewarm Telemetry",
        descriptionKo = "ClothLayer 셰이더/비트맵 캐시 히트율 및 프리워밍 로그",
        descriptionEn = "ClothLayer shader/cache telemetry and prewarm lifecycle"
    ),
    PHYSICS_MOTION(
        group = LogCategoryGroup.RENDER_PHYSICS_GESTURE,
        prefKey = "log_category_physics_motion",
        titleKo = "점탄성·물리 바디 모션 엔진",
        titleEn = "Viscoelastic & Physics Motion Engine",
        descriptionKo = "물리 바디 생성 및 점탄성 스프링 애니메이션 추적",
        descriptionEn = "Physics body creation and viscoelastic motion events"
    ),
    DRAG_REORDER(
        group = LogCategoryGroup.RENDER_PHYSICS_GESTURE,
        prefKey = "log_category_drag_reorder",
        titleKo = "알람·그룹 드래그 순서 변경",
        titleEn = "Drag-to-Reorder Schedules & Groups",
        descriptionKo = "알람/그룹 드래그 시작, 스왑 및 순서 저장 로그",
        descriptionEn = "Schedule and group drag reorder start, swap, and commit events"
    ),
    MULTI_SELECT(
        group = LogCategoryGroup.RENDER_PHYSICS_GESTURE,
        prefKey = "log_category_multi_select",
        titleKo = "다중 선택 스윕 제스처",
        titleEn = "Multi-Select Sweep Gestures",
        descriptionKo = "알람/그룹 목록 드래그 다중 선택 스윕 제스처 로그",
        descriptionEn = "Multi-select sweep gesture tracking on schedule and group lists"
    ),

    // 7. 액티비티별 세부 계측
    ACT_STARTUP(
        group = LogCategoryGroup.ACTIVITY_TELEMETRY,
        prefKey = "log_category_act_startup",
        titleKo = "콜드 스타트·첫 프레임 소요 시간",
        titleEn = "Cold Start & First Frame Timing",
        descriptionKo = "프로세스 시작→Application.onCreate→Activity 생성→첫 프레임 표시까지 구간별 ms",
        descriptionEn = "Per-phase ms from process start to Application.onCreate, Activity creation, and first frame"
    ),
    ACT_LIFECYCLE(
        group = LogCategoryGroup.ACTIVITY_TELEMETRY,
        prefKey = "log_category_act_lifecycle",
        titleKo = "액티비티 생명주기·인텐트·화면 전환",
        titleEn = "Activity Lifecycle, Intents & Transitions",
        descriptionKo = "모든 액티비티의 Create/Start/Resume/Pause/Stop/Destroy, 체류 시간, 인텐트, 구성 변경",
        descriptionEn = "Create/Start/Resume/Pause/Stop/Destroy, dwell time, intents, and configuration changes for every Activity"
    ),
    ACT_TOUCH(
        group = LogCategoryGroup.ACTIVITY_TELEMETRY,
        prefKey = "log_category_act_touch",
        titleKo = "화면 눌림·제스처·하드웨어 키",
        titleEn = "Screen Touches, Gestures & Hardware Keys",
        descriptionKo = "탭/길게 누르기/스와이프 판정, 좌표(dp)·화면 영역·누름 시간, 멀티터치, 뒤로가기·볼륨 키",
        descriptionEn = "Tap/long-press/swipe detection, dp coordinates, screen region, press duration, multi-touch, back/volume keys"
    ),
    ACT_RESOURCE(
        group = LogCategoryGroup.ACTIVITY_TELEMETRY,
        prefKey = "log_category_act_resource",
        titleKo = "시스템 리소스·메모리·프레임 지연",
        titleEn = "System Resources, Memory & Frame Jank",
        descriptionKo = "Java/Native 힙, 스레드 수, 주사율, 화면 크기, TrimMemory, 프레임 지연(Jank) 통계",
        descriptionEn = "Java/native heap, thread count, refresh rate, screen size, TrimMemory, and frame jank statistics"
    ),
    ACT_AUDIO_ROUTE(
        group = LogCategoryGroup.ACTIVITY_TELEMETRY,
        prefKey = "log_category_act_audio_route",
        titleKo = "오디오 기기·스피커 연결 및 볼륨 상태",
        titleEn = "Audio Devices, Speaker Connections & Volume",
        descriptionKo = "스피커/유선/USB/블루투스 기기 연결·해제 실시간 감지, 스트림 볼륨, 벨소리 모드, 재생 중 여부",
        descriptionEn = "Real-time speaker/wired/USB/Bluetooth connect/disconnect, stream volumes, ringer mode, and active playback"
    ),
    FILE_IO(
        group = LogCategoryGroup.ACTIVITY_TELEMETRY,
        prefKey = "log_category_file_io",
        titleKo = "파일 읽기/쓰기·DB 열기·저장공간 I/O",
        titleEn = "File Read/Write, DB Open & Storage I/O",
        descriptionKo = "음원 가져오기/복사/삭제, URI·에셋 열기, Room DB 생성·열기, 저장공간 스캔의 크기·소요 시간",
        descriptionEn = "Audio import/copy/delete, URI/asset open, Room DB creation/open, and storage scan sizes and timings"
    ),
    BACKUP_RESTORE(
        group = LogCategoryGroup.ACTIVITY_TELEMETRY,
        prefKey = "log_category_backup_restore",
        titleKo = "백업 내보내기·불러오기 단계별 상세",
        titleEn = "Backup Export & Restore Step Details",
        descriptionKo = "아카이브 스테이징·문자셋·매니페스트·해시 검증, 도메인별 건수, audio_list.json·음원 파일, 경고/오류, 소요 시간",
        descriptionEn = "Archive staging, charset, manifest/hash checks, per-domain counts, audio_list.json and audio files, warnings/errors, timings"
    ),

    // 8. 성능 분석·시스템 Logcat 및 기타
    RECOMPOSITION(
        group = LogCategoryGroup.PERFORMANCE_AND_LOGCAT,
        prefKey = "log_category_recomposition",
        titleKo = "화면 요소 재구성(Recomposition) 추적",
        titleEn = "UI Recomposition Tracking",
        descriptionKo = "Compose 화면 요소 재구성 횟수 추적",
        descriptionEn = "Compose UI recomposition count diagnostics"
    ),
    HEAVY_COMPUTATION(
        group = LogCategoryGroup.PERFORMANCE_AND_LOGCAT,
        prefKey = "log_category_heavy_computation",
        titleKo = "무거운 연산(정렬/필터링) 및 성능 가이드",
        titleEn = "Heavy Compute & Performance Guides",
        descriptionKo = "대량 정렬·필터링 연산 소요 시간 및 성능 가이드 로그",
        descriptionEn = "Sort/filter computation timing and performance guide diagnostics"
    ),
    ANDROID_LOGCAT(
        group = LogCategoryGroup.PERFORMANCE_AND_LOGCAT,
        prefKey = "log_category_android_logcat",
        titleKo = "앱 프로세스 Android Logcat 스트림",
        titleEn = "App Process Android Logcat Stream",
        descriptionKo = "현재 앱 PID의 실시간 [ANDROID_LOGCAT] 시스템·렌더·오류 스트림 및 덤프",
        descriptionEn = "Real-time [ANDROID_LOGCAT] stream and snapshot dump for this app PID"
    ),
    SYS_LOGCAT_LIVE_UPDATE(
        group = LogCategoryGroup.PERFORMANCE_AND_LOGCAT,
        prefKey = "log_category_sys_logcat_live_update",
        titleKo = "시스템 NotificationService·Live Update Logcat",
        titleEn = "System NotificationService & Live Update Logcat",
        descriptionKo = "시스템 버퍼의 [SYS_LOGCAT_LIVE_UPDATE] 및 [SYS_LOGCAT_NOTIF] 승격 관련 로그",
        descriptionEn = "System buffer [SYS_LOGCAT_LIVE_UPDATE] and [SYS_LOGCAT_NOTIF] promotion lines"
    ),
    SYS_LOGCAT_SAMSUNG_NOW_BAR(
        group = LogCategoryGroup.PERFORMANCE_AND_LOGCAT,
        prefKey = "log_category_sys_logcat_samsung_now_bar",
        titleKo = "삼성 One UI Now Bar 시스템 Logcat",
        titleEn = "Samsung One UI Now Bar System Logcat",
        descriptionKo = "삼성 기기의 [SYS_LOGCAT_SAMSUNG_NOW_BAR] Now Bar / OngoingActivity 로그",
        descriptionEn = "Samsung device [SYS_LOGCAT_SAMSUNG_NOW_BAR] Now Bar / OngoingActivity lines"
    ),
    GENERAL(
        group = LogCategoryGroup.PERFORMANCE_AND_LOGCAT,
        prefKey = "log_category_general",
        titleKo = "기타 일반 앱 동작 로그",
        titleEn = "Other General App Logs",
        descriptionKo = "특정 세부 항목에 속하지 않는 일반 앱 안내 및 상태 로그",
        descriptionEn = "General app notices and uncategorized diagnostic entries"
    );

    fun localizedTitle(isKorean: Boolean): String = if (isKorean) titleKo else titleEn
    fun localizedDescription(isKorean: Boolean): String = if (isKorean) descriptionKo else descriptionEn

    companion object {
        val groupedCategories: Map<LogCategoryGroup, List<LogCategory>> by lazy {
            LogCategoryGroup.entries.associateWith { group ->
                entries.filter { it.group == group }
            }
        }

        fun defaultStates(): Map<LogCategory, Boolean> =
            entries.associateWith { it.defaultEnabled }

        /**
         * PlaybackLogger에 전달된 이벤트 문자열을 정확히 하나의 [LogCategory]로 분류합니다.
         * 구체적인 접두사가 포괄적인 접두사보다 먼저 판정되도록 순서를 보장합니다.
         */
        fun classifyEvent(event: String): LogCategory {
            val trimmed = event.trimStart()
            return when {
                // 0. 액티비티별 세부 계측 (기존 접두사와 충돌하지 않는 전용 접두사)
                trimmed.startsWith("STARTUP_") -> ACT_STARTUP
                trimmed.startsWith("ACT_LIFECYCLE") -> ACT_LIFECYCLE
                trimmed.startsWith("ACT_TOUCH") ||
                    trimmed.startsWith("ACT_KEY") -> ACT_TOUCH
                trimmed.startsWith("ACT_RESOURCE") -> ACT_RESOURCE
                trimmed.startsWith("AUDIO_ROUTE_") -> ACT_AUDIO_ROUTE
                trimmed.startsWith("FILE_IO_") -> FILE_IO
                trimmed.startsWith("BACKUP_") -> BACKUP_RESTORE

                // 1. 기기 프로필 및 화면 모드 (APP_LAUNCH_* 보다 우선 판정)
                trimmed.startsWith("DEVICE_SYSTEM_PROFILE") -> DEVICE_PROFILE
                trimmed.startsWith("APP_LAUNCH_DEVICE_MODE") ||
                    trimmed.startsWith("TABLET_RENDER_PROFILE") -> DEVICE_MODE

                // 2. 삼성 Now Bar Logcat / 정책 (SAMSUNG_NOW_BAR_LOGCAT_* 를 SAMSUNG_NOW_BAR_* 보다 먼저 판정)
                trimmed.startsWith("SAMSUNG_NOW_BAR_LOGCAT") -> SYS_LOGCAT_SAMSUNG_NOW_BAR
                trimmed.startsWith("SAMSUNG_NOW_BAR_") -> SAMSUNG_NOW_BAR

                // 3. 시스템 Live Update Logcat / Android Live Update
                trimmed.startsWith("SYS_LOGCAT_") -> SYS_LOGCAT_LIVE_UPDATE
                trimmed.startsWith("LIVE_UPDATE_") ||
                    trimmed.startsWith("TIMER_LIVE_UPDATE_") ||
                    trimmed.startsWith("LIVE_NOTIFICATION_") ||
                    trimmed.startsWith("NOTIFICATION_REDIRECT_BLOCKED") ||
                    trimmed.startsWith("PROMOTABLE_") ||
                    trimmed.startsWith("PROMOTED_") -> LIVE_UPDATE

                // 4. 저장공간 정리 vs 복원 vs 용량 vs RAM vs 스레드
                trimmed.startsWith("STORAGE_CLEANUP") ||
                    trimmed.startsWith("STORAGE_SOUND_DELETE") ||
                    trimmed.startsWith("STORAGE_IMAGE_DELETE") ||
                    trimmed.startsWith("STORAGE_DEDUP") -> STORAGE_CLEANUP
                trimmed.startsWith("STORAGE_RESTORE") -> STORAGE_RESTORE
                trimmed.startsWith("DATA_SIZE") -> DATA_SIZE
                trimmed.startsWith("RAM_USAGE") -> RAM_USAGE
                trimmed.startsWith("THREAD_LAUNCH") -> THREAD_LAUNCH

                // 5. 앱 생명주기·권한·인텐트·세션
                trimmed.startsWith("APP_FIRST_LAUNCH") ||
                    trimmed.startsWith("APP_PROCESS") ||
                    trimmed.startsWith("APP_VIEWMODEL_INIT") ||
                    trimmed.startsWith("APP_LIFECYCLE") ||
                    trimmed.startsWith("APP_LAUNCH") ||
                    trimmed.startsWith("APP_EXIT") ||
                    trimmed.startsWith("APP_PERMISSION") ||
                    trimmed.startsWith("LOGGING_SESSION_") -> APP_LIFECYCLE

                // 6. 타이머·스톱워치
                trimmed.startsWith("REALTIME_TIMER") ||
                    trimmed.startsWith("REALTIME_STOPWATCH") ||
                    trimmed.startsWith("TIMER_COORDINATOR") ||
                    trimmed.startsWith("CSAT_TIMER_COORDINATOR") ||
                    trimmed.startsWith("STOPWATCH_COORDINATOR") -> TIMER_STOPWATCH

                // 7. 예약/알람 및 오디오
                trimmed.startsWith("ALARM_EDIT") -> ALARM_EDIT
                trimmed.startsWith("ALARM_APPROACH") -> APPROACH
                trimmed.startsWith("ALARM_SNOOZE") -> SNOOZE
                trimmed.startsWith("ALARM_STOP") ||
                    trimmed.startsWith("ALARM_FINISH") -> STOP_FINISH
                trimmed.startsWith("REAL_ALARM") ||
                    trimmed.startsWith("ALARM_TRIGGER") ||
                    trimmed.startsWith("ALARM_START") ||
                    trimmed.startsWith("ALARM_RESCHEDULE") ||
                    trimmed.startsWith("BELL_RESERVATION") -> REALTIME
                trimmed.startsWith("TEST_SOUND") -> TEST_SOUND
                trimmed.startsWith("DEVICE_RESOLVER") ||
                    trimmed.startsWith("AUDIO_DEVICE") ||
                    trimmed.startsWith("AUDIO_STREAM_POLICY") -> DEVICE
                trimmed.startsWith("ALARM_PLAY") ||
                    trimmed.startsWith("MEDIA_PREPARATION") ||
                    trimmed.startsWith("AUDIO_FOCUS") ||
                    trimmed.startsWith("VOLUME_ADJUST") ||
                    trimmed.startsWith("VIBRATOR_STATUS") ||
                    trimmed.startsWith("WAKELOCK_STATUS") ||
                    trimmed.startsWith("FALLBACK") -> PLAYBACK

                // 8. 사운드 탭 세부 분류 (SOUND_TAB_* 중 구체 항목 먼저)
                trimmed.startsWith("SOUND_TAB_RECOMPOSITION") ||
                    trimmed.startsWith("RECOMPOSITION") -> RECOMPOSITION
                trimmed.startsWith("SOUND_TAB_SCROLL") ||
                    trimmed.startsWith("FIRST_SCROLL_JANK") -> SCROLL
                trimmed.startsWith("SOUND_TAB_IMAGE_LOAD") ||
                    trimmed.startsWith("IMAGE_LOAD") -> IMAGE_LOAD
                trimmed.startsWith("SOUND_TAB_DATA_LOAD") ||
                    trimmed.startsWith("SOUND_TAB_LAYOUT") ||
                    trimmed.startsWith("SOUND_TAB_LOAD") ||
                    trimmed.startsWith("SOUND_TAB") -> SOUND_TAB_LOAD

                // 10. 렌더링·Cloth·물리·드래그·다중선택
                trimmed.startsWith("CLOTH_") -> CLOTH_LAYER
                trimmed.startsWith("PHYSICS_") ||
                    trimmed.startsWith("VISCOELASTIC_") -> PHYSICS_MOTION
                trimmed.startsWith("DRAG_REORDER") ||
                    trimmed.startsWith("GROUP_REORDER") ||
                    trimmed.startsWith("GROUP_DIALOG_REORDER") ||
                    trimmed.startsWith("GROUP_ROW_REORDER") -> DRAG_REORDER
                trimmed.startsWith("MULTI_SELECT") ||
                    trimmed.startsWith("GROUP_MULTI_SELECT") -> MULTI_SELECT
                trimmed.startsWith("RENDER_") ||
                    trimmed.startsWith("LAYOUT_") ||
                    trimmed.startsWith("CARD_COMPOSITION") ||
                    trimmed.startsWith("CARD_FIRST_") ||
                    trimmed.startsWith("VULKAN_RENDER") -> RENDER_LAYOUT

                // 11. 성능 연산 및 UI 일반 조작
                trimmed.startsWith("HEAVY_COMPUTATION") ||
                    trimmed.startsWith("PERF_GUIDE") -> HEAVY_COMPUTATION
                trimmed.startsWith("UI_INTERACTION") ||
                    trimmed.startsWith("SETTINGS_CHANGE") ||
                    trimmed.startsWith("AUTO_AM_PM_SETTING") ||
                    trimmed.startsWith("SHOW_BT_MAC_SETTING") ||
                    trimmed.startsWith("GROUP_SORT_OPTION") ||
                    trimmed.startsWith("TEST_GROUP_") -> UI_INTERACTION

                // 12. 기타 일반 로그
                else -> GENERAL
            }
        }

        /**
         * 시스템 Logcat 태그 프리픽스를 해당하는 Logcat 수집 [LogCategory]로 매핑합니다.
         */
        fun classifySystemLogcatTag(tagPrefix: String): LogCategory {
            val upper = tagPrefix.uppercase()
            return when {
                upper.contains("SAMSUNG_NOW_BAR") -> SYS_LOGCAT_SAMSUNG_NOW_BAR
                upper == "ANDROID_LOGCAT" -> ANDROID_LOGCAT
                else -> SYS_LOGCAT_LIVE_UPDATE
            }
        }
    }
}
