package com.local.phoneagent

import android.content.Context
import android.util.Base64
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchChangedHostKeyException
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.KeyPair
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/** A computer the agent may reach over SSH. Only hosts the user added in settings can be used. */
data class SshHost(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val host: String = "",
    val port: Int = 22,
    val user: String = "",
    /** [AUTH_PASSWORD], [AUTH_APP_KEY] (the key generated in this app) or [AUTH_KEY] (an imported private key). */
    val auth: String = AUTH_APP_KEY,
    val password: String = "",
    val privateKey: String = "",
    val passphrase: String = "",
    /** What the computer is for, shown to the agent ("my desktop, projects in ~/code"). */
    val note: String = "",
    /** Pinned host key ("type base64-blob"), recorded on first connection; blank = not known yet. */
    val hostKey: String = "",
) {
    val label get() = "$user@$host" + if (port != 22) ":$port" else ""

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("host", host).put("port", port)
        .put("user", user).put("auth", auth).put("password", password).put("privateKey", privateKey)
        .put("passphrase", passphrase).put("note", note).put("hostKey", hostKey)

    companion object {
        const val AUTH_PASSWORD = "password"
        const val AUTH_APP_KEY = "appKey"
        const val AUTH_KEY = "key"

        fun from(o: JSONObject) = SshHost(o.optString("id"), o.optString("name"), o.optString("host"), o.optInt("port", 22),
            o.optString("user"), o.optString("auth", AUTH_APP_KEY), o.optString("password"), o.optString("privateKey"),
            o.optString("passphrase"), o.optString("note"), o.optString("hostKey"))
    }
}

object Ssh {
    private const val PREFS = "agent_prefs"

    init {
        // The JCE versions of these need Java 11/15 classes Android doesn't have; use BouncyCastle instead.
        JSch.setConfig("ssh-ed25519", "com.jcraft.jsch.bc.SignatureEd25519")
        JSch.setConfig("ssh-ed448", "com.jcraft.jsch.bc.SignatureEd448")
        JSch.setConfig("keypairgen.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA")
        JSch.setConfig("xdh", "com.jcraft.jsch.bc.XDH")
    }

    // ---------------------------------------------------------------- storage

    fun hosts(ctx: Context): List<SshHost> = runCatching {
        val a = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("sshHosts", "[]"))
        (0 until a.length()).map { SshHost.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun saveHosts(ctx: Context, hosts: List<SshHost>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("sshHosts", JSONArray().apply { hosts.forEach { put(it.toJson()) } }.toString()).apply()
    }

    fun upsert(ctx: Context, h: SshHost) {
        val list = hosts(ctx).toMutableList()
        val i = list.indexOfFirst { it.id == h.id }
        if (i >= 0) list[i] = h else list += h
        saveHosts(ctx, list)
    }

    fun delete(ctx: Context, id: String) = saveHosts(ctx, hosts(ctx).filter { it.id != id })

    /** This app's own key pair (Ed25519), created on first use. Returns (OpenSSH private key, public key line). */
    fun appKey(ctx: Context): Pair<String, String> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val prv = p.getString("sshKey.private", null)
        val pub = p.getString("sshKey.public", null)
        if (!prv.isNullOrBlank() && !pub.isNullOrBlank()) return prv to pub
        val kp = KeyPair.genKeyPair(JSch(), KeyPair.ED25519)
        val prvOut = ByteArrayOutputStream().also { kp.writeOpenSSHv1PrivateKey(it, null) }
        val pubOut = ByteArrayOutputStream().also { kp.writePublicKey(it, "tapneko@" + android.os.Build.MODEL.replace(' ', '-')) }
        kp.dispose()
        val r = prvOut.toString(Charsets.UTF_8.name()) to pubOut.toString(Charsets.UTF_8.name()).trim()
        p.edit().putString("sshKey.private", r.first).putString("sshKey.public", r.second).apply()
        return r
    }

    // ---------------------------------------------------------------- connecting

    class HostKeyChanged(val expected: String, val got: String) : Exception(
        "主机密钥和之前记住的不一致（之前 $expected，现在 $got）。可能是重装了系统，也可能有人在冒充这台电脑。已拒绝连接。" +
        "只有用户本人可以在 TapNeko 设置的 SSH 主机里核对并重置指纹；不要自己去重置或绕过，把情况告诉用户并结束。")

    /** An open connection. [newHostKey] is set when the host key was seen for the first time (to be pinned). */
    class Conn(val host: SshHost, val session: Session, val newHostKey: String?) {
        val connected get() = session.isConnected
        fun close() = runCatching { session.disconnect() }
    }

    data class ExecResult(val exitCode: Int?, val stdout: String, val stderr: String, val timedOut: Boolean, val truncated: Boolean)

