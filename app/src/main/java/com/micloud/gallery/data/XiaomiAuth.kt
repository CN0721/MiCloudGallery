package com.micloud.gallery.data

import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.UUID

class XiaomiAuthException(message: String, val code: Int = -1) : Exception(message)

data class QrTicket(
    val payload: String,
    val lpUrl: String,
    val deviceId: String,
    val fingerprint: String,
    val timeoutSeconds: Int,
)

/**
 * 小米通行证扫码登录与 passToken 续期。流程来自社区逆向（i.mi.com 网页端 / 云盘接口）：
 * 引导参数 -> longPolling 取二维码与长轮询地址 -> 手机确认 -> 用 location 换取 serviceToken。
 */
object XiaomiAuth {
    private const val UA =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/156.0.0.0 Safari/537.36"
    private const val HOST_DRIVE = "https://i.mi.com"
    private const val HOST_ACCOUNT = "https://account.xiaomi.com"
    private const val JSON_PREFIX = "&&&START&&&"
    private const val CODE_QR_EXPIRED = 70031

    fun startQrLogin(): QrTicket {
        val loginUrl = fetchLoginUrl()
        val boot = parseObject(getText(loginUrl + "&_json=true"))
        val sid = boot.text("sid").ifBlank { "i.mi.com" }
        val qs = boot.text("qs")
        val callback = boot.text("callback")
        val sign = boot.text("_sign")
        val serviceParam = boot.text("serviceParam")
        if (qs.isBlank() || callback.isBlank() || sign.isBlank()) {
            throw XiaomiAuthException("登录引导参数不完整，请稍后重试")
        }

        val deviceId = "wb_" + UUID.randomUUID().toString()
        val fingerprint = randomHex(16)
        val url = buildString {
            append(HOST_ACCOUNT).append("/longPolling/loginUrl?")
            append("_locale=zh_CN&_group=DEFAULT")
            append("&sid=").append(enc(sid))
            append("&qs=").append(enc(qs))
            append("&callback=").append(enc(callback))
            append("&_sign=").append(enc(sign))
            append("&serviceParam=").append(enc(serviceParam))
            append("&showActiveX=false&theme=&needTheme=false&bizDeviceType=")
            append("&_hasLogo=false&_qrsize=240")
            append("&_dc=").append(System.currentTimeMillis())
            append("&deviceFingerprint=").append(fingerprint)
        }
        val headers = HashMap<String, String>()
        headers["Cookie"] = acctCookie(deviceId)
        headers.putAll(acctHeaders())
        val resp = Http.execute(url, HttpOptions(headers = headers))
        if (resp.code != 200) throw XiaomiAuthException("获取登录二维码失败（HTTP ${resp.code}）")
        val json = parseObject(resp.text())
        val payload = json.text("loginUrl")
        val lp = json.text("lp")
        val timeout = json.optInt("timeout", 300).let { if (it <= 0) 300 else it }
        if (payload.isBlank() || lp.isBlank()) {
            throw XiaomiAuthException("获取登录二维码失败，请稍后重试")
        }
        return QrTicket(payload, lp, deviceId, fingerprint, timeout)
    }

    fun awaitQrLogin(ticket: QrTicket): Credentials {
        val deadline = System.currentTimeMillis() + ticket.timeoutSeconds * 1000L + 15_000L
        var lastError = ""
        while (System.currentTimeMillis() < deadline) {
            val headers = HashMap<String, String>()
            headers["Cookie"] = acctCookie(ticket.deviceId)
            headers.putAll(acctHeaders())
            try {
                val resp = Http.execute(
                    ticket.lpUrl,
                    HttpOptions(
                        headers = headers,
                        connectTimeoutMs = 15_000,
                        readTimeoutMs = 340_000,
                    ),
                )
                val setCookies = resp.headerValues("Set-Cookie")
                val json = parseObject(resp.text())
                val code = json.optInt("code", 0)
                val securityStatus = json.optInt("securityStatus", 0)
                val location = json.text("location")
                val userId = json.text("userId")
                    .ifBlank { cookieFromSetCookie(setCookies, "userId").orEmpty() }
                val passToken = json.text("passToken")
                    .ifBlank { cookieFromSetCookie(setCookies, "passToken").orEmpty() }
                val notificationUrl = json.text("notificationUrl")

                if (code == CODE_QR_EXPIRED) {
                    throw XiaomiAuthException("二维码已过期，请刷新后重试", code)
                }
                if (notificationUrl.isNotBlank() && securityStatus != 0) {
                    throw XiaomiAuthException("小米账号需要在手机上完成安全验证，请重新扫码", code)
                }
                if (code == 0 && securityStatus == 0 &&
                    location.isNotBlank() && userId.isNotBlank() && passToken.isNotBlank()
                ) {
                    return exchangeCredentials(
                        location, passToken, userId, ticket.deviceId, ticket.fingerprint
                    )
                }
                if (code != 0) {
                    lastError = json.text("desc").ifBlank { json.text("description") }
                        .ifBlank { "扫码登录失败（$code）" }
                    if (code == 70016 || code == 70017) {
                        throw XiaomiAuthException(lastError, code)
                    }
                }
            } catch (e: SocketTimeoutException) {
                // 长轮询超时属于正常情况，继续下一轮直到二维码截止
            } catch (e: IOException) {
                // 网络抖动时重试，截止前仍有机会成功
            }
            val remain = deadline - System.currentTimeMillis()
            if (remain > 0) {
                try {
                    Thread.sleep(600)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw XiaomiAuthException("登录已取消")
                }
            }
        }
        throw XiaomiAuthException(lastError.ifBlank { "二维码已过期，请刷新后重试" })
    }

