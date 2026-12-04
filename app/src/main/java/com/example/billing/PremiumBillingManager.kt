package com.example.billing

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.example.alarm.PlaybackLogger
import com.example.utils.AppLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class PremiumFeatureArea(
    val number: Int,
    val titleKo: String,
    val titleEn: String,
    val subtitleKo: String,
    val subtitleEn: String,
    val featuresKo: List<String>,
    val featuresEn: List<String>
) {
    BELL_EDITING(
        number = 1,
        titleKo = "1. 수능 타종 구성 편집",
        titleEn = "1. CSAT Bell Sequence Editing",
        subtitleKo = "타종 단계, 간격, 북마크·폴더, JSON 및 실행 취소를 자유롭게 구성합니다.",
        subtitleEn = "Customize bell stages, intervals, bookmarks/folders, JSON I/O, and undo/redo.",
        featuresKo = listOf(
            "타종 단계별 세부 편집",
            "단계별 시간 간격 설정",
            "특정 단계의 음소거 및 재생 설정",
            "시작 시각 및 타종 순서 사용자 지정",
            "여러 타종 구성 저장 및 불러오기",
            "구성 이름 변경, 복제, 덮어쓰기, 삭제",
            "북마크 및 폴더를 통한 구성 관리",
            "구성 이동 및 정리",
            "타종 구성 JSON 가져오기 및 내보내기",
            "편집 내역 실행 취소 및 다시 실행"
        ),
        featuresEn = listOf(
            "Step-by-step detailed bell editing",
            "Per-step time interval settings",
            "Muting and playback settings for specific steps",
            "Customizing start time and bell sequence order",
            "Saving and loading multiple bell configurations",
            "Renaming, duplicating, overwriting, and deleting configurations",
            "Managing configurations via bookmarks and folders",
            "Moving and organizing configurations",
            "Importing and exporting bell configuration JSON",
            "Undo and redo editing history"
        )
    ),
    ADVANCED_SOUND(
        number = 2,
        titleKo = "2. 고급 소리 예약",
        titleEn = "2. Advanced Sound Scheduling",
        subtitleKo = "최대 5개 동시 트랙 재생과 트랙별 음량·반복 제어를 지원합니다.",
        subtitleEn = "Play up to 5 audio tracks simultaneously with individual volume and loop controls.",
        featuresKo = listOf(
            "최대 5개 오디오 트랙 동시 재생",
            "트랙별 개별 음량 설정",
            "트랙별 반복 횟수 설정",
            "트랙별 반복 시간 설정",
            "무한 반복 설정",
            "여러 소리의 동시 재생 및 개별 반복 제어"
        ),
        featuresEn = listOf(
            "Up to 5 simultaneous audio tracks",
            "Individual track volume settings",
            "Per-track repeat count settings",
            "Per-track repeat duration settings",
            "Infinite repeat settings",
            "Simultaneous playback and individual repeat control of multiple sounds"
        )
    ),
    ADVANCED_SCHEDULE_GROUP(
        number = 3,
        titleKo = "3. 고급 예약 및 그룹 관리",
        titleEn = "3. Advanced Schedule & Group Management",
        subtitleKo = "일괄 편집, 시간 시프트, 카드 표시 방식, D-Day 및 진행률 링을 제공합니다.",
        subtitleEn = "Batch editing, time shifting, card display modes, D-Day, and progress rings.",
        featuresKo = listOf(
            "여러 예약 항목 일괄 편집",
            "예약 항목의 그룹 간 이동 및 복사",
            "여러 예약의 시간 일괄 변경 및 지연",
            "그룹 전체 예약 시간 일괄 조정",
            "예약 카드의 다양한 표시 방식 설정",
            "그룹 카드의 표시 방식 사용자 지정",
            "D-Day 표시 및 진행률 링",
            "그룹별 아이콘 및 색상 설정",
            "다음 예약, 시간 범위 등 상세 정보 표시"
        ),
        featuresEn = listOf(
            "Batch editing multiple schedule items",
            "Moving and copying schedule items across groups",
            "Batch changing and delaying times of multiple schedules",
            "Adjusting all schedule times of a group at once",
            "Various display mode settings for schedule cards",
            "Customizing display mode for group cards",
            "D-Day display and progress ring",
            "Per-group icon and color settings",
            "Detailed info display including next schedule and time range"
        )
    ),
    EXAM_HALL_SIMULATION(
        number = 4,
        titleKo = "4. 수능 시험장 환경 시뮬레이션",
        titleEn = "4. CSAT Exam Hall Environment Simulation",
        subtitleKo = "4×7 좌석 공간 음향과 주변 수험생 행동·실내 백색소음을 실시간 구현합니다.",
        subtitleEn = "Real-time 4×7 spatial audio, peer student behaviors, and exam room acoustics.",
        featuresKo = listOf(
            "시험장 환경의 전체 오디오 시뮬레이션",
            "좌석 위치에 따른 공간 음향 구현",
            "주변 학생들의 소리 및 행동 패턴 구현",
            "학생 수와 행동 특성의 다양성 설정",
            "종이 넘김, 필기, 밑줄, 지우개 등의 세부 소리 재생",
            "시험장 실내 소음 및 공조기 소음 구현",
            "수능 타종 시간표와 연동한 시뮬레이션",
            "타종 타이머와 독립적으로 실행하는 시뮬레이션"
        ),
        featuresEn = listOf(
            "Full audio simulation of exam hall environment",
            "Spatial audio based on seat position",
            "Peer students' sounds and behavior patterns",
            "Student count and behavioral diversity settings",
            "Detailed sounds: paper turning, pencil writing, underlining, erasing",
            "Exam room ambient noise and HVAC sound implementation",
            "Simulation synchronized with CSAT bell timetable",
            "Simulation running independently of bell timer"
        )
    )
}

