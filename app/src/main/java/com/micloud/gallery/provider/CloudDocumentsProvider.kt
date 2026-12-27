package com.micloud.gallery.provider

import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Point
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.util.Log
import com.micloud.gallery.R
import com.micloud.gallery.data.Album
import com.micloud.gallery.data.CredentialStore
import com.micloud.gallery.data.GalleryApi
import com.micloud.gallery.data.Http
import com.micloud.gallery.data.HttpOptions
import com.micloud.gallery.data.Photo
import com.micloud.gallery.data.PhotoCache
import com.micloud.gallery.data.UiPrefs
import java.io.File
import java.io.FileNotFoundException
import java.net.URLDecoder

/**
 * 通过 SAF（DocumentsProvider）把米云相册暴露为系统文件来源，
 * 让 QQ 等应用的“浏览其他应用中的文件”可以直接选取云端原图/视频。
 */
class CloudDocumentsProvider : DocumentsProvider() {

    private data class Snapshot(
        val photos: List<Photo>,
        val albums: List<Album>,
        val actualSizes: Map<String, Long>,
    )

    @Volatile private var cachedSnapshot: Snapshot? = null
    @Volatile private var cachedStamp: Long = -1L

    private fun snapshot(): Snapshot {
        val ctx = context?.applicationContext ?: return Snapshot(emptyList(), emptyList(), emptyMap())
        val cacheFile = File(ctx.filesDir, "photo_cache.json")
        val stamp = if (cacheFile.isFile) cacheFile.lastModified() * 31 + cacheFile.length() else -1L
        cachedSnapshot?.let { if (stamp == cachedStamp) return it }
        val photos = runCatching { PhotoCache.loadPhotos(ctx) }.getOrDefault(emptyList())
        val albums = runCatching { PhotoCache.loadAlbums(ctx) }.getOrDefault(emptyList())
        val sizes = runCatching { UiPrefs(ctx).actualSizes() }.getOrDefault(emptyMap())
        val snap = Snapshot(photos, albums, sizes)
        cachedSnapshot = snap
        cachedStamp = stamp
        return snap
    }

    private fun albumDisplayName(album: Album): String =
        album.name.ifBlank { "相册 ${album.id}" }

    private fun photoMime(photo: Photo): String {
        if (photo.mimeType.isNotBlank()) return photo.mimeType
        val n = photo.displayName.lowercase()
        return when {
            n.endsWith(".png") -> "image/png"
            n.endsWith(".webp") -> "image/webp"
            n.endsWith(".gif") -> "image/gif"
            n.endsWith(".heic") || n.endsWith(".heif") -> "image/heif"
            n.endsWith(".mp4") -> "video/mp4"
            n.endsWith(".mov") -> "video/quicktime"
            n.endsWith(".webm") -> "video/webm"
            photo.isVideo -> "video/mp4"
            else -> "image/jpeg"
        }
    }

    private fun photoDocId(id: String) = "photo:$id"
    private fun albumDocId(id: String) = "album:$id"
    private fun isPhotoDoc(id: String) = id.startsWith("photo:")
    private fun isAlbumDoc(id: String) = id.startsWith("album:")

    private fun photoFromDocId(docId: String, snap: Snapshot): Photo? {
        if (!isPhotoDoc(docId)) return null
        val id = docId.removePrefix("photo:")
        return snap.photos.firstOrNull { it.id == id }
    }

    private fun albumFromDocId(docId: String, snap: Snapshot): Album? {
        if (!isAlbumDoc(docId)) return null
        val id = docId.removePrefix("album:")
        return snap.albums.firstOrNull { it.id == id }
    }

    private fun addPhotoRow(cursor: MatrixCursor, photo: Photo, actualSizes: Map<String, Long>, projection: Array<String>) {
        val values = HashMap<String, Any?>()
        val mime = photoMime(photo)
        val size: Long? = when {
            actualSizes[photo.id] != null && actualSizes[photo.id]!! > 0L -> actualSizes[photo.id]
            photo.looksLikeLivePhoto -> null
            photo.size > 0L -> photo.size
            else -> null
        }
        val flags = if (!photo.thumbnail.isNullOrBlank() || !photo.bigThumbnail.isNullOrBlank()) {
            Document.FLAG_SUPPORTS_THUMBNAIL
        } else 0
        values[Document.COLUMN_DOCUMENT_ID] = photoDocId(photo.id)
        values[Document.COLUMN_DISPLAY_NAME] = photo.displayName
        values[Document.COLUMN_MIME_TYPE] = mime
        values[Document.COLUMN_SIZE] = size
        values[Document.COLUMN_LAST_MODIFIED] = (photo.sortTime.takeIf { it > 0 } ?: photo.dateTaken).takeIf { it > 0 }
        values[Document.COLUMN_FLAGS] = flags
        cursor.addRow(projection.map { values[it] })
    }