    fun refresh(creds: Credentials): Credentials {
        val loginUrl = fetchLoginUrl()
        val cookie = "passToken=${creds.passToken}; userId=${creds.userId}; " +
            "deviceId=${creds.deviceId}; pass_ua=web"
        val text = getText(loginUrl + "&_json=true", cookie)
        val json = parseObject(text)
        val code = json.optInt("code", -1)
        val securityStatus = json.optInt("securityStatus", -1)
        val location = json.text("location")
        if (code != 0 || securityStatus != 0 || location.isBlank()) {
            throw XiaomiAuthException("小米账号登录已失效，请重新扫码登录", code)
        }
        return exchangeCredentials(location, creds.passToken, creds.userId, creds.deviceId, creds.fingerprint)
    }

    private fun fetchLoginUrl(): String {
        val url = "$HOST_DRIVE/api/user/login?followUp=https%3A%2F%2Fi.mi.com%2F&_locale=zh_CN"
        val resp = Http.execute(url, HttpOptions(headers = mapOf("User-Agent" to UA)))
        if (resp.code != 200) throw XiaomiAuthException("获取登录地址失败（HTTP ${resp.code}）")
        val data = parseObject(resp.text()).optJSONObject("data")
            ?: throw XiaomiAuthException("获取登录地址失败")
        val loginUrl = data.text("loginUrl")
        if (loginUrl.isBlank()) throw XiaomiAuthException("获取登录地址失败")
        return loginUrl
    }

    private fun exchangeCredentials(
        location: String,
        passToken: String,
        userId: String,
        deviceId: String,
        fingerprint: String,
    ): Credentials {
        val cookie = "passToken=$passToken; userId=$userId; deviceId=$deviceId; pass_ua=web"
        var next = location
        var serviceToken = ""
        var outUserId = userId
        for (hop in 0 until 6) {
            val resp = Http.execute(
                next,
                HttpOptions(
                    headers = mapOf(
                        "User-Agent" to UA,
                        "Cookie" to cookie,
                        "Referer" to "$HOST_ACCOUNT/",
                    ),
                    followRedirects = false,
                ),
            )
            val code = resp.code
            val loc = resp.header("Location")
            val setCookies = resp.headerValues("Set-Cookie")
            cookieFromSetCookie(setCookies, "serviceToken")?.let { serviceToken = it }
            cookieFromSetCookie(setCookies, "userId")?.let { outUserId = it }
            if (code in 300..399 && !loc.isNullOrBlank()) {
                next = resolveUrl(next, loc)
            } else {
                break
            }
        }
        if (serviceToken.isBlank()) {
            throw XiaomiAuthException("登录成功但未获取到会话令牌，请重新扫码")
        }
        if (outUserId.isBlank()) {
            throw XiaomiAuthException("登录成功但未获取到账号 ID，请重新扫码")
        }
        return Credentials(
            userId = outUserId,
            passToken = passToken,
            serviceToken = serviceToken,
            deviceId = deviceId,
            fingerprint = fingerprint,
        )
    }

    private fun getText(url: String, cookie: String? = null): String {
        val headers = HashMap<String, String>()
        headers["User-Agent"] = UA
        if (!cookie.isNullOrBlank()) headers["Cookie"] = cookie
        val resp = Http.execute(url, HttpOptions(headers = headers))
        if (resp.code != 200) throw XiaomiAuthException("小米账号服务返回错误（HTTP ${resp.code}）")
        return resp.text()
    }

    private fun parseObject(raw: String): JSONObject {
        val text = raw.substringAfter(JSON_PREFIX, raw).trim()
        return runCatching { JSONObject(text) }
            .getOrElse { throw XiaomiAuthException("无法解析小米账号响应，请稍后重试") }
    }

    private fun acctCookie(deviceId: String): String =
        "deviceId=$deviceId; pass_ua=web; uLocale=zh_CN"

    private fun acctHeaders(): Map<String, String> = mapOf(
        "User-Agent" to UA,
        "X-Requested-With" to "XMLHttpRequest",
        "Origin" to HOST_ACCOUNT,
        "Referer" to "$HOST_ACCOUNT/",
    )

    private fun cookieFromSetCookie(headers: List<String>, name: String): String? {
        for (h in headers) {
            val pair = h.substringBefore(';').trim()
            val eq = pair.indexOf('=')
            if (eq > 0 && pair.substring(0, eq).trim() == name) {
                val v = pair.substring(eq + 1).trim()
                if (v.isNotEmpty()) return v
            }
        }
        return null
    }

    private fun resolveUrl(base: String, location: String): String {
        return try {
            java.net.URI(base).resolve(location).toString()
        } catch (e: Exception) {
            location
        }
    }

    private fun randomHex(bytes: Int): String {
        val b = ByteArray(bytes)
        SecureRandom().nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

internal fun JSONObject.text(key: String): String {
    val v = opt(key)
    return if (v == null || v == JSONObject.NULL) "" else v.toString()
}
