package com.micloud.gallery.data

import android.content.Context
import android.net.wifi.WifiManager
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.Closeable
import java.io.File
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL

data class CastDevice(
    val name: String,
    val controlUrl: String,
    val location: String,
)

object DlnaCast {
    private const val AV_TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:1"

    fun discover(context: Context, timeoutMs: Long = 3500L): List<CastDevice> {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = wifi?.createMulticastLock("micloud-dlna")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }
        val locations = LinkedHashSet<String>()
        val socket = DatagramSocket()
        try {
            val message = buildString {
                append("M-SEARCH * HTTP/1.1\r\n")
                append("HOST: 239.255.255.250:1900\r\n")
                append("MAN: \"ssdp:discover\"\r\n")
                append("MX: 2\r\n")
                append("ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n")
                append("\r\n")
            }
            val payload = message.toByteArray(Charsets.UTF_8)
            val target = InetAddress.getByName("239.255.255.250")
            repeat(2) {
                socket.send(DatagramPacket(payload, payload.size, target, 1900))
            }
            socket.soTimeout = 350
            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(4096)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val line = text.lineSequence().firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                    val loc = line?.substringAfter(':')?.trim().orEmpty()
                    if (loc.startsWith("http://", ignoreCase = true) || loc.startsWith("https://", ignoreCase = true)) {
                        locations.add(loc)
                    }
                } catch (_: SocketTimeoutException) {
                }
            }
        } finally {
            runCatching { socket.close() }
            runCatching { lock?.release() }
        }
        val devices = ArrayList<CastDevice>()
        val seenNames = HashSet<String>()
        for (location in locations.take(10)) {
            val device = runCatching { describe(location) }.getOrNull() ?: continue
            if (devices.size >= 8) break
            if (seenNames.add(device.name + "|" + device.controlUrl)) devices.add(device)
        }
        return devices
    }

    private fun describe(location: String): CastDevice? {
        val text = httpGet(location) ?: return null
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(StringReader(text))
        var friendlyName = ""
        var inService = false
        var serviceType = ""
        var controlUrl = ""
        var avControl = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name?.substringAfter(':')?.lowercase() ?: "") {
                        "friendlyname" -> if (friendlyName.isBlank()) friendlyName = parser.nextText().trim()
                        "service" -> {
                            inService = true
                            serviceType = ""
                            controlUrl = ""
                        }
                        "servicetype" -> if (inService) serviceType = parser.nextText().trim()
                        "controlurl" -> if (inService) controlUrl = parser.nextText().trim()
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name?.substringAfter(':')?.equals("service", ignoreCase = true) == true) {
                        if (serviceType == AV_TRANSPORT && controlUrl.isNotBlank()) avControl = controlUrl
                        inService = false
                    }
                }
            }
            event = parser.next()
        }
        if (avControl.isBlank()) return null
        val resolved = runCatching { URI(location).resolve(avControl).toString() }.getOrNull() ?: return null
        return CastDevice(
            name = friendlyName.ifBlank { URL(location).host.ifBlank { "DLNA 设备" } },
            controlUrl = resolved,
            location = location,
        )
    }

    private fun httpGet(url: String): String? {
        return runCatching {
            val resp = Http.execute(
                url,
                HttpOptions(connectTimeoutMs = 3000, readTimeoutMs = 3500, headers = mapOf("User-Agent" to "MiCloudGallery-DLNA")),
            )
            if (resp.code !in 200..299) null else resp.text()
        }.getOrNull()
    }

    fun cast(device: CastDevice, mediaUrl: String, mimeType: String, title: String) {
        val isVideo = mimeType.startsWith("video/")
        val upnpClass = if (isVideo) "object.item.videoItem" else "object.item.imageItem.photo"
        val didl = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"0\" parentID=\"-1\" restricted=\"1\">" +
            "<dc:title>${escapeXml(title)}</dc:title>" +
            "<upnp:class>$upnpClass</upnp:class>" +
            "<res protocolInfo=\"http-get:*:${escapeXml(mimeType)}:*\">${escapeXml(mediaUrl)}</res>" +
            "</item></DIDL-Lite>"
        soap(
            device.controlUrl,
            "SetAVTransportURI",
            "<InstanceID>0</InstanceID><CurrentURI>${escapeXml(mediaUrl)}</CurrentURI>" +
                "<CurrentURIMetaData>${escapeXml(didl)}</CurrentURIMetaData>",
        )
        soap(
            device.controlUrl,
            "Play",
            "<InstanceID>0</InstanceID><Speed>1</Speed>",
        )
    }

    private fun soap(controlUrl: String, action: String, inner: String) {
        val body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
            "<s:Body><u:$action xmlns:u=\"$AV_TRANSPORT\">$inner</u:$action></s:Body></s:Envelope>"
        val resp = Http.execute(
            controlUrl,
            HttpOptions(
                method = "POST",
                headers = mapOf(
                    "Content-Type" to "text/xml; charset=\"utf-8\"",
                    "SOAPAction" to "\"$AV_TRANSPORT#$action\"",
                    "User-Agent" to "MiCloudGallery-DLNA",
                ),
                rawBody = body.toByteArray(Charsets.UTF_8),
                connectTimeoutMs = 5000,
                readTimeoutMs = 8000,
            ),
        )
        if (resp.code !in 200..299) throw ApiException("投屏设备返回错误（HTTP ${resp.code}）", resp.code)
    }

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}

