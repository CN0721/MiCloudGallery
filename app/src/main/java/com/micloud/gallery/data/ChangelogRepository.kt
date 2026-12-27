package com.micloud.gallery.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class ReleaseNote(
    val versionName: String,
    val major: List<String>,
    val more: List<String> = emptyList(),
    val improvements: List<String>,
)

object ChangelogRepository {
    const val GITHUB_CHANGELOG = "https://raw.githubusercontent.com/CN0721/MiCloudGallery/main/update/changelog.json"
    const val SITE_CHANGELOG = "https://micloud.727286.xyz/update/changelog.json"

    private const val CACHE_NAME = "changelog_cache.json"
    private const val UA = "MiCloudGallery-Changelog"

    private fun parse(text: String, versionCode: Int, versionName: String): ReleaseNote? {
        val obj = JSONObject(text)
        val remoteCode = obj.optInt("versionCode", -1)
        val remoteName = obj.optString("versionName").trim()
        if (remoteCode == -1 && remoteName.isBlank()) return null
        if (remoteCode != -1 && remoteCode != versionCode) return null
        if (remoteName.isNotBlank() && remoteName != versionName) return null
        val major = optList(obj.optJSONArray("major"))
        val more = optList(obj.optJSONArray("more"))
        val improvements = optList(obj.optJSONArray("improvements"))
        if (major.isEmpty() && more.isEmpty() && improvements.isEmpty()) return null
        return ReleaseNote(
            versionName = remoteName.ifBlank { versionName },
            major = major,
            more = more,
            improvements = improvements,
        )
    }

    private fun optList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optString(i).trim()
            if (item.isNotEmpty()) out.add(item)
        }
        return out
    }

    private fun fetchText(url: String): String? {
        return runCatching {
            val resp = Http.execute(
                url,
                HttpOptions(
                    headers = mapOf(
                        "Accept" to "application/json",
                        "Cache-Control" to "no-cache",
                        "User-Agent" to UA,
                    ),
                    connectTimeoutMs = 4000,
                    readTimeoutMs = 4000,
                ),
            )
            if (resp.code !in 200..299) return@runCatching null
            resp.text()
        }.getOrNull()
    }

    suspend fun fetchRemote(versionCode: Int, versionName: String): ReleaseNote? = withContext(Dispatchers.IO) {
        val pool = Executors.newFixedThreadPool(2)
        try {
            val jobs = listOf(GITHUB_CHANGELOG, SITE_CHANGELOG).map { url ->
                pool.submit<Pair<String, Long>?> {
                    runCatching {
                        val start = System.nanoTime()
                        val body = fetchText(url) ?: return@runCatching null
                        body to (System.nanoTime() - start) / 1_000_000
                    }.getOrNull()
                }
            }
            val results = jobs.mapNotNull { runCatching { it.get(6, TimeUnit.SECONDS) }.getOrNull() }
            for ((body, _) in results.sortedBy { it.second }) {
                val note = runCatching { parse(body, versionCode, versionName) }.getOrNull()
                if (note != null) return@withContext note
            }
            null
        } finally {
            pool.shutdownNow()
        }
    }

    fun loadCached(context: Context, versionCode: Int, versionName: String): ReleaseNote? {
        val file = File(context.applicationContext.filesDir, CACHE_NAME)
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        return runCatching { parse(text, versionCode, versionName) }.getOrNull()
    }

    fun saveCache(context: Context, note: ReleaseNote, versionCode: Int, versionName: String) {
        val json = JSONObject().apply {
            put("versionCode", versionCode)
            put("versionName", note.versionName.ifBlank { versionName })
            put("major", JSONArray(note.major))
            put("more", JSONArray(note.more))
            put("improvements", JSONArray(note.improvements))
        }
        val dir = context.applicationContext.filesDir
        val file = File(dir, CACHE_NAME)
        val tmp = File(dir, CACHE_NAME + ".tmp")
        runCatching {
            tmp.writeText(json.toString())
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }
    }
}
