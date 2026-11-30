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
import com.jcraft.jsch.ProxySOCKS5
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
    /** Group name shown in settings ("" = ungrouped). */
    val group: String = "",
    /** Optional SOCKS5 proxy "host:port" to connect through (e.g. a proxy app's mixed port). */
    val proxy: String = "",
) {
    val label get() = "$user@$host" + if (port != 22) ":$port" else ""

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("host", host).put("port", port)
        .put("user", user).put("auth", auth).put("password", password).put("privateKey", privateKey)
        .put("passphrase", passphrase).put("note", note).put("hostKey", hostKey).put("group", group).put("proxy", proxy)

    companion object {
        const val AUTH_PASSWORD = "password"
        const val AUTH_APP_KEY = "appKey"
        const val AUTH_KEY = "key"

        fun from(o: JSONObject) = SshHost(o.optString("id"), o.optString("name"), o.optString("host"), o.optInt("port", 22),
            o.optString("user"), o.optString("auth", AUTH_APP_KEY), o.optString("password"), o.optString("privateKey"),
            o.optString("passphrase"), o.optString("note"), o.optString("hostKey"), o.optString("group").trim(),
            o.optString("proxy").trim())
    }
}

/** A host group in settings. [color] indexes the settings palette. */
data class SshGroup(val name: String, val color: Int = 0)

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

    // Hosts hold passwords and private keys, so they are stored encrypted with a key kept in the Android Keystore.
    // Older versions stored them as plain JSON under "sshHosts"; that is migrated on the next save.

    fun hosts(ctx: Context): List<SshHost> = runCatching {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = p.getString("sshHosts.enc", null)?.let { Vault.decrypt(it) } ?: p.getString("sshHosts", "[]")
        val a = JSONArray(raw)
        (0 until a.length()).map { SshHost.from(a.getJSONObject(it)) }
    }.onFailure { android.util.Log.w("TapNeko", "reading SSH hosts failed", it) }.getOrDefault(emptyList())

    fun saveHosts(ctx: Context, hosts: List<SshHost>) {
        val json = JSONArray().apply { hosts.forEach { put(it.toJson()) } }.toString()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("sshHosts.enc", Vault.encrypt(json)).remove("sshHosts").apply()
    }

    /** Groups in display order: the saved list, then any group a host names that isn't in it yet. */
    fun groups(ctx: Context, hosts: List<SshHost> = hosts(ctx)): List<SshGroup> {
        val saved = runCatching {
            val a = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("sshGroups", "[]"))
            (0 until a.length()).map { a.getJSONObject(it).let { o -> SshGroup(o.getString("name"), o.optInt("color")) } }
        }.getOrDefault(emptyList()).filter { it.name.isNotBlank() }.distinctBy { it.name }
        val extra = hosts.map { it.group }.filter { it.isNotBlank() && saved.none { g -> g.name == it } }.distinct()
        return saved + extra.mapIndexed { i, n -> SshGroup(n, saved.size + i) }
    }

    fun saveGroups(ctx: Context, groups: List<SshGroup>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("sshGroups",
            JSONArray().apply { groups.forEach { put(JSONObject().put("name", it.name).put("color", it.color)) } }.toString()).apply()
    }

    data class ImportResult(val added: Int, val updated: Int, val groups: Int)

    /**
     * Imports a host list: {"hosts":[{name, group, host, port, user, auth, privateKey, passphrase, password, proxy,
     * hostKey, note}], "groups":[{name, color}]}. Hosts are matched by name; a match is replaced (keeping its id).
     */
    fun importJson(ctx: Context, text: String): ImportResult {
        val root = JSONObject(text)
        val arr = root.optJSONArray("hosts") ?: throw IllegalArgumentException(Res.str(R.string.ssh_err_no_hosts_list))
        val incoming = (0 until arr.length()).map { SshHost.from(arr.getJSONObject(it)) }
            .map { it.copy(name = it.name.trim(), host = it.host.trim(), user = it.user.trim(),
                auth = it.auth.takeIf { a -> a in setOf(SshHost.AUTH_PASSWORD, SshHost.AUTH_APP_KEY, SshHost.AUTH_KEY) }
                    ?: SshHost.AUTH_APP_KEY) }
        val bad = incoming.filter { it.name.isBlank() || it.host.isBlank() || it.user.isBlank() || it.port !in 1..65535 }
        if (bad.isNotEmpty()) throw IllegalArgumentException(
            Res.app.resources.getQuantityString(R.plurals.ssh_err_hosts_incomplete, bad.size, bad.size))
        val list = hosts(ctx).toMutableList()
        var added = 0; var updated = 0
        incoming.distinctBy { it.name }.forEach { h ->
            val i = list.indexOfFirst { it.name == h.name }
            if (i >= 0) { list[i] = h.copy(id = list[i].id); updated++ }
            else { list += h.copy(id = UUID.randomUUID().toString()); added++ }
        }
        saveHosts(ctx, list)
        val groups = groups(ctx, list).toMutableList()
        val ga = root.optJSONArray("groups")
        var newGroups = 0
        if (ga != null) for (k in 0 until ga.length()) {
            val o = ga.getJSONObject(k); val n = o.optString("name").trim()
            if (n.isEmpty()) continue
            val g = SshGroup(n, if (o.has("color")) o.optInt("color") else groups.size)
            val i = groups.indexOfFirst { it.name == n }
            if (i >= 0) groups[i] = g else { groups += g; newGroups++ }
        }
        saveGroups(ctx, groups)
        return ImportResult(added, updated, newGroups)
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
        val prv = p.getString("sshKey.private.enc", null)?.let { Vault.decrypt(it) } ?: p.getString("sshKey.private", null)
        val pub = p.getString("sshKey.public", null)
        if (!prv.isNullOrBlank() && !pub.isNullOrBlank()) {
            if (p.contains("sshKey.private")) // migrate a key stored in plain text by an older version
                p.edit().putString("sshKey.private.enc", Vault.encrypt(prv)).remove("sshKey.private").apply()
            return prv to pub
        }
        val kp = KeyPair.genKeyPair(JSch(), KeyPair.ED25519)
        val prvOut = ByteArrayOutputStream().also { kp.writeOpenSSHv1PrivateKey(it, null) }
        val pubOut = ByteArrayOutputStream().also { kp.writePublicKey(it, "tapneko@" + android.os.Build.MODEL.replace(' ', '-')) }
        kp.dispose()
        val r = prvOut.toString(Charsets.UTF_8.name()) to pubOut.toString(Charsets.UTF_8.name()).trim()
        p.edit().putString("sshKey.private.enc", Vault.encrypt(r.first)).putString("sshKey.public", r.second).apply()
        return r
    }

    /** Addresses Android 17 treats as "local network" (needs ACCESS_LOCAL_NETWORK when targeting API 37). */
    fun isLanAddress(host: String): Boolean {
        val h = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        if (h.isEmpty() || h == "localhost" || h.startsWith("127.") || h == "::1") return false
        val v4 = h.split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 4 && h.count { c -> c == '.' } == 3 }
        if (v4 != null) {
            val (a, b) = v4
            return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
        }
        if (':' in h) return h.startsWith("fe8") || h.startsWith("fe9") || h.startsWith("fea") || h.startsWith("feb") ||
                h.startsWith("fc") || h.startsWith("fd")
        return '.' !in h || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home") || h.endsWith(".internal")
    }

    /** True when [h] can't be reached because Android 17's local-network permission is missing. */
    fun needsLocalNetwork(ctx: Context, h: SshHost): Boolean {
        val dial = runCatching { parseProxy(h.proxy)?.first }.getOrNull() ?: h.host
        return android.os.Build.VERSION.SDK_INT >= 37 && isLanAddress(dial) &&
            ctx.checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK") != android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    // ---------------------------------------------------------------- connecting

    class HostKeyChanged(val expected: String, val got: String) : Exception(
        Res.str(R.string.ssh_err_host_key_changed, expected, got))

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
                if (h.privateKey.isBlank()) throw IllegalArgumentException(Res.str(R.string.ssh_err_no_private_key))
                jsch.addIdentity("imported", h.privateKey.trim().toByteArray() + '\n'.code.toByte(), null,
                    h.passphrase.takeIf { it.isNotEmpty() }?.toByteArray())
            }
        }
        val s = jsch.getSession(h.user, h.host.trim(), h.port)
        s.setConfig("StrictHostKeyChecking", "yes")
        if (h.hostKey.isNotBlank()) {
            // Ask for the pinned key's type first; otherwise the server may offer another of its keys and look "changed".
            val type = h.hostKey.substringBefore(' ')
            val first = if (type == "ssh-rsa") listOf("rsa-sha2-512", "rsa-sha2-256", "ssh-rsa") else listOf(type)
            val rest = (s.getConfig("server_host_key") ?: "").split(',').filter { it.isNotBlank() && it !in first }
            s.setConfig("server_host_key", (first + rest).joinToString(","))
        }
        parseProxy(h.proxy)?.let { (ph, pp) -> s.setProxy(ProxySOCKS5(ph, pp)) }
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
            throw Exception(explain(e, h), e)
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

    /** "host:port" (or "[v6]:port", or a bare host meaning port 1080) → pair; null when blank. */
    fun parseProxy(p: String): Pair<String, Int>? {
        val t = p.trim().removePrefix("socks5://").removePrefix("socks://").trimEnd('/')
        if (t.isEmpty()) return null
        val host: String; val port: Int
        if (t.startsWith("[")) {
            host = t.substringAfter('[').substringBefore(']')
            port = t.substringAfter("]:", "1080").toIntOrNull() ?: throw IllegalArgumentException(Res.str(R.string.ssh_err_proxy_port, p))
        } else if (t.count { it == ':' } == 1) {
            host = t.substringBefore(':')
            port = t.substringAfter(':').toIntOrNull() ?: throw IllegalArgumentException(Res.str(R.string.ssh_err_proxy_port, p))
        } else { host = t; port = 1080 }
        if (host.isBlank() || port !in 1..65535) throw IllegalArgumentException(Res.str(R.string.ssh_err_proxy_address, p))
        return host to port
    }

    private fun explain(e: JSchException, h: SshHost): String {
        val m = e.message ?: e.toString()
        if (e is com.jcraft.jsch.JSchProxyException || m.startsWith("ProxySOCKS5"))
            return Res.str(R.string.ssh_err_via_proxy, h.proxy, if (m.contains("ConnectException") || m.contains("refused", true))
                Res.str(R.string.ssh_err_proxy_not_running) else m.substringAfter(": ").ifBlank { m })
        return when {
            m.contains("Auth fail", true) || m.contains("Auth cancel", true) ->
                Res.str(R.string.ssh_err_auth)
            m.contains("timeout", true) || m.contains("timed out", true) ->
                Res.str(R.string.ssh_err_timeout)
            m.contains("UnknownHost", true) -> Res.str(R.string.ssh_err_unknown_host, m)
            m.contains("Connection refused", true) -> Res.str(R.string.ssh_err_refused)
            m.contains("invalid privatekey", true) -> Res.str(R.string.ssh_err_bad_private_key)
            else -> m
        }
    }
}

/** AES-GCM with a key that never leaves the Android Keystore. Values are "base64(iv | ciphertext)". */
internal object Vault {
    private const val ALIAS = "tapneko.ssh"

    private fun key(): javax.crypto.SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? javax.crypto.SecretKey)?.let { return it }
        val gen = javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    fun decrypt(enc: String): String {
        val all = Base64.decode(enc, Base64.NO_WRAP)
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, all, 0, 12))
        return String(c.doFinal(all, 12, all.size - 12), Charsets.UTF_8)
    }
}
