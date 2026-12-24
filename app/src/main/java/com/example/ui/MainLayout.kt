package com.example.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import com.example.ui.utils.ProvideUnifiedViscoelasticEngine
import com.example.ui.utils.ViscoelasticProfilePresets
import com.example.ui.utils.ViscoelasticTabTransition
import com.example.ui.utils.rememberViscoelasticDpAsState
import com.example.ui.utils.rememberViscoelasticFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.components.*
import com.example.ui.screens.*
import com.example.ui.screens.timer.CsatAdaptiveMetrics
import com.example.ui.theme.*
import com.example.ui.viewmodel.NavigationViewModel
import com.example.ui.viewmodel.SoundViewModel
import com.example.update.PlayUpdateStatus
import com.example.update.PlayUpdateUiState
import com.example.utils.tr
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainLayout(
    viewModel: SoundViewModel,
    onSelectCustomAudioFile: () -> Unit,
    initialPendingRestoreUri: android.net.Uri? = null,
    onClearPendingRestoreUri: () -> Unit = {},
    onOpenAddScheduleDialog: () -> Unit,
    onOpenAddGroupDialog: () -> Unit,
    onClickEditSchedule: (com.example.data.model.SoundSchedule) -> Unit,
    onClickEditGroup: (com.example.data.model.SoundGroup) -> Unit,
    onEnterAmbientOnlyMode: () -> Unit = {},
    playUpdateUiState: PlayUpdateUiState = PlayUpdateUiState(),
    onCheckForPlayUpdate: () -> Unit = {},
    onStartPlayUpdate: () -> Unit = {},
    onCompletePlayUpdate: () -> Unit = {},
    onOpenPlayStoreListing: () -> Unit = {}
) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = NavigationViewModel.ROUTE_MAIN_NAVIGATION,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
        modifier = Modifier.fillMaxSize()
    ) {
        composable(NavigationViewModel.ROUTE_MAIN_NAVIGATION) { navBackStackEntry ->
            val navigationViewModel: NavigationViewModel = viewModel(viewModelStoreOwner = navBackStackEntry)
            // 타종 ViewModel을 메인 네비게이션 루트에 상주시켜 타종·설정 간 단일 상태(Single Source of Truth) 및 예약 시각 자동 시작 보장
            val persistentCsatTimerVm: com.example.ui.screens.timer.CsatTimerViewModel = viewModel(viewModelStoreOwner = navBackStackEntry)
            val csatUiState by persistentCsatTimerVm.uiState.collectAsStateWithLifecycle()
            val isCsatModalOpen = csatUiState.isBuilderOpen || csatUiState.isInfoModalOpen
            val selectedTab by navigationViewModel.activeTabIndex.collectAsStateWithLifecycle()
            val reservationOriginTab by navigationViewModel.parentBellTabIndex.collectAsStateWithLifecycle()
            val selectedSettingsCategoryId by navigationViewModel.selectedSettingsCategoryId.collectAsStateWithLifecycle()
            val mobileSettingsDetailCategoryId by navigationViewModel.mobileSettingsDetailCategoryId.collectAsStateWithLifecycle()
            val allServicesDestinationKey by navigationViewModel.allServicesDestinationKey.collectAsStateWithLifecycle()
            val expandedServiceCategoriesEncoded by viewModel.allServicesExpandedCategories.collectAsStateWithLifecycle()

            val navigateToTab: (Int) -> Unit = remember(navigationViewModel, viewModel) {
                { targetTab ->
                    navigationViewModel.selectTab(targetTab)
                    viewModel.onNavigationTabChanged(targetTab)
                }
            }

            // 예약(0)은 파일상 분리되어 있으나 로직상 타종(1)/스톱워치(2)에 종속된 하위 화면으로 동작
            val openReservationFromBell: () -> Unit = remember(navigationViewModel, viewModel) {
                {
                    navigationViewModel.openReservationFromBell(navigationViewModel.activeTabIndex.value)
                    viewModel.onNavigationTabChanged(NavigationViewModel.RESERVATION_TAB_INDEX)
                }
            }

            val exitReservationToBell: () -> Unit = remember(navigationViewModel, viewModel) {
                {
                    val targetBellTab = navigationViewModel.exitReservationToBell()
                    viewModel.onNavigationTabChanged(targetBellTab)
                }
            }

            LaunchedEffect(navigationViewModel, viewModel) {
                viewModel.onNavigationTabChanged(navigationViewModel.activeTabIndex.value)
                viewModel.externalTabNavigationEvent.collect { targetTab ->
                    navigationViewModel.selectTab(targetTab)
                }
            }

            val pendingAllServicesDest by viewModel.pendingAllServicesDestination.collectAsStateWithLifecycle()
            LaunchedEffect(pendingAllServicesDest, navigationViewModel) {
                val destKey = viewModel.consumePendingAllServicesDestination()
                if (destKey != null) {
                    navigationViewModel.selectTab(NavigationViewModel.ALL_SERVICES_TAB_INDEX)
                    navigationViewModel.setAllServicesDestination(destKey)
                }
            }

            LaunchedEffect(navigationViewModel, viewModel) {
                com.example.domain.alarm.TimerCoordinator.bellTabFocusFlow.collect {
                    navigateToTab(NavigationViewModel.BELL_TAB_INDEX)
                }
            }

            LaunchedEffect(persistentCsatTimerVm) {
                androidx.compose.runtime.withFrameNanos { }
                persistentCsatTimerVm.warmUpAfterFirstFrame()
            }

            val activityLogCtx = androidx.compose.ui.platform.LocalContext.current
            LaunchedEffect(selectedTab, allServicesDestinationKey, selectedSettingsCategoryId, mobileSettingsDetailCategoryId) {
                val screenLabel = when (selectedTab) {
                    NavigationViewModel.RESERVATION_TAB_INDEX -> "Reservation"
                    NavigationViewModel.BELL_TAB_INDEX -> "BellClock"
                    NavigationViewModel.STOPWATCH_TAB_INDEX -> "Stopwatch"
                    NavigationViewModel.GROUP_MANAGEMENT_TAB_INDEX -> "GroupManagement"
                    NavigationViewModel.SOUND_LIBRARY_TAB_INDEX -> "SoundLibrary"
                    NavigationViewModel.ALL_SERVICES_TAB_INDEX -> {
                        val dest = allServicesDestinationKey?.takeIf { it.isNotBlank() } ?: "Hub"
                        if (dest == "SETTINGS") {
                            val cat = mobileSettingsDetailCategoryId ?: selectedSettingsCategoryId
                            if (cat.isNullOrBlank()) "AllServices:Settings" else "AllServices:Settings:$cat"
                        } else {
                            "AllServices:$dest"
                        }
                    }
                    else -> "Tab$selectedTab"
                }
                com.example.alarm.ActivityLogTracker.setCurrentScreen(activityLogCtx, screenLabel)
            }

            ProvideUnifiedViscoelasticEngine {
    val selectedGroupFilter by viewModel.selectedGroupFilter.collectAsStateWithLifecycle()
    val isTestingSound by viewModel.isTestingSound.collectAsStateWithLifecycle()
    val testingSoundUri by viewModel.testingSoundUri.collectAsStateWithLifecycle()

    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp
    val adaptiveNavState = com.example.ui.utils.rememberAdaptiveNavigationState(windowWidthDp = screenWidth)
    val isWideScreen = adaptiveNavState.isWideContentLayout
    val useSidebarNav = adaptiveNavState.useSidebarNavigation

    val sidebarSlotWidth = SIDEBAR_RAIL_SLOT_WIDTH_DP
    val effectiveSidebarSlotWidth = if (useSidebarNav) sidebarSlotWidth else 0.dp
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val currentIsSelectionMode by rememberUpdatedState(isSelectionMode)

    val fullSearchBarWidth = remember(isWideScreen, screenWidth, effectiveSidebarSlotWidth) {
        if (isWideScreen) {
            val availableWidth = screenWidth.dp - effectiveSidebarSlotWidth
            if (availableWidth - 32.dp < 520.dp) (availableWidth - 32.dp).coerceAtLeast(240.dp) else 520.dp
        } else {
            (screenWidth.dp - AppDesignDimensions.ScreenHorizontalPadding * 2)
                .coerceAtMost(AppDesignDimensions.MaxContentWidthMobile - AppDesignDimensions.ScreenHorizontalPadding * 2)
                .coerceAtLeast(180.dp)
        }
    }
    val topBarSearchWidth = remember(isWideScreen, screenWidth, isSelectionMode, fullSearchBarWidth, effectiveSidebarSlotWidth) {
        if (isWideScreen && isSelectionMode) {
            val availableWidth = (screenWidth.dp - effectiveSidebarSlotWidth).coerceAtLeast(320.dp)
            (availableWidth * 0.32f).coerceIn(148.dp, 216.dp)
        } else {
            fullSearchBarWidth
        }
    }

    var isMobileDrawerOpen by remember { mutableStateOf(false) }
    val drawerCoroutineScope = rememberCoroutineScope()
    val mobileDrawerAnim = remember { Animatable(0f) }
    var isDraggingMobileDrawer by remember { mutableStateOf(false) }

    LaunchedEffect(isMobileDrawerOpen, isWideScreen) {
        if (isWideScreen) {
            isMobileDrawerOpen = false
            isDraggingMobileDrawer = false
            mobileDrawerAnim.snapTo(0f)
        } else if (!isDraggingMobileDrawer) {
            val target = if (isMobileDrawerOpen) 1f else 0f
            mobileDrawerAnim.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
            )
        }
    }
    var isSearchActive by remember { mutableStateOf(false) }
    val globalSearchEnabled by viewModel.globalSearchEnabled.collectAsState()
    val gestureSearchEnabled by viewModel.gestureSearchEnabled.collectAsState()
    
    var searchPullPx by remember { mutableFloatStateOf(0f) }
    var isPullingSearch by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val searchPullThresholdDp = (configuration.screenHeightDp * 0.18f).dp.coerceAtLeast(56.dp)
    val searchPullThresholdPx = with(density) { searchPullThresholdDp.toPx() }
    val searchPullMaxPx = searchPullThresholdPx * 1.8f
    val currentSearchPullThresholdPx by rememberUpdatedState(searchPullThresholdPx)
    val currentSearchPullMaxPx by rememberUpdatedState(searchPullMaxPx)

    val developerModeEnabled by viewModel.developerModeEnabled.collectAsState()
    val enableHapticOnToggle by viewModel.enableHapticOnToggle.collectAsState()

    // 모바일에서 다중 선택(편집) 모드 진입 시 열려 있던 검색창이나 당김 상태를 즉시 닫아 편집 툴바 가림 방지
    LaunchedEffect(isSelectionMode, isWideScreen) {
        if (isSelectionMode && !isWideScreen) {
            isSearchActive = false
            searchPullPx = 0f
            isPullingSearch = false
        }
    }

    val navBackdropBlurHolder = remember { NavBackdropBlurHolder() }
    val isTimerTab = selectedTab == NavigationViewModel.BELL_TAB_INDEX || selectedTab == NavigationViewModel.STOPWATCH_TAB_INDEX
    val isReservationTab = selectedTab == NavigationViewModel.RESERVATION_TAB_INDEX
    val activeAllServicesDestination = remember(allServicesDestinationKey) {
        AllServicesDestination.deserialize(allServicesDestinationKey)
    }
    val hasMobileFloatingExitButton = when (selectedTab) {
        NavigationViewModel.RESERVATION_TAB_INDEX,
        NavigationViewModel.GROUP_MANAGEMENT_TAB_INDEX,
        NavigationViewModel.SOUND_LIBRARY_TAB_INDEX -> true
        NavigationViewModel.ALL_SERVICES_TAB_INDEX -> activeAllServicesDestination != AllServicesDestination.Hub
        else -> false
    }
    val hasWideFloatingExitButton = when (selectedTab) {
        NavigationViewModel.RESERVATION_TAB_INDEX,
        NavigationViewModel.GROUP_MANAGEMENT_TAB_INDEX,
        NavigationViewModel.SOUND_LIBRARY_TAB_INDEX -> true
        NavigationViewModel.ALL_SERVICES_TAB_INDEX -> activeAllServicesDestination is AllServicesDestination.Settings
        else -> false
    }
    val handleFloatingExitClick: () -> Unit = {
        when (selectedTab) {
            NavigationViewModel.RESERVATION_TAB_INDEX -> {
                if (isSelectionMode) {
                    viewModel.setSelectionMode(false)
                }
                exitReservationToBell()
            }
            NavigationViewModel.GROUP_MANAGEMENT_TAB_INDEX -> {
                navigateToTab(NavigationViewModel.RESERVATION_TAB_INDEX)
            }
            NavigationViewModel.SOUND_LIBRARY_TAB_INDEX -> {
                navigateToTab(NavigationViewModel.ALL_SERVICES_TAB_INDEX)
            }
            NavigationViewModel.ALL_SERVICES_TAB_INDEX -> {
                if (activeAllServicesDestination is AllServicesDestination.Settings &&
                    !isWideScreen &&
                    !mobileSettingsDetailCategoryId.isNullOrBlank()
                ) {
                    navigationViewModel.setMobileSettingsDetailCategory(null)
                } else {
                    navigationViewModel.setAllServicesDestination(null)
                }
            }
        }
    }
    val floatingExitTestTag = when (selectedTab) {
        NavigationViewModel.RESERVATION_TAB_INDEX -> "reservation_exit_back_btn"
        NavigationViewModel.ALL_SERVICES_TAB_INDEX -> when {
            activeAllServicesDestination is AllServicesDestination.Settings &&
                !isWideScreen &&
                !mobileSettingsDetailCategoryId.isNullOrBlank() -> "settings_detail_back_button"
            activeAllServicesDestination is AllServicesDestination.Settings -> "settings_back_to_all_services_btn"
            else -> "all_services_subdetail_back_btn"
        }
        else -> "floating_top_exit_back_btn"
    }
    val currentSelectedTab by rememberUpdatedState(selectedTab)
    val currentIsTimerTab by rememberUpdatedState(isTimerTab)
    val nestedScrollConnection = remember(gestureSearchEnabled, navBackdropBlurHolder) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isSearchActive || currentIsSelectionMode || currentIsTimerTab || !gestureSearchEnabled) return Offset.Zero

                if (isPullingSearch && searchPullPx > 0f) {
                    val delta = available.y
                    val newPull = (searchPullPx + delta).coerceIn(0f, currentSearchPullMaxPx)
                    val consumedY = newPull - searchPullPx
                    searchPullPx = newPull
                    if (searchPullPx <= 0f) {
                        searchPullPx = 0f
                        isPullingSearch = false
                    }
                    if (consumedY != 0f) {
                        navBackdropBlurHolder.invalidateContent()
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (consumed != Offset.Zero) {
                    navBackdropBlurHolder.invalidateContent()
                }
                if (isSearchActive || currentIsSelectionMode || currentIsTimerTab || !gestureSearchEnabled) return Offset.Zero

                if (available.y > 0f && source == NestedScrollSource.Drag) {
                    isPullingSearch = true
                    val newPull = (searchPullPx + available.y).coerceIn(0f, currentSearchPullMaxPx)
                    val consumedY = newPull - searchPullPx
                    searchPullPx = newPull
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (currentIsSelectionMode || currentIsTimerTab || !gestureSearchEnabled) return Velocity.Zero
                if (isPullingSearch || searchPullPx > 0f) {
                    val shouldOpen = searchPullPx >= currentSearchPullThresholdPx
                    if (shouldOpen) {
                        isSearchActive = true
                    }
                    searchPullPx = 0f
                    isPullingSearch = false
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (currentIsSelectionMode || currentIsTimerTab || !gestureSearchEnabled) return Velocity.Zero
                if (isPullingSearch || searchPullPx > 0f) {
                    val shouldOpen = searchPullPx >= currentSearchPullThresholdPx
                    if (shouldOpen) {
                        isSearchActive = true
                    }
                    searchPullPx = 0f
                    isPullingSearch = false
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val ambientEnabled by viewModel.ambientEnabled.collectAsStateWithLifecycle()
    val ambientIntensity by viewModel.ambientIntensity.collectAsStateWithLifecycle()
    val ambientColorPalette by viewModel.ambientColorPalette.collectAsStateWithLifecycle()
    
    var isAmbientOnlyMode by remember { mutableStateOf(false) }
    var isTimerFullscreen by rememberSaveable { mutableStateOf(false) }
    var isTimerLeftOverlayActive by remember { mutableStateOf(false) }
    var isTimerRunning by remember { mutableStateOf(false) }
    var isTimerModalOpen by remember { mutableStateOf(false) }
    LaunchedEffect(isTimerTab) {
        if (!isTimerTab) {
            if (isTimerFullscreen) isTimerFullscreen = false
            if (isTimerLeftOverlayActive) isTimerLeftOverlayActive = false
            if (isTimerModalOpen) isTimerModalOpen = false
        }
    }

    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val dynamicColorEnabled by viewModel.dynamicColorEnabled.collectAsStateWithLifecycle()
    val isDarkTheme = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }

    val timerContext = androidx.compose.ui.platform.LocalContext.current
    val timerPrefs = remember(timerContext) {
        timerContext.getSharedPreferences(
            com.example.ui.screens.timer.CsatTimerViewModel.PREFS_NAME,
            android.content.Context.MODE_PRIVATE
        )
    }
    var timerThemePref by remember(timerPrefs) {
        mutableStateOf(
            com.example.ui.screens.timer.CsatThemePref.fromKey(
                timerPrefs.getString("themePref", "auto")
            )
        )
    }
    DisposableEffect(timerPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == null || key == "themePref") {
                timerThemePref = com.example.ui.screens.timer.CsatThemePref.fromKey(
                    sp.getString("themePref", "auto")
                )
            }
        }
        timerPrefs.registerOnSharedPreferenceChangeListener(listener)
        timerThemePref = com.example.ui.screens.timer.CsatThemePref.fromKey(
            timerPrefs.getString("themePref", "auto")
        )
        onDispose {
            timerPrefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    val timerResolvedPalette = remember(timerThemePref, isDarkTheme) {
        com.example.ui.screens.timer.CsatPalettes.resolve(timerThemePref, isDarkTheme)
    }
    val timerResolvedIsDark = timerResolvedPalette.isDark
    val animatedTimerStageBg by animateColorAsState(
        targetValue = timerResolvedPalette.stageBg,
        animationSpec = tween(420),
        label = "mainLayoutTimerStageBg"
    )
    val effectiveChromeIsDark = if (isTimerTab && !isAmbientOnlyMode) {
        timerResolvedIsDark
    } else {
        isDarkTheme
    }

    val localView = androidx.compose.ui.platform.LocalView.current
    val hasCrossedPullThreshold = isPullingSearch && searchPullPx >= searchPullThresholdPx
    LaunchedEffect(hasCrossedPullThreshold, enableHapticOnToggle) {
        if (hasCrossedPullThreshold && enableHapticOnToggle) {
            localView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
    }
    if (!localView.isInEditMode) {
        SideEffect {
            val window = (localView.context as? android.app.Activity)?.window
            if (window != null) {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, localView)
                controller.isAppearanceLightStatusBars = !effectiveChromeIsDark
                controller.isAppearanceLightNavigationBars = !effectiveChromeIsDark
            }
        }
    }

    val gestureScaleState by viewModel.gestureScaleState.collectAsStateWithLifecycle()
    val dragContentScaleState = com.example.ui.utils.rememberSmoothContentScale(gestureScaleState)

    val isCsatTimerActive by com.example.domain.alarm.TimerCoordinator.isCsatTimerActive.collectAsStateWithLifecycle()
    val keepActiveTimerInBackgroundOnRootBack =
        android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S && isCsatTimerActive

    // 최초 진입 화면이 타종(selectedTab == 1)이며, 설정에서 열린 사운드 보관함(4)은 설정(5)로,
    // 타종에 종속된 예약(0)은 소속 상위 타종/스톱워치 탭으로, 그 외 탭은 타종(1)로 복귀
    BackHandler(
        enabled = isMobileDrawerOpen ||
            isSearchActive ||
            isSelectionMode ||
            isAmbientOnlyMode ||
            selectedTab != 1 ||
            keepActiveTimerInBackgroundOnRootBack
    ) {
        when {
            isMobileDrawerOpen -> {
                isMobileDrawerOpen = false
            }
            isSearchActive -> {
                isSearchActive = false
                searchPullPx = 0f
                isPullingSearch = false
            }
            isSelectionMode -> {
                viewModel.setSelectionMode(false)
            }
            isAmbientOnlyMode -> {
                isAmbientOnlyMode = false
            }
            selectedTab == NavigationViewModel.RESERVATION_TAB_INDEX -> {
                exitReservationToBell()
            }
            selectedTab == 3 -> {
                navigateToTab(NavigationViewModel.RESERVATION_TAB_INDEX)
            }
            selectedTab == 4 -> {
                navigateToTab(5)
            }
            selectedTab != 1 -> {
                navigateToTab(1)
            }
            keepActiveTimerInBackgroundOnRootBack -> {
                (localView.context as? android.app.Activity)?.moveTaskToBack(true)
            }
        }
    }

    if (isAmbientOnlyMode) {
        AmbientBackground(
            enabled = ambientEnabled,
            intensity = ambientIntensity,
            colorPaletteIndex = ambientColorPalette,
            modifier = Modifier.fillMaxSize()
        ) {
            AmbientOnlyScreen(
                ambientEnabled = ambientEnabled,
                onAmbientEnabledToggle = { viewModel.setAmbientEnabled(it) },
                ambientIntensity = ambientIntensity,
                onAmbientIntensityChange = { viewModel.setAmbientIntensity(it) },
                ambientColorPalette = ambientColorPalette,
                onAmbientColorPaletteSelect = { viewModel.setAmbientColorPalette(it) },
                onExit = { isAmbientOnlyMode = false }
            )
        }
    } else {
        val clothScrollTracker = remember { ClothScrollActivityTracker() }
        LaunchedEffect(navBackdropBlurHolder, clothScrollTracker) {
            navBackdropBlurHolder.runSyncLoop {
                clothScrollTracker.isAnyScrolling()
            }
        }
        val bottomNavPillCutoutHolder = remember { BottomNavPillCutoutHolder() }
        LaunchedEffect(useSidebarNav) {
            if (useSidebarNav) {
                bottomNavPillCutoutHolder.clear()
            }
        }
        LaunchedEffect(
            selectedTab,
            allServicesDestinationKey,
            mobileSettingsDetailCategoryId,
            selectedSettingsCategoryId,
            isSearchActive,
            effectiveChromeIsDark
        ) {
            navBackdropBlurHolder.invalidateContent()
        }

        val navAndSearchPrewarmSpecs = remember(
            isWideScreen,
            useSidebarNav,
            effectiveSidebarSlotWidth,
            screenWidth,
            topBarSearchWidth,
            fullSearchBarWidth,
            selectedTab,
            density.density
        ) {
            val specs = ArrayList<ClothPrewarmSpec>(12)
            val searchW = with(density) { topBarSearchWidth.toPx() }
            val timerSearchDp = if (isWideScreen) {
                val availW = (screenWidth.dp - effectiveSidebarSlotWidth).coerceAtLeast(320.dp)
                val normalW = (availW - 32.dp).coerceIn(240.dp, 520.dp)
                val fixedStart = (availW - 16.dp - normalW).coerceAtLeast(16.dp)
                val rightClearance = if (availW >= 720.dp) 76.dp else 66.dp
                (availW - fixedStart - rightClearance).coerceAtLeast(148.dp).coerceAtMost(normalW)
            } else {
                val sideClearance = if (screenWidth <= 360) 60.dp else 62.dp
                ((screenWidth.dp - sideClearance * 2)
                    .coerceAtLeast(140.dp)
                    .coerceAtMost(fullSearchBarWidth) * 0.95f)
                    .coerceAtLeast(132.dp)
            }
            val timerSearchW = with(density) { timerSearchDp.toPx() }
            val searchH = with(density) { (if (isWideScreen) 72.dp else 68.dp).toPx() }
            val searchRadius = if (isWideScreen) 36.dp else 34.dp
            if (searchW > 2f && searchH > 2f) {
                specs.add(ClothPrewarmSpec(searchW, searchH, ClothLiftShape.RoundedRect(searchRadius), 1.04f, "top_search_bar_idle"))
                specs.add(ClothPrewarmSpec(searchW, searchH, ClothLiftShape.RoundedRect(searchRadius), 1.14f, "top_search_bar_active"))
            }
            if (timerSearchW > 2f && searchH > 2f && kotlin.math.abs(timerSearchW - searchW) > 2f) {
                specs.add(ClothPrewarmSpec(timerSearchW, searchH, ClothLiftShape.RoundedRect(searchRadius), 1.04f, "top_search_bar_timer_idle"))
            }
            if (!useSidebarNav) {
                val navBarDp = (screenWidth.dp - AppDesignDimensions.ScreenHorizontalPadding * 2)
                    .coerceAtMost(AppDesignDimensions.MaxContentWidthMobile - AppDesignDimensions.ScreenHorizontalPadding * 2)
                    .coerceAtLeast(180.dp)
                val navW = with(density) { navBarDp.toPx() }
                val navH = with(density) { 76.dp.toPx() }
                if (navW > 2f && navH > 2f) {
                    specs.add(ClothPrewarmSpec(navW, navH, ClothLiftShape.RoundedRect(38.dp), 1.04f, "bottom_nav_idle"))
                }
            }
            if (selectedTab == 5) {
                val settingsMasterDp = if (isWideScreen) {
                    val contentW = (screenWidth.dp - effectiveSidebarSlotWidth - 52.dp).coerceAtLeast(320.dp)
                    (contentW * 0.36f).coerceIn(220.dp, 380.dp)
                } else {
                    (screenWidth.dp - AppDesignDimensions.ScreenHorizontalPadding * 2).coerceAtLeast(200.dp)
                }
                val masterW = with(density) { settingsMasterDp.toPx() }
                val masterH = with(density) { 74.dp.toPx() }
                val subTileH = with(density) { 54.dp.toPx() }
                if (masterW > 2f && masterH > 2f) {
                    specs.add(ClothPrewarmSpec(masterW, masterH, ClothLiftShape.Pill, 0.98f, "settings_category_pill"))
                    specs.add(ClothPrewarmSpec(masterW, subTileH, ClothLiftShape.RoundedRect(22.dp), 0.58f, "settings_subtile_pill"))
                }
            }
            specs
        }

        val glassBackdropHost = rememberGlassBackdropHost()
        CompositionLocalProvider(
            LocalClothScrollTracker provides clothScrollTracker,
            LocalGlassBackdrop provides glassBackdropHost
        ) {
        ClothLiftSurface(
            ambientEnabled = ambientEnabled,
            isDarkTheme = isDarkTheme,
            isScrollingProvider = { clothScrollTracker.isAnyScrolling() },
            prewarmSpecs = navAndSearchPrewarmSpecs,
            modifier = Modifier.fillMaxSize()
        ) {
            val backdropFallbackBg = if (isTimerTab) animatedTimerStageBg else MaterialTheme.colorScheme.background
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isWideScreen) Modifier.semantics { testTagsAsResourceId = true } else Modifier)
            ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .navBackdropBlurCapture(
                        holder = navBackdropBlurHolder,
                        fallbackBgColor = backdropFallbackBg
                    )
            ) {
            var keepAmbientDuringTimerEntry by remember { mutableStateOf(false) }
            var prevIsTimerTabForAmbient by remember { mutableStateOf(isTimerTab) }
            LaunchedEffect(isTimerTab, ambientEnabled) {
                if (isTimerTab && !prevIsTimerTabForAmbient && ambientEnabled) {
                    keepAmbientDuringTimerEntry = true
                    kotlinx.coroutines.delay(380L)
                    keepAmbientDuringTimerEntry = false
                } else if (!isTimerTab || !ambientEnabled) {
                    keepAmbientDuringTimerEntry = false
                }
                prevIsTimerTabForAmbient = isTimerTab
            }
            AmbientBackground(
                enabled = ambientEnabled && (!isTimerTab || keepAmbientDuringTimerEntry),
                intensity = ambientIntensity,
                colorPaletteIndex = ambientColorPalette,
                modifier = Modifier.fillMaxSize()
            ) {
            com.example.ui.utils.CutoutSafeBox {
            if (isWideScreen) {
                // Wide Screen Layout (Tablet & Foldables in unfolded state)
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize()
                ) {
                    val totalWindowWidthDp = maxWidth.value.roundToInt()
                        .takeIf { it > 0 } ?: screenWidth
                    val tabletContentWidthDp = (totalWindowWidthDp - effectiveSidebarSlotWidth.value.roundToInt())
                        .coerceAtLeast(320)

                    // 🔍 상단 플로팅 검색 바 및 확장 오버레이(SearchOverlay) 공유 크기·위치 계산
                    val availableContentWidth = (maxWidth - effectiveSidebarSlotWidth).coerceAtLeast(320.dp)
                    val normalTabletSearchWidth = (availableContentWidth - 32.dp).coerceIn(240.dp, 520.dp)
                    val fixedStartFromSidebar = (availableContentWidth - 16.dp - normalTabletSearchWidth).coerceAtLeast(16.dp)
                    val timerRightClearance = if (availableContentWidth >= 720.dp) 76.dp else 66.dp
                    val timerTabletSearchWidth = (availableContentWidth - fixedStartFromSidebar - timerRightClearance)
                        .coerceAtLeast(148.dp)
                        .coerceAtMost(normalTabletSearchWidth)
                    val selectionTabletSearchWidth = (availableContentWidth * 0.32f).coerceIn(148.dp, 216.dp)

                    val targetTabletSearchWidth = when {
                        isSelectionMode -> selectionTabletSearchWidth
                        isTimerTab || isReservationTab -> timerTabletSearchWidth
                        else -> normalTabletSearchWidth
                    }
                    val targetStartFromSidebar = if (!isTimerTab && isSelectionMode) {
                        (availableContentWidth - 16.dp - selectionTabletSearchWidth).coerceAtLeast(16.dp)
                    } else {
                        fixedStartFromSidebar
                    }

                    val animatedTabletSearchWidth by animateDpAsState(
                        targetValue = targetTabletSearchWidth,
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 400f),
                        label = "tabletSearchWidthMorph"
                    )
                    val animatedStartFromSidebar by animateDpAsState(
                        targetValue = targetStartFromSidebar,
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 400f),
                        label = "tabletSearchStartAnchor"
                    )
                    val isTabletWidthAnimating = kotlin.math.abs(animatedTabletSearchWidth.value - targetTabletSearchWidth.value) > 0.5f

                    // Layer 1: Full-Bleed Main Content Container
                    // 타종·스톱워치 탭은 사이드바 바탕 분할 없이 화면 전체(fillMaxSize)에 꽉 차게 렌더링하고,
                    // 다른 탭(사운드·그룹·보관함·설정)에만 좌측 사이드바 여백 및 상태바 패딩을 적용합니다.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(nestedScrollConnection)
                            .pullToSearchReleaseHandler(
                                isPullingSearch = isPullingSearch && !isSelectionMode && !isTimerTab,
                                searchPullPxProvider = { if (currentIsSelectionMode || currentIsTimerTab) 0f else searchPullPx },
                                searchPullThresholdPx = searchPullThresholdPx,
                                onTriggerSearch = { if (!currentIsSelectionMode && !currentIsTimerTab) isSearchActive = true },
                                onResetPull = {
                                    searchPullPx = 0f
                                    isPullingSearch = false
                                }
                            )
                    ) {
                        MainContentScreen(
                            selectedTab = selectedTab,
                            reservationOriginTab = reservationOriginTab,
                            onNavigateToTab = navigateToTab,
                            onOpenReservationFromBell = openReservationFromBell,
                            selectedSettingsCategoryId = selectedSettingsCategoryId,
                            onSelectSettingsCategoryId = { navigationViewModel.selectSettingsCategory(it) },
                            mobileSettingsDetailCategoryId = mobileSettingsDetailCategoryId,
                            onMobileSettingsDetailCategoryChange = { navigationViewModel.setMobileSettingsDetailCategory(it) },
                            allServicesDestinationKey = allServicesDestinationKey,
                            onAllServicesDestinationChange = { navigationViewModel.setAllServicesDestination(it) },
                            expandedServiceCategoriesEncoded = expandedServiceCategoriesEncoded,
                            onToggleServiceCategoryExpanded = { viewModel.toggleAllServicesCategoryExpanded(it) },
                            viewModel = viewModel,
                            csatTimerVm = persistentCsatTimerVm,
                            selectedGroupFilter = selectedGroupFilter,
                            isTestingSound = isTestingSound,
                            testingSoundUri = testingSoundUri,
                            availableContentWidthDp = tabletContentWidthDp,
                            wideSidebarInsetDp = effectiveSidebarSlotWidth,
                            timerSidebarInsetDp = effectiveSidebarSlotWidth,
                            useSidebarNavigation = useSidebarNav,
                            contentScaleProvider = { dragContentScaleState.value },
                            timerStageBg = animatedTimerStageBg,
                            bottomNavPillCutoutHolder = if (useSidebarNav) null else bottomNavPillCutoutHolder,
                            onSelectCustomAudioFile = onSelectCustomAudioFile,
                            onOpenAddScheduleDialog = onOpenAddScheduleDialog,
                            onOpenAddGroupDialog = onOpenAddGroupDialog,
                            onClickEditSchedule = onClickEditSchedule,
                            onClickEditGroup = onClickEditGroup,
                            onEnterAmbientOnlyMode = { isAmbientOnlyMode = true },
                            timerBottomNavInsetDp = if (useSidebarNav) 0.dp else 108.dp,
                            onTimerFullscreenChanged = { isTimerFullscreen = it },
                            onTimerThemePrefChanged = { timerThemePref = it },
                            onTimerLeftOverlayActiveChanged = { isTimerLeftOverlayActive = it },
                            onTimerRunningChanged = { isTimerRunning = it },
                            onTimerModalOpenChanged = { isTimerModalOpen = it },
                            playUpdateUiState = playUpdateUiState,
                            onCheckForPlayUpdate = onCheckForPlayUpdate,
                            onStartPlayUpdate = onStartPlayUpdate,
                            onCompletePlayUpdate = onCompletePlayUpdate,
                            onOpenPlayStoreListing = onOpenPlayStoreListing
                        )

                    }

                    // Layer 2: Full Screen SearchOverlay (검색 바 크기·위치 및 현재 창 라이트/다크 모드 연동)
                    val baseOverlayClothConfig = LocalClothLiftConfig.current
                    val tabletOverlayClothConfig = remember(baseOverlayClothConfig, effectiveChromeIsDark, ambientEnabled) {
                        (baseOverlayClothConfig ?: ClothLiftSurfaceConfig(
                            ambientEnabled = ambientEnabled,
                            isDarkTheme = effectiveChromeIsDark
                        )).copy(isDarkTheme = effectiveChromeIsDark)
                    }
                    val tabletOverlayColorScheme = resolveAppColorScheme(
                        darkTheme = effectiveChromeIsDark,
                        dynamicColor = dynamicColorEnabled
                    )
                    CompositionLocalProvider(LocalClothLiftConfig provides tabletOverlayClothConfig) {
                        MaterialTheme(
                            colorScheme = tabletOverlayColorScheme,
                            typography = Typography
                        ) {
                            SearchOverlay(
                                isSearchActive = isSearchActive,
                                onClose = {
                                    isSearchActive = false
                                    searchPullPx = 0f
                                    isPullingSearch = false
                                },
                                viewModel = viewModel,
                                selectedTab = selectedTab,
                                globalSearchEnabled = globalSearchEnabled,
                                onClickSchedule = { schedule ->
                                    onClickEditSchedule(schedule)
                                },
                                onClickGroup = { group ->
                                    if (group.id < 0) {
                                        val tabIndex = (-group.id).toInt()
                                        navigateToTab(tabIndex)
                                    } else {
                                        onClickEditGroup(group)
                                    }
                                },
                                onClickCustomSound = { sound ->
                                    viewModel.testPlaySound(sound.uriPath, 0.8f)
                                },
                                onSelectSetting = { setting ->
                                    when (setting.action) {
                                        "OPEN_AMBIENT" -> {
                                            isAmbientOnlyMode = true
                                            isSearchActive = false
                                        }
                                        "OPEN_RESERVATION" -> {
                                            isSearchActive = false
                                            openReservationFromBell()
                                        }
                                        "OPEN_BELL_BUILDER" -> {
                                            isSearchActive = false
                                            if (selectedTab != NavigationViewModel.BELL_TAB_INDEX && selectedTab != 5) {
                                                navigateToTab(NavigationViewModel.BELL_TAB_INDEX)
                                            }
                                            persistentCsatTimerVm.openBuilder(initialStep = 1)
                                        }
                                        "OPEN_QUICK_DISPLAY_MENU" -> {
                                            isSearchActive = false
                                            navigateToTab(NavigationViewModel.BELL_TAB_INDEX)
                                            persistentCsatTimerVm.setStopwatchMode(false)
                                            if (!persistentCsatTimerVm.uiState.value.isMenuOpen) {
                                                persistentCsatTimerVm.toggleMenu()
                                            }
                                        }
                                        "OPEN_CSAT_INFO" -> {
                                            isSearchActive = false
                                            if (selectedTab != NavigationViewModel.BELL_TAB_INDEX && selectedTab != 5) {
                                                navigateToTab(NavigationViewModel.BELL_TAB_INDEX)
                                            }
                                            persistentCsatTimerVm.openInfoModal()
                                        }
                                        else -> {
                                            navigateToTab(setting.tabIndex)
                                            viewModel.setPendingSettingsScrollIndex(setting.scrollIndex)
                                        }
                                    }
                                },
                                onDeveloperModeToggle = { viewModel.setDeveloperModeEnabled(it) },
                                onActivationFailure = { viewModel.setActivationFailure(it) },
                                pillWidth = animatedTabletSearchWidth,
                                wideStartOffset = effectiveSidebarSlotWidth + animatedStartFromSidebar,
                                isWideScreen = true,
                                forceDarkTheme = if (isTimerTab) effectiveChromeIsDark else null,
                                isBarWidthAnimating = isTabletWidthAnimating,
                                isPreviewPulling = isPullingSearch,
                                pullOffsetPx = searchPullPx,
                                pullThresholdPx = searchPullThresholdPx,
                                showBackdrop = isSearchActive
                            )
                        }
                    }
                }
            } else {
                // Compact Smartphone Layout
                // 드로어가 닫혀 있을 때(isMobileDrawerOpen == false && mobileDrawerProgress <= 0.005f)는
                // 드로어 시트와 스크림을 아예 컴포지션 트리에서 제거하여 터치 가로채기 원천 차단
                BackHandler(enabled = isMobileDrawerOpen) {
                    isMobileDrawerOpen = false
                }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val mobileRootWidth = maxWidth
                    val mobileRootHeight = maxHeight
                    Scaffold(
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0)
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(nestedScrollConnection)
                                .pullToSearchReleaseHandler(
                                    isPullingSearch = isPullingSearch && !isSelectionMode && !isTimerTab,
                                    searchPullPxProvider = { if (currentIsSelectionMode || currentIsTimerTab) 0f else searchPullPx },
                                    searchPullThresholdPx = searchPullThresholdPx,
                                    onTriggerSearch = { if (!currentIsSelectionMode && !currentIsTimerTab) isSearchActive = true },
                                    onResetPull = {
                                        searchPullPx = 0f
                                        isPullingSearch = false
                                    }
                                )
                        ) {
                            // 각 창(타종·스톱워치 / 설정·예약 등)은 고유 배경을 유지하고 내부 콘텐츠만 제스처 스케일링,
                            // 검색바·하단 네비게이션바·사이드바는 독립 레이어로 고정 유지
                            Box(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                MainContentScreen(
                                    selectedTab = selectedTab,
                                    reservationOriginTab = reservationOriginTab,
                                    onNavigateToTab = navigateToTab,
                                    onOpenReservationFromBell = openReservationFromBell,
                                    selectedSettingsCategoryId = selectedSettingsCategoryId,
                                    onSelectSettingsCategoryId = { navigationViewModel.selectSettingsCategory(it) },
                                    mobileSettingsDetailCategoryId = mobileSettingsDetailCategoryId,
                                    onMobileSettingsDetailCategoryChange = { navigationViewModel.setMobileSettingsDetailCategory(it) },
                                    allServicesDestinationKey = allServicesDestinationKey,
                                    onAllServicesDestinationChange = { navigationViewModel.setAllServicesDestination(it) },
                                    expandedServiceCategoriesEncoded = expandedServiceCategoriesEncoded,
                                    onToggleServiceCategoryExpanded = { viewModel.toggleAllServicesCategoryExpanded(it) },
                                    viewModel = viewModel,
                                    csatTimerVm = persistentCsatTimerVm,
                                    selectedGroupFilter = selectedGroupFilter,
                                    isTestingSound = isTestingSound,
                                    testingSoundUri = testingSoundUri,
                                    contentScaleProvider = { dragContentScaleState.value },
                                    timerStageBg = animatedTimerStageBg,
                                    bottomNavPillCutoutHolder = bottomNavPillCutoutHolder,
                                    onSelectCustomAudioFile = onSelectCustomAudioFile,
                                    initialPendingRestoreUri = initialPendingRestoreUri,
                                    onClearPendingRestoreUri = onClearPendingRestoreUri,
                                    onOpenAddScheduleDialog = onOpenAddScheduleDialog,
                                    onOpenAddGroupDialog = onOpenAddGroupDialog,
                                    onClickEditSchedule = onClickEditSchedule,
                                    onClickEditGroup = onClickEditGroup,
                                    onEnterAmbientOnlyMode = { isAmbientOnlyMode = true },
                                    timerBottomNavInsetDp = 108.dp,
                                    onTimerFullscreenChanged = { isTimerFullscreen = it },
                                    onTimerThemePrefChanged = { timerThemePref = it },
                                    onTimerRunningChanged = { isTimerRunning = it },
                                    onTimerModalOpenChanged = { isTimerModalOpen = it },
                                    playUpdateUiState = playUpdateUiState,
                                    onCheckForPlayUpdate = onCheckForPlayUpdate,
                                    onStartPlayUpdate = onStartPlayUpdate,
                                    onCompletePlayUpdate = onCompletePlayUpdate,
                                    onOpenPlayStoreListing = onOpenPlayStoreListing
                                )

                                // 🔍 Floating Search Bar (Mobile: 타종·스톱워치 및 좌측 나가기 버튼 표시 화면에서 동일한 축소 길이 적용, 다른 탭 전환 시 전체 길이로 확장 애니메이션, 높이 68.dp 고정)
                                val mobileSideClearance = if (screenWidth <= 360) 60.dp else 62.dp
                                val baseCompactMobileSearchWidth = (screenWidth.dp - mobileSideClearance * 2)
                                    .coerceAtLeast(140.dp)
                                    .coerceAtMost(fullSearchBarWidth)
                                val timerMobileSearchWidth = (baseCompactMobileSearchWidth * 0.95f)
                                    .coerceAtLeast(132.dp)
                                val targetMobileSearchWidth = when {
                                    isTimerTab || hasMobileFloatingExitButton -> timerMobileSearchWidth
                                    else -> fullSearchBarWidth
                                }
                                val animatedMobileSearchWidth by animateDpAsState(
                                    targetValue = targetMobileSearchWidth,
                                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                                    label = "mobileSearchWidthMorph"
                                )
                                val isMobileWidthAnimating = kotlin.math.abs(animatedMobileSearchWidth.value - targetMobileSearchWidth.value) > 0.5f

                                val shouldShowMobileSearchBar = !isSearchActive &&
                                    !isSelectionMode &&
                                    !isCsatModalOpen &&
                                    !(isTimerTab && (isTimerRunning || isTimerFullscreen || isTimerModalOpen))
                                val mobileSearchVisibility by animateFloatAsState(
                                    targetValue = if (shouldShowMobileSearchBar) 1f else 0f,
                                    animationSpec = tween(durationMillis = 240),
                                    label = "mobileSearchVisibility"
                                )



                                // 예약(0) · 설정/하위 탭 · 전체 서비스 하위 화면 · 그룹/사운드 보관함 좌측 상단 통합 나가기 버튼 (Mobile: 검색 바 좌측 정렬)
                                val mobileFloatingExitVisible = hasMobileFloatingExitButton &&
                                    !isSearchActive &&
                                    !isSelectionMode &&
                                    !isCsatModalOpen
                                val mobileFloatingExitAlpha by animateFloatAsState(
                                    targetValue = if (mobileFloatingExitVisible) 1f else 0f,
                                    animationSpec = tween(durationMillis = 180),
                                    label = "mobileFloatingExitAlpha"
                                )
                                if (mobileFloatingExitVisible || mobileFloatingExitAlpha > 0.01f) {
                                    val mobileExitMetrics = remember(mobileRootWidth, mobileRootHeight) {
                                        CsatAdaptiveMetrics.from(mobileRootWidth.coerceAtLeast(320.dp), mobileRootHeight)
                                    }
                                    val baseClothConfig = LocalClothLiftConfig.current
                                    val mobileExitClothConfig = remember(baseClothConfig, effectiveChromeIsDark, ambientEnabled) {
                                        (baseClothConfig ?: ClothLiftSurfaceConfig(
                                            ambientEnabled = ambientEnabled,
                                            isDarkTheme = effectiveChromeIsDark
                                        )).copy(isDarkTheme = effectiveChromeIsDark)
                                    }
                                    CompositionLocalProvider(LocalClothLiftConfig provides mobileExitClothConfig) {
                                        FloatingTopExitBackButton(
                                            isDark = effectiveChromeIsDark,
                                            sizeDp = mobileExitMetrics.topCircleBtnDp,
                                            topControlPadDp = 46.dp - (mobileExitMetrics.topCircleBtnDp * 0.5f),
                                            startOffsetDp = mobileExitMetrics.sideEdgePadDp,
                                            alpha = mobileFloatingExitAlpha,
                                            enabled = mobileFloatingExitVisible,
                                            testTag = floatingExitTestTag,
                                            onClick = handleFloatingExitClick,
                                            modifier = Modifier.align(Alignment.TopStart)
                                        )
                                    }
                                }

                                // SearchOverlay rendered before Floating Navigation Bar (검색 바 크기 및 현재 창 라이트/다크 모드 연동)
                                val baseOverlayClothConfig = LocalClothLiftConfig.current
                                val mobileOverlayClothConfig = remember(baseOverlayClothConfig, effectiveChromeIsDark, ambientEnabled) {
                                    (baseOverlayClothConfig ?: ClothLiftSurfaceConfig(
                                        ambientEnabled = ambientEnabled,
                                        isDarkTheme = effectiveChromeIsDark
                                    )).copy(isDarkTheme = effectiveChromeIsDark)
                                }
                                val mobileOverlayColorScheme = resolveAppColorScheme(
                                    darkTheme = effectiveChromeIsDark,
                                    dynamicColor = dynamicColorEnabled
                                )
                                CompositionLocalProvider(LocalClothLiftConfig provides mobileOverlayClothConfig) {
                                    MaterialTheme(
                                        colorScheme = mobileOverlayColorScheme,
                                        typography = Typography
                                    ) {
                                        SearchOverlay(
                                            isSearchActive = isSearchActive,
                                            onClose = {
                                                isSearchActive = false
                                                searchPullPx = 0f
                                                isPullingSearch = false
                                            },
                                            viewModel = viewModel,
                                            selectedTab = selectedTab,
                                            globalSearchEnabled = globalSearchEnabled,
                                            onClickSchedule = { schedule ->
                                                onClickEditSchedule(schedule)
                                            },
                                            onClickGroup = { group ->
                                                if (group.id < 0) {
                                                    val tabIndex = (-group.id).toInt()
                                                    navigateToTab(tabIndex)
                                                } else {
                                                    onClickEditGroup(group)
                                                }
                                            },
                                            onClickCustomSound = { sound ->
                                                viewModel.testPlaySound(sound.uriPath, 0.8f)
                                            },
                                            onSelectSetting = { setting ->
                                                when (setting.action) {
                                                    "OPEN_AMBIENT" -> {
                                                        isAmbientOnlyMode = true
                                                        isSearchActive = false
                                                    }
                                                    "OPEN_RESERVATION" -> {
                                                        isSearchActive = false
                                                        openReservationFromBell()
                                                    }
                                                    "OPEN_BELL_BUILDER" -> {
                                                        isSearchActive = false
                                                        if (selectedTab != NavigationViewModel.BELL_TAB_INDEX && selectedTab != 5) {
                                                            navigateToTab(NavigationViewModel.BELL_TAB_INDEX)
                                                        }
                                                        persistentCsatTimerVm.openBuilder(initialStep = 1)
                                                    }
                                                    "OPEN_QUICK_DISPLAY_MENU" -> {
                                                        isSearchActive = false
                                                        navigateToTab(NavigationViewModel.BELL_TAB_INDEX)
                                                        persistentCsatTimerVm.setStopwatchMode(false)
                                                        if (!persistentCsatTimerVm.uiState.value.isMenuOpen) {
                                                            persistentCsatTimerVm.toggleMenu()
                                                        }
                                                    }
                                                    "OPEN_CSAT_INFO" -> {
                                                        isSearchActive = false
                                                        if (selectedTab != NavigationViewModel.BELL_TAB_INDEX && selectedTab != 5) {
                                                            navigateToTab(NavigationViewModel.BELL_TAB_INDEX)
                                                        }
                                                        persistentCsatTimerVm.openInfoModal()
                                                    }
                                                    else -> {
                                                        navigateToTab(setting.tabIndex)
                                                        viewModel.setPendingSettingsScrollIndex(setting.scrollIndex)
                                                    }
                                                }
                                            },
                                            onDeveloperModeToggle = { viewModel.setDeveloperModeEnabled(it) },
                                            onActivationFailure = { viewModel.setActivationFailure(it) },
                                            pillWidth = animatedMobileSearchWidth,
                                            isWideScreen = false,
                                            forceDarkTheme = if (isTimerTab) effectiveChromeIsDark else null,
                                            isBarWidthAnimating = isMobileWidthAnimating,
                                            isPreviewPulling = isPullingSearch,
                                            pullOffsetPx = searchPullPx,
                                            pullThresholdPx = searchPullThresholdPx,
                                            showBackdrop = isSearchActive
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            } // end CutoutSafeBox
            }
            } // end AmbientBackground + navBackdropBlurCapture backdrop container

            // 2) Floating Navigation Bar Overlay Siblings (Rendered ABOVE the blurred backdrop capture)
            if (isWideScreen) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                ) {
                    val availableContentWidth = (maxWidth - effectiveSidebarSlotWidth).coerceAtLeast(320.dp)
                    val isWideSidebarVisible = useSidebarNav && !isCsatModalOpen &&
                        !(isTimerTab && (isTimerFullscreen || isTimerLeftOverlayActive))
                    val sidebarVisibilityAlpha by animateFloatAsState(
                        targetValue = if (isWideSidebarVisible) 1f else 0f,
                        animationSpec = if (isWideSidebarVisible) {
                            tween(
                                durationMillis = 220,
                                delayMillis = 65,
                                easing = androidx.compose.animation.core.LinearOutSlowInEasing
                            )
                        } else {
                            tween(
                                durationMillis = 140,
                                easing = androidx.compose.animation.core.FastOutSlowInEasing
                            )
                        },
                        label = "wideSidebarVisibilityAlpha"
                    )
                    if (useSidebarNav) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                        ) {
                            val fullReferenceHeight = (maxHeight - 32.dp).coerceAtLeast(180.dp)
                            val topSafeReserve = 84.dp
                            val bottomSafeReserve = 84.dp
                            val betweenButtonsSpan = (maxHeight - topSafeReserve - bottomSafeReserve).coerceAtLeast(164.dp)
                            val sidebarCapsuleHeight = (fullReferenceHeight * 0.60f)
                                .coerceAtMost(betweenButtonsSpan)
                                .coerceAtLeast(minOf(196.dp, betweenButtonsSpan))

                            if (sidebarVisibilityAlpha > 0.005f) {
                                val baseClothConfig = LocalClothLiftConfig.current
                                val sidebarClothConfig = remember(baseClothConfig, effectiveChromeIsDark, ambientEnabled) {
                                    (baseClothConfig ?: ClothLiftSurfaceConfig(
                                        ambientEnabled = ambientEnabled,
                                        isDarkTheme = effectiveChromeIsDark
                                    )).copy(isDarkTheme = effectiveChromeIsDark)
                                }
                                CompositionLocalProvider(LocalClothLiftConfig provides sidebarClothConfig) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .width(sidebarSlotWidth + 64.dp)
                                            .fillMaxHeight()
                                            .graphicsLayer {
                                                clip = false
                                                alpha = sidebarVisibilityAlpha
                                                val settleScale = 0.965f + 0.035f * sidebarVisibilityAlpha
                                                scaleX = settleScale
                                                scaleY = settleScale
                                                translationX = -(1f - sidebarVisibilityAlpha) * 6.dp.toPx()
                                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.32f, 0.5f)
                                                compositingStrategy = if (sidebarVisibilityAlpha < 0.995f) {
                                                    CompositingStrategy.Offscreen
                                                } else {
                                                    CompositingStrategy.Auto
                                                }
                                            }
                                            .padding(top = topSafeReserve, bottom = bottomSafeReserve)
                                    ) {
                                        AppSidebarRail(
                                            selectedTab = selectedTab,
                                            reservationOriginTab = reservationOriginTab,
                                            onTabSelected = { tabIndex ->
                                                navigateToTab(tabIndex)
                                                isSearchActive = false
                                            },
                                            capsuleHeight = sidebarCapsuleHeight,
                                            enableHaptic = enableHapticOnToggle,
                                            onGestureStateChange = { viewModel.setGestureScaleState(it) },
                                            sidebarWidth = sidebarSlotWidth,
                                            forceDarkTheme = effectiveChromeIsDark,
                                            backdropBlurHolder = navBackdropBlurHolder,
                                            visibilityAlpha = sidebarVisibilityAlpha,
                                            modifier = Modifier.align(Alignment.CenterStart)
                                        )
                                    }
                                }
                            }
                        }
                    } else if (!isCsatModalOpen && !(isTimerTab && isTimerFullscreen)) {
                        // 폴더블 펼침 상태(>= 600dp): 넓은 본문 레이아웃은 유지하면서 중앙 최대 폭 제한 하단 바 사용
                        val baseClothConfig = LocalClothLiftConfig.current
                        val foldableBottomNavClothConfig = remember(baseClothConfig, effectiveChromeIsDark, ambientEnabled) {
                            (baseClothConfig ?: ClothLiftSurfaceConfig(
                                ambientEnabled = ambientEnabled,
                                isDarkTheme = effectiveChromeIsDark
                            )).copy(isDarkTheme = effectiveChromeIsDark)
                        }
                        CompositionLocalProvider(LocalClothLiftConfig provides foldableBottomNavClothConfig) {
                            AppBottomNavigationBar(
                                selectedTab = selectedTab,
                                reservationOriginTab = reservationOriginTab,
                                onTabSelected = { tabIndex ->
                                    navigateToTab(tabIndex)
                                    isSearchActive = false
                                },
                                enableHaptic = enableHapticOnToggle,
                                onGestureStateChange = { viewModel.setGestureScaleState(it) },
                                forceDarkTheme = effectiveChromeIsDark,
                                pillCutoutHolder = bottomNavPillCutoutHolder,
                                backdropBlurHolder = navBackdropBlurHolder,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .graphicsLayer {
                                        clip = false
                                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Auto
                                    }
                            )
                        }
                    }

                    // 예약(0) · 설정 · 그룹/사운드 보관함 상단 통합 나가기 버튼
                    val wideFloatingExitVisible = hasWideFloatingExitButton && !isSearchActive && !isCsatModalOpen
                    val wideFloatingExitAlpha by animateFloatAsState(
                        targetValue = if (wideFloatingExitVisible) 1f else 0f,
                        animationSpec = tween(durationMillis = 180),
                        label = "wideFloatingExitAlpha"
                    )
                    if (wideFloatingExitVisible || wideFloatingExitAlpha > 0.01f) {
                        val wideExitMetrics = remember(availableContentWidth, maxHeight) {
                            CsatAdaptiveMetrics.from(availableContentWidth, maxHeight)
                        }
                        val wideExitStartOffset = if (useSidebarNav) {
                            ((sidebarSlotWidth - wideExitMetrics.topCircleBtnDp) * 0.5f).coerceAtLeast(14.dp)
                        } else {
                            wideExitMetrics.sideEdgePadDp
                        }
                        val baseClothConfig = LocalClothLiftConfig.current
                        val wideExitClothConfig = remember(baseClothConfig, effectiveChromeIsDark, ambientEnabled) {
                            (baseClothConfig ?: ClothLiftSurfaceConfig(
                                ambientEnabled = ambientEnabled,
                                isDarkTheme = effectiveChromeIsDark
                            )).copy(isDarkTheme = effectiveChromeIsDark)
                        }
                        CompositionLocalProvider(LocalClothLiftConfig provides wideExitClothConfig) {
                            FloatingTopExitBackButton(
                                isDark = effectiveChromeIsDark,
                                sizeDp = wideExitMetrics.topCircleBtnDp,
                                topControlPadDp = 48.dp - (wideExitMetrics.topCircleBtnDp * 0.5f),
                                startOffsetDp = wideExitStartOffset,
                                alpha = wideFloatingExitAlpha,
                                enabled = wideFloatingExitVisible,
                                testTag = floatingExitTestTag,
                                onClick = handleFloatingExitClick,
                                modifier = Modifier.align(Alignment.TopStart)
                            )
                        }
                    }

                    // 🔍 Top Floating Search Bar (Wide Screen Overlay: rendered ABOVE blurred backdrop)
                    val normalTabletSearchWidth = (availableContentWidth - 32.dp).coerceIn(240.dp, 520.dp)
                    val fixedStartFromSidebar = (availableContentWidth - 16.dp - normalTabletSearchWidth).coerceAtLeast(16.dp)
                    val timerRightClearance = if (availableContentWidth >= 720.dp) 76.dp else 66.dp
                    val timerTabletSearchWidth = (availableContentWidth - fixedStartFromSidebar - timerRightClearance)
                        .coerceAtLeast(148.dp)
                        .coerceAtMost(normalTabletSearchWidth)
                    val selectionTabletSearchWidth = (availableContentWidth * 0.32f).coerceIn(148.dp, 216.dp)

                    val targetTabletSearchWidth = when {
                        isSelectionMode -> selectionTabletSearchWidth
                        isTimerTab || isReservationTab -> timerTabletSearchWidth
                        else -> normalTabletSearchWidth
                    }
                    val targetStartFromSidebar = if (!isTimerTab && isSelectionMode) {
                        (availableContentWidth - 16.dp - selectionTabletSearchWidth).coerceAtLeast(16.dp)
                    } else {
                        fixedStartFromSidebar
                    }

                    val overlayTabletSearchWidth by animateDpAsState(
                        targetValue = targetTabletSearchWidth,
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 400f),
                        label = "tabletSearchWidthMorphOverlay"
                    )
                    val overlayStartFromSidebar by animateDpAsState(
                        targetValue = targetStartFromSidebar,
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 400f),
                        label = "tabletSearchStartAnchorOverlay"
                    )
                    val isOverlayTabletWidthAnimating = kotlin.math.abs(overlayTabletSearchWidth.value - targetTabletSearchWidth.value) > 0.5f

                    val shouldShowTabletSearchBar = !isSearchActive &&
                        !isCsatModalOpen &&
                        !(isTimerTab && (isTimerFullscreen || isTimerModalOpen))
                    val tabletSearchAlpha by animateFloatAsState(
                        targetValue = if (shouldShowTabletSearchBar) 1f else 0f,
                        animationSpec = tween(durationMillis = 200),
                        label = "tabletSearchVisibilityAlphaOverlay"
                    )

                    if (shouldShowTabletSearchBar || tabletSearchAlpha > 0.005f) {
                        val baseClothConfig = LocalClothLiftConfig.current
                        val searchBarClothConfig = remember(baseClothConfig, effectiveChromeIsDark, ambientEnabled) {
                            (baseClothConfig ?: ClothLiftSurfaceConfig(
                                ambientEnabled = ambientEnabled,
                                isDarkTheme = effectiveChromeIsDark
                            )).copy(isDarkTheme = effectiveChromeIsDark)
                        }
                        CompositionLocalProvider(LocalClothLiftConfig provides searchBarClothConfig) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopStart)
                                    .graphicsLayer {
                                        clip = false
                                        alpha = tabletSearchAlpha
                                        compositingStrategy = if (tabletSearchAlpha < 0.995f) {
                                            CompositingStrategy.Offscreen
                                        } else {
                                            CompositingStrategy.Auto
                                        }
                                    }
                                    .statusBarsPadding()
                                    .padding(start = effectiveSidebarSlotWidth, bottom = 48.dp)
                            ) {
                                AppTopSearchBar(
                                    isWideScreen = true,
                                    searchBarWidth = overlayTabletSearchWidth,
                                    gestureSearchEnabled = gestureSearchEnabled,
                                    searchPullPx = searchPullPx,
                                    searchPullThresholdPx = searchPullThresholdPx,
                                    searchPullMaxPx = searchPullMaxPx,
                                    onDragStart = { if (shouldShowTabletSearchBar) isPullingSearch = true },
                                    onDragDelta = { delta ->
                                        if (shouldShowTabletSearchBar && (delta > 0f || searchPullPx > 0f)) {
                                            searchPullPx = (searchPullPx + delta).coerceIn(0f, currentSearchPullMaxPx)
                                        }
                                    },
                                    onDragEnd = { _ ->
                                        if (shouldShowTabletSearchBar && searchPullPx >= currentSearchPullThresholdPx) {
                                            isSearchActive = true
                                        }
                                        searchPullPx = 0f
                                        isPullingSearch = false
                                    },
                                    onDragCancel = {
                                        searchPullPx = 0f
                                        isPullingSearch = false
                                    },
                                    onOpenSearch = { if (shouldShowTabletSearchBar) isSearchActive = true },
                                    horizontalOuterPadding = 0.dp,
                                    forceDarkTheme = if (isTimerTab) effectiveChromeIsDark else null,
                                    isWidthAnimating = isOverlayTabletWidthAnimating,
                                    backdropBlurHolder = navBackdropBlurHolder,
                                    modifier = Modifier
                                        .padding(start = overlayStartFromSidebar)
                                        .align(Alignment.TopStart)
                                )
                            }
                        }
                    }
                }
            } else {
                // Compact Smartphone Floating Bottom Navigation Bar + Drawer Overlay
                BackHandler(enabled = isMobileDrawerOpen) {
                    isMobileDrawerOpen = false
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                ) {
                    // 🔍 Top Floating Search Bar (Mobile Overlay: rendered ABOVE blurred backdrop)
                    val mobileSideClearance = if (screenWidth <= 360) 60.dp else 62.dp
                    val baseCompactMobileSearchWidth = (screenWidth.dp - mobileSideClearance * 2)
                        .coerceAtLeast(140.dp)
                        .coerceAtMost(fullSearchBarWidth)
                    val timerMobileSearchWidth = (baseCompactMobileSearchWidth * 0.95f)
                        .coerceAtLeast(132.dp)
                    val targetMobileSearchWidth = when {
                        isTimerTab || hasMobileFloatingExitButton -> timerMobileSearchWidth
                        else -> fullSearchBarWidth
                    }
                    val overlayMobileSearchWidth by animateDpAsState(
                        targetValue = targetMobileSearchWidth,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                        label = "mobileSearchWidthMorphOverlay"
                    )
                    val isOverlayMobileWidthAnimating = kotlin.math.abs(overlayMobileSearchWidth.value - targetMobileSearchWidth.value) > 0.5f

                    val shouldShowMobileSearchBar = !isSearchActive &&
                        !isSelectionMode &&
                        !isCsatModalOpen &&
                        !(isTimerTab && (isTimerRunning || isTimerFullscreen || isTimerModalOpen))
                    val mobileSearchVisibility by animateFloatAsState(
                        targetValue = if (shouldShowMobileSearchBar) 1f else 0f,
                        animationSpec = tween(durationMillis = 240),
                        label = "mobileSearchVisibilityOverlay"
                    )

                    if (shouldShowMobileSearchBar || mobileSearchVisibility > 0.005f) {
                        val baseClothConfig = LocalClothLiftConfig.current
                        val mobileSearchClothConfig = remember(baseClothConfig, effectiveChromeIsDark, ambientEnabled) {
                            (baseClothConfig ?: ClothLiftSurfaceConfig(
                                ambientEnabled = ambientEnabled,
                                isDarkTheme = effectiveChromeIsDark
                            )).copy(isDarkTheme = effectiveChromeIsDark)
                        }
                        CompositionLocalProvider(LocalClothLiftConfig provides mobileSearchClothConfig) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .graphicsLayer {
                                        clip = false
                                        alpha = mobileSearchVisibility
                                        translationY = -(1f - mobileSearchVisibility) * 18.dp.toPx()
                                        val s = 0.94f + 0.06f * mobileSearchVisibility
                                        scaleX = s
                                        scaleY = s
                                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.35f)
                                        compositingStrategy = if (mobileSearchVisibility < 0.995f) {
                                            CompositingStrategy.Offscreen
                                        } else {
                                            CompositingStrategy.Auto
                                        }
                                    }
                                    .padding(bottom = 48.dp)
                            ) {
                                AppTopSearchBar(
                                    isWideScreen = false,
                                    searchBarWidth = overlayMobileSearchWidth,
                                    gestureSearchEnabled = gestureSearchEnabled,
                                    searchPullPx = searchPullPx,
                                    searchPullThresholdPx = searchPullThresholdPx,
                                    searchPullMaxPx = searchPullMaxPx,
                                    onDragStart = { if (shouldShowMobileSearchBar) isPullingSearch = true },
                                    onDragDelta = { delta ->
                                        if (shouldShowMobileSearchBar && (delta > 0f || searchPullPx > 0f)) {
                                            searchPullPx = (searchPullPx + delta).coerceIn(0f, currentSearchPullMaxPx)
                                        }
                                    },
                                    onDragEnd = { _ ->
                                        if (shouldShowMobileSearchBar && searchPullPx >= currentSearchPullThresholdPx) {
                                            isSearchActive = true
                                        }
                                        searchPullPx = 0f
                                        isPullingSearch = false
                                    },
                                    onDragCancel = {
                                        searchPullPx = 0f
                                        isPullingSearch = false
                                    },
                                    onOpenSearch = { if (shouldShowMobileSearchBar) isSearchActive = true },
                                    horizontalOuterPadding = 0.dp,
                                    forceDarkTheme = if (isTimerTab) effectiveChromeIsDark else null,
                                    isWidthAnimating = isOverlayMobileWidthAnimating,
                                    backdropBlurHolder = navBackdropBlurHolder,
                                    modifier = Modifier.align(Alignment.TopCenter)
                                )
                            }
                        }
                    }

                    if (!isCsatModalOpen && !(isTimerTab && isTimerFullscreen)) {
                        val baseClothConfig = LocalClothLiftConfig.current
                        val bottomNavClothConfig = remember(baseClothConfig, effectiveChromeIsDark, ambientEnabled) {
                            (baseClothConfig ?: ClothLiftSurfaceConfig(
                                ambientEnabled = ambientEnabled,
                                isDarkTheme = effectiveChromeIsDark
                            )).copy(isDarkTheme = effectiveChromeIsDark)
                        }
                        CompositionLocalProvider(LocalClothLiftConfig provides bottomNavClothConfig) {
                            AppBottomNavigationBar(
                                selectedTab = selectedTab,
                                reservationOriginTab = reservationOriginTab,
                                onTabSelected = { tabIndex ->
                                    navigateToTab(tabIndex)
                                    isSearchActive = false
                                    isMobileDrawerOpen = false
                                },
                                enableHaptic = enableHapticOnToggle,
                                onGestureStateChange = { viewModel.setGestureScaleState(it) },
                                forceDarkTheme = effectiveChromeIsDark,
                                pillCutoutHolder = bottomNavPillCutoutHolder,
                                backdropBlurHolder = navBackdropBlurHolder,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .graphicsLayer {
                                        clip = false
                                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Auto
                                    }
                            )
                        }
                    }

                    // 📌 Mobile Modal Navigation Drawer Overlay (연속 드래그 추적 + Offscreen 점진적 투명도 페이드 아웃 적용)
                    val clampedDrawerProgress = mobileDrawerAnim.value.coerceIn(0f, 1f)
                    if (isMobileDrawerOpen || clampedDrawerProgress > 0.004f) {
                        val drawerWidthPx = with(density) { 304.dp.toPx() }
                        val smoothDrawerAlpha = (clampedDrawerProgress * 1.12f)
                            .coerceIn(0f, 1f)
                            .let { t -> t * t * (3f - 2f * t) }

                        val finishDrawerDrag: (Float) -> Unit = { lastVelocityPxPerSec ->
                            isDraggingMobileDrawer = false
                            val currentP = mobileDrawerAnim.value.coerceIn(0f, 1f)
                            val shouldClose = currentP < 0.76f || lastVelocityPxPerSec < -550f
                            val velFraction = if (drawerWidthPx > 1f) lastVelocityPxPerSec / drawerWidthPx else 0f
                            if (shouldClose) {
                                isMobileDrawerOpen = false
                                drawerCoroutineScope.launch {
                                    mobileDrawerAnim.animateTo(
                                        targetValue = 0f,
                                        initialVelocity = velFraction,
                                        animationSpec = spring(dampingRatio = 0.92f, stiffness = 460f)
                                    )
                                }
                            } else {
                                isMobileDrawerOpen = true
                                drawerCoroutineScope.launch {
                                    mobileDrawerAnim.animateTo(
                                        targetValue = 1f,
                                        initialVelocity = velFraction,
                                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
                                    )
                                }
                            }
                        }

                        // Backdrop Scrim (탭 또는 좌측 연속 드래그 시 점진적 페이드 아웃)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.52f * smoothDrawerAlpha))
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = { isMobileDrawerOpen = false }
                                    )
                                }
                                .pointerInput(drawerWidthPx) {
                                    var dragStartP = 1f
                                    var dragAccumX = 0f
                                    var lastTimestampMs = 0L
                                    var lastVelocityPxPerSec = 0f
                                    detectHorizontalDragGestures(
                                        onDragStart = {
                                            isDraggingMobileDrawer = true
                                            dragStartP = mobileDrawerAnim.value.coerceIn(0f, 1f)
                                            dragAccumX = 0f
                                            lastTimestampMs = android.os.SystemClock.uptimeMillis()
                                            lastVelocityPxPerSec = 0f
                                        },
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            val nowMs = android.os.SystemClock.uptimeMillis()
                                            val dtMs = (nowMs - lastTimestampMs).coerceAtLeast(1L)
                                            lastVelocityPxPerSec = (dragAmount / dtMs) * 1000f
                                            lastTimestampMs = nowMs
                                            dragAccumX += dragAmount
                                            val nextP = (dragStartP + dragAccumX / drawerWidthPx).coerceIn(0f, 1f)
                                            drawerCoroutineScope.launch {
                                                mobileDrawerAnim.snapTo(nextP)
                                            }
                                        },
                                        onDragEnd = { finishDrawerDrag(lastVelocityPxPerSec) },
                                        onDragCancel = { finishDrawerDrag(0f) }
                                    )
                                }
                        )

                        // Sliding Drawer Sheet (단일 Offscreen 레이어에 점진적 투명도 alpha 동시 적용 -> 그림자 잔상/갑작스러운 끊김 0%)
                        val baseClothConfig = LocalClothLiftConfig.current
                        val drawerClothConfig = remember(baseClothConfig, effectiveChromeIsDark, ambientEnabled) {
                            (baseClothConfig ?: ClothLiftSurfaceConfig(
                                ambientEnabled = ambientEnabled,
                                isDarkTheme = effectiveChromeIsDark
                            )).copy(isDarkTheme = effectiveChromeIsDark)
                        }
                        Box(
                            modifier = Modifier
                                .width(304.dp)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                    translationX = (-1f + clampedDrawerProgress) * drawerWidthPx
                                    alpha = smoothDrawerAlpha
                                }
                                .pointerInput(drawerWidthPx) {
                                    var dragStartP = 1f
                                    var dragAccumX = 0f
                                    var lastTimestampMs = 0L
                                    var lastVelocityPxPerSec = 0f
                                    detectHorizontalDragGestures(
                                        onDragStart = {
                                            isDraggingMobileDrawer = true
                                            dragStartP = mobileDrawerAnim.value.coerceIn(0f, 1f)
                                            dragAccumX = 0f
                                            lastTimestampMs = android.os.SystemClock.uptimeMillis()
                                            lastVelocityPxPerSec = 0f
                                        },
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            val nowMs = android.os.SystemClock.uptimeMillis()
                                            val dtMs = (nowMs - lastTimestampMs).coerceAtLeast(1L)
                                            lastVelocityPxPerSec = (dragAmount / dtMs) * 1000f
                                            lastTimestampMs = nowMs
                                            dragAccumX += dragAmount
                                            val nextP = (dragStartP + dragAccumX / drawerWidthPx).coerceIn(0f, 1f)
                                            drawerCoroutineScope.launch {
                                                mobileDrawerAnim.snapTo(nextP)
                                            }
                                        },
                                        onDragEnd = { finishDrawerDrag(lastVelocityPxPerSec) },
                                        onDragCancel = { finishDrawerDrag(0f) }
                                    )
                                }
                        ) {
                            CompositionLocalProvider(LocalClothLiftConfig provides drawerClothConfig) {
                                AppModalDrawerSheet(
                                    selectedTab = selectedTab,
                                    reservationOriginTab = reservationOriginTab,
                                    onTabSelected = { tabIndex ->
                                        navigateToTab(tabIndex)
                                        isMobileDrawerOpen = false
                                    },
                                    onCloseDrawer = {
                                        isMobileDrawerOpen = false
                                    },
                                    enableHaptic = enableHapticOnToggle,
                                    onGestureStateChange = { viewModel.setGestureScaleState(it) },
                                    forceDarkTheme = effectiveChromeIsDark
                                )
                            }
                        }
                    }
                }
            }
            if (playUpdateUiState.status == PlayUpdateStatus.DOWNLOADED &&
                !isTimerFullscreen &&
                !isCsatModalOpen
            ) {
                PlayUpdateReadyFloatingBanner(
                    isDark = effectiveChromeIsDark,
                    onRestartToInstall = onCompletePlayUpdate,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            start = if (useSidebarNav) sidebarSlotWidth + 24.dp else 18.dp,
                            end = 18.dp,
                            bottom = if (useSidebarNav) 24.dp else 104.dp
                        )
                )
            }
            } // end outer overlay Box
        }
        }
    }
            }
        }
    }
}