    private fun addAlbumRow(cursor: MatrixCursor, album: Album, projection: Array<String>) {
        val values = HashMap<String, Any?>()
        values[Document.COLUMN_DOCUMENT_ID] = albumDocId(album.id)
        values[Document.COLUMN_DISPLAY_NAME] = albumDisplayName(album)
        values[Document.COLUMN_MIME_TYPE] = Document.MIME_TYPE_DIR
        values[Document.COLUMN_SIZE] = null
        values[Document.COLUMN_LAST_MODIFIED] = album.updatedAt.takeIf { it > 0 }
        values[Document.COLUMN_FLAGS] = 0
        cursor.addRow(projection.map { values[it] })
    }

    private fun emptyCursor(projection: Array<String>?): MatrixCursor {
        return MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
    }

    private fun documentProjection(projection: Array<String>?): Array<String> =
        projection ?: DEFAULT_DOCUMENT_PROJECTION

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<String>?): Cursor {
        val cols = projection ?: DEFAULT_ROOT_PROJECTION
        val cursor = MatrixCursor(cols)
        val snap = snapshot()
        val count = snap.photos.size

        fun addRoot(rootId: String, docId: String, title: String, summary: String) {
            val values = HashMap<String, Any?>()
            values[Root.COLUMN_ROOT_ID] = rootId
            values[Root.COLUMN_DOCUMENT_ID] = docId
            values[Root.COLUMN_TITLE] = title
            values[Root.COLUMN_SUMMARY] = summary
            values[Root.COLUMN_ICON] = R.mipmap.ic_launcher
            values[Root.COLUMN_FLAGS] = Root.FLAG_SUPPORTS_IS_CHILD
            values[Root.COLUMN_AVAILABLE_BYTES] = null
            cursor.addRow(cols.map { values[it] })
        }
        addRoot("root_recent", "root_recent", "米云相册", if (count > 0) "$count 项云端照片/视频" else "打开米云相册加载云端数据")
        addRoot("root_albums", "root_albums", "米云相册 · 相册", "按相册浏览")
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<String>?): Cursor {
        val cols = documentProjection(projection)
        val snap = snapshot()
        val cursor = MatrixCursor(cols)
        when {
            documentId == "root_recent" || documentId == "root_albums" -> {
                val values = HashMap<String, Any?>()
                values[Document.COLUMN_DOCUMENT_ID] = documentId
                values[Document.COLUMN_DISPLAY_NAME] = if (documentId == "root_recent") "米云相册" else "相册"
                values[Document.COLUMN_MIME_TYPE] = Document.MIME_TYPE_DIR
                values[Document.COLUMN_FLAGS] = 0
                cursor.addRow(cols.map { values[it] })
            }
            isPhotoDoc(documentId) -> {
                val photo = photoFromDocId(documentId, snap) ?: throw FileNotFoundException("照片不存在")
                addPhotoRow(cursor, photo, snap.actualSizes, cols)
            }
            isAlbumDoc(documentId) -> {
                val album = albumFromDocId(documentId, snap) ?: throw FileNotFoundException("相册不存在")
                addAlbumRow(cursor, album, cols)
            }
            else -> throw FileNotFoundException("未知文档")
        }
        return cursor
    }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<String>?, sortOrder: String?): Cursor {
        val cols = documentProjection(projection)
        val snap = snapshot()
        val cursor = MatrixCursor(cols)
        when {
            parentDocumentId == "root_recent" -> {
                snap.photos.sortedWith(
                    compareByDescending<Photo> { it.sortTime }.thenByDescending { it.dateTaken }
                ).forEach { addPhotoRow(cursor, it, snap.actualSizes, cols) }
            }
            parentDocumentId == "root_albums" -> {
                snap.albums.sortedByDescending { it.updatedAt }.forEach { addAlbumRow(cursor, it, cols) }
            }
            isAlbumDoc(parentDocumentId) -> {
                val albumId = parentDocumentId.removePrefix("album:")
                snap.photos.filter { it.albumId == albumId }
                    .sortedWith(compareByDescending<Photo> { it.sortTime }.thenByDescending { it.dateTaken })
                    .forEach { addPhotoRow(cursor, it, snap.actualSizes, cols) }
            }
            isPhotoDoc(parentDocumentId) -> {}
            else -> {}
        }
        return cursor
    }

    override fun querySearchDocuments(rootId: String?, query: String?, projection: Array<String>?): Cursor {
        val cols = documentProjection(projection)
        val snap = snapshot()
        val cursor = MatrixCursor(cols)
        val q = query?.trim()?.lowercase().orEmpty()
        snap.photos.asSequence()
            .filter { q.isEmpty() || it.displayName.lowercase().contains(q) || it.title.lowercase().contains(q) }
            .sortedWith(compareByDescending<Photo> { it.sortTime }.thenByDescending { it.dateTaken })
            .forEach { addPhotoRow(cursor, it, snap.actualSizes, cols) }
        return cursor
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        return when {
            parentDocumentId == "root_recent" -> isPhotoDoc(documentId)
            parentDocumentId == "root_albums" -> isAlbumDoc(documentId)
            isAlbumDoc(parentDocumentId) -> {
                val snap = snapshot()
                val photo = photoFromDocId(documentId, snap) ?: return false
                photo.albumId == parentDocumentId.removePrefix("album:")
            }
            else -> false
        }
    }

    override fun getDocumentType(documentId: String): String {
        val snap = snapshot()
        return when {
            documentId == "root_recent" || documentId == "root_albums" -> Document.MIME_TYPE_DIR
            isPhotoDoc(documentId) -> snap.photos.firstOrNull { it.id == documentId.removePrefix("photo:") }
                ?.let { photoMime(it) } ?: "application/octet-stream"
            isAlbumDoc(documentId) -> Document.MIME_TYPE_DIR
            else -> "application/octet-stream"
        }
    }

    private fun providerCacheDir(): File {
        val ctx = context?.applicationContext ?: throw FileNotFoundException("上下文不可用")
        return File(ctx.cacheDir, "provider_cache").apply { mkdirs() }
    }

    private fun providerThumbDir(): File {
        val ctx = context?.applicationContext ?: throw FileNotFoundException("上下文不可用")
        return File(ctx.cacheDir, "provider_thumbs").apply { mkdirs() }
    }

    private fun openApi(): GalleryApi {
        val ctx = context?.applicationContext ?: throw FileNotFoundException("上下文不可用")
        val store = CredentialStore(ctx)
        val creds = store.load() ?: throw FileNotFoundException("请先打开米云相册登录")
        val api = GalleryApi(store)
        api.setCredentials(creds)
        return api
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor = synchronized(cacheLock) {
        val snap = snapshot()
        val photo = photoFromDocId(documentId, snap) ?: throw FileNotFoundException("照片不存在")
        val safeName = photo.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(providerCacheDir(), safeName + ".bin")
        if (!target.isFile || target.length() <= 0L) {
            val tmp = File(target.parentFile, target.name + ".part")
            try {
                val api = openApi()
                api.downloadToFile(
                    photo = photo,
                    target = tmp,
                    resume = tmp.length() > 0L,
                    isCancelled = { signal?.isCanceled == true },
                ) { _, _ -> }
                if (tmp.length() <= 0L) throw FileNotFoundException("下载失败")
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
            } catch (t: Throwable) {
                if (signal?.isCanceled != true) {
                    Log.w(TAG, "openDocument failed for ${photo.id}: ${t.message}")
                }
                throw FileNotFoundException(t.message ?: "无法下载云端原文件")
            } finally {
                runCatching { if (tmp.exists() && tmp != target && tmp.length() == 0L) tmp.delete() }
            }
            pruneCache()
        }
        ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun pruneCache() {
        runCatching {
            val dir = providerCacheDir()
            val files = dir.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: return
            var total = files.sumOf { it.length() }
            val limit = 512L * 1024 * 1024
            for (f in files.reversed()) {
                if (total <= limit) break
                total -= f.length()
                f.delete()
            }
        }
    }

    override fun openDocumentThumbnail(
        documentId: String,
        hintSize: Point?,
        signal: CancellationSignal?,
    ): AssetFileDescriptor? {
        val snap = snapshot()
        val photo = photoFromDocId(documentId, snap) ?: return null
        val url = photo.bigThumbnail ?: photo.thumbnail ?: return null
        val cacheFile = File(providerThumbDir(), photo.id.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".jpg")
        val pipe = ParcelFileDescriptor.createPipe()
        val read = pipe[0]
        val write = pipe[1]
        Thread {
            try {
                val bytes = if (cacheFile.isFile && cacheFile.length() > 0L) {
                    cacheFile.readBytes()
                } else {
                    val resp = Http.execute(url, HttpOptions(headers = mapOf("User-Agent" to "Mozilla/5.0")))
                    if (resp.code !in 200..299 || resp.body.isEmpty()) throw IllegalStateException("HTTP ${resp.code}")
                    runCatching { cacheFile.writeBytes(resp.body) }
                    resp.body
                }
                ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                    out.write(bytes)
                    out.flush()
                }
            } catch (t: Throwable) {
                runCatching { write.close() }
            }
        }.start()
        return AssetFileDescriptor(read, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    companion object {
        private const val TAG = "CloudDocumentsProvider"
        private val cacheLock = Any()

        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
        )

        private val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_ICON,
            Root.COLUMN_FLAGS,
            Root.COLUMN_AVAILABLE_BYTES,
        )
    }
}
