package app.crisis.feature.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream

object PdfPageRenderer {

    fun clampPageCount(actual: Int): Int = actual.coerceAtMost(AttachmentUtils.MAX_PDF_PAGES)

    fun generatePageFilename(baseName: String, pageIndex: Int): String =
        "${baseName}_page_$pageIndex.jpg"

    fun renderPages(context: Context, pdfFile: File): List<String> {
        val dir = File(context.cacheDir, AttachmentUtils.ATTACHMENTS_DIR)
        dir.mkdirs()
        val baseName = pdfFile.nameWithoutExtension
        val paths = mutableListOf<String>()

        val fd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            val renderer = PdfRenderer(fd)
            try {
                val pageCount = clampPageCount(renderer.pageCount)
                for (i in 0 until pageCount) {
                    val page = renderer.openPage(i)
                    try {
                        val scale = AttachmentUtils.MAX_IMAGE_DIMENSION.toFloat() / maxOf(page.width, page.height)
                        val width = (page.width * scale).toInt().coerceAtMost(AttachmentUtils.MAX_IMAGE_DIMENSION)
                        val height = (page.height * scale).toInt().coerceAtMost(AttachmentUtils.MAX_IMAGE_DIMENSION)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val outFile = File(dir, generatePageFilename(baseName, i))
                            FileOutputStream(outFile).use { fos ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos)
                            }
                            paths.add(outFile.absolutePath)
                        } finally {
                            bitmap.recycle()
                        }
                    } finally {
                        page.close()
                    }
                }
            } finally {
                renderer.close()
            }
        } finally {
            fd.close()
        }
        return paths
    }
}
