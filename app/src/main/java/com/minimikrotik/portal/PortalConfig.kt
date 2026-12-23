package com.minimikrotik.portal

import android.content.Context
import java.util.regex.Pattern

object PortalConfig {
    private const val PREF = "mini_mikrotik"
    private const val DEFAULT_GATEWAY = "192.168.63.156"
    private val IPV4 = Pattern.compile(
        "^((25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1?\\d?\\d)$"
    )
    private lateinit var prefs: android.content.SharedPreferences
    private var plainAdminToken: String = "change-me"

    fun validIp(value: String?): Boolean = !value.isNullOrBlank() && IPV4.matcher(value.trim()).matches()

    /** مدى DHCP الافتراضي المشتق من عنوان البوابة (100..200). */
    fun defaultPoolStart(ip: String): String = replaceLast(ip, 100)
    fun defaultPoolEnd(ip: String): String = replaceLast(ip, 200)
    private fun replaceLast(ip: String, last: Int): String {
        val parts = ip.trim().split('.')
        return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}.$last" else ip
    }

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            Security.init(context)
            val enc = prefs.getString("admin_token_enc", "").orEmpty()
            plainAdminToken = when {
                enc.isNotBlank() -> Security.decryptToken(enc) ?: "change-me"
                prefs.contains("admin_token") -> prefs.getString("admin_token", "change-me").orEmpty()
                else -> "change-me"
            }
            if (enc.isBlank()) adminToken = plainAdminToken // ترحيل التخزين القديم
            // ترحيل لمرة واحدة: DHCP بقى مفعّل عشان عنوان البوابة الجديد يوصل للعملاء فعلياً.
            if (!prefs.contains("dhcp_migrated_v7")) {
                prefs.edit().putBoolean("dhcp_enabled", true).putBoolean("dhcp_migrated_v7", true).apply()
            }
            // بورت 5353 بتاع mDNS بتاع Android على رومات AOSP: الـ mdnsd ممكن يمسكه فالـ DNS الداخلي ما يربطش.
            // ننقل أي قيمة 5353 متخزّنة لبورت داخلي فاضي مرة واحدة (العملاء مش بيشوفوه؛ التحويل DNAT شفاف).
            if (!prefs.contains("dns_port_migrated_v14")) {
                val cur = prefs.getInt("dns_port", 5353)
                prefs.edit()
                    .putInt("dns_port", if (cur == 5353) 15353 else cur)
                    .putBoolean("dns_port_migrated_v14", true)
                    .apply()
            }
            // الإصدار ده بيلغي تعديل البوابة/DHCP نهائياً؛ أي قيمة قديمة متخزّنة تتمسح مرة واحدة.
            if (!prefs.contains("gateway_locked_v8")) {
                prefs.edit()
                    .remove("gateway_ip")
                    .putInt("net_prefix", 24)
                    .putString("dhcp_pool_start", "")
                    .putString("dhcp_pool_end", "")
                    .putBoolean("dhcp_enabled", true)
                    .putBoolean("gateway_locked_v8", true)
                    .apply()
            }
        }
    }

    /** الرمز مخزّن مشفراً في Android Keystore، والقيمة الصريحة في الذاكرة فقط. */
    var adminToken: String
        get() = plainAdminToken
        set(value) {
            plainAdminToken = value.ifBlank { "change-me" }
            prefs.edit()
                .putString("admin_token_enc", Security.encryptToken(plainAdminToken))
                .remove("admin_token")
                .apply()
        }

    var ssid: String
        get() = prefs.getString("ssid", "MiniTest") ?: "MiniTest"
        set(value) = prefs.edit().putString("ssid", value.ifBlank { "MiniTest" }).apply()

    /**
     * عنوان البوابة اللي العملاء بيشوفوه وبيتحولوا HTTP/DNS عليه.
     * تغييره يحتاج إعادة تشغيل الخدمة، والعنوان القديم يفضل كـ alias عشان العملاء ما ينقطعوش.
     */
    var gatewayIp: String
        get() = prefs.getString("gateway_ip", "").orEmpty().trim()
            .takeIf { validIp(it) } ?: DEFAULT_GATEWAY
        set(value) {
            val ip = value.trim()
            prefs.edit().let { e ->
                if (validIp(ip)) e.putString("gateway_ip", ip) else e.remove("gateway_ip")
                e.apply()
            }
        }

    /** قناع شبكة البوابة (من 8 لـ 30). */
    var netPrefix: Int
        get() = prefs.getInt("net_prefix", 24).coerceIn(8, 30)
        set(value) = prefs.edit().putInt("net_prefix", value.coerceIn(8, 30)).apply()

    /** خادم DHCP داخلي — بيسمح بتغيير عنوان البوابة فعلياً في إعدادات العملاء. */
    var dhcpEnabled: Boolean
        get() = prefs.getBoolean("dhcp_enabled", true)
        set(value) = prefs.edit().putBoolean("dhcp_enabled", value).apply()

    var dhcpPoolStart: String
        get() = prefs.getString("dhcp_pool_start", "").orEmpty().trim()
            .takeIf { validIp(it) } ?: ""
        set(value) = prefs.edit().putString("dhcp_pool_start", value.trim()).apply()

    var dhcpPoolEnd: String
        get() = prefs.getString("dhcp_pool_end", "").orEmpty().trim()
            .takeIf { validIp(it) } ?: ""
        set(value) = prefs.edit().putString("dhcp_pool_end", value.trim()).apply()

    /** bridged | 2 | 5 | any */
    var band: String
        get() = prefs.getString("band", "bridged") ?: "bridged"
        set(value) = prefs.edit().putString("band", value).apply()

    /** auto | wifi | mobile */
    var upstreamMode: String
        get() = prefs.getString("upstream_mode", "auto") ?: "auto"
        set(value) = prefs.edit().putString("upstream_mode", value).apply()

    var httpPort: Int
        get() = prefs.getInt("http_port", 8080).coerceIn(1, 65535)
        set(value) = prefs.edit().putInt("http_port", value.coerceIn(1, 65535)).apply()

    var dnsPort: Int
        get() = prefs.getInt("dns_port", 15353).coerceIn(1, 65535)
        set(value) = prefs.edit().putInt("dns_port", value.coerceIn(1, 65535)).apply()

    var portalTitle: String
        get() = prefs.getString("portal_title", "Wi-Fi Hotspot") ?: "Wi-Fi Hotspot"
        set(value) = prefs.edit().putString("portal_title", value).apply()

    var welcomeText: String
        get() = prefs.getString("welcome_text", "أدخل اسمك عشان تستخدم الشبكة:") ?: "أدخل اسمك عشان تستخدم الشبكة:"
        set(value) = prefs.edit().putString("welcome_text", value).apply()

    var checkIntervalSec: Int
        get() = prefs.getInt("check_interval", 5).coerceAtLeast(1)
        set(value) = prefs.edit().putInt("check_interval", value.coerceAtLeast(1)).apply()

    /** بعد كام دقيقة يتشال العميل غير المتصل من قائمة العملاء تلقائياً. 0 = بدون حذف تلقائي. */
    var staleClientMinutes: Int
        get() = prefs.getInt("stale_client_minutes", 30).coerceIn(0, 10080)
        set(value) = prefs.edit().putInt("stale_client_minutes", value.coerceIn(0, 10080)).apply()

    /** system | light | dark */
    var themeMode: String
        get() = prefs.getString("theme_mode", "system") ?: "system"
        set(value) = prefs.edit().putString("theme_mode", value).apply()

    var materialYou: Boolean
        get() = prefs.getBoolean("material_you", true)
        set(value) = prefs.edit().putBoolean("material_you", value).apply()

    /** السماح بدخول ضيوف باسم فقط من غير حساب — افتراضي عشان ما يكسرش الإعداد الحالي. */
    var allowGuest: Boolean
        get() = prefs.getBoolean("allow_guest", true)
        set(value) = prefs.edit().putBoolean("allow_guest", value).apply()

    /** تطبيق حدود السرعة التقريبية عبر hashlimit. */
    var enforceRates: Boolean
        get() = prefs.getBoolean("enforce_rates", true)
        set(value) = prefs.edit().putBoolean("enforce_rates", value).apply()

    /** السماح بقواعد walled garden قبل تسجيل الدخول. */
    var gardenEnabled: Boolean
        get() = prefs.getBoolean("garden_enabled", true)
        set(value) = prefs.edit().putBoolean("garden_enabled", value).apply()

    var guestProfile: String
        get() = prefs.getString("guest_profile", "default") ?: "default"
        set(value) = prefs.edit().putString("guest_profile", value).apply()

    /** فلترة DNS بالدومينات (حظر قبل أي استعلام). */
    var dnsFiltering: Boolean
        get() = prefs.getBoolean("dns_filtering", true)
        set(value) = prefs.edit().putBoolean("dns_filtering", value).apply()

    /** منع عملاء الـ AP من التواصل مع بعضهم. */
    var clientIsolation: Boolean
        get() = prefs.getBoolean("client_isolation", false)
        set(value) = prefs.edit().putBoolean("client_isolation", value).apply()

    /** عدد محاولات الدخول الفاشلة قبل قفل العميل. 0 = بدون قفل. */
    var maxLoginFails: Int
        get() = prefs.getInt("max_login_fails", 5).coerceAtLeast(0)
        set(value) = prefs.edit().putInt("max_login_fails", value.coerceAtLeast(0)).apply()

    /** مدة قفل العميل بعد تجاوز عدد المحاولات الفاشلة، بالدقائق. */
    var loginLockMinutes: Int
        get() = prefs.getInt("login_lock_minutes", 10).coerceIn(1, 1440)
        set(value) = prefs.edit().putInt("login_lock_minutes", value.coerceIn(1, 1440)).apply()

    // ── RADIUS ────────────────────────────────────────────────────────────────

    var radiusEnabled: Boolean
        get() = prefs.getBoolean("radius_enabled", false)
        set(value) = prefs.edit().putBoolean("radius_enabled", value).apply()

    var radiusServer: String
        get() = prefs.getString("radius_server", "").orEmpty()
        set(value) = prefs.edit().putString("radius_server", value.trim()).apply()

    var radiusPort: Int
        get() = prefs.getInt("radius_port", 1812).coerceIn(1, 65535)
        set(value) = prefs.edit().putInt("radius_port", value.coerceIn(1, 65535)).apply()

    var radiusSecret: String
        get() = prefs.getString("radius_secret", "").orEmpty()
        set(value) = prefs.edit().putString("radius_secret", value).apply()

    var radiusAccounting: Boolean
        get() = prefs.getBoolean("radius_accounting", true)
        set(value) = prefs.edit().putBoolean("radius_accounting", value).apply()

    var radiusFallbackLocal: Boolean
        get() = prefs.getBoolean("radius_fallback", true)
        set(value) = prefs.edit().putBoolean("radius_fallback", value).apply()

    // ── قوالب HTML (فاضية = الافتراضي المدمج) ────────────────────────────────

    var loginTemplate: String
        get() = prefs.getString("login_template", "").orEmpty()
        set(value) = prefs.edit().let { e ->
            if (value.isBlank()) e.remove("login_template") else e.putString("login_template", value)
            e.apply()
        }

    var statusTemplate: String
        get() = prefs.getString("status_template", "").orEmpty()
        set(value) = prefs.edit().let { e ->
            if (value.isBlank()) e.remove("status_template") else e.putString("status_template", value)
            e.apply()
        }

    fun snapshot(): Map<String, Any?> = mapOf(
        "gateway_ip" to gatewayIp, "net_prefix" to netPrefix,
        "dhcp_enabled" to dhcpEnabled, "dhcp_pool_start" to dhcpPoolStart,
        "dhcp_pool_end" to dhcpPoolEnd,
        "ssid" to ssid, "band" to band, "upstream_mode" to upstreamMode,
        "http_port" to httpPort, "dns_port" to dnsPort,
        "portal_title" to portalTitle, "welcome_text" to welcomeText,
        "check_interval" to checkIntervalSec, "stale_client_minutes" to staleClientMinutes,
        "theme_mode" to themeMode,
        "material_you" to materialYou, "allow_guest" to allowGuest,
        "enforce_rates" to enforceRates, "garden_enabled" to gardenEnabled,
        "guest_profile" to guestProfile, "dns_filtering" to dnsFiltering,
        "client_isolation" to clientIsolation,
        "max_login_fails" to maxLoginFails, "login_lock_minutes" to loginLockMinutes,
        "radius_enabled" to radiusEnabled, "radius_server" to radiusServer,
        "radius_port" to radiusPort, "radius_secret" to radiusSecret,
        "radius_accounting" to radiusAccounting, "radius_fallback" to radiusFallbackLocal,
        "login_template" to loginTemplate, "status_template" to statusTemplate,
    )

    fun restore(map: Map<String, Any?>) {
        fun s(k: String, d: String) = (map[k] as? String)?.ifBlank { d } ?: d
        fun i(k: String, d: Int) = (map[k] as? Number)?.toInt() ?: d
        fun b(k: String, d: Boolean) = (map[k] as? Boolean) ?: d
        gatewayIp = s("gateway_ip", DEFAULT_GATEWAY); netPrefix = i("net_prefix", 24)
        dhcpEnabled = b("dhcp_enabled", true)
        dhcpPoolStart = s("dhcp_pool_start", ""); dhcpPoolEnd = s("dhcp_pool_end", "")
        ssid = s("ssid", "MiniTest"); band = s("band", "bridged")
        upstreamMode = s("upstream_mode", "auto")
        httpPort = i("http_port", 8080); dnsPort = i("dns_port", 15353).let { if (it == 5353) 15353 else it }
        portalTitle = s("portal_title", "Wi-Fi Hotspot")
        welcomeText = s("welcome_text", "أدخل اسمك عشان تستخدم الشبكة:")
        checkIntervalSec = i("check_interval", 5)
        staleClientMinutes = i("stale_client_minutes", 30)
        themeMode = s("theme_mode", "system"); materialYou = b("material_you", true)
        allowGuest = b("allow_guest", true); enforceRates = b("enforce_rates", true)
        gardenEnabled = b("garden_enabled", true); guestProfile = s("guest_profile", "default")
        dnsFiltering = b("dns_filtering", true)
        clientIsolation = b("client_isolation", false)
        maxLoginFails = i("max_login_fails", 5); loginLockMinutes = i("login_lock_minutes", 10)
        radiusEnabled = b("radius_enabled", false); radiusServer = s("radius_server", "")
        radiusPort = i("radius_port", 1812); radiusSecret = s("radius_secret", "")
        radiusAccounting = b("radius_accounting", true); radiusFallbackLocal = b("radius_fallback", true)
        loginTemplate = map["login_template"]?.toString().orEmpty()
        statusTemplate = map["status_template"]?.toString().orEmpty()
        map["admin_token"]?.toString()?.takeIf { it.isNotBlank() }?.let { adminToken = it }
        // النسخ القديمة ممكن فيها IP مخصص؛ البوابة والتوزيع بقوا تابعين لـ Android hotspot.
        gatewayIp = DEFAULT_GATEWAY; netPrefix = 24; dhcpEnabled = true
        dhcpPoolStart = ""; dhcpPoolEnd = ""
    }

    /**
     * تحديث جزئي من API: المفاتيح الموجودة بس هي اللي تتعدّل، عشان ما تتقفلش
     * القوالب أو الإعدادات التانية لما العميل يبعت JSON صغير.
     */
    fun patch(map: Map<String, Any?>) {
        // gateway_ip/net_prefix/dhcp_* بتاع Android hotspot — متجاهَلة من أي API أو باك أب قديم.
        if (map.containsKey("ssid")) ssid = map["ssid"]?.toString().orEmpty()
        if (map.containsKey("band")) band = map["band"]?.toString().orEmpty()
        if (map.containsKey("upstream_mode")) upstreamMode = map["upstream_mode"]?.toString().orEmpty()
        if (map.containsKey("http_port")) httpPort = (map["http_port"] as? Number)?.toInt() ?: httpPort
        if (map.containsKey("dns_port")) dnsPort = (map["dns_port"] as? Number)?.toInt() ?: dnsPort
        if (map.containsKey("portal_title")) portalTitle = map["portal_title"]?.toString().orEmpty()
        if (map.containsKey("welcome_text")) welcomeText = map["welcome_text"]?.toString().orEmpty()
        if (map.containsKey("check_interval")) checkIntervalSec = (map["check_interval"] as? Number)?.toInt() ?: checkIntervalSec
        if (map.containsKey("stale_client_minutes")) staleClientMinutes = (map["stale_client_minutes"] as? Number)?.toInt() ?: staleClientMinutes
        if (map.containsKey("theme_mode")) themeMode = map["theme_mode"]?.toString().orEmpty()
        if (map.containsKey("material_you")) materialYou = map["material_you"] as? Boolean ?: materialYou
        if (map.containsKey("allow_guest")) allowGuest = map["allow_guest"] as? Boolean ?: allowGuest
        if (map.containsKey("enforce_rates")) enforceRates = map["enforce_rates"] as? Boolean ?: enforceRates
        if (map.containsKey("garden_enabled")) gardenEnabled = map["garden_enabled"] as? Boolean ?: gardenEnabled
        if (map.containsKey("guest_profile")) guestProfile = map["guest_profile"]?.toString().orEmpty()
        if (map.containsKey("dns_filtering")) dnsFiltering = map["dns_filtering"] as? Boolean ?: dnsFiltering
        if (map.containsKey("client_isolation")) clientIsolation = map["client_isolation"] as? Boolean ?: clientIsolation
        if (map.containsKey("max_login_fails")) maxLoginFails = (map["max_login_fails"] as? Number)?.toInt() ?: maxLoginFails
        if (map.containsKey("login_lock_minutes")) loginLockMinutes = (map["login_lock_minutes"] as? Number)?.toInt() ?: loginLockMinutes
        if (map.containsKey("radius_enabled")) radiusEnabled = map["radius_enabled"] as? Boolean ?: radiusEnabled
        if (map.containsKey("radius_server")) radiusServer = map["radius_server"]?.toString().orEmpty()
        if (map.containsKey("radius_port")) radiusPort = (map["radius_port"] as? Number)?.toInt() ?: radiusPort
        if (map.containsKey("radius_secret")) radiusSecret = map["radius_secret"]?.toString().orEmpty()
        if (map.containsKey("radius_accounting")) radiusAccounting = map["radius_accounting"] as? Boolean ?: radiusAccounting
        if (map.containsKey("radius_fallback")) radiusFallbackLocal = map["radius_fallback"] as? Boolean ?: radiusFallbackLocal
        if (map.containsKey("login_template")) loginTemplate = map["login_template"]?.toString().orEmpty()
        if (map.containsKey("status_template")) statusTemplate = map["status_template"]?.toString().orEmpty()
        if (map["admin_token"]?.toString()?.isNotBlank() == true) adminToken = map["admin_token"].toString()
    }

    fun resetToDefaults() {
        prefs.edit().clear().apply()
        plainAdminToken = "change-me"
        adminToken = "change-me"
    }
}
