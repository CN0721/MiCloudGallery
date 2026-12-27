package com.micloud.gallery.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream

enum class NasProtocol { WEBDAV, SMB }

data class NasTarget(
    val id: String,
    val name: String,
    val protocol: NasProtocol,
    val host: String,
    val port: Int,
    val path: String,
    val username: String,
    val password: String,
    val domain: String = "",
    val useHttps: Boolean = true,
    val trustFingerprint: String = "",
    val enabled: Boolean = true,
)

data class NasEntry(
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val lastModified: Long = 0L,
)

data class NasDiscovered(
    val name: String,
    val protocol: NasProtocol,
    val host: String,
    val port: Int,
)

class NasException(message: String) : Exception(message)

interface NasClient : Closeable {
    fun test(onProgress: (String) -> Unit = {}): String
    fun list(path: String): List<NasEntry>
    fun upload(remotePath: String, input: InputStream, size: Long, onProgress: (Float) -> Unit)
    fun download(remotePath: String, output: OutputStream, onProgress: (Float) -> Unit)
}

class NasStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("micloud_gallery_nas", Context.MODE_PRIVATE)

    fun loadTargets(): List<NasTarget> {
        val raw = prefs.getString("targets", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val protocol = runCatching { NasProtocol.valueOf(o.optString("protocol", "WEBDAV")) }
                    .getOrDefault(NasProtocol.WEBDAV)
                NasTarget(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    protocol = protocol,
                    host = o.optString("host"),
                    port = o.optInt("port", if (protocol == NasProtocol.SMB) 445 else if (o.optBoolean("useHttps", true)) 443 else 80),
                    path = o.optString("path"),
                    username = o.optString("username"),
                    password = o.optString("password"),
                    domain = o.optString("domain"),
                    useHttps = o.optBoolean("useHttps", true),
                    trustFingerprint = o.optString("trustFingerprint"),
                    enabled = o.optBoolean("enabled", true),
                ).takeIf { it.id.isNotBlank() && it.host.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    fun saveTargets(targets: List<NasTarget>) {
        val arr = JSONArray()
        targets.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
                put("protocol", t.protocol.name)
                put("host", t.host)
                put("port", t.port)
                put("path", t.path)
                put("username", t.username)
                put("password", t.password)
                put("domain", t.domain)
                put("useHttps", t.useHttps)
                put("trustFingerprint", t.trustFingerprint)
                put("enabled", t.enabled)
            })
        }
        prefs.edit().putString("targets", arr.toString()).apply()
    }
}
