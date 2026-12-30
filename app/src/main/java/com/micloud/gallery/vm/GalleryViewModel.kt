package com.micloud.gallery.vm

import com.micloud.gallery.data.AccountStorageDetail
import com.micloud.gallery.data.CastDevice
import com.micloud.gallery.data.DlnaCast
import com.micloud.gallery.data.DlnaMediaServer
import com.micloud.gallery.data.PdfExporter
import com.micloud.gallery.data.ChangelogRepository
import com.micloud.gallery.data.ReleaseNote
import com.micloud.gallery.ui.Changelog
import java.util.UUID
import kotlinx.coroutines.delay
import com.micloud.gallery.data.WebDavClient
import com.micloud.gallery.data.NasDiscovery
import com.micloud.gallery.data.NasClients
import com.micloud.gallery.data.NasStore
import com.micloud.gallery.data.NasDiscovered
import com.micloud.gallery.data.NasProtocol
import com.micloud.gallery.data.NasEntry
import com.micloud.gallery.data.NasTarget
import java.io.RandomAccessFile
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
import com.micloud.gallery.data.DemoData
import com.micloud.gallery.data.OpenListClient
import com.micloud.gallery.data.OpenListEntry
import com.micloud.gallery.data.PhotoCache
import com.micloud.gallery.data.Photo
import com.micloud.gallery.data.TrashItem
import com.micloud.gallery.data.AccountProfileInfo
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

private const val PRIVATE_ALBUM_ID = "1000"

sealed interface Screen {
    data object Home : Screen
    data class AlbumDetail(val album: Album) : Screen
    data class Viewer(val photos: List<Photo>, val index: Int, val from: Screen) : Screen
    data object Settings : Screen
    data object Account : Screen
    data object AppSettings : Screen
    data object About : Screen
    data object Storage : Screen
    data object OpenList : Screen
    data object Feedback : Screen
    data object OssLicenses : Screen
    data object Developer : Screen
    data object DeveloperLogs : Screen
    data object RecycleBin : Screen
    data object Nas : Screen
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
    val progress: Float? = null,
)