class DlnaMediaServer(
    private val file: File,
    private val mimeType: String,
) : Closeable {
    private val server = ServerSocket(0)
    @Volatile
    private var closed = false
    private val thread = Thread {
        while (!closed) {
            try {
                val socket = server.accept()
                Thread { handle(socket) }.apply { isDaemon = true }.start()
            } catch (_: Throwable) {
                if (closed) break
            }
        }
    }.apply {
        isDaemon = true
        start()
    }

    fun url(): String {
        val ip = localIpv4() ?: throw ApiException("未找到局域网地址，请确认已连接 Wi-Fi")
        return "http://$ip:${server.localPort}/media"
    }

    private fun handle(socket: Socket) {
        runCatching {
            socket.use { s ->
                val reader = s.getInputStream().bufferedReader(Charsets.UTF_8)
                val requestLine = reader.readLine().orEmpty()
                val method = requestLine.substringBefore(' ')
                var rangeStart = -1L
                var rangeEnd = -1L
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        val spec = line.substringAfter(':').trim().removePrefix("bytes=")
                        val parts = spec.split('-', limit = 2)
                        rangeStart = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                        rangeEnd = parts.getOrNull(1)?.toLongOrNull() ?: (file.length() - 1)
                    }
                }
                val out = s.getOutputStream()
                if (!requestLine.contains(" /media")) {
                    out.write("HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n".toByteArray())
                    return@use
                }
                val length = file.length()
                val partial = rangeStart >= 0 && rangeEnd >= rangeStart && rangeStart < length
                val start = if (partial) rangeStart else 0L
                val end = if (partial) rangeEnd.coerceAtMost(length - 1) else length - 1
                val sendLen = (end - start + 1).coerceAtLeast(0)
                val header = buildString {
                    append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $mimeType\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Length: $sendLen\r\n")
                    if (partial) append("Content-Range: bytes $start-$end/$length\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(Charsets.UTF_8))
                if (method != "HEAD") {
                    file.inputStream().use { input ->
                        input.skip(start)
                        val buf = ByteArray(64 * 1024)
                        var remaining = sendLen
                        while (remaining > 0) {
                            val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                            if (n < 0) break
                            out.write(buf, 0, n)
                            remaining -= n
                        }
                    }
                }
                out.flush()
            }
        }
    }

    override fun close() {
        closed = true
        runCatching { server.close() }
        thread.interrupt()
    }

    companion object {
        private fun localIpv4(): String? {
            val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return null
            val candidates = ArrayList<Pair<String, String>>()
            for (nif in interfaces) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in nif.inetAddresses) {
                    if (addr is Inet4Address && addr.isSiteLocalAddress) {
                        candidates.add(nif.name.orEmpty() to addr.hostAddress.orEmpty())
                    }
                }
            }
            candidates.firstOrNull { it.first.startsWith("wlan") || it.first.startsWith("ap") || it.first.startsWith("eth") }?.let { return it.second }
            return candidates.firstOrNull()?.second
        }
    }
}
