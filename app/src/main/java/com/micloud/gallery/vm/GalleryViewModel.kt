package com.micloud.gallery.vm

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.micloud.gallery.data.Album
import com.micloud.gallery.data.ApiException
import com.micloud.gallery.data.CredentialStore
import com.micloud.gallery.data.GalleryApi
import com.micloud.gallery.data.MediaSaver
import com.micloud.gallery.data.Photo
import com.micloud.gallery.data.SortBy
import com.micloud.gallery.data.UiPrefs
import com.micloud.gallery.data.UpdateInfo
import com.micloud.gallery.data.Updater
import com.micloud.gallery.data.UnauthorizedException
import com.micloud.gallery.data.XiaomiAuth
import com.micloud.gallery.data.errorText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Screen {
    data object Home : Screen
    data class AlbumDetail(val album: Album) : Screen
    data class Viewer(val photos: List<Photo>, val index: Int, val from: Screen) : Screen
    data object Settings : Screen
    data object Account : Screen
    data object AppSettings : Screen
    data object About : Screen
}

sealed interface QrUi {
    data object Idle : QrUi
    data object Loading : QrUi
    data class Ready(val payload: String) : QrUi
    data class Failed(val message: String) : QrUi
}

data class AlbumDetailUi(
    val album: Album,
    val photos: List<Photo> = emptyList(),
    val loading: Boolean = false,
    val end: Boolean = false,
    val nextPage: Int = 0,
    val error: String? = null,
)

data class DownloadUi(
    val photoId: String? = null,
    val progress: Float? = null,
)

data class UploadUi(
    val active: Boolean = false,
    val text: String? = null,
)

data class UpdateUi(
    val checking: Boolean = false,
    val info: UpdateInfo? = null,
    val upToDate: Boolean = false,
    val status: String? = null,
    val error: String? = null,
    val downloading: Boolean = false,
    val progress: Float? = null,
    val readyToInstall: File? = null,
)

enum class VideoPhase { Idle, Preparing, Ready, Failed }

data class VideoUi(
    val photoId: String? = null,
    val phase: VideoPhase = VideoPhase.Idle,
    val progress: Float? = null,
    val path: String? = null,
    val error: String? = null,
)