data class TransferUi(
    val active: Boolean = false,
    val title: String = "",
    val detail: String? = null,
    val progress: Float? = null,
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

data class OpenListConfig(
    val baseUrl: String = "",
    val username: String = "",
    val password: String = "",
    val remoteDir: String = "/MiCloudGallery",
)

data class OpenListUi(
    val config: OpenListConfig = OpenListConfig(),
    val testing: Boolean = false,
    val status: String? = null,
    val loadingRemote: Boolean = false,
    val remoteFiles: List<OpenListEntry> = emptyList(),
    val busy: Boolean = false,
    val progress: Float? = null,
    val progressText: String? = null,
)

data class NasUi(
    val targets: List<NasTarget> = emptyList(),
    val status: String? = null,
    val testing: Boolean = false,
    val loadingRemote: Boolean = false,
    val remoteEntries: List<NasEntry> = emptyList(),
    val remotePath: String = "",
    val busy: Boolean = false,
    val progress: Float? = null,
    val progressText: String? = null,
    val discovered: List<NasDiscovered> = emptyList(),
    val discovering: Boolean = false,
    val certFingerprint: String? = null,
)

data class LivePhotoUi(
    val photoId: String? = null,
    val preparing: Boolean = false,
    val path: String? = null,
    val error: String? = null,
)

data class TrashUi(
    val items: List<TrashItem> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val end: Boolean = true,
    val cursor: String = "0",
    val error: String? = null,
    val busyId: String? = null,
)

data class CastUi(
    val dialogOpen: Boolean = false,
    val discovering: Boolean = false,
    val devices: List<CastDevice> = emptyList(),
    val error: String? = null,
    val busy: Boolean = false,
    val castingPhotoId: String? = null,
    val castingDeviceName: String? = null,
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
    val storageDetails: List<AccountStorageDetail> = emptyList(),
    val storageLevel: String? = null,
    val profileLoading: Boolean = false,
    val cacheSizeBytes: Long? = null,
    val thumbCacheBytes: Long? = null,
    val videoCacheBytes: Long? = null,
    val themeMode: String = "system",
    val hapticLevel: String = "medium",
    val updateChannel: String = "stable",
    val showChangelog: Boolean = true,
    val cacheThumbnails: Boolean = true,
    val albumLayout: String = "list",
    val devUnlocked: Boolean = false,
    val demoMode: Boolean = false,
    val accountInfo: AccountProfileInfo? = null,
    val openList: OpenListUi = OpenListUi(),
    val nas: NasUi = NasUi(),
    val trash: TrashUi = TrashUi(),
    val livePhoto: LivePhotoUi = LivePhotoUi(),
    val actualSizes: Map<String, Long> = emptyMap(),
    val batchBusy: Boolean = false,
    val upload: UploadUi = UploadUi(),
    val transfer: TransferUi = TransferUi(),
    val changelog: ReleaseNote = Changelog.current,
    val cast: CastUi = CastUi(),
    val renameBusyId: String? = null,
    val pdfBusyId: String? = null,
    val sharePickerOpen: Boolean = false,
    val pendingShareUris: List<Uri> = emptyList(),
    val message: String? = null,
)

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    private val store = CredentialStore(app)
    private val prefs = UiPrefs(app)
    private val api = GalleryApi(store)
    private val nasStore = NasStore(app)
    private var nasDiscovery: NasDiscovery? = null
    private var nasDiscoverJob: Job? = null
    private val _state = MutableStateFlow(
        GalleryUiState(
            sortBy = prefs.sortBy(),
            grouped = prefs.grouped(),
            favoriteIds = prefs.favorites(),
            themeMode = prefs.themeMode(),
            hapticLevel = prefs.hapticLevel(),
            updateChannel = prefs.updateChannel(),
            showChangelog = prefs.showChangelog(),
            actualSizes = prefs.actualSizes(),
            cacheThumbnails = prefs.cacheThumbnails(),
            albumLayout = prefs.albumLayout(),
            devUnlocked = prefs.devUnlocked(),
            demoMode = prefs.demoMode(),
            openList = OpenListUi(
                config = OpenListConfig(
                    baseUrl = prefs.openListBaseUrl(),
                    username = prefs.openListUser(),
                    password = prefs.openListPass(),
                    remoteDir = prefs.openListDir(),
                )
            ),
        )
    )
    val state = _state.asStateFlow()

    private var qrJob: Job? = null
    private var overviewJob: Job? = null
    private var albumsJob: Job? = null
    private var albumJob: Job? = null
    private var trashJob: Job? = null
    private var changelogJob: Job? = null
    private var castJob: Job? = null
    private var pdfJob: Job? = null
    private var castServer: DlnaMediaServer? = null
    private var liveJob: Job? = null
    private var liveToken = 0
    private var downloadJob: Job? = null
    private var videoJob: Job? = null
    private var videoLoadToken = 0
    private var albumsSynced = false
    private var albumCache: Pair<String, AlbumDetailUi>? = null
    private val downloadedCache = mutableMapOf<String, Boolean>()
    private var downloadedCheckId: String? = null

    init {
        runCatching { nasStore.loadTargets() }.getOrDefault(emptyList()).let { list ->
            _state.update { it.copy(nas = it.nas.copy(targets = list)) }
        }
        if (prefs.demoMode()) {
            startDemoState()
        } else {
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
        refreshChangelog()
    }

    private fun startDemoState() {
        val photos = DemoData.photos()
        val albums = DemoData.albums()
        _state.update {
            it.copy(
                loggedIn = true,
                userId = "demo_10001",
                nickname = "演示模式",
                avatarUrl = null,
                screen = Screen.Home,
                tab = 0,
                photos = photos,
                albums = albums,
                photosLoading = false,
                photosError = null,
                photosEnd = true,
                photosNextPage = 1,
                albumsLoaded = true,
                albumsLoading = false,
                albumsError = null,
                storageUsed = 12L * 1024 * 1024 * 1024,
                storageTotal = 64L * 1024 * 1024 * 1024,
                storageDetails = listOf(
                    AccountStorageDetail("GalleryImage", 7L * 1024 * 1024 * 1024),
                    AccountStorageDetail("GalleryVideo", 4L * 1024 * 1024 * 1024),
                    AccountStorageDetail("Drive", 1L * 1024 * 1024 * 1024),
                ),
                storageLevel = "1",
                profileLoading = false,
                qr = QrUi.Idle,
            )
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
                openPendingSharePickerIfNeeded()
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
        PhotoCache.clear(getApplication())
        com.micloud.gallery.ui.RemoteImage.clearThumbs(getApplication())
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
        PhotoCache.clear(getApplication())
        com.micloud.gallery.ui.RemoteImage.clearThumbs(getApplication())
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
        castJob?.cancel(); castJob = null
        pdfJob?.cancel(); pdfJob = null
        runCatching { castServer?.close() }
        castServer = null
        downloadJob?.cancel(); downloadJob = null
        videoLoadToken++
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

    fun setAlbumLayout(value: String) {
        prefs.setAlbumLayout(value)
        _state.update { it.copy(albumLayout = value) }
    }

    fun setThemeMode(value: String) {
        prefs.setThemeMode(value)
        _state.update { it.copy(themeMode = value) }
    }

    fun setHapticLevel(value: String) {
        prefs.setHapticLevel(value)
        _state.update { it.copy(hapticLevel = value) }
    }

    private fun dedupePhotos(list: List<Photo>): List<Photo> {
        if (list.size < 2) return list
        val byId = LinkedHashMap<String, Photo>(list.size)
        for (p in list) byId[p.id] = p
        return if (byId.size == list.size) list else byId.values.toList()
    }

    private fun recordActualSize(id: String, size: Long) {
        if (id.isBlank() || size <= 0L) return
        prefs.saveActualSize(id, size)
        _state.update { it.copy(actualSizes = it.actualSizes + (id to size)) }
    }

    fun setShowChangelog(value: Boolean) {
        prefs.setShowChangelog(value)
        _state.update { it.copy(showChangelog = value) }
    }

    fun setUpdateChannel(value: String) {
        prefs.setUpdateChannel(value)
        _state.update { it.copy(updateChannel = value, update = UpdateUi()) }
    }

    fun setCacheThumbnails(value: Boolean) {
        prefs.setCacheThumbnails(value)
        if (!value) runCatching { com.micloud.gallery.ui.RemoteImage.clearThumbs(getApplication()) }
        com.micloud.gallery.ui.RemoteImage.notifySettingChanged()
        _state.update { it.copy(cacheThumbnails = value) }
        refreshCacheInfo()
    }

    fun setDemoMode(value: Boolean) {
        prefs.setDemoMode(value)
        _state.update { it.copy(demoMode = value, message = if (value) "已开启演示模式，下次启动生效" else "已关闭演示模式，下次启动恢复云端加载") }
    }

    fun unlockDeveloper() {
        prefs.setDevUnlocked(true)
        _state.update { it.copy(devUnlocked = true, message = "已开启开发者选项") }
    }

    fun navigate(screen: Screen) {
        _state.update { it.copy(screen = screen) }
        if (screen == Screen.AppSettings || screen == Screen.Storage) refreshCacheInfo()
        if (screen == Screen.Settings || screen == Screen.Account || screen == Screen.Storage) refreshProfile()
    }

    // ------------------------------------------------------------- home

    private fun startHomeLoading() {
        if (_state.value.demoMode) {
            startDemoState()
            return
        }
        overviewJob?.cancel()
        albumsJob?.cancel()
        albumJob?.cancel()
        val cachedPhotos = dedupePhotos(PhotoCache.loadPhotos(getApplication()))
        val cachedAlbums = PhotoCache.loadAlbums(getApplication())
        _state.update {
            it.copy(
                screen = Screen.Home,
                albumView = null,
                albums = cachedAlbums,
                albumsLoaded = cachedAlbums.isNotEmpty(),
                albumsLoading = false,
                albumsError = null,
                photos = cachedPhotos,
                photosLoading = true,
                photosError = null,
                photosEnd = false,
                photosNextPage = 0,
            )
        }
        albumsSynced = false
        fetchOverview(0, reset = true)
        if (_state.value.tab == 1) fetchAlbums()
    }

    fun refresh() {
        if (!_state.value.loggedIn) return
        if (_state.value.demoMode) {
            startDemoState()
            _state.update { it.copy(message = "演示模式已重置示例数据") }
            return
        }
        startHomeLoading()
    }

    fun setTab(tab: Int) {
        _state.update { it.copy(tab = tab) }
        val s = _state.value
        if (tab == 1 && s.loggedIn && !s.demoMode && !albumsSynced && !s.albumsLoading) {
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
                    val merged = if (reset) dedupePhotos(res.items) else dedupePhotos(s.photos + res.items)
                    s.copy(
                        photos = merged,
                        photosLoading = false,
                        photosError = null,
                        photosEnd = res.isLastPage,
                        photosNextPage = page + 1,
                    )
                }
                if (reset && !_state.value.demoMode) {
                    val snapshotPhotos = _state.value.photos
                    val snapshotAlbums = _state.value.albums
                    withContext(Dispatchers.IO) { PhotoCache.save(getApplication(), snapshotPhotos, snapshotAlbums) }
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
                val list = withContext(Dispatchers.IO) { api.albums().filterNot { it.id == PRIVATE_ALBUM_ID } }
                albumsSynced = true
                _state.update {
                    it.copy(
                        albums = list,
                        albumsLoaded = true,
                        albumsLoading = false,
                        albumsError = null,
                    )
                }
                if (!_state.value.demoMode) {
                    val snapshotPhotos = _state.value.photos
                    withContext(Dispatchers.IO) { PhotoCache.save(getApplication(), snapshotPhotos, list) }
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

    fun openPrivateAlbum() {
        if (prefs.demoMode()) {
            _state.update { it.copy(message = "演示模式不支持私密相册") }
            return
        }
        val album = Album(
            id = PRIVATE_ALBUM_ID,
            name = "私密相册",
            mediaCount = 0,
            thumbnail = null,
            updatedAt = System.currentTimeMillis(),
        )
        openAlbum(album)
    }

    // ------------------------------------------------------------- album detail

    fun openAlbum(album: Album) {
        albumJob?.cancel()
        if (_state.value.demoMode) {
            val demo = AlbumDetailUi(
                album = album,
                photos = DemoData.photos().filter { it.albumId == album.id },
                loading = false,
                end = true,
                nextPage = 1,
            )
            _state.update { it.copy(screen = Screen.AlbumDetail(album), albumView = demo) }
            return
        }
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
                    val merged = if (reset) dedupePhotos(res.items) else dedupePhotos(av.photos + res.items)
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

    fun prepareLivePhoto(photo: Photo) {
        if (!photo.looksLikeLivePhoto) return
        val cur = _state.value.livePhoto
        if (cur.photoId == photo.id && (cur.preparing || cur.path != null)) return
        liveJob?.cancel()
        val token = ++liveToken
        _state.update { it.copy(livePhoto = LivePhotoUi(photoId = photo.id, preparing = true)) }
        val app = getApplication<Application>()
        liveJob = viewModelScope.launch {
            try {
                val dir = File(app.cacheDir, "live_cache").apply { mkdirs() }
                val orig = File(dir, "${photo.id}.orig")
                val mp4 = File(dir, "${photo.id}.mp4")
                if (!mp4.isFile || mp4.length() <= 8L) {
                    withContext(Dispatchers.IO) {
                        if (!orig.isFile || orig.length() <= 0L) {
                            api.downloadToFile(
                                photo = photo,
                                target = orig,
                                resume = true,
                                isCancelled = { token != liveToken || !isActive },
                            ) { _, _ -> }
                        }
                        if (!extractMicroVideo(orig, mp4)) {
                            val kb = (orig.length() / 1024).coerceAtLeast(1)
                            throw ApiException("未找到内嵌实况视频：云端原图仅 $kb KB，可能只保存了静态图")
                        }
                    }
                }
                if (token != liveToken) return@launch
                recordActualSize(photo.id, orig.length())
                _state.update { it.copy(livePhoto = LivePhotoUi(photoId = photo.id, preparing = false, path = mp4.absolutePath)) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (token != liveToken) return@launch
                _state.update {
                    it.copy(
                        livePhoto = LivePhotoUi(photoId = photo.id, preparing = false, error = errorText(t)),
                        message = "实况照片加载失败：${errorText(t)}",
                    )
                }
            }
        }
    }

    private fun extractMicroVideo(orig: File, out: File): Boolean {
        if (!orig.isFile || orig.length() < 128L) return false
        out.delete()
        val len = orig.length()
        fun copyFrom(start: Long): Boolean {
            if (start < 0 || start >= len - 8) return false
            return try {
                RandomAccessFile(orig, "r").use { raf ->
                    raf.seek(start)
                    val head = ByteArray(minOf(64L, len - start).toInt())
                    raf.readFully(head)
                    if (!head.toString(Charsets.ISO_8859_1).contains("ftyp")) return false
                    raf.seek(start)
                    out.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = raf.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                        }
                    }
                    out.length() > 8L
                }
            } catch (t: Throwable) {
                false
            }
        }
        val headLen = minOf(len, 2L * 1024 * 1024).toInt()
        val head = ByteArray(headLen)
        runCatching { RandomAccessFile(orig, "r").use { it.readFully(head) } }
        val text = head.toString(Charsets.ISO_8859_1)
        // Android Motion Photo (MotionPhoto v1/v2)：Container Directory 中声明 video/mp4 的 Item:Length
        val mp4Idx = text.indexOf("video/mp4")
        if (mp4Idx >= 0) {
            val sub = text.substring(mp4Idx, minOf(text.length, mp4Idx + 260))
            Regex("Length=\"([0-9]{1,12})\"").find(sub)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { lenMp4 ->
                if (copyFrom(len - lenMp4)) return true
            }
        }
        val keyIdx = listOf("MicroVideoOffset", "MotionPhotoOffset", "MicroVideo", "MotionPhoto")
            .map { text.indexOf(it) }
            .firstOrNull { it >= 0 }
        if (keyIdx != null) {
            val sub = text.substring(keyIdx, minOf(text.length, keyIdx + 160))
            Regex("[0-9]{1,12}").find(sub)?.value?.toLongOrNull()?.let { arg ->
                if (copyFrom(len - arg)) return true
                if (copyFrom(arg)) return true
            }
        }
        val needle = "ftyp".toByteArray(Charsets.ISO_8859_1)
        var found = -1L
        runCatching {
            RandomAccessFile(orig, "r").use { raf ->
                val buf = ByteArray(512 * 1024)
                var pos = 0L
                var carry = ByteArray(0)
                while (pos < len) {
                    val n = raf.read(buf)
                    if (n <= 0) break
                    val chunk = carry + buf.copyOf(n)
                    var idx = -1
                    for (i in 0..(chunk.size - needle.size)) {
                        var ok = true
                        for (j in needle.indices) {
                            if (chunk[i + j] != needle[j]) { ok = false; break }
                        }
                        if (ok) { idx = i; break }
                    }
                    if (idx >= 0) {
                        found = pos - carry.size + idx
                        break
                    }
                    carry = if (chunk.size >= needle.size) chunk.copyOfRange(chunk.size - needle.size, chunk.size) else chunk
                    pos += n
                }
            }
        }
        if (found >= 4 && copyFrom(found - 4)) return true
        return false
    }

    fun onViewerPageChanged(photo: Photo) {
        val v = _state.value.video
        if (v.photoId != null && v.photoId != photo.id) cancelVideo()
        if (photo.isVideo && cachedVideo(photo) != null) {
            val cur = _state.value.video
            if (cur.photoId != photo.id || cur.phase != VideoPhase.Ready) prepareVideo(photo)
        }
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
        if (_state.value.demoMode && (photo.thumbnail ?: "").startsWith("demo://")) {
            videoJob?.cancel()
            videoLoadToken++
            _state.update { it.copy(video = VideoUi(photoId = photo.id, phase = VideoPhase.Failed, error = "演示模式：示例视频不可播放")) }
            return
        }
        val v = _state.value.video
        if (v.photoId == photo.id && (v.phase == VideoPhase.Preparing || v.phase == VideoPhase.Ready)) {
            return
        }
        videoJob?.cancel()
        val token = ++videoLoadToken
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
                        api.downloadOriginal(photo, out, isCancelled = { token != videoLoadToken || !isActive }) { done, total ->
                            if (total > 0) {
                                val pct = ((done.toFloat() / total) * 100).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    _state.update { s ->
                                        if (s.video.photoId == photo.id && token == videoLoadToken) {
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
                if (token != videoLoadToken) {
                    tmp.delete()
                    return@launch
                }
                _state.update { s ->
                    if (s.video.photoId == photo.id && token == videoLoadToken) {
                        s.copy(video = VideoUi(photo.id, VideoPhase.Ready, path = target.absolutePath))
                    } else s
                }
            } catch (e: CancellationException) {
                tmp.delete()
                throw e
            } catch (t: Throwable) {
                tmp.delete()
                if (token != videoLoadToken) return@launch
                if (t is UnauthorizedException) {
                    _state.update { it.copy(video = VideoUi()) }
                    forceLogout("登录已失效，请重新扫码登录")
                } else {
                    _state.update { s ->
                        if (s.video.photoId == photo.id && token == videoLoadToken) {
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
        videoLoadToken++
        videoJob?.cancel()
        videoJob = null
        if (_state.value.video.phase != VideoPhase.Idle) {
            _state.update { it.copy(video = VideoUi()) }
        }
    }

    private fun replacePhotoEverywhere(s: GalleryUiState, replacement: Photo): GalleryUiState {
        fun mapList(list: List<Photo>): List<Photo> =
            if (list.any { it.id == replacement.id }) list.map { if (it.id == replacement.id) replacement else it } else list
        val viewer = s.screen as? Screen.Viewer
        return s.copy(
            photos = mapList(s.photos),
            albumView = s.albumView?.let { it.copy(photos = mapList(it.photos)) },
            screen = viewer?.let { v -> v.copy(photos = mapList(v.photos)) } ?: s.screen,
        )
    }

    fun renamePhoto(photo: Photo, newFileName: String) {
        val name = newFileName.trim()
        if (name.isBlank()) {
            _state.update { it.copy(message = "文件名不能为空") }
            return
        }
        if (name.contains('/') || name.contains('\\')) {
            _state.update { it.copy(message = "文件名不能包含斜杠") }
            return
        }
        if (_state.value.renameBusyId != null) return
        _state.update { it.copy(renameBusyId = photo.id) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { api.renamePhoto(photo, name) }
                val title = name.substringBeforeLast('.', name)
                val replacement = photo.copy(fileName = name, title = title)
                _state.update { s ->
                    replacePhotoEverywhere(s, replacement).copy(
                        renameBusyId = null,
                        message = "已重命名为「$name」",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(renameBusyId = null, message = "重命名失败：${errorText(t)}") }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
            }
        }
    }

    fun addPhotoToAlbum(photo: Photo, albumId: String) {
        val name = _state.value.albums.firstOrNull { it.id == albumId }?.name ?: "目标相册"
        if (photo.albumId == albumId) {
            _state.update { it.copy(message = "该${if (photo.isVideo) "视频" else "照片"}已在「$name」中") }
            return
        }
        batchCopyPhotos(listOf(photo), albumId)
    }

    fun generatePdf(photo: Photo) {
        if (photo.isVideo) {
            _state.update { it.copy(message = "仅支持照片生成 PDF") }
            return
        }
        if (_state.value.pdfBusyId != null) {
            _state.update { it.copy(message = "正在生成 PDF，请稍候") }
            return
        }
        _state.update { it.copy(pdfBusyId = photo.id) }
        pdfJob = viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val name = withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "pdf_tmp").apply { mkdirs() }
                    val src = File(dir, "${photo.id}.src")
                    if (!src.isFile || src.length() <= 0L) {
                        api.downloadToFile(
                            photo = photo,
                            target = src,
                            resume = true,
                            isCancelled = { !isActive },
                        ) { _, _ -> }
                    }
                    PdfExporter.export(app, src, photo.displayName)
                }
                _state.update { it.copy(pdfBusyId = null, message = "已生成 PDF：下载/MiCloudGallery/$name") }
            } catch (e: CancellationException) {
                _state.update { it.copy(pdfBusyId = null) }
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(pdfBusyId = null, message = "生成 PDF 失败：${errorText(t)}") }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
            }
        }
    }

    fun openCastDialog(photo: Photo) {
        if (prefs.demoMode()) {
            _state.update { it.copy(message = "演示模式不支持投屏") }
            return
        }
        castJob?.cancel()
        _state.update {
            it.copy(
                cast = it.cast.copy(
                    dialogOpen = true,
                    discovering = true,
                    devices = emptyList(),
                    error = null,
                    busy = false,
                )
            )
        }
        val app = getApplication<Application>()
        castJob = viewModelScope.launch {
            try {
                val devices = withContext(Dispatchers.IO) { DlnaCast.discover(app) }
                _state.update { it.copy(cast = it.cast.copy(discovering = false, devices = devices, error = null)) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(cast = it.cast.copy(discovering = false, error = errorText(t))) }
            }
        }
    }

    fun dismissCastDialog() {
        castJob?.cancel()
        _state.update { it.copy(cast = it.cast.copy(dialogOpen = false, discovering = false, error = null)) }
    }

    fun castPhoto(photo: Photo, device: CastDevice) {
        castJob?.cancel()
        _state.update { it.copy(cast = it.cast.copy(dialogOpen = false, discovering = false, busy = true, error = null)) }
        castJob = viewModelScope.launch {
            var created: DlnaMediaServer? = null
            try {
                val app = getApplication<Application>()
                val pair = withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "cast_cache").apply { mkdirs() }
                    val ext = MediaSaver.fileNameFor(photo).substringAfterLast('.', "jpg")
                    val file = File(dir, "${photo.id}.$ext")
                    if (!file.isFile || file.length() <= 0L) {
                        api.downloadToFile(
                            photo = photo,
                            target = file,
                            resume = true,
                            isCancelled = { !isActive },
                        ) { _, _ -> }
                    }
                    val mime = photo.mimeType.ifBlank { if (photo.isVideo) "video/mp4" else "image/jpeg" }
                    val srv = DlnaMediaServer(file, mime)
                    created = srv
                    srv to mime
                }
                val server = pair.first
                val mime = pair.second
                val url = server.url()
                withContext(Dispatchers.IO) { DlnaCast.cast(device, url, mime, photo.displayName) }
                runCatching { castServer?.close() }
                castServer = server
                created = null
                _state.update {
                    it.copy(
                        cast = it.cast.copy(
                            busy = false,
                            castingPhotoId = photo.id,
                            castingDeviceName = device.name,
                        ),
                        message = "已投屏到「${device.name}」",
                    )
                }
            } catch (e: CancellationException) {
                created?.let { runCatching { it.close() } }
                _state.update { it.copy(cast = it.cast.copy(busy = false)) }
                throw e
            } catch (t: Throwable) {
                created?.let { runCatching { it.close() } }
                val msg = "投屏失败：${errorText(t)}"
                _state.update { s ->
                    s.copy(
                        cast = s.cast.copy(busy = false, error = msg, dialogOpen = true),
                        message = msg,
                    )
                }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
            }
        }
    }

    fun stopCast() {
        castJob?.cancel()
        runCatching { castServer?.close() }
        castServer = null
        _state.update {
            it.copy(
                cast = it.cast.copy(
                    discovering = false,
                    busy = false,
                    error = null,
                    castingPhotoId = null,
                    castingDeviceName = null,
                ),
                message = "已停止投屏",
            )
        }
    }

    // ------------------------------------------------------------- download

    fun savePhoto(photo: Photo) {
        if (_state.value.download.photoId != null) {
            _state.update { it.copy(message = "正在保存其他文件，请稍候") }
            return
        }
        _state.update {
            it.copy(
                download = DownloadUi(photoId = photo.id, progress = null),
            )
        }
        val app = getApplication<Application>()
        downloadJob = viewModelScope.launch {
            val tmpDir = File(app.cacheDir, "save_tmp").apply { mkdirs() }
            val tmp = File(tmpDir, "${photo.id}.part")
            try {
                if (withContext(Dispatchers.IO) { MediaSaver.exists(app, photo) }) {
                    downloadedCache[photo.id] = true
                    _state.update {
                        it.copy(
                            download = DownloadUi(),
                            downloadedPhotoId = photo.id,
                            downloaded = true,
                            message = "该${if (photo.isVideo) "视频" else "照片"}已保存过，无需重复保存",
                        )
                    }
                    return@launch
                }
                val saved = withContext(Dispatchers.IO) {
                    val cached = if (photo.isVideo) cachedVideo(photo) else null
                    val source: File = if (cached != null) {
                        _state.update {
                            it.copy(
                                download = DownloadUi(photoId = photo.id, progress = 1f),
                            )
                        }
                        cached
                    } else {
                        api.downloadToFile(
                            photo = photo,
                            target = tmp,
                            resume = tmp.length() > 0,
                            isCancelled = { !isActive },
                        ) { done, total ->
                            if (total > 0) {
                                val pct = ((done.toFloat() / total) * 100).toInt().coerceIn(0, 100)
                                _state.update {
                                    it.copy(
                                        download = DownloadUi(photoId = photo.id, progress = pct / 100f),
                                    )
                                }
                            }
                        }
                        tmp
                    }
                    val actualSize = source.length()
                    val result = MediaSaver.save(app, photo) { out ->
                        source.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
                    }
                    recordActualSize(photo.id, actualSize)
                    if (photo.isVideo && source == tmp) {
                        val cacheTarget = videoCacheFile(photo)
                        if (cacheTarget.exists()) cacheTarget.delete()
                        if (!tmp.renameTo(cacheTarget)) {
                            tmp.copyTo(cacheTarget, overwrite = true)
                            tmp.delete()
                        }
                    }
                    result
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
                runCatching { if (tmp.exists()) tmp.delete() }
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

    private fun dirBytes(dir: File): Long = dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

    private fun cacheBytes(): Long {
        val app = getApplication<Application>()
        return listOf("image_cache", "video_cache").sumOf { name -> dirBytes(File(app.cacheDir, name)) }
    }

    fun refreshCacheInfo() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val (total, thumb, video) = withContext(Dispatchers.IO) {
                val t = com.micloud.gallery.ui.RemoteImage.thumbBytes(app)
                val v = dirBytes(File(app.cacheDir, "video_cache"))
                Triple(cacheBytes(), t, v)
            }
            _state.update { it.copy(cacheSizeBytes = total, thumbCacheBytes = thumb, videoCacheBytes = video) }
        }
    }

    fun clearThumbCache() {
        viewModelScope.launch {
            try {
                val freed = withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    com.micloud.gallery.ui.RemoteImage.clearThumbs(app) + (if (prefs.cacheThumbnails()) 0L else 0L)
                }
                com.micloud.gallery.ui.RemoteImage.notifySettingChanged()
                _state.update { it.copy(thumbCacheBytes = 0L, message = "已清除缩略图缓存 ${Formatter.formatShortFileSize(getApplication(), freed)}") }
                refreshCacheInfo()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(message = "清除缩略图缓存失败：${errorText(t)}") }
            }
        }
    }

    fun clearVideoCache() {
        videoLoadToken++
        videoJob?.cancel()
        videoJob = null
        viewModelScope.launch {
            try {
                val freed = withContext(Dispatchers.IO) {
                    val dir = File(getApplication<Application>().cacheDir, "video_cache")
                    val total = dirBytes(dir)
                    dir.listFiles()?.forEach { runCatching { it.delete() } }
                    total
                }
                _state.update {
                    it.copy(video = VideoUi(), videoCacheBytes = 0L, message = "已清除视频缓存 ${Formatter.formatShortFileSize(getApplication(), freed)}")
                }
                refreshCacheInfo()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(message = "清除视频缓存失败：${errorText(t)}") }
            }
        }
    }

    fun clearCache() {
        videoLoadToken++
        videoJob?.cancel()
        videoJob = null
        viewModelScope.launch {
            try {
                val freed = withContext(Dispatchers.IO) {
                    var total = 0L
                    val app = getApplication<Application>()
                    total += com.micloud.gallery.ui.RemoteImage.clearThumbs(app)
                    PhotoCache.clear(app)
                    com.micloud.gallery.ui.RemoteImage.notifySettingChanged()
                    listOf("image_cache", "video_cache").forEach { name ->
                        val dir = File(app.cacheDir, name)
                        total += dirBytes(dir)
                        dir.listFiles()?.forEach { file -> if (!file.isDirectory) file.delete() }
                    }
                    total
                }
                _state.update {
                    it.copy(
                        video = VideoUi(),
                        cacheSizeBytes = 0L,
                        thumbCacheBytes = 0L,
                        videoCacheBytes = 0L,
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

    // ------------------------------------------------------------- NAS

    fun nasSaveTarget(target: NasTarget) {
        val id = target.id.ifBlank { UUID.randomUUID().toString() }
        val saved = target.copy(id = id, host = target.host.trim(), username = target.username.trim())
        val list = _state.value.nas.targets.toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) list[idx] = saved else list.add(saved)
        nasStore.saveTargets(list)
        _state.update { it.copy(nas = it.nas.copy(targets = list, status = "已保存连接配置：${saved.name.ifBlank { saved.host }}")) }
    }

    fun nasDeleteTarget(id: String) {
        val list = _state.value.nas.targets.filterNot { it.id == id }
        nasStore.saveTargets(list)
        _state.update { it.copy(nas = it.nas.copy(targets = list, status = "已删除连接配置")) }
    }

    fun nasTest(target: NasTarget) {
        if (_state.value.nas.testing) return
        _state.update { it.copy(nas = it.nas.copy(testing = true, status = "正在测试连接…")) }
        viewModelScope.launch {
            try {
                val msg = withContext(Dispatchers.IO) {
                    val client = NasClients.create(target)
                    try {
                        client.test { step ->
                            _state.update { it.copy(nas = it.nas.copy(status = step)) }
                        }
                    } finally {
                        runCatching { client.close() }
                    }
                }
                _state.update { it.copy(nas = it.nas.copy(testing = false, status = msg)) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(nas = it.nas.copy(testing = false, status = "测试失败：${t.message ?: errorText(t)}")) }
            }
        }
    }

    fun nasFetchFingerprint(target: NasTarget) {
        if (_state.value.nas.testing) return
        _state.update { it.copy(nas = it.nas.copy(testing = true, status = "正在获取服务器证书指纹…", certFingerprint = null)) }
        viewModelScope.launch {
            try {
                val fp = withContext(Dispatchers.IO) { WebDavClient.fetchCertificateFingerprint(target) }
                _state.update { it.copy(nas = it.nas.copy(testing = false, certFingerprint = fp, status = "已获取证书指纹，请确认是否信任")) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(nas = it.nas.copy(testing = false, status = "获取证书失败：${t.message ?: errorText(t)}")) }
            }
        }
    }

    fun nasTrustCertificate(target: NasTarget, fingerprint: String) {
        val updated = target.copy(trustFingerprint = fingerprint)
        nasSaveTarget(updated)
        _state.update { it.copy(nas = it.nas.copy(certFingerprint = null)) }
        nasTest(updated)
    }

    fun nasClearFingerprintPrompt() {
        _state.update { it.copy(nas = it.nas.copy(certFingerprint = null)) }
    }

    fun nasClearRemote() {
        _state.update { it.copy(nas = it.nas.copy(remoteEntries = emptyList(), remotePath = "", status = null)) }
    }

    fun nasList(target: NasTarget, path: String) {
        if (_state.value.nas.loadingRemote) return
        _state.update { it.copy(nas = it.nas.copy(loadingRemote = true, status = "正在读取 NAS 目录…")) }
        viewModelScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) {
                    val client = NasClients.create(target)
                    try { client.list(path) } finally { runCatching { client.close() } }
                }
                _state.update {
                    it.copy(
                        nas = it.nas.copy(
                            loadingRemote = false,
                            remotePath = path.trim('/'),
                            remoteEntries = entries,
                            status = "共 ${entries.size} 个项目",
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(nas = it.nas.copy(loadingRemote = false, status = "读取失败：${t.message ?: errorText(t)}")) }
            }
        }
    }

    fun nasUploadPhotos(target: NasTarget, photos: List<Photo>, remoteDir: String) {
        if (photos.isEmpty() || _state.value.nas.busy) return
        if (_state.value.demoMode) {
            _state.update { it.copy(nas = it.nas.copy(status = "演示模式下不支持上传")) }
            return
        }
        val dir = remoteDir.trim().trim('/')
        _state.update {
            it.copy(nas = it.nas.copy(busy = true, progress = 0f, progressText = "准备上传…", status = null))
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val tmpDir = File(app.cacheDir, "nas_tmp").apply { mkdirs() }
            var ok = 0
            try {
                val client = withContext(Dispatchers.IO) { NasClients.create(target) }
                try {
                    for ((index, photo) in photos.withIndex()) {
                        val tmp = File(tmpDir, "up_${photo.id}.part")
                        try {
                            _state.update {
                                it.copy(nas = it.nas.copy(progressText = "正在下载云端原文件 ${index + 1}/${photos.size}：${photo.displayName}"))
                            }
                            withContext(Dispatchers.IO) {
                                api.downloadToFile(
                                    photo = photo,
                                    target = tmp,
                                    resume = tmp.length() > 0L,
                                    isCancelled = { false },
                                ) { done, total ->
                                    if (total > 0) {
                                        val p = 0.35f * (done.toFloat() / total).coerceIn(0f, 1f)
                                        val overall = ((index + p) / photos.size).coerceIn(0f, 1f)
                                        _state.update { it.copy(nas = it.nas.copy(progress = overall)) }
                                    }
                                }
                            }
                            val safeName = photo.displayName.replace('/', '_').replace('\\', '_')
                            val remoteName = if (safeName.contains('.')) safeName else "${photo.id}.jpg"
                            val remotePath = if (dir.isEmpty()) remoteName else "$dir/$remoteName"
                            val size = tmp.length()
                            withContext(Dispatchers.IO) {
                                tmp.inputStream().use { input ->
                                    client.upload(remotePath, input, size) { p ->
                                        val overall = ((index + 0.35f + 0.65f * p.coerceIn(0f, 1f)) / photos.size).coerceIn(0f, 1f)
                                        _state.update {
                                            it.copy(nas = it.nas.copy(progress = overall, progressText = "正在上传 ${index + 1}/${photos.size}：${photo.displayName}"))
                                        }
                                    }
                                }
                            }
                            ok++
                        } finally {
                            runCatching { tmp.delete() }
                        }
                    }
                } finally {
                    runCatching { client.close() }
                }
                _state.update {
                    it.copy(
                        nas = it.nas.copy(busy = false, progress = 1f, progressText = null, status = "已上传 $ok 项到 NAS"),
                        message = "已上传 $ok 项到 NAS",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        nas = it.nas.copy(busy = false, progressText = null, status = "上传中断（已成功 $ok 项）：${t.message ?: errorText(t)}"),
                        message = "NAS 上传失败：${t.message ?: errorText(t)}",
                    )
                }
            }
        }
    }

    fun nasDownloadEntries(target: NasTarget, entries: List<NasEntry>, remoteDir: String) {
        val files = entries.filter { !it.isDir }
        if (files.isEmpty() || _state.value.nas.busy) return
        val dir = remoteDir.trim().trim('/')
        _state.update {
            it.copy(nas = it.nas.copy(busy = true, progress = 0f, progressText = "准备下载…", status = null))
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val tmpDir = File(app.cacheDir, "nas_tmp").apply { mkdirs() }
            var ok = 0
            try {
                val client = withContext(Dispatchers.IO) { NasClients.create(target) }
                try {
                    for ((index, entry) in files.withIndex()) {
                        val tmp = File(tmpDir, "down_${System.nanoTime()}.part")
                        try {
                            val remotePath = if (dir.isEmpty()) entry.name else "$dir/${entry.name}"
                            withContext(Dispatchers.IO) {
                                tmp.outputStream().use { out ->
                                    client.download(remotePath, out) { p ->
                                        val overall = ((index + p.coerceIn(0f, 1f)) / files.size).coerceIn(0f, 1f)
                                        _state.update {
                                            it.copy(nas = it.nas.copy(progress = overall, progressText = "正在下载 ${index + 1}/${files.size}：${entry.name}"))
                                        }
                                    }
                                }
                            }
                            val mime = when {
                                entry.name.endsWith(".png", true) -> "image/png"
                                entry.name.endsWith(".webp", true) -> "image/webp"
                                entry.name.endsWith(".gif", true) -> "image/gif"
                                entry.name.endsWith(".heic", true) || entry.name.endsWith(".heif", true) -> "image/heif"
                                entry.name.endsWith(".mp4", true) -> "video/mp4"
                                entry.name.endsWith(".mov", true) -> "video/quicktime"
                                entry.name.endsWith(".webm", true) -> "video/webm"
                                else -> "image/jpeg"
                            }
                            withContext(Dispatchers.IO) {
                                MediaSaver.saveExternal(app, entry.name, mime) { out ->
                                    tmp.inputStream().use { it.copyTo(out, 64 * 1024) }
                                }
                            }
                            ok++
                        } finally {
                            runCatching { tmp.delete() }
                        }
                    }
                } finally {
                    runCatching { client.close() }
                }
                _state.update {
                    it.copy(
                        nas = it.nas.copy(busy = false, progress = 1f, progressText = null, status = "已下载 $ok 个文件到本机相册"),
                        message = "已从 NAS 下载 $ok 个文件",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        nas = it.nas.copy(busy = false, progressText = null, status = "下载中断（已成功 $ok 个）：${t.message ?: errorText(t)}"),
                        message = "NAS 下载失败：${t.message ?: errorText(t)}",
                    )
                }
            }
        }
    }

    fun nasDiscover() {
        nasDiscoverJob?.cancel()
        runCatching { nasDiscovery?.stop() }
        _state.update { it.copy(nas = it.nas.copy(discovering = true, discovered = emptyList(), status = "正在搜索局域网 NAS…")) }
        val discovery = NasDiscovery(
            context = getApplication(),
            onFound = { item ->
                _state.update { s ->
                    val exists = s.nas.discovered.any { it.host == item.host && it.port == item.port && it.protocol == item.protocol }
                    if (exists) s else s.copy(nas = s.nas.copy(discovered = s.nas.discovered + item))
                }
            },
            onFinished = {
                _state.update { it.copy(nas = it.nas.copy(discovering = false)) }
            },
        )
        nasDiscovery = discovery
        runCatching { discovery.start() }.onFailure {
            _state.update { it.copy(nas = it.nas.copy(discovering = false, status = "局域网发现不可用：${it.message}")) }
        }
        nasDiscoverJob = viewModelScope.launch {
            delay(6000)
            runCatching { discovery.stop() }
            _state.update {
                it.copy(
                    nas = it.nas.copy(
                        discovering = false,
                        status = if (it.nas.discovered.isEmpty()) "未发现局域网 NAS 服务" else "发现 ${it.nas.discovered.size} 个设备",
                    )
                )
            }
        }
    }

    // ------------------------------------------------------------- OpenList

    fun openListSaveConfig(baseUrl: String, username: String, password: String, remoteDir: String) {
        val dir = remoteDir.trim().ifBlank { "/MiCloudGallery" }.let { if (it.startsWith("/")) it else "/$it" }
        prefs.setOpenListConfig(baseUrl.trim(), username.trim(), password, dir)
        val config = OpenListConfig(baseUrl.trim(), username.trim(), password, dir)
        _state.update { it.copy(openList = it.openList.copy(config = config)) }
    }

    private fun olClient(): OpenListClient? {
        val c = _state.value.openList.config
        if (c.baseUrl.isBlank()) {
            _state.update { it.copy(openList = it.openList.copy(status = "请先填写 OpenList 服务器地址")) }
            return null
        }
        if (c.username.isBlank()) {
            _state.update { it.copy(openList = it.openList.copy(status = "请填写用户名")) }
            return null
        }
        return OpenListClient(c.baseUrl, c.username, c.password)
    }

    fun openListTest() {
        if (_state.value.openList.testing) return
        val client = olClient() ?: return
        _state.update { it.copy(openList = it.openList.copy(testing = true, status = "正在连接 OpenList…")) }
        viewModelScope.launch {
            try {
                val msg = withContext(Dispatchers.IO) { client.test() }
                _state.update { it.copy(openList = it.openList.copy(testing = false, status = msg)) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(openList = it.openList.copy(testing = false, status = "连接失败：${errorText(t)}")) }
            }
        }
    }

    fun openListLoadRemote() {
        if (_state.value.openList.loadingRemote) return
        val client = olClient() ?: return
        val dir = _state.value.openList.config.remoteDir
        _state.update { it.copy(openList = it.openList.copy(loadingRemote = true, status = "正在读取远端目录…")) }
        viewModelScope.launch {
            try {
                val files = withContext(Dispatchers.IO) { client.list(dir) }
                _state.update { it.copy(openList = it.openList.copy(loadingRemote = false, remoteFiles = files, status = "共 ${files.size} 个项目")) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(openList = it.openList.copy(loadingRemote = false, status = "读取失败：${errorText(t)}")) }
            }
        }
    }

    fun openListUpload(photos: List<Photo>) {
        if (photos.isEmpty() || _state.value.openList.busy) return
        if (_state.value.demoMode) {
            _state.update { it.copy(openList = it.openList.copy(status = "演示模式下不支持上传")) }
            return
        }
        val client = olClient() ?: return
        val dir = _state.value.openList.config.remoteDir.trimEnd('/')
        _state.update {
            it.copy(
                openList = it.openList.copy(busy = true, progress = 0f, progressText = "准备上传…", status = null),
                transfer = TransferUi(true, "正在上传到 OpenList", "正在准备…", 0f),
            )
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val tmpDir = File(app.cacheDir, "openlist_tmp").apply { mkdirs() }
            var ok = 0
            try {
                for ((index, photo) in photos.withIndex()) {
                    val tmp = File(tmpDir, "upload_${photo.id}")
                    try {
                        withContext(Dispatchers.IO) {
                            tmp.outputStream().use { out -> api.downloadOriginal(photo, out) { _, _ -> } }
                        }
                        val safeName = photo.displayName.replace('/', '_').replace('\\', '_')
                        val remoteName = if (safeName.contains('.')) safeName else "${photo.id}.jpg"
                        val remotePath = "$dir/$remoteName"
                        val size = tmp.length()
                        withContext(Dispatchers.IO) {
                            tmp.inputStream().use { input ->
                                client.upload(remotePath, input, size) { p ->
                                    val overall = (index + p.coerceIn(0f, 1f)) / photos.size
                                    _state.update { s ->
                                        s.copy(
                                            openList = s.openList.copy(progress = overall, progressText = "正在上传 ${index + 1}/${photos.size}：${photo.displayName}"),
                                            transfer = TransferUi(true, "正在上传到 OpenList", "${index + 1}/${photos.size} · ${photo.displayName}", overall),
                                        )
                                    }
                                }
                            }
                        }
                        ok++
                    } finally {
                        runCatching { tmp.delete() }
                    }
                }
                _state.update { it.copy(openList = it.openList.copy(busy = false, progress = 1f, progressText = null, status = "已上传 $ok 项到 OpenList"), transfer = TransferUi(), message = "已上传 $ok 项到 OpenList") }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(openList = it.openList.copy(busy = false, progressText = null, status = "上传中断（已成功 $ok 项）：${errorText(t)}"), transfer = TransferUi()) }
            }
        }
    }

    fun openListDownload(entries: List<OpenListEntry>) {
        val files = entries.filter { !it.isDir }
        if (files.isEmpty() || _state.value.openList.busy) return
        val client = olClient() ?: return
        val dir = _state.value.openList.config.remoteDir.trimEnd('/')
        _state.update {
            it.copy(
                openList = it.openList.copy(busy = true, progress = 0f, progressText = "准备下载…", status = null),
                transfer = TransferUi(true, "正在从 OpenList 下载", "正在准备…", 0f),
            )
        }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val tmpDir = File(app.cacheDir, "openlist_tmp").apply { mkdirs() }
            var ok = 0
            try {
                for ((index, file) in files.withIndex()) {
                    val tmp = File(tmpDir, "download_${System.nanoTime()}")
                    try {
                        val size = file.size
                        withContext(Dispatchers.IO) {
                            tmp.outputStream().use { out ->
                                client.download("$dir/${file.name}", out) { p ->
                                    val overall = (index + p.coerceIn(0f, 1f)) / files.size
                                    _state.update { s ->
                                        s.copy(
                                            openList = s.openList.copy(progress = overall, progressText = "正在下载 ${index + 1}/${files.size}：${file.name}"),
                                            transfer = TransferUi(true, "正在从 OpenList 下载", "${index + 1}/${files.size} · ${file.name}", overall),
                                        )
                                    }
                                }
                            }
                        }
                        val mime = when {
                            file.name.endsWith(".png", true) -> "image/png"
                            file.name.endsWith(".webp", true) -> "image/webp"
                            file.name.endsWith(".gif", true) -> "image/gif"
                            file.name.endsWith(".mp4", true) -> "video/mp4"
                            file.name.endsWith(".mov", true) -> "video/quicktime"
                            file.name.endsWith(".webm", true) -> "video/webm"
                            else -> "image/jpeg"
                        }
                        withContext(Dispatchers.IO) {
                            MediaSaver.saveExternal(app, file.name, mime) { out -> tmp.inputStream().use { it.copyTo(out) } }
                        }
                        ok++
                    } finally {
                        runCatching { tmp.delete() }
                    }
                }
                _state.update { it.copy(openList = it.openList.copy(busy = false, progress = 1f, progressText = null, status = "已下载 $ok 个文件到本机相册"), transfer = TransferUi(), message = "已从 OpenList 下载 $ok 个文件") }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(openList = it.openList.copy(busy = false, progressText = null, status = "下载中断（已成功 $ok 个）：${errorText(t)}"), transfer = TransferUi()) }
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

    fun openTrash() {
        _state.update { it.copy(screen = Screen.RecycleBin, trash = TrashUi(loading = true, end = false, cursor = "0")) }
        loadTrash(reset = true)
    }

    fun loadTrash(reset: Boolean = false) {
        val cur = _state.value.trash
        if (!reset && (cur.loading || cur.loadingMore || cur.end)) return
        if (reset) trashJob?.cancel()
        _state.update {
            it.copy(trash = it.trash.copy(loading = reset || it.trash.items.isEmpty(), loadingMore = !reset, error = null))
        }
        val cursor = if (reset) "0" else _state.value.trash.cursor
        trashJob = viewModelScope.launch {
            try {
                val page = withContext(Dispatchers.IO) { api.trash(cursor) }
                _state.update { s ->
                    val merged = (if (reset) page.items else s.trash.items + page.items).distinctBy { it.photo.id }
                    s.copy(
                        trash = s.trash.copy(
                            items = merged,
                            loading = false,
                            loadingMore = false,
                            end = page.isLastPage,
                            cursor = page.nextCursor,
                            error = null,
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { s ->
                    s.copy(trash = s.trash.copy(loading = false, loadingMore = false, error = errorText(t)))
                }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
            }
        }
    }

    fun restoreTrashItem(item: TrashItem) {
        if (_state.value.trash.busyId != null) return
        _state.update { it.copy(trash = it.trash.copy(busyId = item.photo.id)) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    api.restoreTrashPhoto(item.photo.id, item.tag, _state.value.userId)
                }
                _state.update { s ->
                    s.copy(
                        trash = s.trash.copy(items = s.trash.items.filterNot { it.photo.id == item.photo.id }, busyId = null),
                        message = "已恢复「${item.photo.displayName}」",
                    )
                }
                if (_state.value.photos.isNotEmpty()) fetchOverview(0, reset = true)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(trash = it.trash.copy(busyId = null), message = "恢复失败：${errorText(t)}") }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
            }
        }
    }

    fun purgeTrashItem(item: TrashItem) {
        if (_state.value.trash.busyId != null) return
        _state.update { it.copy(trash = it.trash.copy(busyId = item.photo.id)) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    api.purgeTrashPhoto(item.photo.id, System.currentTimeMillis().toString(), _state.value.userId)
                }
                _state.update { s ->
                    s.copy(
                        trash = s.trash.copy(items = s.trash.items.filterNot { it.photo.id == item.photo.id }, busyId = null),
                        message = "已彻底删除「${item.photo.displayName}」",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update { it.copy(trash = it.trash.copy(busyId = null), message = "删除失败：${errorText(t)}") }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
            }
        }
    }

    fun batchDownloadPhotos(photos: List<Photo>) {
        if (photos.isEmpty()) return
        if (_state.value.demoMode) {
            _state.update { it.copy(message = "演示模式下不支持下载") }
            return
        }
        com.micloud.gallery.data.DownloadQueue.enqueue(getApplication(), photos)
        _state.update { it.copy(message = "已加入下载队列：${photos.size} 项") }
    }

    fun batchDeletePhotos(photos: List<Photo>) {
        if (photos.isEmpty() || _state.value.batchBusy) return
        _state.update { it.copy(batchBusy = true, transfer = TransferUi(true, "正在移入回收站", "0/${photos.size}", 0f)) }
        viewModelScope.launch {
            try {
                val removed = HashSet<String>()
                var lastError: String? = null
                withContext(Dispatchers.IO) {
                    photos.forEachIndexed { index, p ->
                        try {
                            api.deletePhoto(p.id)
                            removed.add(p.id)
                        } catch (e: UnauthorizedException) {
                            throw e
                        } catch (t: Throwable) {
                            lastError = errorText(t)
                        }
                        _state.update {
                            it.copy(transfer = TransferUi(true, "正在移入回收站", "${index + 1}/${photos.size}", (index + 1f) / photos.size))
                        }
                    }
                }
                _state.update { s ->
                    val counts = photos.filter { it.id in removed }.groupingBy { it.albumId }.eachCount()
                    s.copy(
                        batchBusy = false,
                        transfer = TransferUi(),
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
                _state.update { it.copy(batchBusy = false, transfer = TransferUi()) }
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
        _state.update { it.copy(batchBusy = true, transfer = TransferUi(true, "正在移动照片", "0/${candidates.size}", 0f)) }
        viewModelScope.launch {
            try {
                var moved = 0
                var lastError: String? = null
                val movedFrom = ArrayList<String>()
                withContext(Dispatchers.IO) {
                    candidates.forEachIndexed { index, p ->
                        try {
                            api.movePhoto(p.id, targetAlbumId)
                            moved++
                            movedFrom.add(p.albumId)
                        } catch (e: UnauthorizedException) {
                            throw e
                        } catch (t: Throwable) {
                            lastError = errorText(t)
                        }
                        _state.update {
                            it.copy(transfer = TransferUi(true, "正在移动照片", "${index + 1}/${candidates.size}", (index + 1f) / candidates.size))
                        }
                    }
                }
                val sourceCounts = movedFrom.groupingBy { it }.eachCount()
                val targetName = _state.value.albums.firstOrNull { it.id == targetAlbumId }?.name ?: "目标相册"
                _state.update { s ->
                    s.copy(
                        batchBusy = false,
                        transfer = TransferUi(),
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
                _state.update { it.copy(batchBusy = false, transfer = TransferUi()) }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
                else _state.update { it.copy(message = "移动失败：${errorText(t)}") }
            }
        }
    }

    fun batchCopyPhotos(photos: List<Photo>, targetAlbumId: String) {
        if (photos.isEmpty() || _state.value.batchBusy) return
        _state.update { it.copy(batchBusy = true, transfer = TransferUi(true, "正在复制照片", "0/${photos.size}", 0f)) }
        viewModelScope.launch {
            try {
                var copied = 0
                var lastError: String? = null
                withContext(Dispatchers.IO) {
                    photos.forEachIndexed { index, p ->
                        try {
                            api.copyPhoto(p.id, targetAlbumId)
                            copied++
                        } catch (e: UnauthorizedException) {
                            throw e
                        } catch (t: Throwable) {
                            lastError = errorText(t)
                        }
                        _state.update {
                            it.copy(transfer = TransferUi(true, "正在复制照片", "${index + 1}/${photos.size}", (index + 1f) / photos.size))
                        }
                    }
                }
                val targetName = _state.value.albums.firstOrNull { it.id == targetAlbumId }?.name ?: "目标相册"
                _state.update { s ->
                    s.copy(
                        batchBusy = false,
                        transfer = TransferUi(),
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
                _state.update { it.copy(batchBusy = false, transfer = TransferUi()) }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
                else _state.update { it.copy(message = "复制失败：${errorText(t)}") }
            }
        }
    }

    fun deleteAlbums(albums: List<Album>) {
        if (albums.isEmpty() || _state.value.batchBusy) return
        _state.update { it.copy(batchBusy = true, transfer = TransferUi(true, "正在删除相册", "0/${albums.size}", 0f)) }
        viewModelScope.launch {
            try {
                val removed = HashSet<String>()
                var lastError: String? = null
                withContext(Dispatchers.IO) {
                    albums.forEachIndexed { index, a ->
                        try {
                            api.deleteAlbum(a.id)
                            removed.add(a.id)
                        } catch (e: UnauthorizedException) {
                            throw e
                        } catch (t: Throwable) {
                            lastError = errorText(t)
                        }
                        _state.update {
                            it.copy(transfer = TransferUi(true, "正在删除相册", "${index + 1}/${albums.size}", (index + 1f) / albums.size))
                        }
                    }
                }
                _state.update { s ->
                    s.copy(
                        batchBusy = false,
                        transfer = TransferUi(),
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
                _state.update { it.copy(batchBusy = false, transfer = TransferUi()) }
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

    fun receiveSharedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (prefs.demoMode()) {
            _state.update { it.copy(message = "演示模式不支持上传") }
            return
        }
        val distinct = uris.distinct()
        _state.update { it.copy(pendingShareUris = distinct) }
        if (!_state.value.loggedIn) return
        if (_state.value.upload.active) {
            _state.update { it.copy(message = "当前有上传任务，完成后继续处理分享内容") }
            return
        }
        openPendingSharePickerIfNeeded()
    }

    private fun openPendingSharePickerIfNeeded() {
        val s = _state.value
        if (!s.loggedIn || prefs.demoMode() || s.pendingShareUris.isEmpty() || s.upload.active) return
        _state.update {
            it.copy(
                sharePickerOpen = true,
                message = "已选择 ${it.pendingShareUris.size} 项，选择相册后开始上传",
            )
        }
        loadAlbumsForPicker()
    }

    fun cancelShareUpload() {
        _state.update { it.copy(sharePickerOpen = false, pendingShareUris = emptyList()) }
    }

    fun uploadShared(uris: List<Uri>, albumId: String) {
        _state.update { it.copy(sharePickerOpen = false, pendingShareUris = emptyList()) }
        uploadUris(uris, albumId)
    }

    fun uploadUris(uris: List<Uri>, albumId: String) {
        if (uris.isEmpty() || _state.value.upload.active) return
        val app = getApplication<Application>()
        val albumName = _state.value.albums.firstOrNull { it.id == albumId }?.name ?: "相册"
        _state.update {
            it.copy(
                upload = UploadUi(active = true, text = "正在准备上传…"),
                transfer = TransferUi(true, "正在上传到「$albumName」", "正在准备…", 0f),
            )
        }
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
                            val uploadedId = api.uploadFile(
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
                                    val overall = ((index + p.coerceIn(0f, 1f)) / uris.size).coerceIn(0f, 1f)
                                    _state.update {
                                        it.copy(
                                            upload = UploadUi(
                                                active = true,
                                                text = "正在上传 ${index + 1}/${uris.size}：$displayName $pct%",
                                                progress = overall,
                                            ),
                                            transfer = TransferUi(
                                                true,
                                                "正在上传到「$albumName」",
                                                "${index + 1}/${uris.size} · $displayName",
                                                overall,
                                            ),
                                        )
                                    }
                                }
                            }
                            if (uploadedId.isNotBlank()) recordActualSize(uploadedId, tmp.length())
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
                        transfer = TransferUi(),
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
                _state.update { it.copy(upload = UploadUi(false, null), transfer = TransferUi()) }
                if (t is UnauthorizedException) forceLogout("登录已失效，请重新扫码登录")
                else _state.update { it.copy(message = "上传失败：${errorText(t)}") }
            }
            openPendingSharePickerIfNeeded()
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
        if (!_state.value.loggedIn || _state.value.demoMode) return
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
                val quota = result.first
                val profile = result.second
                _state.update { s ->
                    s.copy(
                        storageUsed = quota?.used ?: s.storageUsed,
                        storageTotal = quota?.total ?: s.storageTotal,
                        storageDetails = quota?.usedDetail?.takeIf { it.isNotEmpty() } ?: s.storageDetails,
                        storageLevel = quota?.level ?: s.storageLevel,
                        nickname = profile?.nickname ?: s.nickname,
                        avatarUrl = profile?.avatarUrl ?: s.avatarUrl,
                        accountInfo = profile ?: s.accountInfo,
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

    fun refreshChangelog() {
        if (changelogJob?.isActive == true) return
        changelogJob = viewModelScope.launch {
            val app = getApplication<Application>()
            @Suppress("DEPRECATION")
            val pkg = runCatching { app.packageManager.getPackageInfo(app.packageName, 0) }.getOrNull() ?: return@launch
            val code = if (android.os.Build.VERSION.SDK_INT >= 28) pkg.longVersionCode.toInt() else pkg.versionCode
            val name = pkg.versionName.orEmpty()
            if (code <= 0) return@launch
            val cached = withContext(Dispatchers.IO) { ChangelogRepository.loadCached(app, code, name) }
            if (cached != null && cached != _state.value.changelog) {
                _state.update { it.copy(changelog = cached) }
            }
            val remote = ChangelogRepository.fetchRemote(code, name) ?: return@launch
            withContext(Dispatchers.IO) { ChangelogRepository.saveCache(app, remote, code, name) }
            if (remote != _state.value.changelog) {
                _state.update { it.copy(changelog = remote) }
            }
        }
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
                val channel = _state.value.updateChannel
                val info = withContext(Dispatchers.IO) { Updater.check(channel) }
                val channelLabel = if (channel == "beta") "测试版" else "正式版"
                if (info.versionCode > currentCode) {
                    _state.update {
                        it.copy(update = UpdateUi(
                            info = info,
                            status = "发现${channelLabel}新版本 ${info.versionName}（${info.sourceName} ${info.latencyMs}ms）",
                        ))
                    }
                } else {
                    _state.update {
                        it.copy(update = UpdateUi(
                            upToDate = true,
                            status = "已是最新版本（$channelLabel · ${info.sourceName} ${info.latencyMs}ms）",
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
