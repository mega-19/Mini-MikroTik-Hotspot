package com.minimikrotik.portal

import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * خادم DHCP داخلي خفيف يعمل على المنفذ 6767، والـ iptables يعمل REDIRECT من 67 إليه
 * ثم SNAT للردود عشان تظهر للعملاء كأنها من المنفذ 67. كده نقدر نغيّر عنوان البوابة
 * ونفرض صفحة الدخول تلقائياً لما العميل يعمل reconnect.
 */
object DhcpServer {
    const val PORT = 6767
    private const val LEASE_SECONDS = 3600
    private const val MAGIC = 0x63825363.toInt()
    private const val TAG = "DhcpServer"

    private data class Parsed(
        val xid: Int,
        val mac: String,
        val ciaddr: ByteArray,
        val flags: Int,
        val type: Int,
        val requested: String,
        val serverId: String,
    ) {
        val broadcast: Boolean get() = (flags and 0x8000) != 0
        val initial: Boolean get() = type == 1 || (type == 3 && ciaddr.all { it == 0.toByte() })
    }

    fun start(gateway: String, subnet: String, stop: AtomicBoolean) {
        val socket = try {
            DatagramSocket(null).apply {
                reuseAddress = true
                // نستقبل على كل العناوين: الـ REDIRECT بيحوّل البرودكاست لعنوان الواجهة
                // الأساسي، والـ SNAT في iptables هو اللي بيخلي الرد يظهر من عنوان البوابة.
                bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), PORT))
                broadcast = true
                soTimeout = 1000
            }
        } catch (e: Exception) {
            Log.e(TAG, "bind $gateway:$PORT failed", e)
            return
        }

        socket.use { sock ->
            val leases = ConcurrentHashMap<String, String>() // mac -> ip
            val used = ConcurrentHashMap<String, String>()   // ip -> mac
            val prefix = subnet.substringAfterLast('/').toIntOrNull() ?: 24
            val mask = maskOf(prefix)
            val broadcast = broadcastOf(gateway, mask)
            val gwBytes = ipBytes(gateway)
            val maskBytes = ipBytes(longToIp(mask))
            val bcastBytes = ipBytes(broadcast)
            val (rawStart, rawEnd) = poolBounds(gateway, subnet)
            val start = ipToLong(rawStart)
            val end = ipToLong(rawEnd)
            val buf = ByteArray(2048)

            Log.i(TAG, "started gw=$gateway pool=$rawStart-$rawEnd mask=$prefix")

            while (!stop.get()) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    sock.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: Exception) {
                    break
                }

                try {
                val r = parse(packet.data, packet.length) ?: continue
                when (r.type) {
                    7 -> { // RELEASE: العميل قفل الواي فاي أو حصل ipconfig /release
                        val ip = r.ciaddrIp().ifBlank { leases[r.mac].orEmpty() }
                        if (ip.isNotBlank()) {
                            used.remove(ip, r.mac)
                            leases.remove(r.mac, ip)
                            resetSession(r.mac, ip)
                            Log.i(TAG, "RELEASE mac=${r.mac} ip=$ip")
                        }
                        continue
                    }
                    4 -> { // DECLINE
                        val ip = r.requested.ifBlank { leases[r.mac].orEmpty() }
                        if (ip.isNotBlank()) {
                            used[ip] = "declined"
                            leases.forEach { (k, v) -> if (v == ip) leases.remove(k, ip) }
                        }
                        continue
                    }
                }

                // تجاهل الطلب اللي موجّه لسيرفر DHCP تاني (لو dnsmasq لسه شغال).
                if (r.type == 3 && r.serverId.isNotBlank() && r.serverId != gateway) {
                    Log.w(TAG, "REQUEST for other server ${r.serverId} ignored")
                    continue
                }

                val msgType = when (r.type) {
                    1 -> 2  // DISCOVER -> OFFER
                    3 -> 5  // REQUEST  -> ACK
                    8 -> 5  // INFORM   -> ACK
                    else -> continue
                }

                val offered = if (r.type == 8) r.ciaddrIp().ifBlank { gateway }
                    else assign(r, leases, used, gateway, start, end)
                if (offered.isBlank()) continue

                if (msgType == 5) {
                    leases[r.mac] = offered
                    used.putIfAbsent(offered, r.mac)
                }

                // أول اتصال/بعد ريكونّكت: امسح الجلسة القديمة عشان إشعار الدخول يظهر تاني.
                if (r.initial && r.type != 8) resetSession(r.mac, offered)

                val response = reply(r, msgType, offered, gwBytes, maskBytes, bcastBytes)
                val target = if (r.type == 8 || (!r.broadcast && !r.ciaddr.all { it == 0.toByte() })) {
                    InetAddress.getByAddress(r.ciaddr)
                } else {
                    InetAddress.getByName("255.255.255.255")
                }
                try {
                    sock.send(DatagramPacket(response, response.size, target, 68))
                    Log.i(TAG, "${if (msgType == 2) "OFFER" else "ACK"} mac=${r.mac} ip=$offered to=$target")
                } catch (e: Exception) {
                    Log.w(TAG, "send failed: ${e.message}")
                }
                } catch (e: Exception) {
                    Log.w(TAG, "packet handling failed", e)
                }
            }
        }
    }

    /** يلغي السماح ويقفل الجلسة القديمة، فأول استعلام NCSI يترجّع للبوابة. */
    private fun resetSession(mac: String, ip: String) {
        val c = PortalStore.db.get(ip)?.takeIf { it.authed }
            ?: PortalStore.db.all().firstOrNull { it.mac.equals(mac, ignoreCase = true) && it.authed }
            ?: return
        IptablesManager.revokeClient(c.ip, c.mac)
        PortalStore.db.logout(c.ip)
        PortalStore.db.logEvent(c.ip, "إعادة اتصال DHCP — صفحة الدخول مطلوبة من جديد")
        Log.i(TAG, "session reset ip=${c.ip} mac=$mac")
    }

    private fun Parsed.ciaddrIp(): String = longToIp(
        ByteBuffer.wrap(ciaddr, 0, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
    ).takeIf { it != "0.0.0.0" }.orEmpty()

    private fun poolBounds(gateway: String, subnet: String): Pair<String, String> {
        var a = PortalConfig.dhcpPoolStart.ifBlank { PortalConfig.defaultPoolStart(gateway) }
        var b = PortalConfig.dhcpPoolEnd.ifBlank { PortalConfig.defaultPoolEnd(gateway) }
        if (!sameSubnet(a, subnet) || !sameSubnet(b, subnet) || ipToLong(a) >= ipToLong(b)) {
            a = PortalConfig.defaultPoolStart(gateway)
            b = PortalConfig.defaultPoolEnd(gateway)
        }
        return a to b
    }

    private fun sameSubnet(ip: String, subnet: String): Boolean {
        if (!PortalConfig.validIp(ip)) return false
        val parts = subnet.split('/')
        val prefix = parts.getOrNull(1)?.toIntOrNull() ?: return false
        val net = ipToLong(parts[0]) and maskOf(prefix)
        return (ipToLong(ip) and maskOf(prefix)) == net
    }

    private fun assign(
        r: Parsed,
        leases: ConcurrentHashMap<String, String>,
        used: ConcurrentHashMap<String, String>,
        gateway: String,
        start: Long,
        end: Long,
    ): String {
        // تجديد عقد: العنوان الحالي هو المطلوب، حتى لو ما بعتش خيار Requested IP.
        val current = r.ciaddrIp()
        if ((r.type == 3 || r.type == 8) && PortalConfig.validIp(current) &&
            ipToLong(current) in start..end
        ) return current

        val requested = r.requested
        if (PortalConfig.validIp(requested) && ipToLong(requested) in start..end &&
            (used[requested] == null || used[requested] == r.mac)
        ) return requested

        val previous = leases[r.mac]
        if (previous != null && ipToLong(previous) in start..end) return previous

        var value = start
        while (value <= end) {
            val ip = longToIp(value)
            if (ip != gateway && used[ip] == null) return ip
            value++
        }
        return ""
    }

    private fun parse(data: ByteArray, length: Int): Parsed? {
        if (length < 240 || (data[0].toInt() and 0xFF) != 1) return null
        val xid = ByteBuffer.wrap(data, 4, 4).order(ByteOrder.BIG_ENDIAN).int
        val flags = ByteBuffer.wrap(data, 10, 2).order(ByteOrder.BIG_ENDIAN).short.toInt() and 0xFFFF
        val ciaddr = data.copyOfRange(12, 16)
        val mac = (0..5).joinToString(":") { "%02x".format(data[28 + it]) }
        if (ByteBuffer.wrap(data, 236, 4).int != MAGIC) return null

        var type = 0
        var requested = ""
        var serverId = ""
        var i = 240
        while (i + 1 < length) {
            val code = data[i].toInt() and 0xFF
            if (code == 255) break
            val len = data[i + 1].toInt() and 0xFF
            if (i + 2 + len > length) break
            when (code) {
                53 -> if (len >= 1) type = data[i + 2].toInt() and 0xFF
                50 -> if (len >= 4) requested = ipAt(data, i + 2)
                54 -> if (len >= 4) serverId = ipAt(data, i + 2)
            }
            i += 2 + len
        }
        if (type == 0) return null
        return Parsed(xid, mac, ciaddr, flags, type, requested, serverId)
    }

    private fun reply(
        r: Parsed,
        msgType: Int,
        yiaddr: String,
        gw: ByteArray,
        mask: ByteArray,
        broadcast: ByteArray,
    ): ByteArray {
        val b = ByteBuffer.allocate(320).order(ByteOrder.BIG_ENDIAN)
        b.put(2)                    // BOOTREPLY
        b.put(1).put(6).put(0)      // Ethernet / 6 bytes / hops
        b.putInt(r.xid)
        b.putShort(0).putShort((if (r.broadcast) 0x8000 else 0).toShort())
        b.put(if (r.type == 3 || r.type == 8) r.ciaddr else ByteArray(4))
        b.put(ipBytes(if (msgType == 2) yiaddr else if (r.type == 8) "0.0.0.0" else yiaddr))
        b.put(gw)                   // siaddr
        b.put(ByteArray(4))         // giaddr
        val mac = r.mac.split(':').map { it.toInt(16).toByte() }.toByteArray()
        b.put(mac).put(ByteArray(16 - mac.size))
        b.put(ByteArray(64))        // sname
        b.put(ByteArray(128))       // boot file
        b.putInt(MAGIC)
        b.put(53).put(1).put(msgType.toByte())
        b.put(54).put(4).put(gw)
        b.put(1).put(4).put(mask)
        b.put(3).put(4).put(gw)
        b.put(6).put(4).put(gw)
        b.put(51).put(4).put(intBytes(LEASE_SECONDS))
        b.put(28).put(4).put(broadcast)
        b.put(255.toByte())         // END
        val out = ByteArray(b.position())
        b.rewind()
        b.get(out)
        return out
    }

    private fun ipAt(data: ByteArray, i: Int): String = longToIp(
        ByteBuffer.wrap(data, i, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
    )

    private fun ipBytes(ip: String): ByteArray =
        ip.split('.').map { (it.toIntOrNull() ?: 0).toByte() }.toByteArray()

    private fun intBytes(v: Int): ByteArray = ByteBuffer.allocate(4).putInt(v).array()

    private fun ipToLong(ip: String): Long = ip.split('.').mapNotNull { it.toIntOrNull() }
        .fold(0L) { acc, part -> (acc shl 8) or (part.toLong() and 0xFF) }

    private fun longToIp(value: Long): String = listOf(
        (value ushr 24) and 0xFF, (value ushr 16) and 0xFF,
        (value ushr 8) and 0xFF, value and 0xFF,
    ).joinToString(".")

    private fun maskOf(prefix: Int): Long {
        val p = prefix.coerceIn(0, 32)
        return if (p == 0) 0L else ((0xFFFFFFFFL shl (32 - p)) and 0xFFFFFFFFL)
    }

    private fun broadcastOf(ip: String, mask: Long): String =
        longToIp((ipToLong(ip) and mask) or (mask.inv() and 0xFFFFFFFFL))
}
