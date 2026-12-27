package com.micloud.gallery.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.micloud.gallery.MainActivity
import com.micloud.gallery.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.ArrayDeque

data class DownloadQueueState(
    val active: Boolean = false,
    val total: Int = 0,
    val completed: Int = 0,
    val failed: Int = 0,
    val currentName: String = "",
    val currentProgress: Float? = null,
    val lastError: String? = null,
    val finishedMessage: String? = null,
) {
    val overallProgress: Float?
        get() {
            if (total <= 0) return null
            return ((completed + failed + (currentProgress ?: 0f)) / total.toFloat()).coerceIn(0f, 1f)
        }
}

object DownloadQueue {
    private val lock = Any()
    private val queue = ArrayDeque<Photo>()
    private val queuedIds = HashSet<String>()
    private val _state = MutableStateFlow(DownloadQueueState())
    val state: StateFlow<DownloadQueueState> = _state.asStateFlow()

    fun enqueue(context: Context, photos: List<Photo>) {
        if (photos.isEmpty()) return
        val added: Int
        synchronized(lock) {
            var count = 0
            for (p in photos) {
                if (queuedIds.add(p.id)) {
                    queue.addLast(p)
                    count++
                }
            }
            added = count
            if (added > 0) {
                val cur = _state.value
                _state.value = if (!cur.active) {
                    DownloadQueueState(active = true, total = added)
                } else {
                    cur.copy(active = true, total = cur.total + added, finishedMessage = null)
                }
            }
        }
        if (added > 0) {
            val intent = Intent(context.applicationContext, DownloadService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.applicationContext.startForegroundService(intent)
            else context.applicationContext.startService(intent)
        }
    }

    internal fun poll(): Photo? = synchronized(lock) { if (queue.isEmpty()) null else queue.removeFirst() }
    internal fun remaining(): Int = synchronized(lock) { queue.size }
    internal fun done(id: String) {
        synchronized(lock) { queuedIds.remove(id) }
    }

    internal fun setState(transform: (DownloadQueueState) -> DownloadQueueState) {
        synchronized(lock) { _state.value = transform(_state.value) }
    }
}

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null
    private lateinit var manager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "后台下载",
            NotificationManager.IMPORTANCE_LOW,
        ).apply { description = "批量下载照片与视频的进度通知" }
        manager.createNotificationChannel(channel)
        startForegroundCompat(buildNotification("准备下载…", null, 0, false))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (worker == null || worker?.isActive != true) {
            worker = scope.launch { processQueue() }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFY_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFY_ID, notification)
        }
    }

    private fun buildNotification(text: String, detail: String?, percent: Int?, ongoing: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lucide_download)
            .setContentTitle(text)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        builder.setContentText(detail)
        if (ongoing) {
            if (percent != null) builder.setProgress(100, percent.coerceIn(0, 100), false)
            else builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    private fun updateNotification(state: DownloadQueueState) {
        if (!state.active) return
        val overall = ((state.overallProgress ?: 0f) * 100f).toInt()
        val text = "正在下载 " + (state.completed + state.failed + 1) + "/" + state.total.coerceAtLeast(1)
        val detail = if (!state.lastError.isNullOrBlank()) "重试中：" + state.lastError else state.currentName
        manager.notify(NOTIFY_ID, buildNotification(text, detail, overall, true))
    }

    private suspend fun processQueue() {
        val store = CredentialStore(applicationContext)
        val creds = store.load()
        if (creds == null) {
            finishBatch("未登录，无法下载", 0, 1)
            return
        }
        val api = GalleryApi(store)
        api.setCredentials(creds)
        var completed = 0
        var failed = 0
        val tmpDir = File(cacheDir, "download_queue").apply { mkdirs() }
        while (scope.isActive) {
            val photo = DownloadQueue.poll() ?: break
            DownloadQueue.setState { s ->
                s.copy(
                    active = true,
                    completed = completed,
                    failed = failed,
                    total = completed + failed + DownloadQueue.remaining() + 1,
                    currentName = photo.displayName,
                    currentProgress = 0f,
                    lastError = null,
                )
            }
            updateNotification(DownloadQueue.state.value)
            if (MediaSaver.exists(applicationContext, photo)) {
                completed++
                DownloadQueue.done(photo.id)
                DownloadQueue.setState { s ->
                    s.copy(completed = completed, failed = failed, currentProgress = null, lastError = null)
                }
                continue
            }
            val tmp = File(tmpDir, photo.id + ".part")
            var ok = false
            var lastError = ""
            for (attempt in 1..MAX_ATTEMPTS) {
                try {
                    api.downloadToFile(
                        photo = photo,
                        target = tmp,
                        resume = attempt > 1 && tmp.length() > 0,
                        isCancelled = { !scope.isActive },
                    ) { done, total ->
                        val fileProgress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
                        DownloadQueue.setState { s -> s.copy(currentProgress = fileProgress) }
                        updateNotification(DownloadQueue.state.value)
                    }
                    MediaSaver.save(applicationContext, photo) { out ->
                        tmp.inputStream().use { it.copyTo(out, 64 * 1024) }
                    }
                    ok = true
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    lastError = errorText(t)
                    if (t is ApiException && (t.code == 416 || lastError.contains("校验") || lastError.contains("不完整"))) {
                        runCatching { tmp.delete() }
                    }
                    if (t is UnauthorizedException) break
                    if (attempt < MAX_ATTEMPTS) {
                        DownloadQueue.setState { s -> s.copy(lastError = lastError) }
                        updateNotification(DownloadQueue.state.value)
                        delay(900L * attempt)
                    }
                }
            }
            runCatching { if (tmp.exists() && !photo.isVideo) tmp.delete() }
            if (ok) completed++ else failed++
            DownloadQueue.done(photo.id)
            DownloadQueue.setState { s ->
                s.copy(completed = completed, failed = failed, currentProgress = null, lastError = null)
            }
        }
        runCatching { tmpDir.deleteRecursively() }
        val message = when {
            failed == 0 -> "下载完成：共 " + completed + " 项"
            completed == 0 -> "下载失败：" + failed + " 项"
            else -> "下载完成：成功 " + completed + " 项，失败 " + failed + " 项"
        }
        finishBatch(message, completed, failed)
    }

    private fun finishBatch(message: String, completed: Int, failed: Int) {
        DownloadQueue.setState {
            DownloadQueueState(
                active = false,
                total = completed + failed,
                completed = completed,
                failed = failed,
                finishedMessage = message,
            )
        }
        val done = buildNotification("下载任务结束", message, null, false)
        manager.notify(NOTIFY_ID, done)
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_DETACH) else @Suppress("DEPRECATION") stopForeground(false)
        stopSelf()
    }

    companion object {
        private const val CHANNEL_ID = "micloud_downloads"
        private const val NOTIFY_ID = 2001
        private const val MAX_ATTEMPTS = 3
    }
}
