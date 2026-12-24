package com.example.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.window.embedding.EmbeddingAspectRatio
import androidx.window.embedding.RuleController
import androidx.window.embedding.SplitAttributes
import androidx.window.embedding.SplitController
import androidx.window.embedding.SplitPairFilter
import androidx.window.embedding.SplitPairRule
import androidx.window.embedding.SplitRule
import com.example.MainActivity
import com.example.ui.screens.ScheduleManagementItemId
import com.mins822.csattime.allservices.AllServicesActivity
import com.mins822.csattime.classschedule.ClassScheduleActivity
import com.mins822.csattime.dday.DdayActivity
import com.mins822.csattime.examschedule.ExamScheduleActivity
import com.mins822.csattime.personalschedule.PersonalScheduleActivity
import com.mins822.csattime.schedulenotification.ScheduleNotificationActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 태블릿/대화면(600dp 이상)에서 전체 서비스(AllServicesActivity / MainActivity)를 좌측(40%),
 * 일정 관리(Schedule Management) 하위 5개 독립 Activity 중 선택된 1개를 우측(60%)에
 * 나란히(Side-by-Side) 배치하는 Jetpack WindowManager Activity Embedding 규칙 관리자.
 *
 * - 모바일(폭 600dp 미만)에서는 분할되지 않고 각 일정 관리 Activity가 전체 화면으로 실행됩니다.
 * - 우측 일정 관리 항목 전환 시 `clearTop = true`로 기존 우측 Activity를 깔끔하게 교체합니다.
 */
object ScheduleActivityEmbedding {
    const val RULE_TAG_SCHEDULE_SPLIT = "schedule_management_two_pane_split"
    const val PRIMARY_SPLIT_RATIO = 0.40f
    const val MIN_SPLIT_WIDTH_DP = 600

    private val rulesRegistered = AtomicBoolean(false)

    private val _activeScheduleItem = MutableStateFlow<ScheduleManagementItemId?>(null)
    val activeScheduleItem: StateFlow<ScheduleManagementItemId?> = _activeScheduleItem.asStateFlow()

    @Volatile
    private var activeScheduleActivityRef: WeakReference<Activity>? = null

    private val primaryActivityClasses: List<Class<out Activity>> = listOf(
        AllServicesActivity::class.java,
        MainActivity::class.java
    )

    private val scheduleActivityClasses: List<Class<out Activity>> = listOf(
        ExamScheduleActivity::class.java,
        ClassScheduleActivity::class.java,
        PersonalScheduleActivity::class.java,
        DdayActivity::class.java,
        ScheduleNotificationActivity::class.java
    )

    /**
     * Application.onCreate()에서 호출하여 전체 서비스 <-> 일정 관리 5개 Activity의
     * 태블릿 좌우 분할 규칙을 등록합니다.
     */
    fun registerRules(context: Context) {
        if (!rulesRegistered.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context
        runCatching {
            val splitController = SplitController.getInstance(appContext)
            if (splitController.splitSupportStatus != SplitController.SplitSupportStatus.SPLIT_AVAILABLE) {
                return@runCatching
            }
            val ruleController = RuleController.getInstance(appContext)
            val alreadyRegistered = ruleController.getRules().any { it.tag == RULE_TAG_SCHEDULE_SPLIT }
            if (!alreadyRegistered) {
                ruleController.addRule(buildScheduleSplitPairRule(appContext))
            }
        }
    }

    internal fun buildScheduleSplitPairRule(context: Context): SplitPairRule {
        val filters = buildSet {
            primaryActivityClasses.forEach { primaryClass ->
                val primaryComponent = ComponentName(context, primaryClass)
                scheduleActivityClasses.forEach { secondaryClass ->
                    add(
                        SplitPairFilter(
                            primaryActivityName = primaryComponent,
                            secondaryActivityName = ComponentName(context, secondaryClass),
                            secondaryActivityIntentAction = null
                        )
                    )
                }
            }
        }

        val splitAttributes = SplitAttributes.Builder()
            .setSplitType(SplitAttributes.SplitType.ratio(PRIMARY_SPLIT_RATIO))
            .setLayoutDirection(SplitAttributes.LayoutDirection.LOCALE)
            .build()

        return SplitPairRule.Builder(filters)
            .setTag(RULE_TAG_SCHEDULE_SPLIT)
            .setDefaultSplitAttributes(splitAttributes)
            .setMinWidthDp(MIN_SPLIT_WIDTH_DP)
            .setMinSmallestWidthDp(MIN_SPLIT_WIDTH_DP)
            .setMaxAspectRatioInPortrait(EmbeddingAspectRatio.ALWAYS_ALLOW)
            .setMaxAspectRatioInLandscape(EmbeddingAspectRatio.ALWAYS_ALLOW)
            .setFinishPrimaryWithSecondary(SplitRule.FinishBehavior.NEVER)
            .setFinishSecondaryWithPrimary(SplitRule.FinishBehavior.ALWAYS)
            .setClearTop(true)
            .build()
    }

    fun onScheduleActivityResumed(activity: Activity, item: ScheduleManagementItemId) {
        activeScheduleActivityRef = WeakReference(activity)
        _activeScheduleItem.value = item
    }

    fun onScheduleActivityDestroyed(activity: Activity, item: ScheduleManagementItemId) {
        val currentRef = activeScheduleActivityRef?.get()
        if (currentRef == null || currentRef === activity) {
            activeScheduleActivityRef = null
            if (_activeScheduleItem.value == item) {
                _activeScheduleItem.value = null
            }
        }
    }

    /**
     * 태블릿 좌우 분할 상태에서 좌측 전체 서비스에서 다른 영역(시험 운영/학습 관리/설정 등)을
     * 선택하거나 현재 선택된 일정 관리 항목을 토글 해제할 때 우측 일정 관리 Activity를 종료합니다.
     */
    fun closeActiveScheduleActivity(): Boolean {
        val activity = activeScheduleActivityRef?.get() ?: return false
        activeScheduleActivityRef = null
        _activeScheduleItem.value = null
        if (!activity.isFinishing && !activity.isDestroyed) {
            activity.finish()
            return true
        }
        return false
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * 현재 Activity가 Jetpack WindowManager Activity Embedding 좌우 분할 컨테이너에
 * 실제로 참여 중인지 실시간 관찰합니다.
 */
@Composable
fun rememberIsActivityEmbeddedInSplit(activity: Activity?): Boolean {
    var isEmbeddedInSplit by remember(activity) { mutableStateOf(false) }

    LaunchedEffect(activity) {
        if (activity == null) {
            isEmbeddedInSplit = false
            return@LaunchedEffect
        }
        val splitController = runCatching { SplitController.getInstance(activity) }.getOrNull()
        if (splitController == null ||
            splitController.splitSupportStatus != SplitController.SplitSupportStatus.SPLIT_AVAILABLE
        ) {
            isEmbeddedInSplit = false
            return@LaunchedEffect
        }
        runCatching {
            splitController.splitInfoList(activity).collect { splitInfoList ->
                isEmbeddedInSplit = splitInfoList.isNotEmpty()
            }
        }.onFailure {
            isEmbeddedInSplit = false
        }
    }

    return isEmbeddedInSplit
}