data class GalleryUiState(
    val loggedIn: Boolean = false,
    val userId: String? = null,
    val screen: Screen = Screen.Home,
    val loginNotice: String? = null,
    val qr: QrUi = QrUi.Idle,
    val tab: Int = 0,
    val sortBy: SortBy = SortBy.TAKEN,
    val grouped: Boolean = true,
    val albums: List<Album> = emptyList(),
    val albumsLoaded: Boolean = false,
    val albumsLoading: Boolean = false,
    val albumsError: String? = null,
    val photos: List<Photo> = emptyList(),
    val photosLoading: Boolean = false,
    val photosError: String? = null,
    val photosEnd: Boolean = false,
    val photosNextPage: Int = 0,
    val albumView: AlbumDetailUi? = null,
    val download: DownloadUi = DownloadUi(),
    val update: UpdateUi = UpdateUi(),
    val video: VideoUi = VideoUi(),
    val favoriteIds: Set<String> = emptySet(),
    val downloadedPhotoId: String? = null,
    val downloaded: Boolean = false,
    val deleteBusyId: String? = null,
    val shareBusyId: String? = null,
    val nickname: String? = null,
    val avatarUrl: String? = null,
    val storageUsed: Long? = null,
    val storageTotal: Long? = null,
    val profileLoading: Boolean = false,
    val cacheSizeBytes: Long? = null,
    val batchBusy: Boolean = false,
    val upload: UploadUi = UploadUi(),
    val message: String? = null,
)

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    private val store = CredentialStore(app)
    private val prefs = UiPrefs(app)
    private val api = GalleryApi(store)
    private val _state = MutableStateFlow(
        GalleryUiState(
            sortBy = prefs.sortBy(),
            grouped = prefs.grouped(),
            favoriteIds = prefs.favorites(),
        )
    )
    val state = _state.asStateFlow()

    private var qrJob: Job? = null
    private var overviewJob: Job? = null
    private var albumsJob: Job? = null
    private var albumJob: Job? = null
    private var downloadJob: Job? = null
    private var videoJob: Job? = null
    private var albumCache: Pair<String, AlbumDetailUi>? = null
    private val downloadedCache = mutableMapOf<String, Boolean>()
    private var downloadedCheckId: String? = null

    init {
        val saved = store.load()
        if (saved != null) {
            api.setCredentials(saved)
            _state.update { it.copy(loggedIn = true, userId = saved.userId) }
            startHomeLoading()
            refreshProfile()
        } else {
            beginQrLogin()
        }
    }

    // ------------------------------------------------------------- login

    fun beginQrLogin() {
        qrJob?.cancel()
        _state.update { it.copy(qr = QrUi.Loading) }
        qrJob = viewModelScope.launch {
            try {
                val ticket = withContext(Dispatchers.IO) { XiaomiAuth.startQrLogin() }
                if (!isActive) return@launch
                _state.update { it.copy(qr = QrUi.Ready(ticket.payload)) }
                val creds = withContext(Dispatchers.IO) { XiaomiAuth.awaitQrLogin(ticket) }
                if (!isActive) return@launch
                store.save(creds)
                api.setCredentials(creds)
                _state.update {
                    it.copy(
                        loggedIn = true,
                        userId = creds.userId,
                        qr = QrUi.Idle,
                        loginNotice = null,
                        screen = Screen.Home,
                    )
                }
                startHomeLoading()
                refreshProfile()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(qr = QrUi.Failed(errorText(t))) }
            }
        }
    }

    fun cancelQr() {
        qrJob?.cancel()
        qrJob = null
        if (!_state.value.loggedIn) {
            _state.update { it.copy(qr = QrUi.Idle) }
        }
    }

    fun logout() {
        cancelAllJobs()
        store.clear()
        api.clear()
        _state.value = GalleryUiState(
            sortBy = prefs.sortBy(),
            grouped = prefs.grouped(),
            favoriteIds = prefs.favorites(),
            qr = QrUi.Loading,
        )
        beginQrLogin()
    }

    private fun forceLogout(notice: String) {
        if (!_state.value.loggedIn) return
        cancelAllJobs()
        store.clear()
        api.clear()
        _state.value = GalleryUiState(
            sortBy = prefs.sortBy(),
            grouped = prefs.grouped(),
            favoriteIds = prefs.favorites(),
            loginNotice = notice,
            qr = QrUi.Loading,
        )
        beginQrLogin()
    }

    private fun cancelAllJobs() {
        qrJob?.cancel(); qrJob = null
        overviewJob?.cancel(); overviewJob = null
        albumsJob?.cancel(); albumsJob = null
        albumJob?.cancel(); albumJob = null
        downloadJob?.cancel(); downloadJob = null
        videoJob?.cancel(); videoJob = null
    }

    // ------------------------------------------------------------- prefs / navigation

    fun setSortBy(value: SortBy) {
        prefs.setSortBy(value)
        _state.update { it.copy(sortBy = value) }
    }

    fun setGrouped(value: Boolean) {
        prefs.setGrouped(value)
        _state.update { it.copy(grouped = value) }
    }

    fun navigate(screen: Screen) {
        _state.update { it.copy(screen = screen) }
        if (screen == Screen.AppSettings) refreshCacheInfo()
        if (screen == Screen.Settings || screen == Screen.Account) refreshProfile()
    }

    // ------------------------------------------------------------- home

    private fun startHomeLoading() {
        overviewJob?.cancel()
        albumsJob?.cancel()
        albumJob?.cancel()
        _state.update {
            it.copy(
                screen = Screen.Home,
                albumView = null,
                albums = emptyList(),
                albumsLoaded = false,
                albumsLoading = false,
                albumsError = null,
                photos = emptyList(),
                photosLoading = true,
                photosError = null,
                photosEnd = false,
                photosNextPage = 0,
            )
        }
        fetchOverview(0, reset = true)
        if (_state.value.tab == 1) fetchAlbums()
    }

    fun refresh() {
        if (!_state.value.loggedIn) return
        startHomeLoading()
    }

    fun setTab(tab: Int) {
        _state.update { it.copy(tab = tab) }
        val s = _state.value
        if (tab == 1 && s.loggedIn && !s.albumsLoaded && !s.albumsLoading && s.albumsError == null) {
            fetchAlbums()
        }
    }

    private fun fetchOverview(page: Int, reset: Boolean) {
        overviewJob?.cancel()
        _state.update { it.copy(photosLoading = true, photosError = null) }
        overviewJob = viewModelScope.launch {
            try {
                val res = withContext(Dispatchers.IO) { api.photos(null, page) }
                _state.update { s ->
                    val merged = if (reset) res.items else s.photos + res.items
                    s.copy(
                        photos = merged,
                        photosLoading = false,
                        photosError = null,
                        photosEnd = res.isLastPage,
                        photosNextPage = page + 1,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is UnauthorizedException) {
                    forceLogout("登录已失效，请重新扫码登录")
                } else {
                    _state.update { it.copy(photosLoading = false, photosError = errorText(t)) }
                }
            }
        }
    }

    fun loadMoreOverview() {
        val s = _state.value
        if (!s.loggedIn || s.photosLoading || s.photosEnd) return
        fetchOverview(s.photosNextPage, reset = false)
    }

    private fun fetchAlbums() {
        albumsJob?.cancel()
        _state.update { it.copy(albumsLoading = true, albumsError = null) }
        albumsJob = viewModelScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { api.albums() }
                _state.update {
                    it.copy(
                        albums = list,
                        albumsLoaded = true,
                        albumsLoading = false,
                        albumsError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is UnauthorizedException) {
                    forceLogout("登录已失效，请重新扫码登录")
                } else {
                    _state.update { it.copy(albumsLoading = false, albumsError = errorText(t)) }
                }
            }
        }
    }

    fun retryAlbums() {
        if (_state.value.loggedIn) fetchAlbums()
    }

    // ------------------------------------------------------------- album detail

    fun openAlbum(album: Album) {
        albumJob?.cancel()
        val cached = albumCache?.takeIf { it.first == album.id }?.second
        val initial = if (cached != null) {
            cached.copy(
                album = cached.album.copy(
                    name = album.name.ifBlank { cached.album.name },
                    thumbnail = album.thumbnail ?: cached.album.thumbnail,
                    mediaCount = album.mediaCount,
                ),
                loading = true,
                error = null,
            )
        } else {
            AlbumDetailUi(album = album, loading = true)
        }
        _state.update {
            it.copy(
                screen = Screen.AlbumDetail(initial.album),
                albumView = initial,
            )
        }
        fetchAlbumPage(initial.album, 0, reset = true)
    }

    private fun fetchAlbumPage(album: Album, page: Int, reset: Boolean) {
        albumJob?.cancel()
        _state.update { s ->
            val av = s.albumView
            if (av != null && av.album.id == album.id) {
                s.copy(albumView = av.copy(loading = true, error = null))
            } else s
        }
        albumJob = viewModelScope.launch {
            try {
                val res = withContext(Dispatchers.IO) { api.photos(album.id, page) }
                _state.update { s ->
                    val av = s.albumView
                    if (av == null || av.album.id != album.id) return@update s
                    val merged = if (reset) res.items else av.photos + res.items
                    s.copy(
                        albumView = av.copy(
                            photos = merged,
                            loading = false,
                            end = res.isLastPage,
                            nextPage = page + 1,
                            error = null,
                        )
                    )
                }
                _state.value.albumView?.let { av ->
                    if (av.album.id == album.id) albumCache = av.album.id to av
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is UnauthorizedException) {
                    forceLogout("登录已失效，请重新扫码登录")
                } else {
                    _state.update { s ->
                        val av = s.albumView
                        if (av != null && av.album.id == album.id) {
                            s.copy(albumView = av.copy(loading = false, error = errorText(t)))
                        } else s
                    }
                }
            }
        }
    }

    fun loadMoreAlbum() {
        val av = _state.value.albumView ?: return
        if (av.loading || av.end) return
        fetchAlbumPage(av.album, av.nextPage, reset = false)
    }

    fun reloadAlbum() {
        val av = _state.value.albumView ?: return
        fetchAlbumPage(av.album, 0, reset = true)
    }

    fun closeAlbum() {
        albumJob?.cancel()
        _state.value.albumView?.let { av -> albumCache = av.album.id to av }
        _state.update { it.copy(screen = Screen.Home, albumView = null) }
    }

    // ------------------------------------------------------------- viewer / video

    fun openViewer(photos: List<Photo>, index: Int, from: Screen) {
        if (index !in photos.indices) return
        cancelVideo()
        _state.update {
            it.copy(
                screen = Screen.Viewer(photos, index, from),
                downloadedPhotoId = null,
                downloaded = false,
            )
        }
    }

    fun closeViewer() {
        cancelVideo()
        val screen = _state.value.screen
        if (screen is Screen.Viewer) {
            _state.update { it.copy(screen = screen.from) }
        }
    }

    fun onViewerPageChanged(photo: Photo) {
        val v = _state.value.video
        if (v.photoId != null && v.photoId != photo.id) cancelVideo()
    }

    private fun videoCacheDir(): File =
        File(getApplication<Application>().cacheDir, "video_cache").apply { mkdirs() }

    private fun videoCacheFile(photo: Photo): File {
        val ext = when {
            photo.mimeType.contains("quicktime", ignoreCase = true) -> ".mov"
            photo.mimeType.contains("webm", ignoreCase = true) -> ".webm"
            else -> ".mp4"
        }
        return File(videoCacheDir(), "${photo.id}$ext")
    }

    private fun cachedVideo(photo: Photo): File? =
        videoCacheFile(photo).takeIf { it.isFile && it.length() > 0 }

    fun prepareVideo(photo: Photo) {
        val v = _state.value.video
        if (v.photoId == photo.id && (v.phase == VideoPhase.Preparing || v.phase == VideoPhase.Ready)) {
            return
        }
        videoJob?.cancel()
        val existing = cachedVideo(photo)
        if (existing != null) {
            _state.update {
                it.copy(video = VideoUi(photo.id, VideoPhase.Ready, path = existing.absolutePath))
            }
            return
        }
        _state.update {
            it.copy(video = VideoUi(photo.id, VideoPhase.Preparing, progress = 0f))
        }
        videoJob = viewModelScope.launch {
            val dir = videoCacheDir()
            val target = videoCacheFile(photo)
            val tmp = File(dir, "${photo.id}.${System.nanoTime()}.part")
            try {
                withContext(Dispatchers.IO) {
                    var lastPct = -1
                    tmp.outputStream().use { out ->
                        api.downloadOriginal(photo, out) { done, total ->
                            if (total > 0) {
                                val pct = ((done.toFloat() / total) * 100).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    _state.update { s ->
                                        if (s.video.photoId == photo.id) {
                                            s.copy(video = s.video.copy(progress = pct / 100f))
                                        } else s
                                    }
                                }
                            }
                        }
                    }
                    if (tmp.length() <= 0) throw ApiException("视频文件为空")
                    if (target.exists()) target.delete()
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                }
                _state.update { s ->
                    if (s.video.photoId == photo.id) {
                        s.copy(video = VideoUi(photo.id, VideoPhase.Ready, path = target.absolutePath))
                    } else s
                }
            } catch (e: CancellationException) {
                tmp.delete()
                throw e
            } catch (t: Throwable) {
                tmp.delete()
                if (t is UnauthorizedException) {
                    _state.update { it.copy(video = VideoUi()) }
                    forceLogout("登录已失效，请重新扫码登录")
                } else {
                    _state.update { s ->
                        if (s.video.photoId == photo.id) {
                            s.copy(
                                video = VideoUi(
                                    photoId = photo.id,
                                    phase = VideoPhase.Failed,
                                    error = errorText(t),
                                )
                            )
                        } else s
                    }
                }
            }
        }
    }

    fun cancelVideo() {
        videoJob?.cancel()
        videoJob = null
        if (_state.value.video.phase != VideoPhase.Idle) {
            _state.update { it.copy(video = VideoUi()) }
        }
    }

    // ------------------------------------------------------------- download

    fun savePhoto(photo: Photo) {
        if (_state.value.download.photoId != null) {
            _state.update { it.copy(message = "正在保存其他文件，请稍候") }
            return
        }
        _state.update { it.copy(download = DownloadUi(photoId = photo.id, progress = null)) }
        val app = getApplication<Application>()
        downloadJob = viewModelScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    MediaSaver.save(app, photo) { out ->
                        val cached = if (photo.isVideo) cachedVideo(photo) else null
                        if (cached != null) {
                            _state.update {
                                it.copy(download = DownloadUi(photoId = photo.id, progress = 1f))
                            }
                            cached.inputStream().use { input -> input.copyTo(out) }
                        } else {
                            var lastPct = -1
                            api.downloadOriginal(photo, out) { done, total ->
                                if (total > 0) {
                                    val pct = ((done.toFloat() / total) * 100).toInt().coerceIn(0, 100)
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        _state.update {
                                            it.copy(download = DownloadUi(photoId = photo.id, progress = pct / 100f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                downloadedCache[photo.id] = true
                _state.update {
                    it.copy(
                        download = DownloadUi(),
                        downloadedPhotoId = photo.id,
                        downloaded = true,
                        message = "已保存到 ${saved.relativePath}/${saved.displayName}",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is UnauthorizedException) {
                    _state.update { it.copy(download = DownloadUi()) }
                    forceLogout("登录已失效，请重新扫码登录")
                } else {
                    _state.update {
                        it.copy(download = DownloadUi(), message = "保存失败：${errorText(t)}")
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------- cache

    private fun cacheBytes(): Long {
        val app = getApplication<Application>()
        return listOf("image_cache", "video_cache").sumOf { name ->
            val dir = File(app.cacheDir, name)
            dir.listFiles()?.sumOf { it.length() } ?: 0L
        }
    }

    fun refreshCacheInfo() {
        viewModelScope.launch {
            val size = withContext(Dispatchers.IO) { cacheBytes() }
            _state.update { it.copy(cacheSizeBytes = size) }
        }
    }

    fun clearCache() {
        videoJob?.cancel()
        videoJob = null
        viewModelScope.launch {
            try {
                val freed = withContext(Dispatchers.IO) {
                    var total = 0L
                    val app = getApplication<Application>()
                    listOf("image_cache", "video_cache").forEach { name ->
                        val dir = File(app.cacheDir, name)
                        dir.listFiles()?.forEach { file ->
                            if (!file.isDirectory) {
                                total += file.length()
                                file.delete()
                            }
                        }
                    }
                    total
                }
                _state.update {
                    it.copy(
                        video = VideoUi(),
                        cacheSizeBytes = 0L,
                        message = "已清除缓存 ${Formatter.formatShortFileSize(getApplication(), freed)}",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(message = "清除缓存失败：${errorText(t)}") }
            }
        }
    }

    // ------------------------------------------------------------- actions

    fun toggleFavorite(photo: Photo) {
        val current = _state.value.favoriteIds
        val nowFavorite = photo.id !in current
        val updated = if (nowFavorite) current + photo.id else current - photo.id
        prefs.saveFavorites(updated)
        _state.update { it.copy(favoriteIds = updated) }
    }

    fun checkDownloaded(photo: Photo) {
        downloadedCheckId = photo.id
        val cached = downloadedCache[photo.id]
        if (cached != null) {
            _state.update { it.copy(downloadedPhotoId = photo.id, downloaded = cached) }
            return
        }
        // 未知状态先按未下载展示，后台查完再展开；记住本次会话结果，来回切页不闪烁
        _state.update { it.copy(downloadedPhotoId = photo.id, downloaded = false) }
        viewModelScope.launch {
            val exists = withContext(Dispatchers.IO) {
                runCatching { MediaSaver.exists(getApplication(), photo) }.getOrDefault(false)
            }
            downloadedCache[photo.id] = exists
            if (downloadedCheckId == photo.id) {
                _state.update { it.copy(downloadedPhotoId = photo.id, downloaded = exists) }
            }
        }
    }

    fun deletePhoto(photo: Photo) {
        if (_state.value.deleteBusyId != null) return
        _state.update { it.copy(deleteBusyId = photo.id) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { api.deletePhoto(photo.id) }
                _state.update { s ->
                    val from = (s.screen as? Screen.Viewer)?.from ?: s.screen
                    s.copy(
                        deleteBusyId = null,
                        photos = s.photos.filterNot { it.id == photo.id },
                        albumView = s.albumView?.let { av ->
                            av.copy(photos = av.photos.filterNot { it.id == photo.id })
                        },
                        albums = s.albums.map { a ->
                            if (a.id == photo.albumId) a.copy(mediaCount = (a.mediaCount - 1).coerceAtLeast(0)) else a
                        },
                        screen = from,
                        message = "已移入回收站",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is UnauthorizedException) {
                    _state.update { it.copy(deleteBusyId = null) }
                    forceLogout("登录已失效，请重新扫码登录")
                } else {
                    _state.update { it.copy(deleteBusyId = null, message = "删除失败：${errorText(t)}") }
                }
            }
        }
    }

    // ------------------------------------------------------------- multi-select / album edit

    private fun reloadCurrentAfterEdit() {
        val s = _state.value
        when (val screen = s.screen) {
            is Screen.AlbumDetail -> fetchAlbumPage(screen.album, 0, reset = true)
            is Screen.Home -> if (s.tab == 0) fetchOverview(0, reset = true) else fetchAlbums()
            else -> {}
        }
    }

    fun loadAlbumsForPicker() {
        val s = _state.value
        if (s.loggedIn && !s.albumsLoading && (!s.albumsLoaded || s.albumsError != null)) fetchAlbums()
    }

    fun batchDeletePhotos(photos: List<Photo>) {
        if (photos.isEmpty() || _state.value.batchBusy) return
        _state.update { it.copy(batchBusy = true) }
        viewModelScope.launch {
            try {
                val removed = HashSet<String>()
                var lastError: String? = null
                withContext(Dispatchers.IO) {
                    for (p in photos) {
                        try {
                            api.deletePhoto(p.id)
                            removed.add(p.id)
                        } catch (e: UnauthorizedException) {
                            throw e
                        } catch (t: Throwable) {
                            lastError = errorText(t)
                        }
                    }
                }
                _state.update { s ->
                    val counts = photos.filter { it.id in removed }.groupingBy { it.albumId }.eachCount()
                    s.copy(
                        batchBusy = false,
                        photos = s.photos.filterNot { it.id in removed },
                        albumView = s.albumView?.let { av ->
                            val c = counts[av.album.id] ?: 0
                            av.copy(
                                album = av.album.copy(mediaCount = (av.album.mediaCount - c).coerceAtLeast(0)),
                                photos = av.photos.filterNot { it.id in removed },
                            )
                        },
                        albums = s.albums.map { a ->
                            val c = counts[a.id] ?: 0
                            if (c > 0) a.copy(mediaCount = (a.mediaCount - c).coerceAtLeast(0)) else a
                        },
                        message = when {
                            removed.isEmpty() -> "删除失败：${lastError ?: "未知错误"}"
                            lastError != null -> "已删除 ${removed.size} 项，部分失败：$lastError"
                            else -> "已移入回收站 ${removed.size} 项"
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(batchBusy = false) }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
                else _state.update { it.copy(message = "删除失败：${errorText(t)}") }
            }
        }
    }

    fun batchMovePhotos(photos: List<Photo>, targetAlbumId: String) {
        val candidates = photos.filter { it.albumId != targetAlbumId }
        if (candidates.isEmpty()) {
            _state.update { it.copy(message = "所选照片已在目标相册中") }
            return
        }
        if (_state.value.batchBusy) return
        _state.update { it.copy(batchBusy = true) }
        viewModelScope.launch {
            try {
                var moved = 0
                var lastError: String? = null
                val movedFrom = ArrayList<String>()
                withContext(Dispatchers.IO) {
                    for (p in candidates) {
                        try {
                            api.movePhoto(p.id, targetAlbumId)
                            moved++
                            movedFrom.add(p.albumId)
                        } catch (e: UnauthorizedException) {
                            throw e
                        } catch (t: Throwable) {
                            lastError = errorText(t)
                        }
                    }
                }
                val sourceCounts = movedFrom.groupingBy { it }.eachCount()
                val targetName = _state.value.albums.firstOrNull { it.id == targetAlbumId }?.name ?: "目标相册"
                _state.update { s ->
                    s.copy(
                        batchBusy = false,
                        albums = s.albums.map { a ->
                            when {
                                a.id == targetAlbumId -> a.copy(mediaCount = a.mediaCount + moved)
                                else -> sourceCounts[a.id]?.let { c ->
                                    a.copy(mediaCount = (a.mediaCount - c).coerceAtLeast(0))
                                } ?: a
                            }
                        },
                        albumView = s.albumView?.let { av ->
                            val delta = when (av.album.id) {
                                targetAlbumId -> moved
                                else -> -(sourceCounts[av.album.id] ?: 0)
                            }
                            if (delta != 0) {
                                av.copy(album = av.album.copy(mediaCount = (av.album.mediaCount + delta).coerceAtLeast(0)))
                            } else av
                        },
                        message = when {
                            moved == 0 -> "移动失败：${lastError ?: "未知错误"}"
                            lastError != null -> "已移动 $moved 项，部分失败：$lastError"
                            else -> "已移动 $moved 项到「$targetName」"
                        },
                    )
                }
                if (moved > 0) reloadCurrentAfterEdit()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(batchBusy = false) }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
                else _state.update { it.copy(message = "移动失败：${errorText(t)}") }
            }
        }
    }

    fun batchCopyPhotos(photos: List<Photo>, targetAlbumId: String) {
        if (photos.isEmpty() || _state.value.batchBusy) return
        _state.update { it.copy(batchBusy = true) }
        viewModelScope.launch {
            try {
                var copied = 0
                var lastError: String? = null
                withContext(Dispatchers.IO) {
                    for (p in photos) {
                        try {
                            api.copyPhoto(p.id, targetAlbumId)
                            copied++
                        } catch (e: UnauthorizedException) {
                            throw e
                        } catch (t: Throwable) {
                            lastError = errorText(t)
                        }
                    }
                }
                val targetName = _state.value.albums.firstOrNull { it.id == targetAlbumId }?.name ?: "目标相册"
                _state.update { s ->
                    s.copy(
                        batchBusy = false,
                        albums = s.albums.map { a ->
                            if (a.id == targetAlbumId) a.copy(mediaCount = a.mediaCount + copied) else a
                        },
                        albumView = s.albumView?.let { av ->
                            if (av.album.id == targetAlbumId && copied > 0) {
                                av.copy(album = av.album.copy(mediaCount = av.album.mediaCount + copied))
                            } else av
                        },
                        message = when {
                            copied == 0 -> "复制失败：${lastError ?: "未知错误"}"
                            lastError != null -> "已复制 $copied 项，部分失败：$lastError"
                            else -> "已复制 $copied 项到「$targetName」"
                        },
                    )
                }
                if (copied > 0) reloadCurrentAfterEdit()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(batchBusy = false) }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
                else _state.update { it.copy(message = "复制失败：${errorText(t)}") }
            }
        }
    }

    fun deleteAlbums(albums: List<Album>) {
        if (albums.isEmpty() || _state.value.batchBusy) return
        _state.update { it.copy(batchBusy = true) }
        viewModelScope.launch {
            try {
                val removed = HashSet<String>()
                var lastError: String? = null
                withContext(Dispatchers.IO) {
                    for (a in albums) {
                        try {
                            api.deleteAlbum(a.id)
                            removed.add(a.id)
                        } catch (e: UnauthorizedException) {
                            throw e
                        } catch (t: Throwable) {
                            lastError = errorText(t)
                        }
                    }
                }
                _state.update { s ->
                    s.copy(
                        batchBusy = false,
                        albums = s.albums.filterNot { it.id in removed },
                        message = when {
                            removed.isEmpty() -> "删除相册失败：${lastError ?: "未知错误"}"
                            lastError != null -> "已删除 ${removed.size} 个相册，部分失败：$lastError"
                            else -> "已删除 ${removed.size} 个相册"
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(batchBusy = false) }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
                else _state.update { it.copy(message = "删除相册失败：${errorText(t)}") }
            }
        }
    }

    fun renameAlbum(album: Album, newName: String) {
        val name = newName.trim()
        if (name.isEmpty() || _state.value.batchBusy) return
        _state.update { it.copy(batchBusy = true) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { api.renameAlbum(album.id, name) }
                _state.update { s ->
                    val updated = album.copy(name = name)
                    s.copy(
                        batchBusy = false,
                        albums = s.albums.map { if (it.id == album.id) updated else it },
                        albumView = s.albumView?.takeIf { it.album.id == album.id }?.copy(album = updated)
                            ?: s.albumView,
                        message = "已重命名为「$name」",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(batchBusy = false) }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
                else _state.update { it.copy(message = "重命名失败：${errorText(t)}") }
            }
        }
    }

    fun uploadUris(uris: List<Uri>, albumId: String) {
        if (uris.isEmpty() || _state.value.upload.active) return
        val app = getApplication<Application>()
        val albumName = _state.value.albums.firstOrNull { it.id == albumId }?.name ?: "相册"
        _state.update { it.copy(upload = UploadUi(active = true, text = "正在准备上传…")) }
        viewModelScope.launch {
            var ok = 0
            var failed = 0
            var lastError: String? = null
            try {
                withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "upload_tmp").apply { mkdirs() }
                    uris.forEachIndexed { index, uri ->
                        val resolver = app.contentResolver
                        var displayName = "upload_${System.currentTimeMillis()}"
                        runCatching {
                            resolver.query(
                                uri,
                                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                                null, null, null,
                            )?.use { c ->
                                if (c.moveToFirst()) {
                                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                    if (ni >= 0 && !c.isNull(ni)) displayName = c.getString(ni)
                                }
                            }
                        }
                        val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: guessMime(displayName)
                        val tmp = File(dir, "u_${System.nanoTime()}_${displayName.takeLast(40)}")
                        try {
                            val input = resolver.openInputStream(uri) ?: throw ApiException("无法读取文件：$displayName")
                            input.use { ins -> tmp.outputStream().use { out -> ins.copyTo(out, 64 * 1024) } }
                            if (tmp.length() <= 0L) throw ApiException("文件为空：$displayName")
                            val isVideo = mime.startsWith("video/")
                            var durationSec: Long? = null
                            if (isVideo) {
                                runCatching {
                                    val mmr = MediaMetadataRetriever()
                                    try {
                                        mmr.setDataSource(tmp.absolutePath)
                                        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                            ?.toLongOrNull()
                                            ?.let { ms -> durationSec = (ms / 1000).coerceAtLeast(1L) }
                                    } finally {
                                        mmr.release()
                                    }
                                }
                            }
                            var lastPct = -1
                            api.uploadFile(
                                GalleryApi.UploadSource(
                                    file = tmp,
                                    fileName = displayName,
                                    mimeType = mime,
                                    dateModified = System.currentTimeMillis(),
                                    albumId = albumId,
                                    durationSec = durationSec,
                                )
                            ) { p ->
                                val pct = (p * 100).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    _state.update {
                                        it.copy(
                                            upload = UploadUi(
                                                active = true,
                                                text = "正在上传 ${index + 1}/${uris.size}：$displayName $pct%",
                                            )
                                        )
                                    }
                                }
                            }
                            ok++
                        } catch (e: UnauthorizedException) {
                            throw e
                        } catch (t: Throwable) {
                            failed++
                            lastError = errorText(t)
                        } finally {
                            tmp.delete()
                        }
                    }
                }
                _state.update { s ->
                    s.copy(
                        upload = UploadUi(false, null),
                        albums = s.albums.map { a ->
                            if (a.id == albumId) a.copy(mediaCount = a.mediaCount + ok) else a
                        },
                        message = when {
                            ok == 0 -> "上传失败：${lastError ?: "未知错误"}"
                            failed > 0 -> "已上传 $ok 项，$failed 项失败：$lastError"
                            else -> "已上传 $ok 项到「$albumName」"
                        },
                    )
                }
                if (ok > 0) {
                    fetchOverview(0, reset = true)
                    if (_state.value.albumsLoaded) fetchAlbums()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(upload = UploadUi(false, null)) }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
                else _state.update { it.copy(message = "上传失败：${errorText(t)}") }
            }
        }
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "heic", "heif" -> "image/heic"
            "mp4" -> "video/mp4"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "3gp" -> "video/3gpp"
            else -> "application/octet-stream"
        }
    }

    fun sharePhoto(photo: Photo) {
        if (_state.value.shareBusyId != null) {
            _state.update { it.copy(message = "正在准备分享，请稍候") }
            return
        }
        _state.update { it.copy(shareBusyId = photo.id, message = "正在准备分享…") }
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "share").apply { mkdirs() }
                    val file = File(dir, MediaSaver.fileNameFor(photo))
                    if (!file.isFile || file.length() <= 0L) {
                        val cached = if (photo.isVideo) cachedVideo(photo) else null
                        val tmp = File(dir, "${photo.id}.${System.nanoTime()}.part")
                        try {
                            if (cached != null) {
                                cached.inputStream().use { input ->
                                    tmp.outputStream().use { out -> input.copyTo(out) }
                                }
                            } else {
                                tmp.outputStream().use { out ->
                                    api.downloadOriginal(photo, out) { _, _ -> }
                                }
                            }
                            if (file.exists()) file.delete()
                            if (!tmp.renameTo(file)) {
                                tmp.copyTo(file, overwrite = true)
                                tmp.delete()
                            }
                        } catch (t: Throwable) {
                            tmp.delete()
                            throw t
                        }
                    }
                    val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                    val mime = photo.mimeType.ifBlank { if (photo.isVideo) "video/mp4" else "image/jpeg" }
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(send, "发送")
                    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    app.startActivity(chooser)
                }
                _state.update { it.copy(shareBusyId = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is UnauthorizedException) {
                    _state.update { it.copy(shareBusyId = null) }
                    forceLogout("登录已失效，请重新扫码登录")
                } else {
                    _state.update { it.copy(shareBusyId = null, message = "发送准备失败：${errorText(t)}") }
                }
            }
        }
    }

    fun refreshProfile() {
        if (!_state.value.loggedIn) return
        _state.update { it.copy(profileLoading = true) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val quota = try {
                        api.storageQuota()
                    } catch (e: UnauthorizedException) {
                        throw e
                    } catch (t: Throwable) {
                        null
                    }
                    val profile = try {
                        api.accountProfile()
                    } catch (e: UnauthorizedException) {
                        throw e
                    } catch (t: Throwable) {
                        null
                    }
                    quota to profile
                }
                _state.update { s ->
                    s.copy(
                        storageUsed = result.first?.used ?: s.storageUsed,
                        storageTotal = result.first?.total ?: s.storageTotal,
                        nickname = result.second?.nickname ?: s.nickname,
                        avatarUrl = result.second?.avatarUrl ?: s.avatarUrl,
                        profileLoading = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (t is UnauthorizedException) {
                    _state.update { it.copy(profileLoading = false) }
                    forceLogout("登录已失效，请重新扫码登录")
                } else {
                    _state.update { it.copy(profileLoading = false) }
                }
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun checkUpdate() {
        val cur = _state.value.update
        if (cur.checking || cur.downloading) return
        _state.update { it.copy(update = UpdateUi(checking = true)) }
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                @Suppress("DEPRECATION")
                val pkg = app.packageManager.getPackageInfo(app.packageName, 0)
                val currentCode = if (android.os.Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else pkg.versionCode.toLong()
                val info = withContext(Dispatchers.IO) { Updater.check() }
                if (info.versionCode > currentCode) {
                    _state.update {
                        it.copy(update = UpdateUi(
                            info = info,
                            status = "发现新版本 ${info.versionName}（${info.sourceName} ${info.latencyMs}ms）",
                        ))
                    }
                } else {
                    _state.update {
                        it.copy(update = UpdateUi(
                            upToDate = true,
                            status = "已是最新版本（${info.sourceName} ${info.latencyMs}ms）",
                        ))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(update = UpdateUi(error = "检查更新失败：${errorText(t)}")) }
            }
        }
    }

    fun downloadUpdate() {
        val info = _state.value.update.info ?: return
        if (_state.value.update.downloading) return
        _state.update { it.copy(update = it.update.copy(downloading = true, progress = 0f, error = null)) }
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val dir = File(app.filesDir, "updates").apply { mkdirs() }
                val target = File(dir, "MiCloudGallery-${info.versionName}.apk")
                withContext(Dispatchers.IO) {
                    Updater.download(info.apkUrl, target) { p ->
                        _state.update { s -> s.copy(update = s.update.copy(progress = p)) }
                    }
                    if (info.sha256.isNotBlank()) {
                        val actual = Updater.sha256(target)
                        if (!actual.equals(info.sha256, ignoreCase = true)) {
                            target.delete()
                            throw RuntimeException("安装包校验失败")
                        }
                    }
                }
                _state.update {
                    it.copy(update = it.update.copy(
                        downloading = false,
                        progress = 1f,
                        readyToInstall = target,
                        status = "下载完成，准备安装",
                    ))
                }
                installUpdate()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update {
                    it.copy(update = it.update.copy(
                        downloading = false,
                        error = "下载失败：${errorText(t)}",
                    ))
                }
            }
        }
    }

    fun installUpdate() {
        val file = _state.value.update.readyToInstall ?: return
        val app = getApplication<Application>()
        try {
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            app.startActivity(intent)
        } catch (t: Throwable) {
            _state.update { it.copy(update = it.update.copy(error = "无法启动安装：${t.message ?: "未知错误"}")) }
        }
    }
}