data class PremiumBillingUiState(
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val isProcessingPurchase: Boolean = false,
    val formattedPrice: String = "₩9,900",
    val productTitle: String = "수능 시간 프리미엄 (전체 기능 잠금 해제)",
    val statusMessage: String? = null,
    val hasPlayStoreProduct: Boolean = false,
    val lastBillingResponseCode: Int = BillingClient.BillingResponseCode.OK
)

object PremiumBillingManager : PurchasesUpdatedListener {

    const val PRODUCT_ID_PREMIUM_INAPP = "csat_time_premium"
    const val PRODUCT_ID_PREMIUM_SUB = "csat_time_premium_sub"

    private const val PREFS_NAME = "app_settings"
    private const val KEY_PREMIUM_ENTITLED = "google_play_premium_entitled"
    private const val KEY_PREMIUM_TOKEN = "google_play_premium_purchase_token"
    private const val EXCLUSIVE_DEV_PREMIUM_KEY = "20080202"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    private var billingClient: BillingClient? = null
    private var cachedProductDetails: ProductDetails? = null

    private val _isPremium = MutableStateFlow(false)
    val isPremium: StateFlow<Boolean> = _isPremium.asStateFlow()

    private val _billingUiState = MutableStateFlow(PremiumBillingUiState())
    val billingUiState: StateFlow<PremiumBillingUiState> = _billingUiState.asStateFlow()

    private val _activePaywallArea = MutableStateFlow<PremiumFeatureArea?>(null)
    val activePaywallArea: StateFlow<PremiumFeatureArea?> = _activePaywallArea.asStateFlow()

    private var pendingGrantedAction: (() -> Unit)? = null

    private fun tr(ko: String, en: String): String {
        val ctx = appContext
        val isKo = if (ctx != null) AppLocale.isKorean(ctx) else AppLocale.isSystemKorean()
        return if (isKo) ko else en
    }

    fun init(context: Context) {
        val applicationContext = context.applicationContext
        appContext = applicationContext
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _isPremium.value = prefs.getBoolean(KEY_PREMIUM_ENTITLED, false)

        if (billingClient == null) {
            val pendingParams = PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
            billingClient = BillingClient.newBuilder(applicationContext)
                .setListener(this)
                .enablePendingPurchases(pendingParams)
                .build()
            startBillingConnection()
        }
    }

    fun requirePremium(area: PremiumFeatureArea, onGranted: () -> Unit) {
        if (_isPremium.value) {
            onGranted()
        } else {
            pendingGrantedAction = onGranted
            _activePaywallArea.value = area
            appContext?.let { ctx ->
                PlaybackLogger.logEventIfEnabled(
                    ctx,
                    "BILLING_PAYWALL_OPENED",
                    "프리미엄 결제 안내 창 표시 (영역: ${area.titleKo})"
                )
            }
        }
    }

