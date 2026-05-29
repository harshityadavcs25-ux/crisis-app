package app.crisis.feature.downloads

import org.junit.Assert.assertTrue
import org.junit.Test

class ModelStatusTest {

    @Test fun missingIsSingleton() {
        val a = ModelStatus.Missing
        val b = ModelStatus.Missing
        assertTrue(a === b)
    }

    @Test fun downloadingHoldsBytes() {
        val s = ModelStatus.Downloading(bytesDownloaded = 500L, bytesTotal = 1_000L)
        assertTrue(s.bytesDownloaded == 500L)
        assertTrue(s.bytesTotal == 1_000L)
    }

    @Test fun downloadingAllowsUnknownTotal() {
        val s = ModelStatus.Downloading(bytesDownloaded = 0L, bytesTotal = -1L)
        assertTrue(s.bytesTotal < 0L)
    }

    @Test fun readyHoldsSize() {
        val s = ModelStatus.Ready(1234L)
        assertTrue(s.sizeBytes == 1234L)
    }
}
