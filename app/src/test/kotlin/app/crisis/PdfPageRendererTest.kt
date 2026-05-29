package app.crisis

import app.crisis.feature.chat.PdfPageRenderer
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfPageRendererTest {

    @Test
    fun `clampPageCount respects MAX_PDF_PAGES`() {
        assertEquals(5, PdfPageRenderer.clampPageCount(10))
    }

    @Test
    fun `clampPageCount returns actual count when below max`() {
        assertEquals(3, PdfPageRenderer.clampPageCount(3))
    }

    @Test
    fun `clampPageCount returns 0 for 0`() {
        assertEquals(0, PdfPageRenderer.clampPageCount(0))
    }

    @Test
    fun `generatePageFilename has correct format`() {
        val name = PdfPageRenderer.generatePageFilename("report", 2)
        assertEquals("report_page_2.jpg", name)
    }
}
