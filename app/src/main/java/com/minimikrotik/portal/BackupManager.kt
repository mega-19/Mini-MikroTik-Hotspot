package com.minimikrotik.portal

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object BackupManager {
    const val VERSION = 7

    private fun backupDir(context: Context): File =
        File(context.getExternalFilesDir("backup") ?: context.filesDir, "").apply { mkdirs() }

    fun backupFile(context: Context): File = File(backupDir(context), "mini-mikrotik-backup.json")

    fun export(context: Context): File {
        val db = PortalStore.db
        val root = JSONObject().apply {
            put("version", VERSION)
            put("exported_at", System.currentTimeMillis())
            put("app", "Mini MikroTik Hotspot")
            put("config", JSONObject(PortalConfig.snapshot()).apply {
                put("admin_token", PortalConfig.adminToken)
            })
            put("users", JSONArray(db.users().map { u ->
                JSONObject().apply {
                    put("name", u.name); put("password", u.password); put("profile", u.profile)
                    put("disabled", if (u.disabled) 1 else 0); put("mac", u.mac); put("address", u.address)
                    put("quota_mb", u.quotaMb); put("uptime_min", u.uptimeMin)
                    put("expires_at", u.expiresAt); put("comment", u.comment)
                    put("created_at", u.createdAt); put("last_login", u.lastLogin)
                    put("used_bytes", u.usedBytes); put("used_seconds", u.usedSeconds)
                    put("auto_disabled", if (u.autoDisabled) 1 else 0)
                }
            }))
            put("profiles", JSONArray(db.profiles().map { p ->
                JSONObject().apply {
                    put("name", p.name); put("down_kbps", p.downKbps); put("up_kbps", p.upKbps)
                    put("shared", p.shared); put("quota_mb", p.quotaMb); put("uptime_min", p.uptimeMin)
                    put("idle_min", p.idleMin); put("validity_days", p.validityDays)
                    put("comment", p.comment)
                }
            }))
            put("garden", JSONArray(db.garden().map {
                JSONObject().put("type", it.type).put("value", it.value).put("comment", it.comment)
            }))
            put("blocked", JSONArray(db.blocked().map {
                JSONObject().put("type", it.type).put("value", it.value).put("comment", it.comment)
            }))
            put("dns_filters", JSONArray(db.dnsFilters().map {
                JSONObject().put("value", it.value).put("comment", it.comment)
            }))
            put("vouchers", JSONArray(db.vouchers().map { v ->
                JSONObject().apply {
                    put("code", v.code); put("profile", v.profile); put("quota_mb", v.quotaMb)
                    put("uptime_min", v.uptimeMin); put("max_uses", v.maxUses); put("used", v.used)
                    put("expires_at", v.expiresAt); put("disabled", if (v.disabled) 1 else 0)
                    put("comment", v.comment); put("created_at", v.createdAt)
                    put("used_bytes", v.usedBytes); put("used_seconds", v.usedSeconds)
                    put("auto_disabled", if (v.autoDisabled) 1 else 0)
                }
            }))
        }
        val file = backupFile(context)
        file.writeText(root.toString(2), Charsets.UTF_8)
        return file
    }

    fun import(context: Context, includeUsage: Boolean = false): String {
        val text = backupFile(context).readText(Charsets.UTF_8)
        val root = JSONObject(text)
        val version = root.optInt("version", 0)
        if (version > VERSION) error("النسخة $version أحدث من التطبيق — حدّث التطبيق أولاً")

        val cfg = root.optJSONObject("config")
        if (cfg != null) {
            val map = HashMap<String, Any>()
            cfg.keys().forEach { k -> map[k] = cfg.get(k) }
            PortalConfig.restore(map)
        }

        val db = PortalStore.db
        db.clearHotspotData(includeUsage)

        val profiles = root.optJSONArray("profiles") ?: JSONArray()
        for (i in 0 until profiles.length()) {
            val p = profiles.getJSONObject(i)
            db.saveProfile(
                UserProfile(
                    name = p.optString("name", "default"),
                    downKbps = p.optInt("down_kbps"),
                    upKbps = p.optInt("up_kbps"),
                    shared = p.optInt("shared", 1).coerceAtLeast(1),
                    quotaMb = p.optInt("quota_mb"),
                    uptimeMin = p.optInt("uptime_min"),
                    idleMin = p.optInt("idle_min"),
                    validityDays = p.optInt("validity_days"),
                    comment = p.optString("comment"),
                )
            )
        }
        if (db.profiles().isEmpty()) {
            db.saveProfile(UserProfile(name = "default", comment = "البروفايل الافتراضي"))
            db.saveProfile(UserProfile(name = "vip", shared = 3, validityDays = 30, comment = "ضيوف"))
        }

        val users = root.optJSONArray("users") ?: JSONArray()
        for (i in 0 until users.length()) {
            val u = users.getJSONObject(i)
            val name = u.optString("name").trim()
            if (name.isBlank()) continue
            db.saveUser(
                HotspotUser(
                    name = name,
                    password = u.optString("password"),
                    profile = u.optString("profile", "default"),
                    disabled = u.optInt("disabled") == 1,
                    mac = u.optString("mac"),
                    address = u.optString("address"),
                    quotaMb = u.optInt("quota_mb"),
                    uptimeMin = u.optInt("uptime_min"),
                    expiresAt = u.optLong("expires_at"),
                    comment = u.optString("comment"),
                    createdAt = u.optLong("created_at"),
                    lastLogin = u.optLong("last_login"),
                    usedBytes = u.optLong("used_bytes"),
                    usedSeconds = u.optLong("used_seconds"),
                    autoDisabled = u.optInt("auto_disabled") == 1,
                )
            )
        }

        val garden = root.optJSONArray("garden") ?: JSONArray()
        for (i in 0 until garden.length()) {
            val g = garden.getJSONObject(i)
            db.addGarden(g.optString("type", "ip"), g.optString("value"), g.optString("comment"))
        }
        val blocked = root.optJSONArray("blocked") ?: JSONArray()
        for (i in 0 until blocked.length()) {
            val b = blocked.getJSONObject(i)
            db.addBlocked(b.optString("type", "ip"), b.optString("value"), b.optString("comment"))
        }
        val dns = root.optJSONArray("dns_filters") ?: JSONArray()
        for (i in 0 until dns.length()) {
            val d = dns.getJSONObject(i)
            db.addDnsFilter(d.optString("value"), d.optString("comment"))
        }
        val vouchers = root.optJSONArray("vouchers") ?: JSONArray()
        for (i in 0 until vouchers.length()) {
            val v = vouchers.getJSONObject(i)
            db.saveVoucher(
                Voucher(
                    code = v.optString("code"), profile = v.optString("profile", "default"),
                    quotaMb = v.optInt("quota_mb"), uptimeMin = v.optInt("uptime_min"),
                    maxUses = v.optInt("max_uses", 1), used = v.optInt("used"),
                    expiresAt = v.optLong("expires_at"), disabled = v.optInt("disabled") == 1,
                    comment = v.optString("comment"), createdAt = v.optLong("created_at"),
                    usedBytes = v.optLong("used_bytes"), usedSeconds = v.optLong("used_seconds"),
                    autoDisabled = v.optInt("auto_disabled") == 1,
                )
            )
        }

        IptablesManager.syncPolicies()
        IptablesManager.applyRates()
        PortalController.refresh()
        return "تم الاستيراد: ${db.users().size} مستخدم، ${db.profiles().size} بروفايل، ${db.vouchers().size} كوبون، ${db.dnsFilters().size} قاعدة DNS"
    }

    fun exportCsv(context: Context): File {
        val file = File(backupDir(context), "usage-report.csv")
        file.writeText("\uFEFF" + PortalStore.db.usageCsv(), Charsets.UTF_8)
        return file
    }
}
