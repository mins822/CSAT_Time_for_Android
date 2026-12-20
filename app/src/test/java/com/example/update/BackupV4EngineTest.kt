package com.example.update

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupExporter
import com.example.data.backup.BackupFormatConstants
import com.example.data.backup.BackupIntegrityStatus
import com.example.data.backup.BackupOperationStatus
import com.example.data.backup.BackupRegistry
import com.example.data.backup.BackupRestorer
import com.example.data.backup.BackupZip
import com.example.data.backup.JsonDataCodec
import com.example.data.backup.RestoreMode
import com.example.data.backup.RestoreOptions
import com.example.data.backup.domains.AppSettingsDomain
import com.example.data.backup.domains.PlannerDayDomain
import com.example.data.backup.domains.ReservationGroupsDomain
import com.example.data.backup.domains.ReservationsDomain
import com.example.data.backup.domains.SoundLibraryDomain
import com.example.data.backup.domains.TimerSettingsDomain
import com.example.data.local.AppDatabase
import com.example.data.local.AppStorageManager
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.data.model.planner.DailyPlanEntity
import com.example.data.model.subject.StudyAppEntity
import com.example.data.repository.AppSettingsRepository
import com.example.ui.screens.timer.CsatTimerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupV4EngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        // SharedPreferences 초기화
        context.getSharedPreferences(AppSettingsRepository.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(CsatTimerViewModel.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        AppStorageManager.getManagedAudioDir(context).listFiles()?.forEach { it.delete() }
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun isUserAdded_excludesBuiltInAssetResourceAndSystemPaths() {
        assertFalse(SoundLibraryDomain.isUserAdded(CustomSound(name = "Chime", uriPath = "builtin_chime", isBuiltIn = true)))
        assertFalse(SoundLibraryDomain.isUserAdded(CustomSound(name = "Fake", uriPath = "builtin_bell", isBuiltIn = false)))
        assertFalse(SoundLibraryDomain.isUserAdded(CustomSound(name = "Asset", uriPath = "asset:///bell.mp3", isBuiltIn = false)))
        assertFalse(SoundLibraryDomain.isUserAdded(CustomSound(name = "Res", uriPath = "android.resource://pkg/raw/bell", isBuiltIn = false)))
        assertFalse(SoundLibraryDomain.isUserAdded(CustomSound(name = "Sys", uriPath = "/system/media/audio/alarms/Alarm.ogg", isBuiltIn = false)))
        assertTrue(SoundLibraryDomain.isUserAdded(CustomSound(name = "My Bell", uriPath = "my_bell.mp3", isBuiltIn = false)))
    }

    @Test
    fun exportV4_createsCleanEnvelopeStructure_excludesBuiltInsImagesAndPaymentKeys_andIsReadOnly() = runBlocking {
        val audioDir = AppStorageManager.getManagedAudioDir(context)
        val audioFile = File(audioDir, "custom_ring.mp3").apply { writeBytes("AUDIO_BYTES_123".toByteArray()) }

        // 내장 음원 + 사용자 음원 + 이미지 URI가 있는 그룹/예약 + 일일 플래너 + 학습 앱
        db.soundDao().insertCustomSound(CustomSound(name = "기본 차임", uriPath = "builtin_chime", isBuiltIn = true))
        val userSoundId = db.soundDao().insertCustomSound(
            CustomSound(name = "내 커스텀 벨", uriPath = audioFile.absolutePath, isBuiltIn = false)
        )
        val groupId = db.soundDao().insertGroup(
            SoundGroup(name = "아침 루틴", imageUri = "file:///old/group.png")
        )
        db.soundDao().insertSchedule(
            SoundSchedule(
                groupId = groupId,
                title = "국어 예비령",
                hour = 8,
                minute = 25,
                soundUri = audioFile.absolutePath,
                soundTitle = "내 커스텀 벨",
                imageUri = "file:///old/schedule.png",
                reservationType = "BELL"
            )
        )
        db.dailyPlanDao().insert(
            DailyPlanEntity(
                year = 2026,
                month = 11,
                day = 19,
                planIndex = 0,
                tasksJson = """[{"i":"t1","c":"국어","t":"기출","lmids":["m1"],"lsid":"s1"}]""",
                timeBlocksJson = """[{"id":"b1","chipKey":"k1","startSlot":20,"endSlot":26}]"""
            )
        )
        db.subjectManagementDao().upsertStudyApp(
            StudyAppEntity(packageName = "com.example.study", labelSnapshot = "공부앱", sortOrder = 0, registeredAt = 100L)
        )

        context.getSharedPreferences(AppSettingsRepository.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(AppSettingsRepository.KEY_THEME_MODE, 2)
            .putFloat(AppSettingsRepository.KEY_DEFAULT_VOLUME, 0.75f)
            .putBoolean("google_play_premium_entitled", true)
            .putString("google_play_premium_purchase_token", "SECRET_TOKEN")
            .putInt("active_tab_index", 4)
            .commit()

        val zipFile = tempFolder.newFile("export_v4.zip")
        val exportResult = BackupExporter.exportToFile(context, db, zipFile)
        assertEquals(BackupOperationStatus.SUCCESS, exportResult.status)

        // 내보내기 전후 DB 원본 경로가 절대 수정되지 않았는지 확인 (P-7)
        val afterSound = db.soundDao().getAllCustomSoundsSync().first { it.id == userSoundId }
        assertEquals(audioFile.absolutePath, afterSound.uriPath)

        // ZIP 구조 검증 (no csv, README, snapshot/app.db, no built-in, no secret keys, imageUri == null)
        ZipFile(zipFile).use { zf ->
            val names = zf.entries().toList().map { it.name }.toSet()
            assertTrue(BackupFormatConstants.MANIFEST_ENTRY in names)
            assertFalse(names.any { it.startsWith("csv/") || it.startsWith("snapshot/") || it == "README.txt" })
            assertTrue(names.any { it == "files/audio/custom_ring.mp3" })
            assertTrue(names.any { it == "domains/planner_day.json" })
            assertTrue(names.any { it == "domains/study_apps.json" })

            val manifest = JsonDataCodec.decodeManifest(zf.getInputStream(zf.getEntry("manifest.json")).readBytes())
            assertNotNull(manifest)
            assertEquals(4, manifest!!.backupFormatVersion)
            assertEquals(23, manifest.roomDbVersion)

            val soundsText = zf.getInputStream(zf.getEntry("domains/sound_library.json")).readBytes().toString(Charsets.UTF_8)
            assertFalse("BOM must not exist", soundsText.startsWith("\uFEFF"))
            assertFalse("Built-in sound must be excluded", soundsText.contains("builtin_chime"))
            assertTrue(soundsText.contains("내 커스텀 벨"))

            val groupsText = zf.getInputStream(zf.getEntry("domains/reservation_groups.json")).readBytes().toString(Charsets.UTF_8)
            assertFalse(groupsText.contains("group.png"))
            assertTrue(groupsText.contains("\"imageUri\": null"))

            val settingsText = zf.getInputStream(zf.getEntry("domains/app_settings.json")).readBytes().toString(Charsets.UTF_8)
            assertFalse(settingsText.contains("google_play_premium"))
            assertFalse(settingsText.contains("SECRET_TOKEN"))
            assertFalse(settingsText.contains("active_tab_index"))
            assertTrue(settingsText.contains("\"themeMode\""))
            assertTrue(settingsText.contains("\"type\": \"float\""))

            val dayText = zf.getInputStream(zf.getEntry("domains/planner_day.json")).readBytes().toString(Charsets.UTF_8)
            assertTrue(dayText.contains("timeBlocksJson"))
            assertTrue(dayText.contains("lmids"))
            assertTrue(dayText.contains("lsid"))
        }
    }

    @Test
    fun replaceAndMergeRestore_preserveBuiltIns_remapGroupIds_reuseAudioByHash_andRestoreDailyPlans() = runBlocking {
        val audioDir = AppStorageManager.getManagedAudioDir(context)
        val audioFile = File(audioDir, "bell_shared.mp3").apply { writeBytes("SHARED_AUDIO_PAYLOAD".toByteArray()) }
        db.soundDao().insertCustomSound(CustomSound(name = "내 벨", uriPath = audioFile.name, isBuiltIn = false))
        val grpId = db.soundDao().insertGroup(SoundGroup(name = "실전 그룹", colorHex = "#FF0000"))
        db.soundDao().insertSchedule(
            SoundSchedule(groupId = grpId, title = "수학 본령", hour = 10, minute = 30, soundUri = audioFile.name, soundTitle = "내 벨")
        )
        db.dailyPlanDao().insert(
            DailyPlanEntity(year = 2026, month = 11, day = 19, planIndex = 0, memo = "화이팅", tasksJson = "[]", timeBlocksJson = "[]")
        )

        val zipFile = tempFolder.newFile("roundtrip.zip")
        val exp = BackupExporter.exportToFile(context, db, zipFile)
        assertTrue(exp.isSuccess)

        // REPLACE 복원: 내장 음원 보존 확인
        db.soundDao().insertCustomSound(CustomSound(name = "기본 차임", uriPath = "builtin_chime", isBuiltIn = true))
        val replaceRes = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = zipFile,
            selectedDomains = setOf(SoundLibraryDomain.ID, ReservationGroupsDomain.ID, ReservationsDomain.ID, PlannerDayDomain.ID),
            options = RestoreOptions(mode = RestoreMode.REPLACE),
            skipSafetyBackup = true
        )
        assertTrue(replaceRes.isSuccess)
        val afterReplaceSounds = db.soundDao().getAllCustomSoundsSync()
        assertTrue("Built-in sound must survive REPLACE restore", afterReplaceSounds.any { it.uriPath == "builtin_chime" })
        assertEquals(1, db.dailyPlanDao().getAllOnce().size)
        assertEquals("화이팅", db.dailyPlanDao().getAllOnce().first().memo)

        // MERGE 복원: 같은 해시의 음원 재사용, 그룹 oldId -> newId 매핑 확인
        val mergeRes = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = zipFile,
            selectedDomains = setOf(SoundLibraryDomain.ID, ReservationGroupsDomain.ID, ReservationsDomain.ID),
            options = RestoreOptions(mode = RestoreMode.MERGE),
            skipSafetyBackup = true
        )
        assertTrue(mergeRes.isSuccess)
        val userSoundsAfterMerge = db.soundDao().getAllCustomSoundsSync().filter(SoundLibraryDomain::isUserAdded)
        assertEquals("Same audio hash must be reused in MERGE", 1, userSoundsAfterMerge.size)
        val groupsAfterMerge = db.soundDao().getAllGroupsSync()
        assertEquals(2, groupsAfterMerge.size)
        val schedulesAfterMerge = db.soundDao().getAllSchedulesSync()
        assertEquals(2, schedulesAfterMerge.size)
        val groupIds = groupsAfterMerge.map { it.id }.toSet()
        assertTrue(schedulesAfterMerge.all { it.groupId in groupIds })
    }

    @Test
    fun missingAudioExport_addsWarning_andMissingSoundOnRestore_fallsBackToDefault() = runBlocking {
        db.soundDao().insertCustomSound(
            CustomSound(name = "사라진 음원", uriPath = "/does/not/exist/ghost.mp3", isBuiltIn = false)
        )
        db.soundDao().insertSchedule(
            SoundSchedule(title = "유령 알람", hour = 7, minute = 0, soundUri = "ghost.mp3", soundTitle = "사라진 음원")
        )

        val zipFile = tempFolder.newFile("missing_audio.zip")
        val exp = BackupExporter.exportToFile(
            context = context,
            db = db,
            outputFile = zipFile,
            selectedDomains = setOf(SoundLibraryDomain.ID, ReservationsDomain.ID)
        )
        assertEquals(BackupOperationStatus.SUCCESS_WITH_WARNINGS, exp.status)
        assertTrue(exp.warnings.any { it.code == "AUDIO_FILE_MISSING" })

        val res = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = zipFile,
            selectedDomains = setOf(ReservationsDomain.ID),
            options = RestoreOptions(mode = RestoreMode.REPLACE, skipBrokenRefs = true),
            skipSafetyBackup = true
        )
        assertEquals(BackupOperationStatus.SUCCESS_WITH_WARNINGS, res.status)
        val sched = db.soundDao().getAllSchedulesSync().first()
        assertEquals(ReservationsDomain.DEFAULT_SOUND_URI, sched.soundUri)
        assertEquals(ReservationsDomain.DEFAULT_SOUND_TITLE, sched.soundTitle)
    }

    @Test
    fun newerBackupFormatVersion_isRejectedOnPeekAndRestore() = runBlocking {
        val futureZip = tempFolder.newFile("future_v99.zip")
        ZipOutputStream(FileOutputStream(futureZip)).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(
                """{"format":"csat-time.backup","backupFormatVersion":99,"domains":{},"files":{}}""".toByteArray()
            )
            zos.closeEntry()
        }

        val preview = BackupRestorer.peekFile(futureZip)
        assertTrue(preview.formatTooNew)
        assertEquals(BackupIntegrityStatus.CORRUPTED, preview.integrityStatus)

        val res = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = futureZip,
            selectedDomains = BackupRegistry.allIds,
            skipSafetyBackup = true
        )
        assertEquals(BackupOperationStatus.FAILED, res.status)
    }

    @Test
    fun unknownDomain_isMarkedInPreviewAndSkippedGracefully() = runBlocking {
        val zipFile = tempFolder.newFile("with_unknown_domain.zip")
        val dayBytes = JsonDataCodec.encodeEnvelopeBytes(
            domainId = PlannerDayDomain.ID,
            schemaVersion = 1,
            exportedAt = "2026-12-20T12:00:00+09:00",
            count = 1,
            data = JsonDataCodec.parseText("""[{"year":2026,"month":12,"day":20,"planIndex":0,"memo":"유지됨"}]""")
        )
        val futureDomainBytes = JsonDataCodec.encodeEnvelopeBytes(
            domainId = "future_widget",
            schemaVersion = 1,
            exportedAt = "2026-12-20T12:00:00+09:00",
            count = 1,
            data = JsonDataCodec.parseText("""[{"hello":"world"}]""")
        )
        val manifestJson = """
            {
              "format": "csat-time.backup",
              "backupFormatVersion": 4,
              "domains": {
                "planner_day": {"schema":1,"count":1,"file":"domains/planner_day.json","sha256":"${BackupZip.sha256OfBytes(dayBytes)}","sizeBytes":${dayBytes.size}},
                "future_widget": {"schema":1,"count":1,"file":"domains/future_widget.json","sha256":"${BackupZip.sha256OfBytes(futureDomainBytes)}","sizeBytes":${futureDomainBytes.size}}
              },
              "files": {}
            }
        """.trimIndent()
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            BackupZip.writeHashedEntry(zos, "domains/planner_day.json", dayBytes)
            BackupZip.writeHashedEntry(zos, "domains/future_widget.json", futureDomainBytes)
            BackupZip.writeHashedEntry(zos, "manifest.json", manifestJson.toByteArray())
        }

        val preview = BackupRestorer.peekFile(zipFile)
        assertEquals(BackupIntegrityStatus.VERIFIED, preview.integrityStatus)
        assertEquals(listOf("future_widget"), preview.unknownDomains)

        val res = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = zipFile,
            selectedDomains = setOf(PlannerDayDomain.ID, "future_widget"),
            skipSafetyBackup = true
        )
        assertTrue(res.isSuccess)
        assertTrue(res.warnings.any { it.code == "UNKNOWN_DOMAIN" })
        assertEquals("유지됨", db.dailyPlanDao().getAllOnce().firstOrNull()?.memo)
    }

    @Test
    fun legacyV3Archive_isReadableViaAdapter_andDropsBuiltInsCsvAndImages() = runBlocking {
        val legacyZip = tempFolder.newFile("legacy_v3.zip")
        ZipOutputStream(FileOutputStream(legacyZip)).use { zos ->
            zos.putNextEntry(ZipEntry("alarms_backup.json"))
            zos.write(
                """
                {
                  "version": 4,
                  "groups": [{"id": 1, "name": "레거시 그룹", "imageUri": "file:///drop_me.png"}],
                  "schedules": [{"id": 2, "groupId": 1, "title": "레거시 알람", "hour": 9, "minute": 0, "soundUri": "builtin_chime", "imageUri": "file:///drop2.png"}],
                  "customSounds": [
                    {"id": 10, "name": "내장", "uriPath": "builtin_chime", "isBuiltIn": true},
                    {"id": 11, "name": "커스텀", "uriPath": "legacy_custom.mp3", "isBuiltIn": false}
                  ]
                }
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("settings_backup.json"))
            zos.write(
                """
                {
                  "settings": {"themeMode": 1, "defaultVolume": 0.6, "google_play_premium_entitled": true},
                  "csatTimerSettings": {"themePref": "dark", "bellVolume": 0.9}
                }
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("legacy_custom.mp3"))
            zos.write("LEGACY_AUDIO".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("csv/subjects.csv"))
            zos.write("id,name".toByteArray())
            zos.closeEntry()
        }

        val preview = BackupRestorer.peekFile(legacyZip)
        assertTrue(preview.isLegacy)
        assertEquals(1, preview.domainSummaries[SoundLibraryDomain.ID]?.itemCount)
        assertEquals(1, preview.domainSummaries[ReservationGroupsDomain.ID]?.itemCount)
        assertEquals(1, preview.domainSummaries[ReservationsDomain.ID]?.itemCount)

        val res = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = legacyZip,
            selectedDomains = setOf(
                SoundLibraryDomain.ID,
                ReservationGroupsDomain.ID,
                ReservationsDomain.ID,
                AppSettingsDomain.ID,
                TimerSettingsDomain.ID
            ),
            options = RestoreOptions(mode = RestoreMode.REPLACE),
            skipSafetyBackup = true
        )
        assertTrue(res.isSuccess)
        assertNull(db.soundDao().getAllGroupsSync().first().imageUri)
        assertNull(db.soundDao().getAllSchedulesSync().first().imageUri)
        assertEquals(1, db.soundDao().getAllCustomSoundsSync().filter(SoundLibraryDomain::isUserAdded).size)
        val appPrefs = context.getSharedPreferences(AppSettingsRepository.PREFS_NAME, Context.MODE_PRIVATE)
        assertEquals(1, appPrefs.getInt(AppSettingsRepository.KEY_THEME_MODE, -1))
        assertEquals(0.6f, appPrefs.getFloat(AppSettingsRepository.KEY_DEFAULT_VOLUME, -1f), 0.001f)
        assertFalse(appPrefs.contains("google_play_premium_entitled"))
        val timerPrefs = context.getSharedPreferences(CsatTimerViewModel.PREFS_NAME, Context.MODE_PRIVATE)
        assertEquals("dark", timerPrefs.getString("themePref", null))
        assertEquals(0.9f, timerPrefs.getFloat("bellVolume", -1f), 0.001f)
    }
}
