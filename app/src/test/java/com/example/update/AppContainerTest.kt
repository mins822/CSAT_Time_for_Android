package com.example.update

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppContainer
import com.example.data.local.AppDatabase
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialType
import com.example.data.repository.ScheduleDraft
import com.example.data.repository.ScheduleDraftRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 공용 AppContainer 싱글턴 파사드, AppSettingsRepository 실시간 전파 및 ScheduleDraftRepository 영속 초안 검증.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppContainerTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("learning_migration_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("learning_migration_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun container_exposesSingletonRepositoriesAndSharedRuntime() = runBlocking {
        val container = AppContainer.createForTesting(
            context = context,
            db = db,
            ioDispatcher = Dispatchers.Unconfined
        )

        assertSame(container.soundRepository, container.soundRepository)
        assertSame(container.appSettingsRepository, container.appSettingsRepository)
        assertSame(container.scheduleDraftRepository, container.scheduleDraftRepository)
        assertSame(container.timerRuntimeController, container.timerRuntimeController)
        assertSame(container.progressRepository, container.progressRepository)
        assertSame(container.subjectRepository, container.subjectRepository)

        container.initializeBlockingForWork()
        container.progressRepository.registerMaterial(
            LearningMaterialItem(
                id = "mat_shared_1",
                materialType = MaterialType.BOOK,
                title = "공용 컨테이너 교재",
                totalCount = 10
            )
        )
        container.progressRepository.awaitPendingWrites()
        assertEquals(1, container.database.subjectManagementDao().getAllLearningMaterialsOnce().size)
    }

    @Test
    fun appSettingsAndScheduleDraftRepositories_shareAndExpireStateCorrectly() {
        val container = AppContainer.createForTesting(
            context = context,
            db = db,
            ioDispatcher = Dispatchers.Unconfined
        )
        val settingsRepo = container.appSettingsRepository
        settingsRepo.setThemeMode(2)
        settingsRepo.setRememberGroupTimeoutMinutes(15)
        assertEquals(2, settingsRepo.themeMode.value)
        assertEquals(15, settingsRepo.rememberGroupTimeoutMinutes.value)

        val draftRepo1 = container.scheduleDraftRepository
        val savedAt = 1_765_411_200_000L
        draftRepo1.saveDraft(
            ScheduleDraft(
                groupId = 7L,
                hour = 9,
                minute = 30,
                soundTitle = "Custom Bell",
                savedAtMs = savedAt
            )
        )

        // 다른 Activity에서 동일 SharedPreferences 기반 새 인스턴스로 조회해도 복구됨
        val draftRepo2 = ScheduleDraftRepository(settingsRepo)
        val activeWithinTimeout = draftRepo2.getActiveDraft(
            timeoutMinutes = 15,
            nowMs = savedAt + 5 * 60_000L
        )
        assertNotNull(activeWithinTimeout)
        assertEquals(7L, activeWithinTimeout!!.groupId)
        assertEquals(9, activeWithinTimeout.hour)
        assertEquals(30, activeWithinTimeout.minute)

        // 타임아웃 경과 시 만료되어 null 반환
        val expired = draftRepo2.getActiveDraft(
            timeoutMinutes = 15,
            nowMs = savedAt + 20 * 60_000L
        )
        assertNull(expired)
    }
}
