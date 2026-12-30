package com.micloud.gallery.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

object PdfExporter {
    fun export(context: Context, source: File, baseName: String): String {
        val bitmap = decode(source)
        val landscape = bitmap.width > bitmap.height
        val pageWidth = if (landscape) 842 else 595
        val pageHeight = if (landscape) 595 else 842
        val pdf = PdfDocument()
        try {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            val scale = minOf(pageWidth.toFloat() / bitmap.width, pageHeight.toFloat() / bitmap.height)
            val drawW = bitmap.width * scale
            val drawH = bitmap.height * scale
            val left = (pageWidth - drawW) / 2f
            val top = (pageHeight - drawH) / 2f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bitmap, null, RectF(left, top, left + drawW, top + drawH), paint)
            pdf.finishPage(page)

            val cleanBase = sanitize(baseName.substringBeforeLast('.', baseName)).ifBlank { "photo" }
            val pdfName = "$cleanBase.pdf"
            val tmpDir = File(context.cacheDir, "pdf_tmp").apply { mkdirs() }
            val tmp = File(tmpDir, "${System.currentTimeMillis()}_$pdfName")
            FileOutputStream(tmp).use { pdf.writeTo(it) }

            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, pdfName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MiCloudGallery")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("无法在下载目录创建 PDF")
            try {
                val out = resolver.openOutputStream(uri) ?: throw IOException("无法写入 PDF 文件")
                out.use { stream -> tmp.inputStream().use { it.copyTo(stream) } }
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            } finally {
                runCatching { tmp.delete() }
            }
            return pdfName
        } finally {
            runCatching { pdf.close() }
            bitmap.recycle()
        }
    }

    private fun decode(file: File): Bitmap {
        val source = ImageDecoder.createSource(file)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val maxDim = 3000
            if (w > 0 && h > 0 && maxOf(w, h) > maxDim) {
                val s = maxDim.toFloat() / maxOf(w, h)
                decoder.setTargetSize((w * s).toInt().coerceAtLeast(1), (h * s).toInt().coerceAtLeast(1))
            }
        }
    }

    private fun sanitize(name: String): String =
        name.replace("/", "_").replace("\\", "_").replace("\u0000", "").trim()
}
