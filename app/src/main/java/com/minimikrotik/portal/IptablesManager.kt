package com.minimikrotik.portal

import java.net.InetAddress

private const val IPT = "/system/bin/iptables"
private const val NAT = "PORTAL_NAT"
private const val GATE = "PORTAL_GATE"
private const val USAGE = "PORTAL_USAGE"
private const val GARDEN = "PORTAL_GARDEN"
private const val GARDEN_NAT = "PORTAL_GARDEN_NAT"
private const val BLOCK = "PORTAL_BLOCK"
private const val RATE = "PORTAL_RATE"
private const val ISOLATE = "PORTAL_ISOLATE"

object IptablesManager {
    private var gatewayIp: String = ""
    private var currentNet: NetInfo? = null

    private fun run(table: String, args: List<Any?>): Pair<Int, String> =
        RootShell.run(RootShell.command(*(listOf(IPT, "-w", "-t", table) + args).toTypedArray()))

    private fun ensure(table: String, check: List<Any?>, add: List<Any?>) {
        if (run(table, listOf("-C") + check).first != 0) run(table, add)
    }

    fun setup(net: NetInfo): Boolean {
        if (!net.ok) return false
        gatewayIp = net.gateway
        currentNet = net

        for ((table, chain) in listOf(
            "nat" to NAT, "nat" to GARDEN_NAT,
            "filter" to GATE, "filter" to USAGE, "filter" to GARDEN,
            "filter" to BLOCK, "filter" to RATE, "filter" to ISOLATE,
        )) {
            run(table, listOf("-N", chain))
            run(table, listOf("-F", chain))
        }

        // DNAT: كل HTTP للبوابة الداخلية، وDNS لخادمنا المحلي. الـ garden يتخطّاه.
        run("nat", listOf("-D", "PREROUTING", "-i", net.iface, "-j", NAT))
        run("nat", listOf("-I", "PREROUTING", "1", "-i", net.iface, "-j", NAT))
        ensure("nat", listOf(NAT, "-j", GARDEN_NAT), listOf("-I", NAT, "1", "-j", GARDEN_NAT))
        // على هذا الجهاز بث DHCP (0.0.0.0:68 → 255.255.255.255:67) ما بيمرّش على
        // iptables PREROUTING، فالـ REDIRECT بيكسر تجديد العقد بعد الـ release.
        // نسيب dnsmasq بتاع Android يوزّع العناوين، ونشيل أي قواعد قديمة لخادمنا.
        removeDhcpRedirect(net)
        purgeStaleDhcpRules()
        run("nat", listOf("-A", NAT, "-p", "tcp", "--dport", "80",
            "-j", "DNAT", "--to-destination", "${net.gateway}:${PortalConfig.httpPort}"))
        run("nat", listOf("-A", NAT, "-p", "udp", "--dport", "53",
            "-j", "DNAT", "--to-destination", "${net.gateway}:${PortalConfig.dnsPort}"))

        // بوابة التحكم: مفيش إنترنت إلا للي قواعده ACCEPT
        run("filter", listOf("-D", "FORWARD", "-i", net.iface, "-j", GATE))
        run("filter", listOf("-I", "FORWARD", "1", "-i", net.iface, "-j", GATE))
        ensure("filter", listOf(GATE, "-j", BLOCK), listOf("-I", GATE, "1", "-j", BLOCK))
        ensure("filter", listOf(GATE, "-j", GARDEN), listOf("-I", GATE, "2", "-j", GARDEN))
        run("filter", listOf("-A", GATE, "-p", "udp", "--dport", "53", "-j", "ACCEPT"))
        run("filter", listOf("-A", GATE, "-d", net.gateway, "-p", "tcp",
            "--dport", PortalConfig.httpPort.toString(), "-j", "ACCEPT"))
        run("filter", listOf("-A", GATE, "-j", "DROP"))

        // العدّادات أولاً، لكن بـ RETURN عشان الـ DROP في GATE يشتغل بعدها
        run("filter", listOf("-D", "FORWARD", "-i", net.iface, "-j", USAGE))
        run("filter", listOf("-I", "FORWARD", "1", "-i", net.iface, "-j", USAGE))
        run("filter", listOf("-D", "FORWARD", "-o", net.iface, "-j", USAGE))
        run("filter", listOf("-I", "FORWARD", "1", "-o", net.iface, "-j", USAGE))

        // تحديد السرعة قبل العدّادات والبوابة
        run("filter", listOf("-D", "FORWARD", "-i", net.iface, "-j", RATE))
        run("filter", listOf("-I", "FORWARD", "1", "-i", net.iface, "-j", RATE))
        run("filter", listOf("-D", "FORWARD", "-o", net.iface, "-j", RATE))
        run("filter", listOf("-I", "FORWARD", "1", "-o", net.iface, "-j", RATE))

        for (spec in listOf(
            listOf("-i", net.iface, "-p", "udp", "--dport", "67", "-j", "ACCEPT"),
            listOf("-i", net.iface, "-p", "udp", "--dport", "53", "-j", "ACCEPT"),
            listOf("-i", net.iface, "-p", "udp", "--dport", PortalConfig.dnsPort, "-j", "ACCEPT"),
            listOf("-i", net.iface, "-p", "tcp", "--dport", PortalConfig.httpPort, "-j", "ACCEPT"),
        )) {
            ensure("filter", listOf("INPUT") + spec, listOf("-I", "INPUT", "1") + spec)
        }

        // ردود DNS المحلية تظهر للعميل كأنها من المنفذ 53
        purgeStaleDnsSnat()
        val snat = listOf("POSTROUTING", "-p", "udp", "--sport", PortalConfig.dnsPort,
            "-j", "SNAT", "--to-source", "${net.gateway}:53")
        ensure("nat", snat, listOf("-A") + snat)
        addMasquerade(net)
        RootShell.run("sysctl -w net.ipv4.ip_forward=1 >/dev/null 2>&1 || /system/bin/sysctl -w net.ipv4.ip_forward=1 >/dev/null 2>&1")
        syncPolicies()
        applyRates()
        return true
    }

