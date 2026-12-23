package com.minimikrotik.portal

data class NetInfo(
    val iface: String = "",
    val gateway: String = "",
    val upstream: String = "",
    val subnet: String = "",
) {
    val ok: Boolean get() = iface.isNotBlank() && gateway.isNotBlank()
}

object NetworkInfo {
    fun detect(): NetInfo {
        val links = RootShell.run("ip -o link show").second
        val names = Regex("""^\d+:\s+([^:@]+)[:@]""", RegexOption.MULTILINE)
            .findAll(links).map { it.groupValues[1] }.toList()

        // واجهة نقطة الاتصال (AP)
        val candidates = names.filter { Regex("^(ap|swlan|wlan)[0-9]+$").matches(it) }
        fun priority(name: String) = when {
            name == "ap0" -> 0
            name.startsWith("swlan") -> 1
            name.startsWith("wlan") && name != "wlan0" -> 2
            else -> 3
        }
        val iface = candidates.sortedBy(::priority).firstOrNull { name ->
            RootShell.run("ip link show dev $name").second.contains("state UP") &&
                RootShell.run("ip -4 addr show dev $name").second.contains("inet ")
        } ?: ""

        // لو الواي فاي متصل، هو الـ upstream (وضع bridged بيخلي STA و AP شغالين مع بعض)
        val wifiConnected = RootShell.run("cmd wifi status").second.contains("Wifi is connected to")
        val wifiHasRoute = RootShell.run("ip route show table wlan0").second.contains("default via") ||
            RootShell.run("ip route show table all").second.contains("default via") &&
                RootShell.run("ip route show table all").second.lines().any {
                    it.contains("default via") && it.contains("wlan0")
                }
        val routeUpstream = Regex("\\bdev\\s+(\\S+)")
            .find(RootShell.run("ip route get 1.1.1.1").second)?.groupValues?.get(1) ?: ""
        val upstream = when (PortalConfig.upstreamMode) {
            "wifi" -> if (wifiConnected && wifiHasRoute) "wlan0" else routeUpstream
            "mobile" -> if (routeUpstream == "wlan0") "rmnet0" else routeUpstream
            else -> if (wifiConnected && wifiHasRoute && names.contains("wlan0")) "wlan0" else routeUpstream
        }

        var gateway = ""
        var subnet = ""
        if (iface.isNotBlank()) {
            val addr = RootShell.run("ip -4 addr show dev $iface").second
            val matches = Regex("""inet\s+(\d+\.\d+\.\d+\.\d+)/(\d+)""").findAll(addr).toList()
            // العنوان المفضّل هو عنوان البوابة المضبوط في الإعدادات (لو كان مضافاً للواجهة).
            val preferred = matches.firstOrNull { it.groupValues[1] == PortalConfig.gatewayIp }
            val match = preferred ?: matches.firstOrNull()
            if (match != null) {
                gateway = match.groupValues[1]
                val prefix = if (preferred != null) PortalConfig.netPrefix
                    else match.groupValues[2].toIntOrNull()?.coerceIn(0, 32) ?: 24
                subnet = subnetOf(gateway, prefix)
            }
        }

        return NetInfo(iface, gateway, upstream, subnet)
    }

    /** يحسب الـ CIDR من عنوان البوابة والقناع المضبوط. */
    fun subnetOf(ip: String, prefix: Int): String {
        val bits = ip.split('.').mapNotNull { it.toIntOrNull() }
            .fold(0L) { acc, b -> (acc shl 8) or b.toLong() }
        val p = prefix.coerceIn(0, 32)
        val mask = if (p == 0) 0L else ((0xFFFFFFFFL shl (32 - p)) and 0xFFFFFFFFL)
        val net = bits and mask
        return listOf(net ushr 24, net ushr 16, net ushr 8, net)
            .map { (it and 0xFF).toString() }.joinToString(".") + "/$p"
    }

    /**
     * يضيف عنوان البوابة الجديد لواجهة الـ AP ويحتفظ بالعنوان القديم كـ alias،
     * عشان العملاء اللي لسه DHCP عندهم بالجateway القديم يفضلا شغالين.
     */
    fun applyGateway(net: NetInfo): NetInfo {
        val ip = PortalConfig.gatewayIp
        if (!PortalConfig.validIp(ip) || net.iface.isBlank()) return net
        if (ip != net.gateway) {
            RootShell.run("ip addr add ${RootShell.q(ip)}/${PortalConfig.netPrefix} brd + dev ${RootShell.q(net.iface)}")
        }
        return net.copy(gateway = ip, subnet = subnetOf(ip, PortalConfig.netPrefix))
    }

    /** DNS servers اللي الجهاز بيستخدمها حالياً (من الواي فاي أو البيانات). */
    fun dnsServers(): List<String> {
        val out = RootShell.run("dumpsys wifi").second
        // dumpsys فيه سجلات DHCP تاريخية لشبكات قديمة؛ ناخد إعدادات الاتصال الحالي أولًا،
        // وبعده آخر ظهور، عشان ما نبعتش الاستعلامات لخادم DNS ميت من شبكة سابقة.
        val current = Regex("""mDhcpResultsParcelable[^\n]*DNS servers:\s*\[([^\]]+)\]""")
            .find(out)?.groupValues?.get(1)
        val last = Regex("""DNS servers:\s*\[([^\]]+)\]""").findAll(out).lastOrNull()?.groupValues?.get(1)
        val ips = listOfNotNull(current, last)
            .flatMap { it.split(Regex("[,\\s]+")) }
            .map { it.trim() }
            .filter { Regex("""^\d+\.\d+\.\d+\.\d+$""").matches(it) }
            .distinct()
        return ips.ifEmpty { listOf("8.8.8.8", "1.1.1.1") }
    }

    fun macFor(ip: String): String {
        val arp = RootShell.run("cat /proc/net/arp").second
        arp.lines().drop(1).forEach { line ->
            val f = line.trim().split(Regex("\\s+"))
            if (f.size >= 4 && f[0] == ip && f[3] != "00:00:00:00:00:00") return f[3]
        }
        return ""
    }

    fun hotspotRunning(): Boolean =
        RootShell.run("ip link show dev swlan0").second.contains("state UP") ||
            RootShell.run("ip link show dev ap0").second.contains("state UP")

    fun startHotspot(ssid: String) {
        RootShell.run("cmd wifi stop-softap")
        Thread.sleep(1200)
        val band = when (PortalConfig.band) {
            "bridged" -> "bridged"
            "5" -> "5"
            "any" -> "any"
            else -> "2"
        }
        var result = RootShell.run("cmd wifi start-softap ${RootShell.q(ssid)} open -b $band")
        if (result.first != 0 || !hotspotRunning()) {
            Thread.sleep(1000)
            result = RootShell.run("cmd wifi start-softap ${RootShell.q(ssid)} open -b 2")
        }
    }

    /** قاعدة مخصصة تخلي عملاء الـ AP يمروا على بيانات الجوال لما المستخدم يختار كده. */
    fun applyUpstreamRouting(iface: String) {
        if (iface.isBlank()) return
        val spec = "iif $iface lookup rmnet0 priority 20999"
        RootShell.run("ip rule del $spec")
        if (PortalConfig.upstreamMode == "mobile") RootShell.run("ip rule add $spec")
    }

    fun clearUpstreamRouting(iface: String) {
        if (iface.isNotBlank()) RootShell.run("ip rule del iif $iface lookup rmnet0 priority 20999")
    }

    fun stopHotspot() = RootShell.run("cmd wifi stop-softap")
}
