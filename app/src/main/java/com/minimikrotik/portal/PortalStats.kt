package com.minimikrotik.portal

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

object PortalStats {
    private var tick = 0
    // أحداث hostapd هي أدق طريقة نعرف بها إن العميل قفل الواي فاي ورجع (حتى لو خادم DHCP
    // بتاع Android هو اللي سلّم العنوان، وبث DHCP ما بيمرّش على iptables هنا).
    private val seenHostapdEvents = LinkedHashSet<String>()
    private val disconnectedAt = ConcurrentHashMap<String, Long>()
    private var hostapdPrimed = false

    private fun macKey(raw: String): String = raw.trim().lowercase().replace(".", ":")

    /** مراقبة مستقلة عن `check_interval` عشان إشعار الدخول يظهر فوراً بعد الريكونّكت. */
    fun monitorHostapd(stop: AtomicBoolean) {
        while (!stop.get()) {
            try {
                processHostapdEventsOnce()
            } catch (e: Exception) {
                android.util.Log.e("PortalStats", "hostapd monitor failed", e)
            }
            try {
                Thread.sleep(2_000L)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    /** hostapd بيكتب MAC كامل مع أحداث الاتصال/الانفصال، فبنستخدمها للكشف السريع. */
    private fun processHostapdEventsOnce() {
        // ملاحظة: `-t N` مع `-s` بيصفّي قبل الفلترة على أندرويد 12، فبناخد كل سجل
        // hostapd ونكتفي بالآخر 400 سطر هنا.
        val output = RootShell.run("logcat -d -s hostapd").second.lines().takeLast(400)
        val event = Regex("^(\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d+).*AP-STA-(DISCONNECTED|CONNECTED)\\s+([0-9a-fA-F:.]+)")
        val parsed = output.mapNotNull { line ->
            event.find(line)?.let { m ->
                val rawMac = m.groupValues[3]
                // hostapd بيطبع كمان صيغة مختصرة (D0.C0.D9)؛ بنستبعدها عشان ما تتكررش الأحداث.
                if (rawMac.count { it == ':' } < 5) null else
                    Triple("${m.groupValues[1]} ${m.groupValues[2]} ${rawMac.lowercase()}",
                        m.groupValues[2], macKey(rawMac))
            }
        }
        if (!hostapdPrimed) {
            parsed.forEach { seenHostapdEvents.add(it.first) }
            hostapdPrimed = true
            return
        }
        parsed.forEach { (key, type, mac) ->
            if (seenHostapdEvents.size > 4_000) {
                seenHostapdEvents.iterator().let { it.next(); it.remove() }
            }
            if (!seenHostapdEvents.add(key)) return@forEach
            if (type == "DISCONNECTED") {
                disconnectedAt[mac] = System.currentTimeMillis()
            } else {
                // قد يظهر الحدثان في نفس الـ snapshot، فمش بنشترط فاصل زمني.
                disconnectedAt.remove(mac) ?: return@forEach
                PortalStore.db.all().firstOrNull { macKey(it.mac) == mac }?.let { c ->
                    if (c.authed && !c.blocked) {
                        IptablesManager.revokeClient(c.ip, c.mac)
                        PortalStore.db.logout(c.ip)
                        PortalStore.db.logEvent(c.ip, "إعادة اتصال — صفحة الدخول مطلوبة من جديد")
                    }
                }
            }
        }
    }

    fun loop(stop: AtomicBoolean, net: NetInfo) {
        while (!stop.get()) {
            tick++
            try {
                IptablesManager.repair(net)
                IptablesManager.syncPolicies()

                val now = System.currentTimeMillis()

                // اكتشاف عملاء جدد من الـ ARP (مجرد إضافة للقائمة، مش دليل على حضور حقيقي).
                RootShell.run("cat /proc/net/arp").second.lines().drop(1).forEach { line ->
                    val f = line.trim().split(Regex("\\s+"))
                    if (f.size >= 4 && f[2] == "0x2" && f[0].matches(Regex("\\d+\\.\\d+\\.\\d+\\.\\d+"))) {
                        PortalStore.db.ensureArpClient(f[0], f[3])
                    }
                }

                val counters = IptablesManager.counters()
                PortalStore.db.all().forEach { old ->
                    val (up, down) = counters[old.ip] ?: (old.bytesUp to old.bytesDown)
                    val deltaBytes = (up - old.bytesUp).coerceAtLeast(0) +
                        (down - old.bytesDown).coerceAtLeast(0)
                    if (old.authed && counters.containsKey(old.ip)) {
                        PortalStore.db.logUsage(
                            old.ip, old.username, old.profile,
                            (up - old.bytesUp).coerceAtLeast(0),
                            (down - old.bytesDown).coerceAtLeast(0),
                        )
                    }
                    PortalStore.db.updateCounters(old.ip, up, down)
                    val c = PortalStore.db.get(old.ip) ?: return@forEach
                    if (!c.authed) return@forEach

                    val profile = PortalStore.db.profile(c.profile)
                    val user = if (c.userId > 0) PortalStore.db.userById(c.userId) else null
                    // كوبون:CODE في اسم المستخدم — userId سالب يعني جلسة خارجية.
                    val voucherCode = if (c.userId == -1)
                        c.username.removePrefix("كوبون:").takeIf { it != c.username } else null
                    val voucher = voucherCode?.let { PortalStore.db.voucher(it) }
                    val external = c.userId < 0

                    // الزمن يُحسب مرة واحدة لكل دورة (بحد أقصى 3 دورات بعد إعادة تشغيل الخدمة).
                    val chargeFrom = c.chargedAt.takeIf { it > 0 } ?: c.loginAt
                    val elapsedSec = ((now - chargeFrom) / 1000L).coerceIn(
                        0, (PortalConfig.checkIntervalSec * 3 + 5).toLong()
                    )
                    PortalStore.db.setField(c.ip, "charged_at", now)
                    if (user != null) PortalStore.db.consumeUserUsage(user.id, deltaBytes, elapsedSec)
                    if (voucher != null) PortalStore.db.consumeVoucherUsage(voucherCode!!, deltaBytes, elapsedSec)

                    // قراءة الحالة بعد إضافة الاستهلاك الجديد.
                    val cu = user?.let { PortalStore.db.userById(it.id) }
                    val cv = voucherCode?.let { PortalStore.db.voucher(it) }
                    val quota = when {
                        cu != null && cu.quotaMb > 0 -> cu.quotaMb
                        cv != null && cv.quotaMb > 0 -> cv.quotaMb
                        c.quotaMb > 0 -> c.quotaMb
                        else -> profile.quotaMb
                    }
                    val uptimeMin = when {
                        cu != null && cu.uptimeMin > 0 -> cu.uptimeMin
                        cv != null && cv.uptimeMin > 0 -> cv.uptimeMin
                        c.uptimeMin > 0 -> c.uptimeMin
                        else -> profile.uptimeMin
                    }
                    // الحصة المعروضة في /me تفضل الحد الأصلي؛ المنع بيتحسب من التراكمي.
                    if (quota != c.quotaMb) PortalStore.db.setField(c.ip, "quota_mb", quota)

                    val sessionUsedMb = (c.bytesUp + c.bytesDown) / 1048576.0
                    val usedMb = when {
                        cu != null -> cu.usedMb
                        cv != null -> cv.usedMb
                        else -> sessionUsedMb
                    }
                    val usedSec = when {
                        cu != null -> cu.usedSeconds
                        cv != null -> cv.usedSeconds
                        else -> now - c.loginAt
                    }

                    val reason = when {
                        c.blocked -> "محظور من الأدمن"
                        cu != null && cu.disabled -> "الحساب معطّل — راجع الأدمن"
                        cu != null && cu.expired -> {
                            PortalStore.db.disableUserAuto(cu.name)
                            "انتهت صلاحية الحساب — الحساب اتعطّل"
                        }
                        cu == null && c.userId > 0 -> "حساب المستخدم محذوف"
                        voucherCode != null && cv == null -> "الكرت محذوف"
                        cv != null && cv.disabled -> "الكرت معطّل — راجع الأدمن"
                        cv != null && cv.expired -> {
                            PortalStore.db.disableVoucherAuto(cv.code)
                            "انتهت صلاحية الكرت — الكرت اتعطّل"
                        }
                        !external && user == null && !PortalConfig.allowGuest -> "مطلوب حساب مستخدم"
                        quota > 0 && usedMb >= quota -> {
                            if (cu != null) PortalStore.db.disableUserAuto(cu.name)
                            if (cv != null) PortalStore.db.disableVoucherAuto(cv.code)
                            when {
                                cv != null -> "انتهت حصة الكرت ($quota MB) — الكرت اتعطّل، راجع الأدمن"
                                cu != null -> "انتهت الحصة ($quota MB) — الحساب اتعطّل، راجع الأدمن"
                                else -> "انتهت الحصة ($quota MB)"
                            }
                        }
                        uptimeMin > 0 && usedSec >= uptimeMin * 60L -> {
                            if (cu != null) PortalStore.db.disableUserAuto(cu.name)
                            if (cv != null) PortalStore.db.disableVoucherAuto(cv.code)
                            when {
                                cv != null -> "انتهى زمن الكرت ($uptimeMin دقيقة) — الكرت اتعطّل، راجع الأدمن"
                                cu != null -> "انتهى الزمن المسموح ($uptimeMin دقيقة) — الحساب اتعطّل، راجع الأدمن"
                                else -> "انتهى الزمن المسموح ($uptimeMin دقيقة)"
                            }
                        }
                        profile.idleMin > 0 && now - c.lastTraffic >= profile.idleMin * 60_000L ->
                            "مهلة الخمول (${profile.idleMin} د)"
                        else -> null
                    }

                    if (reason != null) {
                        PortalStore.db.setNotice(c.ip, reason)
                        IptablesManager.revokeClient(c.ip, c.mac)
                        PortalStore.db.logout(c.ip)
                        PortalStore.db.logEvent(c.ip, reason)
                    }
                }
                if (PortalConfig.staleClientMinutes > 0) {
                    PortalStore.db.deleteStaleClients(PortalConfig.staleClientMinutes).forEach { removed ->
                        IptablesManager.forgetClient(removed.ip, removed.mac)
                    }
                }

                if (PortalConfig.radiusAccounting && tick % 12 == 0) {
                    PortalStore.db.active().forEach { c ->
                        RadiusClient.accounting(
                            c.token, c.username, c.mac, c.ip, 3, c.bytesUp, c.bytesDown,
                            ((System.currentTimeMillis() - c.loginAt) / 1000L).coerceAtLeast(0),
                        )
                    }
                }
                PortalController.refresh()
            } catch (e: Exception) {
                android.util.Log.e("PortalStats", "tick $tick failed", e)
            }
            try {
                Thread.sleep(PortalConfig.checkIntervalSec * 1000L)
            } catch (_: InterruptedException) {
                break
            }
        }
    }
}