    /** Android بيعمل refresh لقواعد الـ tethering أحياناً؛ نرجّع قواعدنا لو اتمسحت. */
    fun repair(net: NetInfo) {
        if (!net.ok) return
        currentNet = net
        for ((table, chain) in listOf(
            "nat" to NAT, "nat" to GARDEN_NAT,
            "filter" to GATE, "filter" to USAGE, "filter" to GARDEN,
            "filter" to BLOCK, "filter" to RATE, "filter" to ISOLATE,
        )) run(table, listOf("-N", chain))

        ensure("nat", listOf("PREROUTING", "-i", net.iface, "-j", NAT),
            listOf("-I", "PREROUTING", "1", "-i", net.iface, "-j", NAT))
        ensure("nat", listOf(NAT, "-j", GARDEN_NAT), listOf("-I", NAT, "1", "-j", GARDEN_NAT))
        removeDhcpRedirect(net)
        purgeStaleDhcpRules()
        ensure("filter", listOf("FORWARD", "-i", net.iface, "-j", GATE),
            listOf("-I", "FORWARD", "1", "-i", net.iface, "-j", GATE))
        ensure("filter", listOf(GATE, "-j", BLOCK), listOf("-I", GATE, "1", "-j", BLOCK))
        ensure("filter", listOf(GATE, "-j", GARDEN), listOf("-I", GATE, "2", "-j", GARDEN))
        ensure("filter", listOf("FORWARD", "-i", net.iface, "-j", USAGE),
            listOf("-I", "FORWARD", "1", "-i", net.iface, "-j", USAGE))
        ensure("filter", listOf("FORWARD", "-o", net.iface, "-j", USAGE),
            listOf("-I", "FORWARD", "1", "-o", net.iface, "-j", USAGE))
        ensure("filter", listOf("FORWARD", "-i", net.iface, "-j", RATE),
            listOf("-I", "FORWARD", "1", "-i", net.iface, "-j", RATE))
        ensure("filter", listOf("FORWARD", "-o", net.iface, "-j", RATE),
            listOf("-I", "FORWARD", "1", "-o", net.iface, "-j", RATE))

        val natRules = run("nat", listOf("-L", NAT, "-n")).second
        if (!natRules.contains("DNAT")) {
            run("nat", listOf("-A", NAT, "-p", "tcp", "--dport", "80",
                "-j", "DNAT", "--to-destination", "${net.gateway}:${PortalConfig.httpPort}"))
            run("nat", listOf("-A", NAT, "-p", "udp", "--dport", "53",
                "-j", "DNAT", "--to-destination", "${net.gateway}:${PortalConfig.dnsPort}"))
        }

        val gateRules = run("filter", listOf("-L", GATE, "-n")).second
        if (!gateRules.contains("DROP")) {
            run("filter", listOf("-A", GATE, "-p", "udp", "--dport", "53", "-j", "ACCEPT"))
            run("filter", listOf("-A", GATE, "-d", net.gateway, "-p", "tcp",
                "--dport", PortalConfig.httpPort.toString(), "-j", "ACCEPT"))
            run("filter", listOf("-A", GATE, "-j", "DROP"))
        }

        purgeStaleDnsSnat()
        val snat = listOf("POSTROUTING", "-p", "udp", "--sport", PortalConfig.dnsPort,
            "-j", "SNAT", "--to-source", "${net.gateway}:53")
        ensure("nat", snat, listOf("-A") + snat)
        addMasquerade(net)

        // إعادة السماح للعملاء اللي سجّلوا دخولهم بعد ما القواعد اتمسحت
        PortalStore.db.all().filter { it.authed && !it.blocked }.forEach { allowClient(it.ip, it.mac) }
        syncPolicies()
        applyRates()
    }

