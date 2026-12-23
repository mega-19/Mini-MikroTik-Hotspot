package com.minimikrotik.portal

import android.util.Log
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object DnsServer {
    private val hosts = setOf(
        "www.msftconnecttest.com",
        "msftconnecttest.com",
        "www.msftncsi.com",
        "dns.msftncsi.com",
    )

    fun start(gateway: String, stop: AtomicBoolean, upstreamDns: List<String>) {
        val socket = try {
            // الربط بعنوان البوابة نفسه (نفس عنوان الـ DNAT) عشان رد الـ DNS يطابق قاعدة الـ conntrack
            // والـ NAT يرجّع مصدره لعنوان خادم DNS اللي العميل سأله فعلاً (DHCP أو غيره) بدل عنوان البوابة.
            DatagramSocket(PortalConfig.dnsPort, InetAddress.getByName(gateway))
        } catch (e: Exception) {
            // البورت ممكن يكون محجوز (مثلًا mDNS على رومات AOSP في 5353) — نسيبه يظهر في اللوج بدل ما يفشل في صمت.
            Log.e("DnsServer", "bind failed on port ${PortalConfig.dnsPort}", e)
            return
        }
        val resolvers = (upstreamDns + listOf("8.8.8.8", "1.1.1.1")).distinct()
        val pool = Executors.newCachedThreadPool { r -> Thread(r, "dns-forward").apply { isDaemon = true } }
        socket.use { sock ->
            val ipBytes = InetAddress.getByName(gateway).address
            val buf = ByteArray(2048)
            while (!stop.get()) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    sock.receive(packet)
                    val query = packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
                    val client = packet.address
                    val clientPort = packet.port
                    val clientIp = client.hostAddress ?: ""
                    val authed = try { PortalStore.db.get(clientIp)?.authed == true } catch (_: Exception) { false }

                    val response = buildResponse(query, ipBytes, authed)
                    if (response != null) {
                        sock.send(DatagramPacket(response, response.size, client, clientPort))
                    } else {
                        // أي استعلام غير أسماء الفحص يتForward لـ DNS الحقيقي
                        pool.execute {
                            // جرّب كل الـ resolvers بالترتيب: أي قائمة قديمة من dumpsys ممكن يكون فيها عناوين ميتة.
                            var forwarded = false
                            for (resolverIp in resolvers) {
                                if (stop.get() || forwarded) break
                                try {
                                    DatagramSocket().use { forward ->
                                        forward.soTimeout = 1500
                                        val resolver = InetAddress.getByName(resolverIp)
                                        forward.connect(resolver, 53)
                                        forward.send(DatagramPacket(query, query.size, resolver, 53))
                                        val answer = ByteArray(4096)
                                        val reply = DatagramPacket(answer, answer.size)
                                        forward.receive(reply)
                                        val bytes = reply.data.copyOfRange(reply.offset, reply.offset + reply.length)
                                        if (!stop.get()) sock.send(DatagramPacket(bytes, bytes.size, client, clientPort))
                                        forwarded = true
                                    }
                                } catch (_: Exception) {
                                    // جرّب اللي بعده
                                }
                            }
                            if (!forwarded) Log.w("DnsServer", "forward failed for $clientIp:$clientPort via $resolvers")
                        }
                    }
                } catch (_: Exception) {
                    // socket closed while stopping
                }
            }
        }
        pool.shutdownNow()
    }

    /** يرد على أسماء فحص الاتصال بعنوان البوابة، والباقي يترجمه للـ DNS الحقيقي. */
    private fun buildResponse(data: ByteArray, ip: ByteArray, authed: Boolean): ByteArray? {
        if (data.size < 12 || (data[2].toInt() and 0x80) != 0) return null
        val qd = u16(data, 4)
        if (qd != 1) return null

        var pos = 12
        val labels = mutableListOf<String>()
        while (pos < data.size) {
            val len = data[pos].toInt() and 0xFF
            if (len == 0) { pos++; break }
            if (len and 0xC0 != 0 || pos + len + 1 > data.size) return null
            labels.add(String(data, pos + 1, len, Charsets.US_ASCII))
            pos += len + 1
        }
        if (pos + 4 > data.size) return null
        val qtype = u16(data, pos)
        val qclass = u16(data, pos + 2)
        val questionEnd = pos + 4
        val name = labels.joinToString(".").lowercase().trimEnd('.')
        if (qclass != 1) return null

        // فلترة DNS: NXDOMAIN قبل أي حاجة تانية
        if ((qtype == 1 || qtype == 28) && isBlocked(name)) return nxDomain(data, questionEnd)

        val isA = qtype == 1 && name in hosts && !authed
        if (!isA) return null

        val out = ByteArrayOutputStream()
        out.write(data[0].toInt()); out.write(data[1].toInt())
        out.write(0x81); out.write(0x80)
        out.write(0); out.write(1)                 // QDCOUNT = 1
        out.write(0); out.write(1)                 // ANCOUNT = 1
        out.write(0); out.write(0)                 // NSCOUNT
        out.write(0); out.write(0)                 // ARCOUNT
        out.write(data, 12, questionEnd - 12)
        out.write(0xC0); out.write(0x0C)           // pointer to question name
        out.write(shortBytes(1))                   // TYPE A
        out.write(shortBytes(1))                   // CLASS IN
        out.write(intBytes(30))                    // TTL
        out.write(shortBytes(4))                   // RDLENGTH
        out.write(ip)
        return out.toByteArray()
    }

    private fun isBlocked(name: String): Boolean {
        if (!PortalConfig.dnsFiltering) return false
        return try {
            PortalStore.db.dnsFilters().any { rule ->
                val raw = rule.value.trim().lowercase().trimEnd('.')
                if (raw.isBlank()) return@any false
                when {
                    raw.startsWith("=") -> name == raw.removePrefix("=")
                    raw.startsWith("*.") -> {
                        val base = raw.removePrefix("*.")
                        base.isNotBlank() && (name == base || name.endsWith(".$base"))
                    }
                    else -> name == raw || name.endsWith(".$raw")
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    /** رد NXDOMAIN مع ترك سؤال العميل زي ما هو. */
    private fun nxDomain(data: ByteArray, questionEnd: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(data[0].toInt()); out.write(data[1].toInt())
        out.write(0x81); out.write(0x83)          // QR + RD + RA + RCODE=3
        out.write(0); out.write(1)                // QD = 1
        out.write(0); out.write(0)                // AN = 0
        out.write(0); out.write(0)                // NS = 0
        out.write(0); out.write(0)                // AR = 0
        out.write(data, 12, questionEnd - 12)
        return out.toByteArray()
    }

    private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
    private fun shortBytes(v: Int) = ByteBuffer.allocate(2).putShort(v.toShort()).array()
    private fun intBytes(v: Int) = ByteBuffer.allocate(4).putInt(v).array()
}
