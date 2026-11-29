package com.minimikrotik.portal

import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * عميل RADIUS صغير PAP + Accounting، بدون مكتبات خارجية.
 * بيتستخدم لتسجيل الدخول والمحاسبة لو RADIUS مفعّل من الإعدادات.
 */
object RadiusClient {
    data class AuthResult(
        val accepted: Boolean = false,
        val reachable: Boolean = false,
        val profile: String = "",
        val sessionTimeoutMin: Int = 0,
        val message: String = "",
    )

    fun authenticate(name: String, password: String, mac: String, gatewayIp: String): AuthResult {
        if (!PortalConfig.radiusEnabled || PortalConfig.radiusServer.isBlank()) {
            return AuthResult(reachable = false)
        }
        val secret = PortalConfig.radiusSecret.toByteArray(Charsets.UTF_8)
        val authenticator = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val id = SecureRandom().nextInt(256)
        val attrs = listOf(
            str(1, name),
            attr(2, encodePassword(password, authenticator, secret)),
            ip(4, gatewayIp),
            integer(5, 0),
            str(30, PortalConfig.ssid),
            str(31, mac),
            str(32, "MiniMikroTik"),
            integer(6, 1), // Service-Type: Login-User
        )
        val response = exchange(1, id, authenticator, attrs, secret) ?: return AuthResult(reachable = false)
        val code = response[0].toInt() and 0xFF
        val parsed = parseAttrs(response)
        return AuthResult(
            accepted = code == 2,
            reachable = true,
            profile = parsed.firstOrNull { it.first == 11 }?.second?.let { String(it, Charsets.UTF_8) }.orEmpty(),
            sessionTimeoutMin = parsed.firstOrNull { it.first == 27 }?.second
                ?.let { ByteBuffer.wrap(it).int }
                ?.div(60) ?: 0,
            message = parsed.firstOrNull { it.first == 18 }?.second
                ?.let { String(it, Charsets.UTF_8) }.orEmpty(),
        )
    }

    fun accounting(
        sessionId: String, name: String, mac: String, ip: String,
        status: Int, upBytes: Long, downBytes: Long, seconds: Long,
    ) {
        if (!PortalConfig.radiusEnabled || !PortalConfig.radiusAccounting ||
            PortalConfig.radiusServer.isBlank()
        ) return
        Thread {
            try {
                val secret = PortalConfig.radiusSecret.toByteArray(Charsets.UTF_8)
                val authenticator = ByteArray(16).also { SecureRandom().nextBytes(it) }
                val id = SecureRandom().nextInt(256)
                val attrs = listOf(
                    str(1, name),
                    ip(4, NetworkInfo.detect().gateway),
                    str(31, mac),
                    str(44, sessionId),
                    integer(40, status), // 1=Start, 2=Stop, 3=Interim-Update
                    integer(42, upBytes.toInt()),
                    integer(43, downBytes.toInt()),
                    integer(46, seconds.toInt()),
                    str(30, ip),
                )
                exchange(4, id, authenticator, attrs, secret, accounting = true)
            } catch (_: Exception) {
                // محاسبة فاشلة ما توقفش الدخول
            }
        }.apply { isDaemon = true }.run()
    }

    // ── داخلي ───────────────────────────────────────────────────────────────

    private fun exchange(
        code: Int,
        id: Int,
        authenticator: ByteArray,
        attrs: List<Pair<Int, ByteArray>>,
        secret: ByteArray,
        accounting: Boolean = false,
    ): ByteArray? = try {
        val packet = build(code, id, authenticator, attrs, secret, accounting)
        DatagramSocket().use { sock ->
            sock.soTimeout = 3000
            val server = InetAddress.getByName(PortalConfig.radiusServer)
            sock.send(DatagramPacket(packet, packet.size, server, PortalConfig.radiusPort))
            val buf = ByteArray(4096)
            val reply = DatagramPacket(buf, buf.size)
            sock.receive(reply)
            val bytes = reply.data.copyOfRange(reply.offset, reply.offset + reply.length)
            // كل رد RADIUS لازم يتوقيعه بالـ shared secret + authenticator بتاع الطلب.
            if (!validResponse(bytes, packet.copyOfRange(4, 20), secret)) {
                android.util.Log.w("RadiusClient", "invalid response authenticator (code ${bytes[0].toInt() and 0xFF})")
                return null
            }
            bytes
        }
    } catch (_: Exception) {
        null
    }

    private fun validResponse(reply: ByteArray, requestAuth: ByteArray, secret: ByteArray): Boolean {
        if (reply.size < 20) return false
        val header = reply.copyOfRange(0, 4)
        val got = reply.copyOfRange(4, 20)
        val attrs = reply.copyOfRange(20, reply.size)
        return md5(header, requestAuth, attrs, secret).contentEquals(got)
    }

    private fun build(
        code: Int,
        id: Int,
        authenticator: ByteArray,
        attrs: List<Pair<Int, ByteArray>>,
        secret: ByteArray,
        accounting: Boolean,
    ): ByteArray {
        val body = ByteArrayOutputStream()
        attrs.forEach { (type, value) ->
            body.write(type)
            body.write(value.size + 2)
            body.write(value)
        }
        val attrBytes = body.toByteArray()
        val length = 20 + attrBytes.size
        val header = byteArrayOf(
            code.toByte(), id.toByte(), (length ushr 8).toByte(), (length and 0xFF).toByte()
        )
        // Access-Request يبعت authenticator عشوائي. Accounting-Request authenticator =
        // MD5(header + 16 zeros + attributes + secret) — ويُكتب في نفس خانة الـ authenticator.
        val authField = if (accounting) {
            md5(header, ByteArray(16), attrBytes, secret)
        } else authenticator
        val out = ByteArrayOutputStream()
        out.write(header)
        out.write(authField)
        out.write(attrBytes)
        return out.toByteArray()
    }

    private fun parseAttrs(data: ByteArray): List<Pair<Int, ByteArray>> {
        if (data.size < 20) return emptyList()
        val out = mutableListOf<Pair<Int, ByteArray>>()
        var pos = 20
        while (pos + 2 <= data.size) {
            val type = data[pos].toInt() and 0xFF
            val len = data[pos + 1].toInt() and 0xFF
            if (len < 2 || pos + len > data.size) break
            out.add(type to data.copyOfRange(pos + 2, pos + len))
            pos += len
        }
        return out
    }

    private fun encodePassword(password: String, authenticator: ByteArray, secret: ByteArray): ByteArray {
        val pw = password.toByteArray(Charsets.UTF_8)
        var salt = md5(secret, authenticator)
        val out = ByteArrayOutputStream()
        var offset = 0
        while (offset < pw.size) {
            val len = minOf(16, pw.size - offset)
            val block = pw.copyOfRange(offset, offset + len)
            val encoded = ByteArray(len) { (block[it].toInt() xor salt[it].toInt()).toByte() }
            out.write(encoded)
            if (len == 16) salt = md5(secret, encoded)
            offset += len
        }
        return out.toByteArray()
    }

    private fun md5(vararg parts: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("MD5")
        parts.forEach { md.update(it) }
        return md.digest()
    }

    private fun attr(type: Int, value: ByteArray) = type to value
    private fun str(type: Int, value: String) = type to value.toByteArray(Charsets.UTF_8)
    private fun integer(type: Int, value: Int) = type to ByteBuffer.allocate(4).putInt(value).array()
    private fun ip(type: Int, value: String) = type to try {
        InetAddress.getByName(value).address
    } catch (_: Exception) {
        ByteArray(4)
    }
}