    /** FIFO: DHCP العملاء يتحول لخادمنا الداخلي، والردود تظهر من المنفذ 67. */
    private fun dhcpSpecs(net: NetInfo): Triple<List<Any?>, List<Any?>, List<Any?>> {
        val redirect = listOf("-i", net.iface, "-p", "udp", "--dport", "67",
            "-j", "REDIRECT", "--to-ports", DhcpServer.PORT.toString())
        val snat = listOf("-p", "udp", "--sport", DhcpServer.PORT.toString(),
            "-j", "SNAT", "--to-source", "${net.gateway}:67")
        val input = listOf("-i", net.iface, "-p", "udp", "--dport", DhcpServer.PORT.toString(), "-j", "ACCEPT")
        return Triple(redirect, snat, input)
    }

    private fun addDhcpRedirect(net: NetInfo) {
        val (redirect, snat, input) = dhcpSpecs(net)
        ensure("nat", listOf("PREROUTING") + redirect,
            listOf("-I", "PREROUTING", "1") + redirect)
        ensure("nat", listOf("POSTROUTING") + snat, listOf("-A", "POSTROUTING") + snat)
        ensure("filter", listOf("INPUT") + input, listOf("-I", "INPUT", "1") + input)
    }

    private fun removeDhcpRedirect(net: NetInfo) {
        val (redirect, snat, input) = dhcpSpecs(net)
        run("nat", listOf("-D", "PREROUTING") + redirect)
        run("nat", listOf("-D", "POSTROUTING") + snat)
        run("filter", listOf("-D", "INPUT") + input)
    }

