package com.example.ui

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.mins822.csattime.allservices.AllServicesActivity
import com.mins822.csattime.bell.BellActivity
import com.mins822.csattime.bellmanagement.BellManagementActivity
import com.mins822.csattime.bellsound.BellSoundManagementActivity
import com.mins822.csattime.classschedule.ClassScheduleActivity
import com.mins822.csattime.dday.DdayActivity
import com.mins822.csattime.examhall.ExamHallModeActivity
import com.mins822.csattime.examschedule.ExamScheduleActivity
import com.mins822.csattime.examtimetable.ExamTimetableActivity
import com.mins822.csattime.group.GroupManagementActivity
import com.mins822.csattime.navigation.NavigationActivity
import com.mins822.csattime.personalschedule.PersonalScheduleActivity
import com.mins822.csattime.progress.ProgressManagementActivity
import com.mins822.csattime.reservation.ReservationActivity
import com.mins822.csattime.schedulenotification.ScheduleNotificationActivity
import com.mins822.csattime.search.SearchActivity
import com.mins822.csattime.sound.SoundLibraryActivity
import com.mins822.csattime.stopwatch.StopwatchActivity
import com.mins822.csattime.studyapps.StudyAppsActivity
import com.mins822.csattime.studyplan.StudyPlanActivity
import com.mins822.csattime.studyrecord.StudyRecordActivity
import com.mins822.csattime.subject.SubjectManagementActivity

/**
 * 위젯·바로가기·알림 등 모든 외부 진입점이 공유하는 동결 진입점 계약(Entry Contract).
 *
 * - 클래스 이름은 위젯/바로가기 PendingIntent에 저장되므로 출시 후 변경 시 `<activity-alias>`로 호환성을 유지합니다.
 * - 모든 외부 진입은 `MainActivity`를 거치지 않고 대상 기능 Activity로 직접 이동합니다.
 */
enum class FeatureEntry(val target: Class<out Activity>) {
    // 기본 기능 (2)
    BELL(BellActivity::class.java),
    STOPWATCH(StopwatchActivity::class.java),

    // 공통 화면 (3)
    ALL_SERVICES(AllServicesActivity::class.java),
    SEARCH(SearchActivity::class.java),
    NAVIGATION(NavigationActivity::class.java),

    // 시험 운영 (4)
    BELL_MANAGEMENT(BellManagementActivity::class.java),
    EXAM_HALL_MODE(ExamHallModeActivity::class.java),
    BELL_SOUND_MANAGEMENT(BellSoundManagementActivity::class.java),
    EXAM_TIMETABLE(ExamTimetableActivity::class.java),

    // 학습 관리 (4)
    STUDY_PLAN(StudyPlanActivity::class.java),
    STUDY_RECORD(StudyRecordActivity::class.java),
    PROGRESS_MANAGEMENT(ProgressManagementActivity::class.java),
    SUBJECT_MANAGEMENT(SubjectManagementActivity::class.java),
    STUDY_APPS(StudyAppsActivity::class.java),

    // 일정 관리 (5)
    EXAM_SCHEDULE(ExamScheduleActivity::class.java),
    CLASS_SCHEDULE(ClassScheduleActivity::class.java),
    PERSONAL_SCHEDULE(PersonalScheduleActivity::class.java),
    DDAY(DdayActivity::class.java),
    SCHEDULE_NOTIFICATION(ScheduleNotificationActivity::class.java),

    // 보조 실행 진입점 (3)
    RESERVATION(ReservationActivity::class.java),
    GROUP_MANAGEMENT(GroupManagementActivity::class.java),
    SOUND_LIBRARY(SoundLibraryActivity::class.java)
}

/**
 * [FeatureEntry] 기반 Intent 및 PendingIntent 생성기.
 *
 * - `id`가 주어지면 고유 `csattime://<entry>/<id>` Data URI를 설정하여
 *   동일 화면을 여는 여러 위젯·알림의 PendingIntent가 서로 덮어쓰이지 않도록 보장합니다.
 */
object EntryIntents {
    const val EXTRA_ENTRY_ID = "extra_entry_id"
    const val SCHEME = "csattime"

    fun buildDataUri(entry: FeatureEntry, id: Long): Uri =
        Uri.parse("$SCHEME://${entry.name.lowercase()}/$id")

    fun intent(
        context: Context,
        entry: FeatureEntry,
        id: Long? = null,
        extras: Bundle? = null,
        flags: Int = Intent.FLAG_ACTIVITY_SINGLE_TOP
    ): Intent = Intent(context, entry.target).apply {
        addFlags(flags)
        if (id != null) {
            data = buildDataUri(entry, id)
            putExtra(EXTRA_ENTRY_ID, id)
        }
        if (extras != null) {
            putExtras(extras)
        }
    }

    fun pending(
        context: Context,
        entry: FeatureEntry,
        id: Long? = null,
        requestCode: Int = computeRequestCode(entry, id),
        extras: Bundle? = null,
        intentFlags: Int = Intent.FLAG_ACTIVITY_SINGLE_TOP
    ): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        intent(context, entry, id, extras, intentFlags),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun computeRequestCode(entry: FeatureEntry, id: Long?): Int {
        val base = 50_000 + entry.ordinal * 1_000
        return if (id != null) base + (id.hashCode() and 0x3FF) else base
    }
}