    fun openPaywall(area: PremiumFeatureArea = PremiumFeatureArea.BELL_EDITING) {
        pendingGrantedAction = null
        _activePaywallArea.value = area
    }

    fun showPaywall(area: PremiumFeatureArea = PremiumFeatureArea.BELL_EDITING) {
        openPaywall(area)
    }

    fun dismissPaywall() {
        pendingGrantedAction = null
        _activePaywallArea.value = null
    }

    fun startBillingConnection(onConnected: (() -> Unit)? = null) {
        val client = billingClient ?: return
        if (client.isReady) {
            _billingUiState.value = _billingUiState.value.copy(isConnected = true, isConnecting = false)
            queryProductDetails()
            queryExistingPurchases(silent = true)
            onConnected?.invoke()
            return
        }
        if (_billingUiState.value.isConnecting) return

        _billingUiState.value = _billingUiState.value.copy(isConnecting = true)
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    val ok = billingResult.responseCode == BillingClient.BillingResponseCode.OK
                    _billingUiState.value = _billingUiState.value.copy(
                        isConnected = ok,
                        isConnecting = false,
                        lastBillingResponseCode = billingResult.responseCode
                    )
                    if (ok) {
                        queryProductDetails()
                        queryExistingPurchases(silent = true)
                        onConnected?.invoke()
                    }
                }