    /**
     * تمسح أي قاعدة DHCP قديمة حتى لو اضيفت بالواجهة القديمة أو بسكربت تجريبي،
     * عشان تفعيل/إيقاف الخيار ما يسيبش قواعد ميتة تعطّل DHCP بتاع أندرويد.
     */
    private fun purgeStaleDhcpRules() {
        for (table in listOf("nat", "filter")) {
            for (chain in listOf("PREROUTING", "POSTROUTING", "INPUT", "FORWARD")) {
                val rules = run(table, listOf("-S", chain)).second
                rules.lines()
                    .filter { line ->
                        line.contains("6767") && (
                            line.contains("--to-ports 6767") ||
                                line.contains("--sport 6767") ||
                                line.contains("--dport 6767")
                            )
                    }
                    .forEach { line ->
                        val spec = line.removePrefix("-A $chain ").trim()
                        if (spec.isNotBlank() && spec != line) {
                            run(table, listOf("-D", chain) + spec.split(Regex("\\s+")))
                        }
                    }
            }
        }
    }

    /** يمنع تراكم قواعد SNAT للمنفذ 5353 لما عنوان البوابة يتغيّر. */
    private fun purgeStaleDnsSnat() {
        val rules = run("nat", listOf("-S", "POSTROUTING")).second
        rules.lines()
            .filter { it.contains("--sport ${PortalConfig.dnsPort}") && it.contains("-j SNAT") }
            .forEach { line ->
                val spec = line.removePrefix("-A POSTROUTING ").trim()
                if (spec.isNotBlank() && spec != line) {
                    run("nat", listOf("-D", "POSTROUTING") + spec.split(Regex("\\s+")))
                }
            }
    }

    private fun addMasquerade(net: NetInfo) {
        if (net.upstream.isBlank()) return
        val masq = listOf("POSTROUTING", "-o", net.upstream, "-j", "MASQUERADE")
        ensure("nat", masq, listOf("-A") + masq)
    }

    fun cleanup(net: NetInfo) {
        removeDhcpRedirect(net)
        purgeStaleDhcpRules()
        if (net.iface.isNotBlank()) {
            run("nat", listOf("-D", "PREROUTING", "-i", net.iface, "-j", NAT))
            run("filter", listOf("-D", "FORWARD", "-i", net.iface, "-j", GATE))
            run("filter", listOf("-D", "FORWARD", "-i", net.iface, "-j", USAGE))
            run("filter", listOf("-D", "FORWARD", "-o", net.iface, "-j", USAGE))
            run("filter", listOf("-D", "FORWARD", "-i", net.iface, "-j", RATE))
            run("filter", listOf("-D", "FORWARD", "-o", net.iface, "-j", RATE))
            run("filter", listOf("-D", "FORWARD", "-i", net.iface, "-j", ISOLATE))
            for (spec in listOf(
                listOf("-i", net.iface, "-p", "udp", "--dport", "67", "-j", "ACCEPT"),
                listOf("-i", net.iface, "-p", "udp", "--dport", "53", "-j", "ACCEPT"),
                listOf("-i", net.iface, "-p", "udp", "--dport", PortalConfig.dnsPort, "-j", "ACCEPT"),
                listOf("-i", net.iface, "-p", "tcp", "--dport", PortalConfig.httpPort, "-j", "ACCEPT"),
            )) run("filter", listOf("-D", "INPUT") + spec)
        }
        purgeStaleDnsSnat()
        if (net.upstream.isNotBlank()) {
            run("nat", listOf("-D", "POSTROUTING", "-o", net.upstream, "-j", "MASQUERADE"))
        }
        for ((table, chain) in listOf(
            "nat" to NAT, "nat" to GARDEN_NAT,
            "filter" to GATE, "filter" to USAGE, "filter" to GARDEN,
            "filter" to BLOCK, "filter" to RATE, "filter" to ISOLATE,
        )) {
            run(table, listOf("-F", chain))
            run(table, listOf("-X", chain))
        }
        currentNet = null
    }

    /**
     * العميل بعد الدخول يتجاوز الـ DNAT بتاع HTTP بتاع النت فقط.
     * طلبات البوابة نفسه (صفحة الحالة / تسجيل الخروج) لازم تفضل متحوّلة للسيرفر الداخلي.
     */
    private fun httpBypass(id: List<Any?>): List<Any?> = if (gatewayIp.isBlank()) {
        id + listOf("-p", "tcp", "--dport", "80", "-j", "RETURN")
    } else {
        id + listOf("!", "-d", gatewayIp, "-p", "tcp", "--dport", "80", "-j", "RETURN")
    }

