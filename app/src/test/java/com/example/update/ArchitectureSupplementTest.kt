package com.example.update

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.alarm.AlarmExecutionService
import com.example.alarm.BootReceiver
import com.example.alarm.NotificationChannels
import com.example.alarm.NotificationSpec
import com.example.alarm.TimerWakeLockService
import com.example.data.local.AppContainer
import com.example.data.local.AppDatabase
import com.example.domain.alarm.TimerCoordinator
import com.example.ui.EntryIntents
import com.example.ui.FeatureEntry
import com.example.ui.screens.timer.CsatSettingsSnapshot
import com.example.ui.screens.timer.CsatSettingsStore
import com.example.utils.DDayCalculator
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArchitectureSupplementTest {

    private var testDb: AppDatabase? = null

    @After
    fun tearDown() {
        testDb?.close()
        testDb = null
    }

    @Test
    fun featureEntryContract_hasAll21Entries_andEntryIntentsProduceUniqueUris() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(21, FeatureEntry.entries.size)

        val targets = FeatureEntry.entries.map { it.target }.toSet()
        assertEquals(21, targets.size)

        val intent1 = EntryIntents.intent(context, FeatureEntry.DDAY, id = 10L)
        val intent2 = EntryIntents.intent(context, FeatureEntry.DDAY, id = 20L)
        assertEquals(FeatureEntry.DDAY.target.name, intent1.component?.className)
        assertEquals("csattime://dday/10", intent1.dataString)
        assertEquals("csattime://dday/20", intent2.dataString)
        assertNotEquals(intent1.data, intent2.data)
        assertEquals(10L, intent1.getLongExtra(EntryIntents.EXTRA_ENTRY_ID, -1L))
        assertTrue((intent1.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0)

        val pending1 = EntryIntents.pending(context, FeatureEntry.RESERVATION, id = 1L)
        val pending2 = EntryIntents.pending(context, FeatureEntry.RESERVATION, id = 2L)
        assertNotNull(pending1)
        assertNotNull(pending2)
    }

    @Test
    fun manifest_enforcesSingleTop_exportedFalse_startingTheme_andBootReceiverActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        for (entry in FeatureEntry.entries) {
            val info = pm.getActivityInfo(
                ComponentName(context.packageName, entry.target.name),
                PackageManager.GET_META_DATA
            )
            assertFalse("${entry.name} must keep exported=false in debug/release", info.exported)
            assertEquals(
                "${entry.name} must use singleTop launchMode",
                ActivityInfo.LAUNCH_SINGLE_TOP,
                info.launchMode
            )
        }

        val receiverComponent = ComponentName(context.packageName, BootReceiver::class.java.name)
        val expectedActions = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
        for (action in expectedActions) {
            val resolved = pm.queryBroadcastReceivers(Intent(action), 0)
            assertTrue(
                "BootReceiver must handle $action",
                resolved.any { it.activityInfo.name == receiverComponent.className }
            )
        }
    }

    @Test
    fun timerCoordinator_separatesExecutionCapableOwners_fromSettingOnlyOwners() {
        TimerCoordinator.resetCoordinatorStateForTesting()
        val settingToken = "test_setting_only_owner"
        val executionToken = "test_execution_owner"

        try {
            TimerCoordinator.attachViewModel(settingToken, canExecuteSession = false)
            assertFalse(
                "Non-execution settings ViewModel must not claim session handling",
                TimerCoordinator.canHandleSessionCommand(settingToken)
            )
            assertFalse(
                "hasSessionHandler() must be false when only settings ViewModel is attached",
                TimerCoordinator.hasSessionHandler()
            )

            TimerCoordinator.attachViewModel(executionToken, canExecuteSession = true)
            assertTrue(
                "Execution ViewModel must handle session commands",
                TimerCoordinator.canHandleSessionCommand(executionToken)
            )
            assertTrue(
                "hasSessionHandler() must be true when execution ViewModel is attached",
                TimerCoordinator.hasSessionHandler()
            )
            assertFalse(
                "Settings ViewModel must still not hijack session commands",
                TimerCoordinator.canHandleSessionCommand(settingToken)
            )

            TimerCoordinator.setViewModelExecutionCapable(executionToken, false)
            assertFalse(TimerCoordinator.hasSessionHandler())
        } finally {
            TimerCoordinator.detachViewModel(settingToken)
            TimerCoordinator.detachViewModel(executionToken)
        }
    }

    @Test
    fun appContainerNeedSplitting_doesNotTriggerLearningInitOnTimerSession() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        testDb = db

        val container = AppContainer.createForTesting(context, db)
        assertFalse(container.isNeedInitialized(AppContainer.Need.TIMER_SESSION))
        assertFalse(container.isNeedInitialized(AppContainer.Need.LEARNING))

        container.ensure(AppContainer.Need.TIMER_SESSION)
        assertTrue(container.isNeedInitialized(AppContainer.Need.TIMER_SESSION))
        assertFalse(
            "Ensuring TIMER_SESSION must not eagerly initialize LEARNING",
            container.isNeedInitialized(AppContainer.Need.LEARNING)
        )

        container.ensure(AppContainer.Need.LEARNING)
        assertTrue(container.isNeedInitialized(AppContainer.Need.LEARNING))
    }

    @Test
    fun csatSettingsStore_persistsAndBroadcastsUpdates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CsatSettingsStore(context)

        store.setKeepScreenOn(false)
        store.setBellVolume(0.65f)
        store.setEnglishVolume(0.75f)
        store.setTimetableMode("CUSTOM")
        store.setScheduledStart("08:40", true)

        val reloaded = CsatSettingsStore(context).snapshot.value
        assertFalse(reloaded.keepScreenOn)
        assertEquals(0.65f, reloaded.bellVolume, 0.001f)
        assertEquals(0.75f, reloaded.englishVolume, 0.001f)
        assertEquals("CUSTOM", reloaded.timetableMode)
        assertTrue(reloaded.scheduledStartActive)
        assertEquals("08:40", reloaded.scheduledStartHm)
    }

    @Test
    fun dDayCalculator_handlesFutureTodayPastAndInvalidDates() {
        val base = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 10, 14, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val future = DDayCalculator.compute("2026-11-19", todayMillis = base)
        assertEquals(9, future.diffDays)
        assertEquals("D-9", future.badgeText)
        assertEquals("2026.11.19", future.formattedDate)

        val today = DDayCalculator.compute("2026-11-10", todayMillis = base)
        assertEquals(0, today.diffDays)
        assertEquals("D-DAY", today.badgeText)

        val past = DDayCalculator.compute("2026-11-05", todayMillis = base)
        assertEquals(-5, past.diffDays)
        assertEquals("D+5", past.badgeText)

        val invalid = DDayCalculator.compute("invalid-date", todayMillis = base)
        assertEquals(0, invalid.diffDays)
        assertEquals("D-DAY", invalid.badgeText)
    }

    @Test
    fun notificationChannels_registersAllGroupsAndPreservesExistingChannelIdsAndImportances() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NotificationChannels.ensureAll(context)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val groupIds = nm.notificationChannelGroups.map { it.id }.toSet()
        assertTrue(groupIds.contains(NotificationSpec.GROUP_TIMER))
        assertTrue(groupIds.contains(NotificationSpec.GROUP_RESERVATION))
        assertTrue(groupIds.contains(NotificationSpec.GROUP_SCHEDULE))
        assertTrue(groupIds.contains(NotificationSpec.GROUP_STUDY))

        // Preserved existing channels and importances
        val timerCh = nm.getNotificationChannel(TimerWakeLockService.CHANNEL_ID)
        assertNotNull(timerCh)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, timerCh!!.importance)

        val alarmLiveCh = nm.getNotificationChannel(AlarmExecutionService.CHANNEL_ID)
        assertNotNull(alarmLiveCh)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, alarmLiveCh!!.importance)

        val alarmSoundCh = nm.getNotificationChannel(AlarmExecutionService.CHANNEL_ID_SOUND)
        assertNotNull(alarmSoundCh)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, alarmSoundCh!!.importance)

        val alarmNotifCh = nm.getNotificationChannel(AlarmExecutionService.CHANNEL_ID_NOTIFICATION)
        assertNotNull(alarmNotifCh)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, alarmNotifCh!!.importance)

        // New separated channels
        val stopwatchCh = nm.getNotificationChannel(NotificationSpec.CHANNEL_STOPWATCH_LIVE)
        assertNotNull(stopwatchCh)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, stopwatchCh!!.importance)

        val scheduleCh = nm.getNotificationChannel(NotificationSpec.CHANNEL_SCHEDULE_ALERT)
        assertNotNull(scheduleCh)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, scheduleCh!!.importance)

        val ddayCh = nm.getNotificationChannel(NotificationSpec.CHANNEL_DDAY)
        assertNotNull(ddayCh)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, ddayCh!!.importance)

        val studyCh = nm.getNotificationChannel(NotificationSpec.CHANNEL_STUDY_REMINDER)
        assertNotNull(studyCh)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, studyCh!!.importance)
    }
}