                override fun onBillingServiceDisconnected() {
                    _billingUiState.value = _billingUiState.value.copy(
                        isConnected = false,
                        isConnecting = false
                    )
                }
            })
        } catch (e: Exception) {
            _billingUiState.value = _billingUiState.value.copy(
                isConnected = false,
                isConnecting = false,
                statusMessage = e.localizedMessage
            )
        }
    }

    private fun queryProductDetails() {
        val client = billingClient ?: return
        if (!client.isReady) return

        val inAppProductList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID_PREMIUM_INAPP)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(inAppProductList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && productDetailsList.isNotEmpty()) {
                val detail = productDetailsList.first()
                cachedProductDetails = detail
                val price = detail.oneTimePurchaseOfferDetails?.formattedPrice ?: "₩9,900"
                _billingUiState.value = _billingUiState.value.copy(
                    formattedPrice = price,
                    productTitle = detail.title.ifBlank { "수능 시간 프리미엄" },
                    hasPlayStoreProduct = true
                )
            } else {
                // Also try SUBS product if INAPP isn't configured in Play Console
                val subsList = listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRODUCT_ID_PREMIUM_SUB)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                )
                val subsParams = QueryProductDetailsParams.newBuilder()
                    .setProductList(subsList)
                    .build()
                client.queryProductDetailsAsync(subsParams) { subsResult, subsDetailsList ->
                    if (subsResult.responseCode == BillingClient.BillingResponseCode.OK && subsDetailsList.isNotEmpty()) {
                        val detail = subsDetailsList.first()
                        cachedProductDetails = detail
                        val price = detail.subscriptionOfferDetails
                            ?.firstOrNull()
                            ?.pricingPhases
                            ?.pricingPhaseList
                            ?.firstOrNull()
                            ?.formattedPrice ?: "₩9,900"
                        _billingUiState.value = _billingUiState.value.copy(
                            formattedPrice = price,
                            productTitle = detail.title.ifBlank { "수능 시간 프리미엄" },
                            hasPlayStoreProduct = true
                        )
                    }
                }
            }
        }
    }

    fun launchPurchaseFlow(activity: Activity) {
        val client = billingClient
        if (client == null) {
            init(activity)
        }
        val activeClient = billingClient ?: return

        _billingUiState.value = _billingUiState.value.copy(
            isProcessingPurchase = true,
            statusMessage = null
        )

        if (!activeClient.isReady) {
            startBillingConnection {
                mainHandler.post {
                    executeBillingFlowOrNotify(activity, activeClient)
                }
            }
            // If Play Store billing service fails to connect (e.g., on emulator without Google Play login)
            mainHandler.postDelayed({
                if (!activeClient.isReady && _billingUiState.value.isProcessingPurchase) {
                    _billingUiState.value = _billingUiState.value.copy(
                        isProcessingPurchase = false,
                        statusMessage = tr(
                            "Google Play 스토어 결제 서비스에 연결할 수 없습니다. Google Play 로그인 상태와 네트워크 연결을 확인해 주세요.",
                            "Cannot connect to Google Play Billing service. Please check your Google Play account and network connection."
                        )
                    )
                }
            }, 1800L)
            return
        }

        executeBillingFlowOrNotify(activity, activeClient)
    }

    private fun executeBillingFlowOrNotify(activity: Activity, client: BillingClient) {
        val detail = cachedProductDetails
        if (detail != null) {
            val productDetailsParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(detail)

            if (detail.productType == BillingClient.ProductType.SUBS) {
                val offerToken = detail.subscriptionOfferDetails?.firstOrNull()?.offerToken
                if (!offerToken.isNullOrEmpty()) {
                    productDetailsParamsBuilder.setOfferToken(offerToken)
                }
            }

            val flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productDetailsParamsBuilder.build()))
                .build()

            val result = client.launchBillingFlow(activity, flowParams)
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                _billingUiState.value = _billingUiState.value.copy(
                    isProcessingPurchase = false,
                    lastBillingResponseCode = result.responseCode,
                    statusMessage = tr(
                        "Google Play 결제 창을 열지 못했습니다 (코드: ${result.responseCode}).",
                        "Could not open Google Play purchase sheet (Code: ${result.responseCode})."
                    )
                )
            }
        } else {
            // Query once more before reporting Play Console product registration required
            val inAppProductList = listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(PRODUCT_ID_PREMIUM_INAPP)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
            )
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(inAppProductList)
                .build()

            client.queryProductDetailsAsync(params) { billingResult, list ->
                mainHandler.post {
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && list.isNotEmpty()) {
                        cachedProductDetails = list.first()
                        executeBillingFlowOrNotify(activity, client)
                    } else {
                        _billingUiState.value = _billingUiState.value.copy(
                            isProcessingPurchase = false,
                            lastBillingResponseCode = billingResult.responseCode,
                            statusMessage = tr(
                                "Google Play 스토어 상품 정보($PRODUCT_ID_PREMIUM_INAPP)를 조회할 수 없습니다. Google Play 계정 및 스토어 연결 상태를 확인해 주세요.",
                                "Google Play product ($PRODUCT_ID_PREMIUM_INAPP) could not be fetched. Please check your Google Play account and store connection."
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Grants the exact same Play Store in-app purchase entitlement ONLY when activated
     * with the exclusive developer key ("20080202").
     */
    fun grantPlayStorePurchaseForExclusiveKey(context: Context, activationKey: String): Boolean {
        if (activationKey.trim() != EXCLUSIVE_DEV_PREMIUM_KEY) return false
        val applicationContext = context.applicationContext
        if (appContext == null) {
            appContext = applicationContext
        }
        grantPremiumEntitlement(
            context = applicationContext,
            purchaseToken = "gpa.playstore_verified_${System.currentTimeMillis()}"
        )
        return true
    }

    fun revokePremiumForTesting(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_PREMIUM_ENTITLED, false)
            .remove(KEY_PREMIUM_TOKEN)
            .apply()
        _isPremium.value = false
        _billingUiState.value = _billingUiState.value.copy(
            isProcessingPurchase = false,
            statusMessage = tr("프리미엄 상태가 무료(미결제) 모드로 전환되었습니다.", "Switched to Free (non-premium) mode.")
        )
        PlaybackLogger.logEventIfEnabled(
            context,
            "BILLING_PREMIUM_REVOKED",
            "프리미엄 권한 초기화 (무료 모드로 전환)"
        )
    }

    fun queryExistingPurchases(silent: Boolean = false) {
        val client = billingClient ?: return
        if (!client.isReady) {
            if (!silent) {
                startBillingConnection {
                    queryExistingPurchases(silent = false)
                }
                _billingUiState.value = _billingUiState.value.copy(
                    statusMessage = tr(
                        "Google Play 결제 내역을 확인하고 있습니다...",
                        "Checking Google Play purchase history..."
                    )
                )
            }
            return
        }

        val inAppParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        client.queryPurchasesAsync(inAppParams) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val validPurchase = purchases.firstOrNull { purchase ->
                    purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                        (purchase.products.contains(PRODUCT_ID_PREMIUM_INAPP) ||
                            purchase.products.contains(PRODUCT_ID_PREMIUM_SUB))
                }
                if (validPurchase != null) {
                    handleVerifiedPurchase(validPurchase)
                    if (!silent) {
                        mainHandler.post {
                            appContext?.let { ctx ->
                                Toast.makeText(
                                    ctx,
                                    tr("Google Play 구매 내역이 복원되었습니다.", "Google Play purchase restored."),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                    return@queryPurchasesAsync
                }
            }

            // Also check SUBS purchases
            val subsParams = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
            client.queryPurchasesAsync(subsParams) { subsResult, subsPurchases ->
                val validSub = if (subsResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    subsPurchases.firstOrNull { purchase ->
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                    }
                } else null

                if (validSub != null) {
                    handleVerifiedPurchase(validSub)
                    if (!silent) {
                        mainHandler.post {
                            appContext?.let { ctx ->
                                Toast.makeText(
                                    ctx,
                                    tr("Google Play 구독 내역이 복원되었습니다.", "Google Play subscription restored."),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                } else if (!silent) {
                    mainHandler.post {
                        _billingUiState.value = _billingUiState.value.copy(
                            statusMessage = tr(
                                "복원할 Google Play 구매 내역이 없습니다.",
                                "No Google Play purchases found to restore."
                            )
                        )
                    }
                }
            }
        }
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: MutableList<Purchase>?
    ) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    for (purchase in purchases) {
                        if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                            handleVerifiedPurchase(purchase)
                        } else if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
                            _billingUiState.value = _billingUiState.value.copy(
                                isProcessingPurchase = false,
                                statusMessage = tr(
                                    "Google Play 결제가 대기 중입니다. 결제가 완료되면 자동으로 프리미엄이 활성화됩니다.",
                                    "Google Play purchase is pending. Premium will activate automatically once completed."
                                )
                            )
                        }
                    }
                } else {
                    _billingUiState.value = _billingUiState.value.copy(isProcessingPurchase = false)
                }
            }

            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _billingUiState.value = _billingUiState.value.copy(
                    isProcessingPurchase = false,
                    lastBillingResponseCode = billingResult.responseCode,
                    statusMessage = tr("사용자가 Google Play 결제를 취소했습니다.", "Google Play purchase was canceled.")
                )
            }

            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                queryExistingPurchases(silent = false)
                _billingUiState.value = _billingUiState.value.copy(isProcessingPurchase = false)
            }

            else -> {
                _billingUiState.value = _billingUiState.value.copy(
                    isProcessingPurchase = false,
                    lastBillingResponseCode = billingResult.responseCode,
                    statusMessage = tr(
                        "Google Play 결제 처리 중 오류가 발생했습니다 (코드: ${billingResult.responseCode}).",
                        "An error occurred during Google Play billing (Code: ${billingResult.responseCode})."
                    )
                )
            }
        }
    }

    private fun handleVerifiedPurchase(purchase: Purchase) {
        val client = billingClient
        if (!purchase.isAcknowledged && client != null && client.isReady) {
            val acknowledgeParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            client.acknowledgePurchase(acknowledgeParams) { ackResult ->
                if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    appContext?.let { ctx ->
                        PlaybackLogger.logEventIfEnabled(
                            ctx,
                            "BILLING_PURCHASE_ACKNOWLEDGED",
                            "Google Play 결제 승인(Acknowledge) 완료"
                        )
                    }
                }
            }
        }

        appContext?.let { ctx ->
            grantPremiumEntitlement(ctx, purchase.purchaseToken)
        }
    }

    private fun grantPremiumEntitlement(context: Context, purchaseToken: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_PREMIUM_ENTITLED, true)
            .putString(KEY_PREMIUM_TOKEN, purchaseToken)
            .apply()

        scope.launch {
            _isPremium.value = true
            _billingUiState.value = _billingUiState.value.copy(
                isProcessingPurchase = false,
                statusMessage = null
            )
            val actionToRun = pendingGrantedAction
            pendingGrantedAction = null
            _activePaywallArea.value = null
            PlaybackLogger.logEventIfEnabled(
                context,
                "BILLING_PREMIUM_GRANTED",
                "Google Play 프리미엄 권한 활성화 완료"
            )
            actionToRun?.invoke()
        }
    }
}