    fun allowClient(ip: String, mac: String) {
        val id = if (mac.isNotBlank()) listOf("-m", "mac", "--mac-source", mac) else listOf("-s", ip)
        run("filter", listOf("-D", GATE) + id + listOf("-j", "ACCEPT"))
        run("filter", listOf("-D", GATE) + id + listOf("-j", "DROP"))
        // BLOCK وGARDEN لازم يفضلوا أول قاعدتين في GATE
        run("filter", listOf("-I", GATE, "3") + id + listOf("-j", "ACCEPT"))
        run("nat", listOf("-D", NAT) + httpBypass(id))
        run("nat", listOf("-I", NAT, "1") + httpBypass(id))
        for (spec in listOf(listOf("-s", ip), listOf("-d", ip))) {
            ensure("filter", listOf(USAGE) + spec + listOf("-j", "RETURN"),
                listOf("-A", USAGE) + spec + listOf("-j", "RETURN"))
        }
        applyRates()
    }

    fun denyClient(ip: String, mac: String) {
        val id = if (mac.isNotBlank()) listOf("-m", "mac", "--mac-source", mac) else listOf("-s", ip)
        run("filter", listOf("-D", GATE) + id + listOf("-j", "ACCEPT"))
        run("nat", listOf("-D", NAT) + httpBypass(id))
        run("filter", listOf("-D", GATE) + id + listOf("-j", "DROP"))
        run("filter", listOf("-I", GATE, "1") + id + listOf("-j", "DROP"))
        applyRates()
    }

    /**
     * إلغاء سماح العميل من غير ما نمنعه من بوابة الدخول.
     * بيستخدم بعد logout/انتهاء جلسة/ريكونّكت عشان يفضل قادر يفتح صفحة الدخول.
     */
    fun revokeClient(ip: String, mac: String) = forgetClient(ip, mac)

    /** شيل كل قواعد عميل اتحذف من قاعدة البيانات عشان العدّادات ما تتراكمش. */
    fun forgetClient(ip: String, mac: String) {
        val id = if (mac.isNotBlank()) listOf("-m", "mac", "--mac-source", mac) else listOf("-s", ip)
        run("filter", listOf("-D", GATE) + id + listOf("-j", "ACCEPT"))
        run("filter", listOf("-D", GATE) + id + listOf("-j", "DROP"))
        run("nat", listOf("-D", NAT) + httpBypass(id))
        for (spec in listOf(listOf("-s", ip), listOf("-d", ip))) {
            for (i in 0 until 8) {
                if (run("filter", listOf("-D", USAGE) + spec + listOf("-j", "RETURN")).first != 0) break
            }
        }
        applyRates()
    }

    /** Walled garden + قائمة الحظر — افتراضياً فاضية. */
    fun syncPolicies() {
        run("filter", listOf("-F", GARDEN))
        run("nat", listOf("-F", GARDEN_NAT))
        run("filter", listOf("-F", BLOCK))

        if (PortalConfig.gardenEnabled) {
            PortalStore.db.garden().forEach { rule ->
                val targets = if (rule.type == "domain") {
                    try {
                        InetAddress.getAllByName(rule.value.trim()).map { it.hostAddress.orEmpty() }.distinct()
                    } catch (_: Exception) { emptyList() }
                } else listOf(rule.value.trim())
                targets.filter { it.isNotBlank() }.forEach { target ->
                    run("nat", listOf("-I", GARDEN_NAT, "1", "-d", target, "-j", "RETURN"))
                    run("filter", listOf("-I", GARDEN, "1", "-d", target, "-j", "ACCEPT"))
                }
            }
        }

        PortalStore.db.blocked().forEach { host ->
            val spec = if (host.type == "mac") {
                listOf("-m", "mac", "--mac-source", host.value.trim())
            } else listOf("-s", host.value.trim())
            run("filter", listOf("-I", BLOCK, "1") + spec + listOf("-j", "DROP"))
        }
        syncIsolation()
    }

