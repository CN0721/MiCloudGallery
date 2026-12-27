package com.micloud.gallery.data

import com.hierynomus.security.jce.JceSecurityProvider
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msdtyp.FileTime
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.EnumSet
import java.util.Locale

/**
 * SMB2/SMB3 客户端（smbj）。target.path 第一段是共享名，后续是共享内默认目录。
 */
class SmbNasClient(private val target: NasTarget) : NasClient {
    private var client: SMBClient? = null
    private var connection: Connection? = null
    private var session: Session? = null
    private var share: DiskShare? = null

    private val shareName: String = target.path.replace('\\', '/').trim('/').substringBefore('/')
    private val baseDir: String = target.path.replace('\\', '/').trim('/').substringAfter('/', "").trim('/').replace('/', '\\')
    private val port: Int = target.port.takeIf { it > 0 } ?: 445

    private fun ensureConnected(): DiskShare {
        share?.let { return it }
        if (shareName.isBlank()) throw NasException("SMB 路径需要填写共享名，例如 share/Photos")
        try {
            val config = SmbConfig.builder()
                .withSecurityProvider(JceSecurityProvider())
                .build()
            val c = SMBClient(config)
            val conn = c.connect(target.host, port)
            val auth = buildAuth()
            val sess = conn.authenticate(auth)
            val sh = sess.connectShare(shareName)
            if (sh !is DiskShare) {
                runCatching { sh.close() }
                throw NasException("共享 $shareName 不是磁盘共享")
            }
            client = c
            connection = conn
            session = sess
            share = sh
            return sh
        } catch (t: Throwable) {
            close()
            if (t is NasException) throw t
            throw NasException(describe(t))
        }
    }

    private fun buildAuth(): AuthenticationContext {
        val rawUser = target.username.trim()
        val domainFromUser = if (rawUser.contains('\\')) rawUser.substringBefore('\\') else ""
        val user = if (rawUser.contains('\\')) rawUser.substringAfter('\\') else rawUser
        val domain = target.domain.trim().ifBlank { domainFromUser }
        if (user.isBlank()) return AuthenticationContext.guest()
        return AuthenticationContext(user, target.password.toCharArray(), domain)
    }

    private fun describe(t: Throwable): String {
        if (t is NasException) return t.message ?: "SMB 错误"
        if (t is UnknownHostException) return "DNS 解析失败：找不到主机 ${target.host}"
        if (t is ConnectException) return "无法连接 ${target.host}:$port（端口未开放或被防火墙拦截）"
        if (t is NoRouteToHostException) return "网络不可达：${t.message ?: target.host}"
        if (t is SocketTimeoutException) return "连接超时：${target.host}:$port"
        if (t is SMBApiException) {
            val st = runCatching { t.status?.name ?: "" }.getOrDefault("")
            return when {
                st.contains("LOGON_FAILURE", true) -> "认证失败：用户名或密码错误"
                st.contains("ACCESS_DENIED", true) -> "权限不足：账号无权访问该共享或目录"
                st.contains("BAD_NETWORK_NAME", true) -> "共享不存在：$shareName"
                st.contains("OBJECT_NAME_NOT_FOUND", true) || st.contains("OBJECT_PATH_NOT_FOUND", true) -> "路径不存在"
                st.contains("SHARING_VIOLATION", true) -> "文件正被其他程序占用"
                st.contains("DISK_FULL", true) -> "服务器空间不足"
                else -> t.message ?: "SMB 请求失败"
            }
        }
        val msg = t.message.orEmpty()
        return when {
            msg.contains("STATUS_LOGON_FAILURE", true) -> "认证失败：用户名或密码错误"
            msg.contains("STATUS_ACCESS_DENIED", true) -> "权限不足"
            msg.contains("STATUS_BAD_NETWORK_NAME", true) -> "共享不存在：$shareName"
            msg.contains("Connection refused", true) -> "无法连接 ${target.host}:$port（连接被拒绝）"
            msg.contains("timeout", true) -> "连接超时：${target.host}:$port"
            t is IOException -> "网络错误：${msg.ifBlank { "连接中断" }}"
            else -> msg.ifBlank { "SMB 错误" }
        }
    }

    private fun toSmbPath(remotePath: String): String {
        val rel = remotePath.replace('\\', '/').trim('/').replace('/', '\\')
        return listOf(baseDir, rel).filter { it.isNotEmpty() }.joinToString("\\")
    }

