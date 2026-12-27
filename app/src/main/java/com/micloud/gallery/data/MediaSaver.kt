package com.micloud.gallery.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.IOException
import java.io.OutputStream

object MediaSaver {
    data class Saved(val uri: Uri, val displayName: String, val relativePath: String)

    fun save(context: Context, photo: Photo, write: (OutputStream) -> Unit): Saved {
        val resolver = context.contentResolver
        val isVideo = photo.isVideo
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val mime = photo.mimeType.ifBlank { if (isVideo) "video/mp4" else "image/jpeg" }
        val name = buildFileName(photo, mime)
        val relativePath = (if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) +
            "/MiCloudGallery"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("无法在相册中创建文件")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("无法写入相册文件")
            out.use { stream -> write(stream) }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        return Saved(uri, name, relativePath)
    }

    fun saveExternal(context: Context, displayName: String, mime: String, write: (OutputStream) -> Unit): Saved {
        val resolver = context.contentResolver
        val isVideo = mime.startsWith("video/")
        val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val relativePath = (if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/MiCloudGallery"
        val clean = displayName.replace('/', '_').replace('\\', '_').trim().ifBlank { "file_${System.currentTimeMillis()}" }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, clean)
            put(MediaStore.MediaColumns.MIME_TYPE, mime.ifBlank { if (isVideo) "video/mp4" else "image/jpeg" })
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("无法在相册中创建文件")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("无法写入相册文件")
            out.use { stream -> write(stream) }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        return Saved(uri, clean, relativePath)
    }

    fun fileNameFor(photo: Photo): String {
        val mime = photo.mimeType.ifBlank { if (photo.isVideo) "video/mp4" else "image/jpeg" }
        return buildFileName(photo, mime)
    }

    fun exists(context: Context, photo: Photo): Boolean {
        val resolver = context.contentResolver
        val isVideo = photo.isVideo
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val relLike = (if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) +
            "/MiCloudGallery%"
        return try {
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                arrayOf(fileNameFor(photo), relLike),
                null,
            )?.use { c -> c.moveToFirst() } ?: false
        } catch (e: Exception) {
            false
        }
    }

    private fun buildFileName(photo: Photo, mime: String): String {
        val raw = photo.displayName
            .replace('/', '_')
            .replace('\\', '_')
            .replace("\u0000", "")
            .trim()
        val base = raw.ifBlank { photo.id }
        if (base.contains('.')) return base
        val ext = when {
            mime.contains("png") -> ".png"
            mime.contains("webp") -> ".webp"
            mime.contains("gif") -> ".gif"
            mime.contains("heic") || mime.contains("heif") -> ".heic"
            mime.contains("quicktime") -> ".mov"
            mime.contains("webm") -> ".webm"
            mime.startsWith("video/") -> ".mp4"
            else -> ".jpg"
        }
        return base + ext
    }
}