    /**
     * عزل العملاء عن بعضهم: أي حزمة بين عميلين على واجهة الـ AP تُرفض،
     * باستثناء البوابة نفسه عشان صفحة الدخول تفضل شغالة.
     */
    private fun syncIsolation() {
        val net = currentNet ?: return
        run("filter", listOf("-N", ISOLATE))
        run("filter", listOf("-F", ISOLATE))
        val jump = listOf("FORWARD", "-i", net.iface, "-j", ISOLATE)
        repeat(16) { if (run("filter", listOf("-D") + jump).first != 0) return@repeat }
        if (!PortalConfig.clientIsolation) return
        if (net.subnet.isNotBlank()) {
            // الاسم الخادم/البوابة مستثنى، باقي عناوين الشبكة محظورة.
            run("filter", listOf("-I", ISOLATE, "1", "-i", net.iface,
                "-d", net.gateway, "-j", "RETURN"))
            run("filter", listOf("-I", ISOLATE, "2", "-i", net.iface,
                "-d", net.subnet, "-j", "DROP"))
        }
        run("filter", listOf("-I", ISOLATE, "3", "-i", net.iface, "-o", net.iface, "-j", "DROP"))
        run("filter", listOf("-I", "FORWARD", "1") + jump.drop(1))
    }

    /** حدود سرعة تقريبية لكل عميل عبر hashlimit (لا تحتاج tc). */
    fun applyRates() {
        val net = currentNet ?: return
        run("filter", listOf("-F", RATE))
        if (!PortalConfig.enforceRates) return
        PortalStore.db.active().forEach { c ->
            val p = PortalStore.db.profile(c.profile)
            val down = p.downKbps
            val up = p.upKbps
            val tag = c.ip.replace('.', '_')
            if (down > 0) {
                val burst = (down * 3).coerceAtLeast(64)
                run("filter", listOf(
                    "-I", RATE, "1", "-o", net.iface, "-d", c.ip, "-m", "hashlimit",
                    "--hashlimit-name", "d_$tag", "--hashlimit-above", "${down}kb/s",
                    "--hashlimit-burst", "${burst}kb", "--hashlimit-mode", "dstip", "-j", "DROP",
                ))
            }
            if (up > 0) {
                val burst = (up * 3).coerceAtLeast(64)
                run("filter", listOf(
                    "-I", RATE, "1", "-i", net.iface, "-s", c.ip, "-m", "hashlimit",
                    "--hashlimit-name", "u_$tag", "--hashlimit-above", "${up}kb/s",
                    "--hashlimit-burst", "${burst}kb", "--hashlimit-mode", "srcip", "-j", "DROP",
                ))
            }
        }
    }

    fun counters(): Map<String, Pair<Long, Long>> {
        val out = run("filter", listOf("-L", USAGE, "-n", "-v", "-x")).second
        val up = mutableMapOf<String, Long>()
        val down = mutableMapOf<String, Long>()
        out.lines().drop(2).forEach { line ->
            val f = line.trim().split(Regex("\\s+"))
            if (f.size < 9) return@forEach
            val bytes = f[1].toLongOrNull() ?: 0L
            val src = f[7]
            val dst = f[8]
            if (src.matches(Regex("\\d+\\.\\d+\\.\\d+\\.\\d+"))) up[src] = (up[src] ?: 0) + bytes
            if (dst.matches(Regex("\\d+\\.\\d+\\.\\d+\\.\\d+"))) down[dst] = (down[dst] ?: 0) + bytes
        }
        return up.keys.plus(down.keys).associateWith { (up[it] ?: 0L) to (down[it] ?: 0L) }
    }
}