@Composable
private fun MainContentScreen(
    selectedTab: Int,
    onNavigateToTab: (Int) -> Unit,
    onOpenReservationFromBell: () -> Unit,
    selectedSettingsCategoryId: String?,
    onSelectSettingsCategoryId: (String?) -> Unit,
    mobileSettingsDetailCategoryId: String?,
    onMobileSettingsDetailCategoryChange: (String?) -> Unit,
    allServicesDestinationKey: String?,
    onAllServicesDestinationChange: (String?) -> Unit,
    expandedServiceCategoriesEncoded: String,
    onToggleServiceCategoryExpanded: (String) -> Unit,
    viewModel: SoundViewModel,
    csatTimerVm: com.example.ui.screens.timer.CsatTimerViewModel,
    selectedGroupFilter: Long?,
    isTestingSound: Boolean,
    reservationOriginTab: Int = NavigationViewModel.BELL_TAB_INDEX,
    testingSoundUri: String? = null,
    availableContentWidthDp: Int? = null,
    wideSidebarInsetDp: androidx.compose.ui.unit.Dp = 0.dp,
    timerSidebarInsetDp: androidx.compose.ui.unit.Dp = 0.dp,
    useSidebarNavigation: Boolean = false,
    contentScaleProvider: () -> Float = { 1f },
    timerStageBg: Color = Color(0xFFFFFFFF),
    bottomNavPillCutoutHolder: BottomNavPillCutoutHolder? = null,
    onSelectCustomAudioFile: () -> Unit,
    initialPendingRestoreUri: android.net.Uri? = null,
    onClearPendingRestoreUri: () -> Unit = {},
    onOpenAddScheduleDialog: () -> Unit,
    onOpenAddGroupDialog: () -> Unit,
    onClickEditSchedule: (com.example.data.model.SoundSchedule) -> Unit,
    onClickEditGroup: (com.example.data.model.SoundGroup) -> Unit,
    onEnterAmbientOnlyMode: () -> Unit = {},
    timerBottomNavInsetDp: androidx.compose.ui.unit.Dp = 0.dp,
    onTimerFullscreenChanged: (Boolean) -> Unit = {},
    onTimerThemePrefChanged: (com.example.ui.screens.timer.CsatThemePref) -> Unit = {},
    onTimerLeftOverlayActiveChanged: (Boolean) -> Unit = {},
    onTimerRunningChanged: (Boolean) -> Unit = {},
    onTimerModalOpenChanged: (Boolean) -> Unit = {},
    playUpdateUiState: PlayUpdateUiState = PlayUpdateUiState(),
    onCheckForPlayUpdate: () -> Unit = {},
    onStartPlayUpdate: () -> Unit = {},
    onCompletePlayUpdate: () -> Unit = {},
    onOpenPlayStoreListing: () -> Unit = {}
) {
    val developerModeEnabled by viewModel.developerModeEnabled.collectAsState()
    val blockNotificationSettingsRedirect by viewModel.blockNotificationSettingsRedirect.collectAsState()
    val liveNotificationsEnabled by viewModel.liveNotificationsEnabled.collectAsState()
    val devDisableLiveNotifications by viewModel.devDisableLiveNotifications.collectAsState()
    val backupExportPath by viewModel.backupExportPath.collectAsState()
    val backupProgress by viewModel.backupProgress.collectAsState()
    val enableHapticOnToggle by viewModel.enableHapticOnToggle.collectAsState()
    val localCtx = androidx.compose.ui.platform.LocalContext.current
    val dirPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val selectedUri = uri as? android.net.Uri ?: return@rememberLauncherForActivityResult
            localCtx.contentResolver.takePersistableUriPermission(
                selectedUri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            viewModel.setBackupExportPath(selectedUri.toString())
        }
    }
    var showRestoreSelectionDialog by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val restoreStagingScope = rememberCoroutineScope()

    val stageAndOpenRestoreDialog: (android.net.Uri) -> Unit = { incomingUri ->
        restoreStagingScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val staged = com.example.data.backup.BackupZip.stageIncomingUri(localCtx, incomingUri)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                pendingRestoreUri = staged
                showRestoreSelectionDialog = true
            }
        }
    }

    LaunchedEffect(initialPendingRestoreUri) {
        if (initialPendingRestoreUri != null) {
            val incoming = initialPendingRestoreUri
            onClearPendingRestoreUri()
            stageAndOpenRestoreDialog(incoming)
        }
    }

    val filePickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        val picked = uri as? android.net.Uri
        if (picked != null) {
            stageAndOpenRestoreDialog(picked)
        }
    }
    val folderImportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val selectedUri = uri as? android.net.Uri ?: return@rememberLauncherForActivityResult
            localCtx.contentResolver.takePersistableUriPermission(
                selectedUri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            viewModel.addSoundsFromFolder(localCtx, selectedUri)
        }
    }
    val defaultVibrate by viewModel.defaultVibrate.collectAsStateWithLifecycle()
    val isInitialDataLoaded by viewModel.isInitialDataLoaded.collectAsStateWithLifecycle()
    val soundTabAmbientEnabled by viewModel.ambientEnabled.collectAsStateWithLifecycle()

    val nextAlarmText by viewModel.nextScheduledSoundText.collectAsStateWithLifecycle()
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()

    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 600

    ViscoelasticTabTransition(
        targetState = selectedTab,
        stateOrderSelector = { tabIndex ->
            when (tabIndex) {
                0, 3 -> when (reservationOriginTab) {
                    NavigationViewModel.ALL_SERVICES_TAB_INDEX -> 2
                    NavigationViewModel.STOPWATCH_TAB_INDEX -> 1
                    else -> 0
                }
                1 -> 0        // 타종
                2 -> 1        // 스톱워치
                4, 5 -> 2     // 전체 서비스 (+ 종속: 설정 · 사운드 보관함)
                else -> 0
            }
        },
        isWideScreen = isWideScreen,
        isVertical = useSidebarNavigation,
        profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
        backdropColorProvider = { initTab, tgtTab ->
            val initIsTimer = initTab == 1 || initTab == 2
            val tgtIsTimer = tgtTab == 1 || tgtTab == 2
            if (initIsTimer && tgtIsTimer) timerStageBg else null
        }
    ) { tab ->
        val schedules by if (tab == 3 || tab == 5 || (tab == 0 && isSelectionMode)) viewModel.allSchedules.collectAsStateWithLifecycle() else remember { mutableStateOf(emptyList()) }
        val groups by if (tab == 0 || tab == 3 || tab == 5) viewModel.allGroups.collectAsStateWithLifecycle() else remember { mutableStateOf(emptyList()) }
        val preparedSoundGroupBuckets by if (tab == 0) viewModel.preparedSoundGroupBuckets.collectAsStateWithLifecycle() else remember { mutableStateOf(com.example.ui.components.PreparedGroupBuckets.EMPTY) }
        val sqlGroupSummaries by if (tab == 0) viewModel.sqlGroupSummaries.collectAsStateWithLifecycle() else remember { mutableStateOf(emptyMap()) }
        val filteredScheduleCount by if (tab == 0) viewModel.filteredScheduleCount.collectAsStateWithLifecycle() else remember { mutableIntStateOf(0) }
        val scheduleListSnapshot by if (tab == 0) viewModel.scheduleListSnapshot.collectAsStateWithLifecycle() else remember { mutableStateOf(com.example.ui.viewmodel.ScheduleListSnapshot.EMPTY) }
        val soundTabReadyState by if (tab == 0) viewModel.soundTabReadyState.collectAsStateWithLifecycle() else remember { mutableStateOf(com.example.ui.viewmodel.SoundTabReadyState.INITIAL) }
        val pagedSchedules = if (tab == 0) {
            viewModel.pagedSchedules.collectAsLazyPagingItems()
        } else {
            null
        }
        val customSounds by if (tab == 4 || tab == 5) viewModel.allCustomSounds.collectAsStateWithLifecycle(emptyList()) else remember { mutableStateOf(emptyList()) }

        if (tab == 1) {
            com.example.ui.features.bell.BellScreen(
                onPlayAlarmSound = { uri, vol -> viewModel.testPlaySound(uri, vol) },
                viewModel = viewModel,
                csatTimerVm = csatTimerVm,
                isActiveTab = tab == selectedTab,
                contentScaleProvider = contentScaleProvider,
                bottomNavInsetDp = timerBottomNavInsetDp,
                sidebarInsetDp = timerSidebarInsetDp,
                onFullscreenChanged = onTimerFullscreenChanged,
                onTimerThemePrefChanged = onTimerThemePrefChanged,
                onLeftOverlayActiveChanged = onTimerLeftOverlayActiveChanged,
                onTimerRunningChanged = onTimerRunningChanged,
                onTimerModalOpenChanged = onTimerModalOpenChanged,
                onNavigateToReservationTab = onOpenReservationFromBell
            )
        } else if (tab == 2) {
            com.example.ui.features.stopwatch.StopwatchScreen(
                onPlayAlarmSound = { uri, vol -> viewModel.testPlaySound(uri, vol) },
                viewModel = viewModel,
                csatTimerVm = csatTimerVm,
                isActiveTab = tab == selectedTab,
                contentScaleProvider = contentScaleProvider,
                bottomNavInsetDp = timerBottomNavInsetDp,
                sidebarInsetDp = timerSidebarInsetDp,
                onFullscreenChanged = onTimerFullscreenChanged,
                onTimerThemePrefChanged = onTimerThemePrefChanged,
                onLeftOverlayActiveChanged = onTimerLeftOverlayActiveChanged,
                onTimerRunningChanged = onTimerRunningChanged,
                onTimerModalOpenChanged = onTimerModalOpenChanged,
                onNavigateToReservationTab = onOpenReservationFromBell,
                onSwitchToBellMode = { onNavigateToTab(NavigationViewModel.BELL_TAB_INDEX) }
            )
        } else {
            val nonTimerModifier = when {
                isWideScreen && wideSidebarInsetDp > 0.dp -> Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(start = wideSidebarInsetDp)
                isWideScreen -> Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                else -> Modifier.fillMaxSize()
            }
            val effectiveCutoutHolder = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) bottomNavPillCutoutHolder else null
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .bottomNavPillCutout(effectiveCutoutHolder)
            ) {
                Box(
                    modifier = nonTimerModifier.graphicsLayer {
                        val s = contentScaleProvider()
                        scaleX = s
                        scaleY = s
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
                        clip = false
                        compositingStrategy = CompositingStrategy.Auto
                    }
                ) {
                    when (tab) {
        0 -> com.example.ui.features.reservation.ReservationScreen(
            nextAlarmText = nextAlarmText,
            schedules = schedules,
            preparedSoundGroupBuckets = preparedSoundGroupBuckets,
            sqlGroupSummaries = sqlGroupSummaries,
            filteredScheduleCount = filteredScheduleCount,
            scheduleListSnapshot = scheduleListSnapshot,
            soundTabReadyState = soundTabReadyState,
            pagedSchedules = pagedSchedules,
            groups = groups,
            customSounds = customSounds,
            selectedFilterGroupId = selectedGroupFilter,
            isSelectionMode = isSelectionMode,
            onSelectionModeChange = viewModel::setSelectionMode,
            onSelectFilterGroup = viewModel::setGroupFilter,
            onSortOptionChanged = viewModel::setGroupSortOption,
            onToggleSchedule = remember(viewModel, localCtx) { { viewModel.toggleSchedule(it, localCtx) } },
            onToggleGroup = viewModel::toggleGroup,
            enableHaptic = enableHapticOnToggle,
            defaultVibrate = defaultVibrate,
            isInitialDataLoaded = isInitialDataLoaded,
            ambientEnabled = soundTabAmbientEnabled,
            availableContentWidthDp = availableContentWidthDp,
            targetCategory = "SOUND",
            onClickSchedule = onClickEditSchedule,
            onClickAddSchedule = onOpenAddScheduleDialog,
            onClickAddGroup = onOpenAddGroupDialog,
            onOpenGroupManagement = { onNavigateToTab(3) },
            onClickEditGroup = onClickEditGroup,
            onDeleteGroup = viewModel::deleteGroup,
            onDeleteGroupOnly = viewModel::deleteGroupOnly,
            onDeleteGroupAndSchedules = viewModel::deleteGroupAndSchedules,
            onDeleteSchedule = viewModel::deleteSchedule,
            onBatchDeleteSchedules = viewModel::batchDeleteSchedules,
            onBatchMoveSchedulesToGroup = viewModel::batchMoveSchedulesToGroup,
            onBatchCopySchedulesToGroup = viewModel::batchCopySchedulesToGroup,
            onBatchShiftSchedulesTime = viewModel::batchShiftSchedulesTime,
            onReorderSchedules = viewModel::reorderSchedules,
            onSaveBulkEditSchedules = viewModel::saveSchedules,
            onBatchUpdateSchedules = viewModel::batchUpdateSchedules,
            onReorderGroups = viewModel::reorderGroups,
            onShiftGroupAlarms = viewModel::shiftGroupAlarms,
            onExportSchedules = { ids ->
                viewModel.exportSchedulesByIds(localCtx, ids) { success ->
                    android.widget.Toast.makeText(localCtx, if (success) localCtx.tr("내보내기 성공!", "Export succeeded!") else localCtx.tr("내보내기 실패", "Export failed"), android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            onExportGroup = { groupId ->
                viewModel.exportGroupWithSchedules(localCtx, groupId) { success ->
                    android.widget.Toast.makeText(localCtx, if (success) localCtx.tr("그룹 내보내기 성공!", "Group exported!") else localCtx.tr("내보내기 실패", "Export failed"), android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            onImportBackupIntoGroup = { uri, groupId ->
                viewModel.importBackupSchedulesIntoGroup(localCtx, uri, groupId) { success ->
                    android.widget.Toast.makeText(localCtx, if (success) localCtx.tr("그룹에 예약 추가 성공!", "Schedules imported into group!") else localCtx.tr("예약 추가 실패", "Failed to import schedules"), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        )
        3 -> com.example.ui.features.group.GroupManagementFeatureScreen(
            groups = groups,
            schedules = schedules,
            onToggleGroup = { viewModel.toggleGroup(it) },
            onClickEditGroup = onClickEditGroup,
            onClickAddGroup = onOpenAddGroupDialog,
            onDeleteGroup = { viewModel.deleteGroup(it) },
            onDeleteGroupOnly = { viewModel.deleteGroupOnly(it) },
            onDeleteGroupAndSchedules = { viewModel.deleteGroupAndSchedules(it) }
        )
        4 -> com.example.ui.features.sound.SoundLibraryFeatureScreen(
            customSounds = customSounds,
            isTestingSound = isTestingSound,
            testingSoundUri = testingSoundUri,
            onTestPlaySound = { uri, vol -> viewModel.testPlaySound(uri, vol) },
            onStopTestSound = { viewModel.stopTestSound() },
            onImportAudioFile = onSelectCustomAudioFile,
            onDeleteCustomSound = { viewModel.deleteCustomSound(it) },
            onExportCustomSounds = {
                viewModel.exportUserCustomSounds(localCtx) { success ->
                    android.widget.Toast.makeText(localCtx, if (success) localCtx.tr("음원 목록 내보내기 성공!", "Sound library exported!") else localCtx.tr("내보내기 실패", "Export failed"), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        )
        5 -> {
            val themeMode by viewModel.themeMode.collectAsState()
            val dynamicColorEnabled by viewModel.dynamicColorEnabled.collectAsState()
            val enableHapticOnToggle by viewModel.enableHapticOnToggle.collectAsState()
            val defaultVolume by viewModel.defaultVolume.collectAsState()
            val rememberGroupTimeoutMinutes by viewModel.rememberGroupTimeoutMinutes.collectAsState()
            val enableTempSaveSettings by viewModel.enableTempSaveSettings.collectAsState()
            val playbackLoggingEnabled by viewModel.playbackLoggingEnabled.collectAsState()
            val logCategoryStates by viewModel.logCategoryStates.collectAsState()
            val managedStorageSnapshot by viewModel.managedStorageSnapshot.collectAsState()
            val playbackLoggingAppend by viewModel.playbackLoggingAppend.collectAsState()
            val isLoggingActive by viewModel.isLoggingActive.collectAsState()
            val activationFailureMessage by viewModel.currentActivationFailureMessage.collectAsState()
            val developerModeEnabled by viewModel.developerModeEnabled.collectAsState()
            val autoSelectAmPmInEditor by viewModel.autoSelectAmPmInEditor.collectAsState()
            val showBtMacInEditor by viewModel.showBtMacInEditor.collectAsState()
            val testGroupPositionMode by viewModel.testGroupPositionMode.collectAsState()
            val globalSearchEnabled by viewModel.globalSearchEnabled.collectAsState()
            val gestureSearchEnabled by viewModel.gestureSearchEnabled.collectAsState()
            val progressAllDisplayMode by viewModel.progressAllDisplayMode.collectAsState()
            val progressPrimaryFirstType by viewModel.progressPrimaryFirstType.collectAsState()
            val pendingScrollIndex by viewModel.pendingSettingsScrollIndex.collectAsState()
            val ambientEnabled by viewModel.ambientEnabled.collectAsState()
            val ambientIntensity by viewModel.ambientIntensity.collectAsState()
            val ambientColorPalette by viewModel.ambientColorPalette.collectAsState()
            val audioStreamUsageMode by viewModel.audioStreamUsageMode.collectAsState()


            AllServicesScreen(
                pendingScrollIndex = pendingScrollIndex,
                onResetScrollIndex = { viewModel.setPendingSettingsScrollIndex(null) },
                onNavigateToTab = onNavigateToTab,
                onOpenReservation = onOpenReservationFromBell,
                onBackToMain = { onNavigateToTab(NavigationViewModel.BELL_TAB_INDEX) },
                csatTimerVm = csatTimerVm,
                allServicesDestinationKey = allServicesDestinationKey,
                onAllServicesDestinationChange = onAllServicesDestinationChange,
                expandedServiceCategoriesEncoded = expandedServiceCategoriesEncoded,
                onToggleServiceCategoryExpanded = onToggleServiceCategoryExpanded,
                selectedSettingsCategoryId = selectedSettingsCategoryId,
                onSelectSettingsCategoryId = onSelectSettingsCategoryId,
                mobileSettingsDetailCategoryId = mobileSettingsDetailCategoryId,
                onMobileSettingsDetailCategoryChange = onMobileSettingsDetailCategoryChange,
                useFloatingTopExitButton = true,
                onEnterAmbientOnlyMode = onEnterAmbientOnlyMode,
                backupExportPath = backupExportPath,
                onSetBackupExportPath = { dirPickerLauncher.launch(null) },
                onExportBackup = { selectedDomains, selectedItemKeysByDomain ->
                    viewModel.exportBackupDomains(localCtx, selectedDomains, selectedItemKeysByDomain) { success ->
                        android.widget.Toast.makeText(localCtx, if (success) localCtx.tr("백업 성공!", "Backup succeeded!") else localCtx.tr("백업 실패", "Backup failed"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                allSchedules = schedules,
                allCustomSounds = customSounds,
                onImportAudioFile = onSelectCustomAudioFile,
                onDeleteCustomSound = { viewModel.deleteCustomSound(it) },
                onExportCustomSounds = {
                    viewModel.exportUserCustomSounds(localCtx) { success ->
                        android.widget.Toast.makeText(localCtx, if (success) localCtx.tr("음원 목록 내보내기 성공!", "Sound library exported!") else localCtx.tr("내보내기 실패", "Export failed"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                managedStorageSnapshot = managedStorageSnapshot,
                onRefreshManagedStorage = { viewModel.refreshManagedStorageSnapshot() },
                onCleanupOrphanedStorage = {
                    viewModel.cleanupOrphanedStorageFiles { res ->
                        val msg = if (res.deletedFileCount > 0) {
                            localCtx.tr(
                                "불필요한 파일 ${res.deletedFileCount}개 정리 완료 (${com.example.data.local.AppStorageManager.formatBytes(res.freedBytes)} 확보)",
                                "Cleaned ${res.deletedFileCount} unused files (${com.example.data.local.AppStorageManager.formatBytes(res.freedBytes)} freed)"
                            )
                        } else {
                            localCtx.tr("정리할 불필요한 잔여 파일이 없습니다.", "No unused leftover files found.")
                        }
                        android.widget.Toast.makeText(localCtx, msg, android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                onImportBackup = { filePickerLauncher.launch(arrayOf("*/*")) },
                onRestoreFileSelected = { uri ->
                    stageAndOpenRestoreDialog(uri)
                },
                themeMode = themeMode,
                onThemeModeSelected = { viewModel.setThemeMode(it) },
                dynamicColorEnabled = dynamicColorEnabled,
                onDynamicColorToggle = { viewModel.setDynamicColorEnabled(it) },
                ambientEnabled = ambientEnabled,
                onAmbientEnabledToggle = { viewModel.setAmbientEnabled(it) },
                ambientIntensity = ambientIntensity,
                onAmbientIntensityChange = { viewModel.setAmbientIntensity(it) },
                ambientColorPalette = ambientColorPalette,
                onAmbientColorPaletteSelect = { viewModel.setAmbientColorPalette(it) },
                defaultVibrate = defaultVibrate,
                onDefaultVibrateToggle = { viewModel.setDefaultVibrate(it) },
                enableHapticOnToggle = enableHapticOnToggle,
                onEnableHapticOnToggleToggle = { viewModel.setEnableHapticOnToggle(it) },
                onUnifiedVibrationMasterToggle = { viewModel.setUnifiedVibrationMaster(it) },
                defaultVolume = defaultVolume,
                onDefaultVolumeChange = { viewModel.setDefaultVolume(it) },
                rememberGroupTimeoutMinutes = rememberGroupTimeoutMinutes,
                onRememberGroupTimeoutChange = { viewModel.setRememberGroupTimeoutMinutes(it) },
                enableTempSaveSettings = enableTempSaveSettings,
                onEnableTempSaveSettingsToggle = { viewModel.setEnableTempSaveSettings(it) },
                playbackLoggingEnabled = playbackLoggingEnabled,
                onPlaybackLoggingToggle = { viewModel.setPlaybackLoggingEnabled(it) },
                logCategoryStates = logCategoryStates,
                onLogCategoryToggle = { cat, enabled -> viewModel.setLogCategoryEnabled(cat, enabled) },
                onLogCategoryGroupToggle = { grp, enabled -> viewModel.setLogCategoryGroupEnabled(grp, enabled) },
                onAllLogCategoriesToggle = { enabled -> viewModel.setAllLogCategoriesEnabled(enabled) },
                playbackLoggingAppend = playbackLoggingAppend,
                onPlaybackLoggingAppendToggle = { viewModel.setPlaybackLoggingAppend(it) },
                isLoggingActive = isLoggingActive,
                onLoggingActiveToggle = { viewModel.setLoggingActive(it) },
                activationFailureMessage = activationFailureMessage,
                developerModeEnabled = developerModeEnabled,
                onDeveloperModeToggle = { viewModel.setDeveloperModeEnabled(it) },
                autoSelectAmPmInEditor = autoSelectAmPmInEditor,
                onAutoSelectAmPmInEditorToggle = { viewModel.setAutoSelectAmPmInEditor(it) },
                showBtMacInEditor = showBtMacInEditor,
                onShowBtMacInEditorToggle = { viewModel.setShowBtMacInEditor(it) },
                testGroupPositionMode = testGroupPositionMode,
                onTestGroupPositionModeChange = { viewModel.setTestGroupPositionMode(it) },
                onCreateTestGroup = { viewModel.createTestGroup() },
                allGroups = groups,
                onDeleteAllTestGroups = { viewModel.deleteAllTestGroups() },
                onDeleteSelectedTestGroups = { viewModel.deleteSelectedTestGroups(it) },
                globalSearchEnabled = globalSearchEnabled,
                onGlobalSearchToggle = { viewModel.setGlobalSearchEnabled(it) },
                gestureSearchEnabled = gestureSearchEnabled,
                onGestureSearchToggle = { viewModel.setGestureSearchEnabled(it) },
                progressAllDisplayMode = progressAllDisplayMode,
                onProgressAllDisplayModeChange = { viewModel.setProgressAllDisplayMode(it) },
                progressPrimaryFirstType = progressPrimaryFirstType,
                onProgressPrimaryFirstTypeChange = { viewModel.setProgressPrimaryFirstType(it) },
                blockNotificationSettingsRedirect = blockNotificationSettingsRedirect,
                onBlockNotificationSettingsRedirectToggle = { viewModel.setBlockNotificationSettingsRedirect(it) },
                liveNotificationsEnabled = liveNotificationsEnabled,
                onLiveNotificationsToggle = { viewModel.setLiveNotificationsEnabled(it) },
                devDisableLiveNotifications = devDisableLiveNotifications,
                onDevDisableLiveNotificationsToggle = { viewModel.setDevDisableLiveNotifications(it) },
                isTestingSound = isTestingSound,
                testingSoundUri = testingSoundUri,
                onTestPlaySound = { uri, vol -> viewModel.testPlaySound(uri, vol) },
                onStopTestSound = { viewModel.stopTestSound() },
                audioStreamUsageMode = audioStreamUsageMode,
                onAudioStreamUsageModeChange = { viewModel.setAudioStreamUsageMode(it) },
                playUpdateUiState = playUpdateUiState,
                onCheckForPlayUpdate = onCheckForPlayUpdate,
                onStartPlayUpdate = onStartPlayUpdate,
                onCompletePlayUpdate = onCompletePlayUpdate,
                onOpenPlayStoreListing = onOpenPlayStoreListing
            )
        }
                }
            }
            }
        }
    }

    if (showRestoreSelectionDialog && pendingRestoreUri != null) {
        RestoreSelectionDialog(
            uri = pendingRestoreUri!!,
            onConfirm = { selectedDomains, selectedItemKeysByDomain, options ->
                showRestoreSelectionDialog = false
                pendingRestoreUri?.let { uri ->
                    viewModel.restoreFromPreview(
                        context = localCtx,
                        uri = uri,
                        selectedDomains = selectedDomains,
                        selectedItemKeysByDomain = selectedItemKeysByDomain,
                        options = options
                    ) { success ->
                        android.widget.Toast.makeText(localCtx, if (success) localCtx.tr("복원 성공!", "Restore succeeded!") else localCtx.tr("복원 실패", "Restore failed"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                pendingRestoreUri = null
            },
            onDismiss = {
                val toRelease = pendingRestoreUri
                showRestoreSelectionDialog = false
                pendingRestoreUri = null
                restoreStagingScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    com.example.data.backup.BackupZip.releaseStagedIncomingUri(localCtx, toRelease)
                }
            }
        )
    }

    backupProgress?.let { progressState ->
        com.example.ui.components.BackupProgressDialog(
            state = progressState,
            onDismiss = { viewModel.dismissBackupProgress() }
        )
    }
}

/**
 * 통합 상단 플로팅 나가기(←) 원형 버튼 (예약 · 설정 및 하위 탭 · 전체 서비스 하위 화면 · 그룹 · 사운드 보관함 공용).
 * - 모바일: 상단 검색 바 좌측과 수직 중심선을 1:1로 맞춘 Cloth-Lift 원형 버튼
 * - 태블릿: 좌측 사이드바 상단 영역에 상단 검색 바와 동일한 높이로 배치
 * - 시각적 원형 크기를 유지하면서도 접근성 최소 터치 영역(48.dp)을 보장합니다.
 */
@Composable
private fun FloatingTopExitBackButton(
    isDark: Boolean,
    sizeDp: Dp,
    topControlPadDp: Dp,
    startOffsetDp: Dp,
    alpha: Float,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val surfaceBg = if (isDark) Color(0xD8111216) else Color(0xF2FFFFFF)
    val iconTint = if (isDark) Color(0xFFF2F0EC) else Color(0xFF1A1A1A)
    val hitSize = maxOf(48.dp, sizeDp)
    val hitPadInset = (hitSize - sizeDp) * 0.5f
    val interactionSource = remember { MutableInteractionSource() }

    val exitBackDesc = tr("이전 화면으로 나가기", "Back to previous screen")
    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(
                top = (topControlPadDp - hitPadInset).coerceAtLeast(0.dp),
                start = (startOffsetDp - hitPadInset).coerceAtLeast(0.dp)
            )
            .size(hitSize)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = exitBackDesc,
                onClick = onClick
            )
            .semantics {
                contentDescription = exitBackDesc
                role = Role.Button
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .requiredSize(sizeDp + 40.dp)
                .graphicsLayer {
                    clip = false
                    this.alpha = alpha
                    val scale = 0.88f + 0.12f * alpha
                    scaleX = scale
                    scaleY = scale
                    compositingStrategy = if (alpha < 0.995f) {
                        CompositingStrategy.Offscreen
                    } else {
                        CompositingStrategy.Auto
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(sizeDp)
                    .graphicsLayer {
                        clip = false
                        compositingStrategy = CompositingStrategy.Auto
                    }
                    .clothLiftElement(
                        id = "floating_top_exit_back_btn",
                        shape = ClothLiftShape.Circle,
                        lift = 0.58f,
                        darkThemeOverride = isDark,
                        clipOutInterior = true
                    )
                    .clip(CircleShape)
                    .background(surfaceBg)
                    .indication(interactionSource, LocalIndication.current),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(if (sizeDp >= 44.dp) 22.dp else 20.dp)
                )
            }
        }
    }
}

@Composable
private fun PlayUpdateReadyFloatingBanner(
    isDark: Boolean,
    onRestartToInstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isDark) Color(0xF01C1D22) else Color(0xFAFFFFFF)
    val contentColor = if (isDark) Color(0xFFF3F4F6) else Color(0xFF141519)
    val subColor = if (isDark) Color(0xFFB6BAC4) else Color(0xFF565B66)
    val accentBg = if (isDark) Color(0xFF334155) else Color(0xFFE8EEF8)
    val accentFg = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1E3A8A)

    Row(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .clothLiftElement(
                id = "play_update_ready_banner",
                shape = ClothLiftShape.Pill,
                lift = 0.92f,
                darkThemeOverride = isDark,
                clipOutInterior = true
            )
            .clip(CircleShape)
            .background(containerColor)
            .padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
            .testTag("play_update_ready_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Download,
            contentDescription = tr("앱 업데이트 준비 완료", "App update ready"),
            tint = accentFg,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tr("업데이트 준비 완료", "Update ready to install"),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = tr("앱을 재시작하면 최신 버전이 적용됩니다.", "Restart the app to apply the latest version."),
                style = MaterialTheme.typography.bodySmall,
                color = subColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            onClick = onRestartToInstall,
            shape = CircleShape,
            color = accentBg,
            contentColor = accentFg,
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .testTag("play_update_restart_button")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = tr("재시작", "Restart"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
        }
    }
}

