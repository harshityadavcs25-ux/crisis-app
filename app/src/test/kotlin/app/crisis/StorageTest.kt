package app.crisis.data

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageTest {

    @Test fun humanSize_zeroBytes() = assertEquals("0 B", Storage.humanSize(0))

    @Test fun humanSize_underKB() = assertEquals("768 B", Storage.humanSize(768))

    @Test fun humanSize_KB() = assertEquals("1.5 KB", Storage.humanSize(1536))

    @Test fun humanSize_MB() = assertEquals("1.5 MB", Storage.humanSize(1_572_864))

    @Test fun humanSize_GB() = assertEquals("1.5 GB", Storage.humanSize(1_610_612_736))

    @Test fun humanSize_negative() = assertEquals("?", Storage.humanSize(-1))
}
