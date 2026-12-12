package com.example.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayUpdateUiStateTest {

    @Test
    fun downloadProgress_computesClampedFractionOnlyWhileDownloadingWithValidTotal() {
        val idle = PlayUpdateUiState(
            status = PlayUpdateStatus.IDLE,
            bytesDownloaded = 50L,
            totalBytesToDownload = 100L
        )
        assertNull(idle.downloadProgress)

        val zeroTotal = PlayUpdateUiState(
            status = PlayUpdateStatus.DOWNLOADING,
            bytesDownloaded = 50L,
            totalBytesToDownload = 0L
        )
        assertNull(zeroTotal.downloadProgress)

        val half = PlayUpdateUiState(
            status = PlayUpdateStatus.DOWNLOADING,
            bytesDownloaded = 512L,
            totalBytesToDownload = 1024L
        )
        assertEquals(0.5f, half.downloadProgress!!, 0.0001f)

        val overClamped = PlayUpdateUiState(
            status = PlayUpdateStatus.DOWNLOADING,
            bytesDownloaded = 2000L,
            totalBytesToDownload = 1000L
        )
        assertEquals(1.0f, overClamped.downloadProgress!!, 0.0001f)
    }

    @Test
    fun isBusy_reflectsActiveUpdateCheckDownloadAndInstallStates() {
        assertFalse(PlayUpdateUiState(status = PlayUpdateStatus.IDLE).isBusy)
        assertFalse(PlayUpdateUiState(status = PlayUpdateStatus.UP_TO_DATE).isBusy)
        assertFalse(PlayUpdateUiState(status = PlayUpdateStatus.UPDATE_AVAILABLE).isBusy)
        assertFalse(PlayUpdateUiState(status = PlayUpdateStatus.DOWNLOADED).isBusy)
        assertFalse(PlayUpdateUiState(status = PlayUpdateStatus.UNAVAILABLE).isBusy)
        assertFalse(PlayUpdateUiState(status = PlayUpdateStatus.ERROR).isBusy)

        assertTrue(PlayUpdateUiState(status = PlayUpdateStatus.CHECKING).isBusy)
        assertTrue(PlayUpdateUiState(status = PlayUpdateStatus.DOWNLOADING).isBusy)
        assertTrue(PlayUpdateUiState(status = PlayUpdateStatus.INSTALLING).isBusy)
    }
}
