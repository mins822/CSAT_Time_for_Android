package com.example.data.local

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppStorageManagerTest {

    private lateinit var context: Context
    private lateinit var externalTempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppStorageManager.getManagedAudioDir(context).listFiles()?.forEach { it.deleteRecursively() }
        AppStorageManager.getManagedImageDir(context).listFiles()?.forEach { it.deleteRecursively() }
        externalTempDir = File(context.cacheDir, "external_test_sources").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        AppStorageManager.getManagedAudioDir(context).listFiles()?.forEach { it.deleteRecursively() }
        AppStorageManager.getManagedImageDir(context).listFiles()?.forEach { it.deleteRecursively() }
        externalTempDir.deleteRecursively()
    }

    @Test
    fun importAudioToManagedStorage_copiesAndDeduplicatesBySha256() {
        val sampleBytes = ByteArray(4096) { idx -> (idx * 31).toByte() }
        val src1 = File(externalTempDir, "bell_one.mp3").apply { writeBytes(sampleBytes) }
        val src2 = File(externalTempDir, "bell_copy.mp3").apply { writeBytes(sampleBytes) }

        val first = AppStorageManager.importAudioToManagedStorage(
            context = context,
            displayName = "bell_one.mp3",
            uriPath = src1.absolutePath
        )
        assertFalse(first.reusedExisting)
        assertEquals("bell_one.mp3", first.storedPath)
        assertNotNull(first.file)
        assertTrue(first.file!!.exists())
        assertEquals(sampleBytes.size.toLong(), first.byteSize)

        // 동일한 바이너리 내용을 다른 파일명으로 추가하면 SHA-256 중복 감지로 기존 파일 재사용
        val second = AppStorageManager.importAudioToManagedStorage(
            context = context,
            displayName = "bell_copy.mp3",
            uriPath = src2.absolutePath
        )
        assertTrue(second.reusedExisting)
        assertEquals("bell_one.mp3", second.storedPath)
        val managedFiles = AppStorageManager.getManagedAudioDir(context).listFiles()?.filter { it.isFile }.orEmpty()
        assertEquals(1, managedFiles.size)
    }

    @Test
    fun deleteManagedAudioIfUnreferenced_deletesImmediatelyAndProtectsSharedAndExternal() {
        val audioDir = AppStorageManager.getManagedAudioDir(context)
        val managedAudio = File(audioDir, "user_alarm.mp3").apply {
            writeBytes(ByteArray(2048) { 7 })
        }

        // 1) 다른 CustomSound가 file:// URI 형식으로 같은 파일을 참조 중이면 보존
        val sharedResult = AppStorageManager.deleteManagedAudioIfUnreferenced(
            context = context,
            targetUriPath = "user_alarm.mp3",
            remainingCustomSoundPaths = listOf(Uri.fromFile(managedAudio).toString())
        )
        assertFalse(sharedResult.deletedPhysicalFile)
        assertTrue(sharedResult.keptBecauseShared)
        assertTrue(managedAudio.exists())

        // 2) 남은 참조가 없으면 물리 파일 즉시 삭제
        val deleteResult = AppStorageManager.deleteManagedAudioIfUnreferenced(
            context = context,
            targetUriPath = "user_alarm.mp3",
            remainingCustomSoundPaths = emptyList()
        )
        assertTrue(deleteResult.deletedPhysicalFile)
        assertEquals(2048L, deleteResult.freedBytes)
        assertFalse(deleteResult.keptBecauseShared)
        assertFalse(managedAudio.exists())

        // 3) 디렉터리 탈출(../) 및 외부 파일은 절대 삭제하지 않음
        val outsideFile = File(externalTempDir, "do_not_delete.mp3").apply {
            writeBytes(ByteArray(512) { 3 })
        }
        val outsideResult = AppStorageManager.deleteManagedAudioIfUnreferenced(
            context = context,
            targetUriPath = outsideFile.absolutePath,
            remainingCustomSoundPaths = emptyList()
        )
        assertFalse(outsideResult.deletedPhysicalFile)
        assertTrue(outsideFile.exists())

        val traversalResult = AppStorageManager.deleteManagedAudioIfUnreferenced(
            context = context,
            targetUriPath = "../do_not_delete.mp3",
            remainingCustomSoundPaths = emptyList()
        )
        assertFalse(traversalResult.deletedPhysicalFile)

        // 4) 내장/에셋 음원은 삭제 시도하지 않음
        val builtinResult = AppStorageManager.deleteManagedAudioIfUnreferenced(
            context = context,
            targetUriPath = "builtin_chime",
            remainingCustomSoundPaths = emptyList()
        )
        assertFalse(builtinResult.deletedPhysicalFile)
    }

    @Test
    fun deleteManagedImageIfUnreferenced_deletesOnlyWhenUnreferenced() {
        val imageDir = AppStorageManager.getManagedImageDir(context)
        val cardImage = File(imageDir, "card_bg_1.jpg").apply {
            writeBytes(ByteArray(1500) { 9 })
        }

        val shared = AppStorageManager.deleteManagedImageIfUnreferenced(
            context = context,
            targetImageUri = cardImage.absolutePath,
            remainingImageUris = listOf("card_bg_1.jpg")
        )
        assertFalse(shared.deletedPhysicalFile)
        assertTrue(shared.keptBecauseShared)
        assertTrue(cardImage.exists())

        val deleted = AppStorageManager.deleteManagedImageIfUnreferenced(
            context = context,
            targetImageUri = cardImage.absolutePath,
            remainingImageUris = emptyList()
        )
        assertTrue(deleted.deletedPhysicalFile)
        assertEquals(1500L, deleted.freedBytes)
        assertFalse(cardImage.exists())
    }

    @Test
    fun inspectAndCleanupOrphanedFiles_removesOnlyUnreferencedManagedFiles() {
        val audioDir = AppStorageManager.getManagedAudioDir(context)
        val imageDir = AppStorageManager.getManagedImageDir(context)

        val keptAudio = File(audioDir, "kept.mp3").apply { writeBytes(ByteArray(1000) { 1 }) }
        val orphanAudio = File(audioDir, "orphan.mp3").apply { writeBytes(ByteArray(2500) { 2 }) }
        val tempAudio = File(audioDir, ".import_999.tmp_import").apply { writeBytes(ByteArray(500) { 3 }) }
        val keptImage = File(imageDir, "kept.jpg").apply { writeBytes(ByteArray(800) { 4 }) }
        val orphanImage = File(imageDir, "orphan.jpg").apply { writeBytes(ByteArray(1200) { 5 }) }

        val snapshotBefore = AppStorageManager.inspectManagedStorage(
            context = context,
            referencedAudioPaths = listOf(keptAudio.name),
            referencedImagePaths = listOf(keptImage.absolutePath)
        )
        assertEquals(1, snapshotBefore.audioFileCount)
        assertEquals(1000L, snapshotBefore.audioBytes)
        assertEquals(1, snapshotBefore.imageFileCount)
        assertEquals(800L, snapshotBefore.imageBytes)
        assertEquals(3, snapshotBefore.orphanedFileCount)
        assertEquals(4200L, snapshotBefore.orphanedBytes)

        val cleanup = AppStorageManager.cleanupOrphanedFiles(
            context = context,
            referencedAudioPaths = listOf(keptAudio.name),
            referencedImagePaths = listOf(keptImage.absolutePath),
            minAgeMs = 0L
        )
        assertEquals(3, cleanup.deletedFileCount)
        assertEquals(4200L, cleanup.freedBytes)
        assertTrue(keptAudio.exists())
        assertTrue(keptImage.exists())
        assertFalse(orphanAudio.exists())
        assertFalse(tempAudio.exists())
        assertFalse(orphanImage.exists())
    }
}