    override fun test(onProgress: (String) -> Unit): String {
        onProgress("正在连接 SMB 服务器…")
        val sh = ensureConnected()
        try {
            if (baseDir.isNotEmpty() && !sh.folderExists(baseDir)) {
                throw NasException("共享 $shareName 内不存在目录：$baseDir")
            }
            val baseList = runCatching { sh.list(baseDir) }.getOrElse {
                throw NasException("读取共享目录失败：${describe(it)}")
            }
            onProgress("正在检查剩余空间…")
            val freeBytes = runCatching { sh.shareInformation?.freeSpace ?: 0L }.getOrDefault(0L)
            onProgress("正在执行写入预检…")
            val probeName = ".micloud_probe_${System.currentTimeMillis()}.txt"
            val probeRel = if (baseDir.isEmpty()) probeName else "$baseDir\\$probeName"
            val bytes = "micloud-gallery-write-probe".toByteArray()
            writeFile(sh, probeRel, bytes.inputStream(), bytes.size.toLong()) {}
            runCatching { sh.rm(probeRel) }
            return buildString {
                append("连接成功：共享 $shareName 可访问，根目录 ${baseList.size} 项，写入预检通过")
                if (freeBytes > 0) append("；剩余 ${freeBytes / 1024 / 1024} MB")
            }
        } catch (t: Throwable) {
            if (t is NasException) throw t
            throw NasException("连接测试失败：${describe(t)}")
        }
    }

    override fun list(path: String): List<NasEntry> {
        val sh = ensureConnected()
        return try {
            val full = toSmbPath(path)
            val entries = sh.list(full)
            entries.mapNotNull { info ->
                val name = info.fileName
                if (name == "." || name == ".." || name.isBlank()) return@mapNotNull null
                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                NasEntry(
                    name = name,
                    isDir = isDir,
                    size = if (isDir) 0L else info.endOfFile,
                    lastModified = runCatching { info.lastWriteTime.toEpochMillis() }.getOrDefault(0L),
                )
            }.sortedWith(compareByDescending<NasEntry> { it.isDir }.thenBy { it.name.lowercase(Locale.US) })
        } catch (t: Throwable) {
            if (t is NasException) throw t
            throw NasException("读取目录失败：${describe(t)}")
        }
    }

    private fun ensureDir(sh: DiskShare, smbFullPath: String) {
        val parts = smbFullPath.split('\\').filter { it.isNotEmpty() }
        if (parts.size <= 1) return
        var cur = ""
        for (seg in parts.dropLast(1)) {
            cur = if (cur.isEmpty()) seg else "$cur\\$seg"
            if (!sh.folderExists(cur)) {
                try {
                    sh.mkdir(cur)
                } catch (e: SMBApiException) {
                    if (!sh.folderExists(cur)) throw e
                }
            }
        }
    }

    private fun writeFile(sh: DiskShare, smbFullPath: String, input: InputStream, size: Long, onProgress: (Float) -> Unit) {
        ensureDir(sh, smbFullPath)
        val file = sh.openFile(
            smbFullPath,
            EnumSet.of(AccessMask.GENERIC_WRITE),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OVERWRITE_IF,
            EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE),
        )
        try {
            val out: OutputStream = file.outputStream
            val buf = ByteArray(64 * 1024)
            var done = 0L
            onProgress(0f)
            out.use { o ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n == 0) continue
                    o.write(buf, 0, n)
                    done += n
                    if (size > 0) onProgress((done.toFloat() / size.toFloat()).coerceIn(0f, 1f))
                }
                o.flush()
            }
            onProgress(1f)
        } finally {
            runCatching { file.close() }
        }
    }

    override fun upload(remotePath: String, input: InputStream, size: Long, onProgress: (Float) -> Unit) {
        val sh = ensureConnected()
        try {
            writeFile(sh, toSmbPath(remotePath), input, size, onProgress)
        } catch (t: Throwable) {
            if (t is NasException) throw t
            throw NasException("上传失败：${describe(t)}")
        }
    }

    override fun download(remotePath: String, output: OutputStream, onProgress: (Float) -> Unit) {
        val sh = ensureConnected()
        try {
            val full = toSmbPath(remotePath)
            val file = sh.openFile(
                full,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null,
            )
            try {
                val inp: InputStream = file.inputStream
                val total = runCatching { file.fileInformation?.standardInformation?.endOfFile ?: 0L }.getOrDefault(0L)
                val buf = ByteArray(64 * 1024)
                var done = 0L
                onProgress(0f)
                inp.use { i ->
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        if (n == 0) continue
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                    output.flush()
                }
                onProgress(1f)
            } finally {
                runCatching { file.close() }
            }
        } catch (t: Throwable) {
            if (t is NasException) throw t
            throw NasException("下载失败：${describe(t)}")
        }
    }

    override fun close() {
        runCatching { share?.close() }
        share = null
        runCatching { session?.close() }
        session = null
        runCatching { connection?.close() }
        connection = null
        runCatching { client?.close() }
        client = null
    }
}

object NasClients {
    fun create(target: NasTarget): NasClient = when (target.protocol) {
        NasProtocol.WEBDAV -> WebDavClient(target)
        NasProtocol.SMB -> SmbNasClient(target)
    }
}