    /** Connects and authenticates. Blocking; call on an IO thread. */
    fun connect(ctx: Context, h: SshHost, timeoutMs: Int = 15_000): Conn {
        val jsch = JSch()
        var seenKey: String? = null
        var changed: Pair<String, String>? = null
        jsch.hostKeyRepository = object : HostKeyRepository {
            override fun check(host: String?, key: ByteArray): Int {
                val got = HostKey("x", key).type + " " + Base64.encodeToString(key, Base64.NO_WRAP)
                if (h.hostKey.isBlank()) { seenKey = got; return HostKeyRepository.OK } // trust on first use
                if (h.hostKey == got) return HostKeyRepository.OK
                changed = fingerprint(h.hostKey) to fingerprint(got)
                return HostKeyRepository.CHANGED
            }
            override fun add(hostkey: HostKey?, ui: UserInfo?) {}
            override fun remove(host: String?, type: String?) {}
            override fun remove(host: String?, type: String?, key: ByteArray?) {}
            override fun getKnownHostsRepositoryID() = "tapneko"
            override fun getHostKey(): Array<HostKey> = emptyArray()
            override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
        }
        when (h.auth) {
            SshHost.AUTH_APP_KEY -> {
                val (prv, pub) = appKey(ctx)
                jsch.addIdentity("tapneko", prv.toByteArray(), pub.toByteArray(), null)
            }
            SshHost.AUTH_KEY -> {
                if (h.privateKey.isBlank()) throw IllegalArgumentException("没有填写私钥")
                jsch.addIdentity("imported", h.privateKey.trim().toByteArray() + '\n'.code.toByte(), null,
                    h.passphrase.takeIf { it.isNotEmpty() }?.toByteArray())
            }
        }
        val s = jsch.getSession(h.user, h.host.trim(), h.port)
        s.setConfig("StrictHostKeyChecking", "yes")
        s.setConfig("PreferredAuthentications",
            if (h.auth == SshHost.AUTH_PASSWORD) "password,keyboard-interactive" else "publickey")
        if (h.auth == SshHost.AUTH_PASSWORD) {
            s.setPassword(h.password)
            s.userInfo = PasswordInfo(h.password)
        }
        s.serverAliveInterval = 20_000
        try {
            s.connect(timeoutMs)
        } catch (e: JSchException) {
            changed?.let { (a, b) -> throw HostKeyChanged(a, b) }
            if (e is JSchChangedHostKeyException) throw HostKeyChanged(fingerprint(h.hostKey), "?")
            throw Exception(explain(e), e)
        }
        return Conn(h, s, seenKey)
    }

    /** Runs [command] (no PTY, stdin closed). Collects at most [maxBytes] of each stream. Blocking-free: polls. */
    suspend fun exec(conn: Conn, command: String, timeoutMs: Long, maxBytes: Int = 200_000): ExecResult =
        withContext(Dispatchers.IO) {
            val ch = conn.session.openChannel("exec") as ChannelExec
            ch.setCommand(command)
            ch.setInputStream(null)
            val out = ch.inputStream
            val err = ch.errStream
            val o = Collector(maxBytes); val e = Collector(maxBytes)
            try {
                ch.connect(10_000)
                runCatching { ch.outputStream.close() } // EOF on stdin so commands that read it don't hang
                val deadline = System.currentTimeMillis() + timeoutMs
                var timedOut = false
                while (true) {
                    val got = o.drain(out) + e.drain(err)
                    if (ch.isClosed && out.available() == 0 && err.available() == 0) break
                    if (System.currentTimeMillis() > deadline) { timedOut = true; break }
                    if (got == 0) delay(40)
                }
                o.drain(out); e.drain(err)
                ExecResult(if (timedOut) null else ch.exitStatus, o.text(), e.text(), timedOut, o.over || e.over)
            } finally {
                ch.disconnect()
            }
        }

    private class Collector(val max: Int) {
        private val buf = ByteArrayOutputStream()
        var over = false; private set
        private val tmp = ByteArray(8192)
        fun drain(s: InputStream): Int {
            var total = 0
            while (s.available() > 0) {
                val n = s.read(tmp, 0, minOf(tmp.size, s.available()))
                if (n <= 0) break
                total += n
                val room = max - buf.size()
                if (room > 0) buf.write(tmp, 0, minOf(n, room))
                if (n > room) over = true
            }
            return total
        }
        fun text() = buf.toString(Charsets.UTF_8.name())
    }

    private class PasswordInfo(private val pw: String) : UserInfo, UIKeyboardInteractive {
        override fun getPassphrase(): String? = null
        override fun getPassword() = pw
        override fun promptPassword(message: String?) = true
        override fun promptPassphrase(message: String?) = false
        override fun promptYesNo(message: String?) = false
        override fun showMessage(message: String?) {}
        override fun promptKeyboardInteractive(destination: String?, name: String?, instruction: String?,
                                               prompt: Array<out String>?, echo: BooleanArray?): Array<String> =
            Array(prompt?.size ?: 0) { pw }
    }

    /** "SHA256:…" of a pinned "type base64" host key. */
    fun fingerprint(pinned: String): String = runCatching {
        val blob = Base64.decode(pinned.substringAfter(' '), Base64.DEFAULT)
        val d = MessageDigest.getInstance("SHA-256").digest(blob)
        pinned.substringBefore(' ') + " SHA256:" + Base64.encodeToString(d, Base64.NO_WRAP or Base64.NO_PADDING)
    }.getOrDefault(pinned)

    private fun explain(e: JSchException): String {
        val m = e.message ?: e.toString()
        return when {
            m.contains("Auth fail", true) || m.contains("Auth cancel", true) ->
                "认证失败：用户名、密码或密钥不对（用本机密钥时，要先把公钥加进远程电脑的 ~/.ssh/authorized_keys）"
            m.contains("timeout", true) || m.contains("timed out", true) ->
                "连接超时：检查地址和端口、电脑是否开机、防火墙，以及手机和电脑是否在同一网络（Android 17 还需要允许「本地网络」权限）"
            m.contains("UnknownHost", true) -> "找不到主机：$m"
            m.contains("Connection refused", true) -> "连接被拒绝：这台电脑没有在这个端口运行 SSH 服务"
            m.contains("invalid privatekey", true) -> "私钥格式无法识别（支持 OpenSSH / PEM 格式的 Ed25519、ECDSA、RSA 私钥）"
            else -> m
        }
    }
}
