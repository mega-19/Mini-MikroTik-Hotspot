package com.minimikrotik.portal

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.concurrent.ConcurrentHashMap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Client(
    val ip: String,
    val mac: String = "",
    val username: String = "ضيف",
    val token: String = "",
    val authed: Boolean = false,
    val blocked: Boolean = false,
    val quotaMb: Int = 0,
    val bytesUp: Long = 0,
    val bytesDown: Long = 0,
    val lastSeen: Long = 0,
    val userId: Int = 0,
    val profile: String = "default",
    val loginAt: Long = 0,
    val uptimeMin: Int = 0,
    val lastTraffic: Long = 0,
    val notice: String = "",
    val chargedAt: Long = 0,
)

data class HotspotUser(
    val id: Int = 0,
    val name: String = "",
    val password: String = "",
    val profile: String = "default",
    val disabled: Boolean = false,
    val mac: String = "",
    val address: String = "",
    val quotaMb: Int = 0,
    val uptimeMin: Int = 0,
    val expiresAt: Long = 0,
    val comment: String = "",
    val createdAt: Long = 0,
    val lastLogin: Long = 0,
    /** الحصة والزمن بتاعين الحساب بيتحسبوا تراكمياً على كل الجلسات، مش من أول وجديد كل دخول. */
    val usedBytes: Long = 0,
    val usedSeconds: Long = 0,
    val autoDisabled: Boolean = false,
) {
    val expired: Boolean get() = expiresAt in 1..System.currentTimeMillis()
    val usedMb: Double get() = usedBytes / 1048576.0
    val usedMinutes: Long get() = usedSeconds / 60L
    /** سبب منع الدخول بسبب الحصة/الزمن التراكميين، أو null لو لسه في حد. */
    fun exhausted(quotaMb: Int, uptimeMin: Int): String? = when {
        quotaMb > 0 && usedBytes >= quotaMb * 1048576L -> "انتهت الحصة ($quotaMb MB)"
        uptimeMin > 0 && usedSeconds >= uptimeMin * 60L -> "انتهى الزمن المسموح ($uptimeMin دقيقة)"
        else -> null
    }
}

data class UserProfile(
    val name: String = "default",
    val downKbps: Int = 0,
    val upKbps: Int = 0,
    val shared: Int = 1,
    val quotaMb: Int = 0,
    val uptimeMin: Int = 0,
    val idleMin: Int = 0,
    val validityDays: Int = 0,
    val comment: String = "",
)

data class GardenRule(
    val id: Int = 0,
    val type: String = "ip",
    val value: String = "",
    val comment: String = "",
)

data class BlockedHost(
    val id: Int = 0,
    val type: String = "ip",
    val value: String = "",
    val comment: String = "",
)

data class Event(val time: String, val text: String)

data class DnsFilter(
    val id: Int = 0,
    val value: String = "",
    val comment: String = "",
)

data class DayUsage(
    val day: String,
    val up: Long = 0,
    val down: Long = 0,
)

data class Voucher(
    val id: Int = 0,
    val code: String = "",
    val profile: String = "default",
    val quotaMb: Int = 0,
    val uptimeMin: Int = 0,
    val maxUses: Int = 1,
    val used: Int = 0,
    val expiresAt: Long = 0,
    val disabled: Boolean = false,
    val comment: String = "",
    val createdAt: Long = 0,
    val usedBytes: Long = 0,
    val usedSeconds: Long = 0,
    val autoDisabled: Boolean = false,
) {
    val expired: Boolean get() = expiresAt in 1..System.currentTimeMillis()
    val usedMb: Double get() = usedBytes / 1048576.0
    val usedMinutes: Long get() = usedSeconds / 60L
    val usable: Boolean get() = !disabled && !expired && used < maxUses &&
        !(quotaMb > 0 && usedBytes >= quotaMb * 1048576L) &&
        !(uptimeMin > 0 && usedSeconds >= uptimeMin * 60L)
    fun exhausted(quotaMb: Int, uptimeMin: Int): String? = when {
        quotaMb > 0 && usedBytes >= quotaMb * 1048576L -> "انتهت حصة الكرت ($quotaMb MB)"
        uptimeMin > 0 && usedSeconds >= uptimeMin * 60L -> "انتهى زمن الكرت ($uptimeMin دقيقة)"
        else -> null
    }
}

class PortalDatabase(context: Context) : SQLiteOpenHelper(context, "portal.db", null, 5) {
    private val lock = Any()

    /**
     * الـ ARP بيحتفظ بالعميل لدقائق بعد ما يقطع، فمن غير debounce العميل يرجع يتضاف
     * بعد ما نحذفه مباشرة. بنسجّل المحذوفين مؤقتاً عشان يفضلوا محذوفين فعلاً.
     */
    private val forgotten = ConcurrentHashMap<String, Long>()

    fun markForgotten(ip: String) {
        if (ip.isNotBlank()) forgotten[ip] = System.currentTimeMillis()
    }

    private fun isForgotten(ip: String): Boolean {
        val at = forgotten[ip] ?: return false
        if (System.currentTimeMillis() - at > 10 * 60_000L) {
            forgotten.remove(ip, at)
            return false
        }
        return true
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE clients (
                ip TEXT PRIMARY KEY,
                mac TEXT NOT NULL DEFAULT '',
                username TEXT NOT NULL DEFAULT 'ضيف',
                token TEXT NOT NULL DEFAULT '',
                authed INTEGER NOT NULL DEFAULT 0,
                blocked INTEGER NOT NULL DEFAULT 0,
                quota_mb INTEGER NOT NULL DEFAULT 0,
                bytes_up INTEGER NOT NULL DEFAULT 0,
                bytes_down INTEGER NOT NULL DEFAULT 0,
                last_seen INTEGER NOT NULL DEFAULT 0,
                user_id INTEGER NOT NULL DEFAULT 0,
                profile TEXT NOT NULL DEFAULT 'default',
                login_at INTEGER NOT NULL DEFAULT 0,
                uptime_min INTEGER NOT NULL DEFAULT 0,
                last_traffic INTEGER NOT NULL DEFAULT 0,
                notice TEXT NOT NULL DEFAULT '',
                charged_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                time TEXT NOT NULL,
                text TEXT NOT NULL
            )
            """.trimIndent()
        )
        createExtraTables(db)
        seed(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            for (col in listOf(
                "user_id INTEGER NOT NULL DEFAULT 0",
                "profile TEXT NOT NULL DEFAULT 'default'",
                "login_at INTEGER NOT NULL DEFAULT 0",
                "uptime_min INTEGER NOT NULL DEFAULT 0",
                "last_traffic INTEGER NOT NULL DEFAULT 0",
            )) {
                try { db.execSQL("ALTER TABLE clients ADD COLUMN $col") } catch (_: Exception) {}
            }
            createExtraTables(db)
            seed(db)
        }
        if (oldVersion < 3) {
            createV3Tables(db)
            // ترحيل كلمات المرور النصية القديمة إلى PBKDF2
            val rows = db.rawQuery("SELECT id,password FROM users", null).use { c ->
                val out = mutableListOf<Pair<Int, String>>()
                while (c.moveToNext()) out.add(c.getInt(0) to (c.getString(1) ?: ""))
                out
            }
            rows.forEach { (id, password) ->
                if (password.isNotBlank() && !Security.isHashed(password)) {
                    db.execSQL(
                        "UPDATE users SET password=? WHERE id=?",
                        arrayOf(Security.hashPassword(password), id)
                    )
                }
            }
        }
        if (oldVersion < 4) createV4Tables(db)
        if (oldVersion < 5) {
            // الحصة والزمن بقوا تراكميين على كل الجلسات، وإشعار الانتهاء بيوصل لصفحة الدخول.
            for ((table, col) in listOf(
                "clients" to "notice TEXT NOT NULL DEFAULT ''",
                "clients" to "charged_at INTEGER NOT NULL DEFAULT 0",
                "users" to "used_bytes INTEGER NOT NULL DEFAULT 0",
                "users" to "used_seconds INTEGER NOT NULL DEFAULT 0",
                "users" to "auto_disabled INTEGER NOT NULL DEFAULT 0",
                "vouchers" to "used_bytes INTEGER NOT NULL DEFAULT 0",
                "vouchers" to "used_seconds INTEGER NOT NULL DEFAULT 0",
                "vouchers" to "auto_disabled INTEGER NOT NULL DEFAULT 0",
            )) {
                try { db.execSQL("ALTER TABLE $table ADD COLUMN $col") } catch (_: Exception) {}
            }
        }
    }

    private fun createV4Tables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS vouchers (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                code TEXT UNIQUE NOT NULL,
                profile TEXT NOT NULL DEFAULT 'default',
                quota_mb INTEGER NOT NULL DEFAULT 0,
                uptime_min INTEGER NOT NULL DEFAULT 0,
                max_uses INTEGER NOT NULL DEFAULT 1,
                used INTEGER NOT NULL DEFAULT 0,
                expires_at INTEGER NOT NULL DEFAULT 0,
                disabled INTEGER NOT NULL DEFAULT 0,
                comment TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL DEFAULT 0,
                used_bytes INTEGER NOT NULL DEFAULT 0,
                used_seconds INTEGER NOT NULL DEFAULT 0,
                auto_disabled INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS login_attempts (
                ip TEXT PRIMARY KEY,
                fails INTEGER NOT NULL DEFAULT 0,
                locked_until INTEGER NOT NULL DEFAULT 0,
                last_fail INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    private fun createV3Tables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS dns_filters (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                value TEXT NOT NULL UNIQUE,
                comment TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS usage_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                ip TEXT NOT NULL,
                username TEXT NOT NULL DEFAULT '',
                profile TEXT NOT NULL DEFAULT '',
                up INTEGER NOT NULL DEFAULT 0,
                down INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    private fun createExtraTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT UNIQUE NOT NULL,
                password TEXT NOT NULL DEFAULT '',
                profile TEXT NOT NULL DEFAULT 'default',
                disabled INTEGER NOT NULL DEFAULT 0,
                mac TEXT NOT NULL DEFAULT '',
                address TEXT NOT NULL DEFAULT '',
                quota_mb INTEGER NOT NULL DEFAULT 0,
                uptime_min INTEGER NOT NULL DEFAULT 0,
                expires_at INTEGER NOT NULL DEFAULT 0,
                comment TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL DEFAULT 0,
                last_login INTEGER NOT NULL DEFAULT 0,
                used_bytes INTEGER NOT NULL DEFAULT 0,
                used_seconds INTEGER NOT NULL DEFAULT 0,
                auto_disabled INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS profiles (
                name TEXT PRIMARY KEY,
                down_kbps INTEGER NOT NULL DEFAULT 0,
                up_kbps INTEGER NOT NULL DEFAULT 0,
                shared INTEGER NOT NULL DEFAULT 1,
                quota_mb INTEGER NOT NULL DEFAULT 0,
                uptime_min INTEGER NOT NULL DEFAULT 0,
                idle_min INTEGER NOT NULL DEFAULT 0,
                validity_days INTEGER NOT NULL DEFAULT 0,
                comment TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS garden (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL DEFAULT 'ip',
                value TEXT NOT NULL,
                comment TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS blocked_hosts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL DEFAULT 'ip',
                value TEXT NOT NULL,
                comment TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        createV3Tables(db)
        createV4Tables(db)
    }

    private fun seed(db: SQLiteDatabase) {
        val n = db.rawQuery("SELECT COUNT(*) FROM profiles", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        if (n == 0) {
            db.execSQL(
                "INSERT INTO profiles(name,down_kbps,up_kbps,shared,quota_mb,uptime_min,idle_min,validity_days,comment) VALUES(?,?,?,?,?,?,?,?,?)",
                arrayOf("default", 0, 0, 1, 0, 0, 0, 0, "البروفايل الافتراضي")
            )
            db.execSQL(
                "INSERT INTO profiles(name,down_kbps,up_kbps,shared,quota_mb,uptime_min,idle_min,validity_days,comment) VALUES(?,?,?,?,?,?,?,?,?)",
                arrayOf("vip", 0, 0, 3, 0, 0, 0, 30, "ضيوف: دخول لمدة 30 يوم")
            )
        }
        val u = db.rawQuery("SELECT COUNT(*) FROM users", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        if (u == 0) {
            db.execSQL(
                "INSERT INTO users(name,password,profile,comment,created_at) VALUES(?,?,?,?,?)",
                arrayOf("user", Security.hashPassword("user"), "default", "حساب تجريبي — غيّر كلمة السر", System.currentTimeMillis())
            )
        }
    }

    /** طلب حقيقي من العميل (DNS/HTTP/دخول): يرجّعه للقائمة حتى لو كان محذوفاً قبل كده. */
    fun ensureClient(ip: String, mac: String = "") {
        forgotten.remove(ip)
        synchronized(lock) {
            val db = writableDatabase
            val exists = db.rawQuery("SELECT 1 FROM clients WHERE ip=?", arrayOf(ip)).use { it.count > 0 }
            if (!exists) {
                db.execSQL(
                    "INSERT INTO clients(ip,mac,last_seen,last_traffic,login_at) VALUES(?,?,?,?,?)",
                    arrayOf(ip, mac, System.currentTimeMillis(), System.currentTimeMillis(), System.currentTimeMillis())
                )
            } else if (mac.isNotBlank()) {
                db.execSQL("UPDATE clients SET mac=?, last_seen=? WHERE ip=?",
                    arrayOf(mac, System.currentTimeMillis(), ip))
            }
        }
    }

    /** إضافة من مسح ARP فقط: تحترم فترة الحذف عشان العميل ما يرجعش من الـ ARP بعد شيله. */
    fun ensureArpClient(ip: String, mac: String) {
        if (isForgotten(ip)) return
        ensureClient(ip, mac)
    }

    fun get(ip: String): Client? = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM clients WHERE ip=?", arrayOf(ip)).use { c ->
            if (!c.moveToFirst()) null else clientFrom(c)
        }
    }

    fun byToken(token: String): Client? = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM clients WHERE token=? AND token<>''", arrayOf(token)).use { c ->
            if (!c.moveToFirst()) null else clientFrom(c)
        }
    }

    fun all(): List<Client> = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM clients ORDER BY last_seen DESC", null).use { c ->
            val out = mutableListOf<Client>()
            while (c.moveToNext()) out.add(clientFrom(c))
            out
        }
    }

    fun active(): List<Client> = all().filter { it.authed }

    fun setField(ip: String, field: String, value: Any) {
        require(field in setOf(
            "username", "token", "authed", "blocked", "quota_mb", "bytes_up", "bytes_down",
            "last_seen", "user_id", "profile", "login_at", "uptime_min", "last_traffic", "notice", "charged_at"
        ))
        synchronized(lock) {
            writableDatabase.execSQL("UPDATE clients SET $field=? WHERE ip=?", arrayOf(value.toString(), ip))
        }
    }

    /** رسالة تنتهي بيها الجلسة (حصة/زمن/صلاحية) وتفضل ظاهرة في صفحة الدخول لحد الدخول الناجح. */
    fun setNotice(ip: String, message: String) {
        if (ip.isBlank() || message.isBlank()) return
        setField(ip, "notice", message)
    }

    /**
     * بنقرأ الرسالة من غير ما نمسحها: فحوصات الـ captive في الخلفية (زي NCSI بتاع ويندوز)
     * ممكن تفتح الصفحة قبل المستخدم، فمسحها هناك يخلي الرسالة ما توصلش لصاحب الجهاز.
     * المسح بيحصل في [login] لما الدخول ينجح فعلاً.
     */
    fun peekNotice(ip: String): String = synchronized(lock) {
        readableDatabase.rawQuery("SELECT notice FROM clients WHERE ip=?", arrayOf(ip)).use { c ->
            if (c.moveToFirst()) c.getString(0).orEmpty() else ""
        }
    }

    fun login(
        ip: String,
        username: String,
        token: String,
        userId: Int,
        profile: String,
        quotaMb: Int,
        uptimeMin: Int,
        bytesUp: Long,
        bytesDown: Long,
    ) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            writableDatabase.execSQL(
                """UPDATE clients SET username=?, token=?, authed=1, blocked=0, user_id=?, profile=?,
                   quota_mb=?, uptime_min=?, login_at=?, last_traffic=?, charged_at=?, notice='',
                   bytes_up=?, bytes_down=?, last_seen=? WHERE ip=?""".trimIndent(),
                arrayOf(username, token, userId, profile, quotaMb, uptimeMin, now, now, now, bytesUp, bytesDown, now, ip)
            )
            if (userId > 0) writableDatabase.execSQL("UPDATE users SET last_login=? WHERE id=?", arrayOf(now, userId))
        }
        logEvent(ip, "تسجيل دخول: $username ($profile)")
    }

    fun logout(ip: String) {
        val c = get(ip)
        val now = System.currentTimeMillis()
        synchronized(lock) {
            writableDatabase.execSQL("UPDATE clients SET authed=0, token='', last_seen=? WHERE ip=?", arrayOf(now, ip))
        }
        if (c != null && c.authed) {
            RadiusClient.accounting(
                c.token, c.username, c.mac, c.ip, 2, c.bytesUp, c.bytesDown,
                ((System.currentTimeMillis() - c.loginAt) / 1000L).coerceAtLeast(0),
            )
        }
        logEvent(ip, "تسجيل خروج")
    }

    fun updateCounters(ip: String, up: Long, down: Long) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            writableDatabase.execSQL(
                """UPDATE clients SET bytes_up=?, bytes_down=?,
                   last_traffic=CASE WHEN bytes_up<>? OR bytes_down<>? THEN ? ELSE last_traffic END,
                   last_seen=CASE WHEN bytes_up<>? OR bytes_down<>? THEN ? ELSE last_seen END WHERE ip=?""".trimIndent(),
                arrayOf(up, down, up, down, now, up, down, now, ip)
            )
        }
    }

    /** حذف عميل واحد مع إرجاع بياناته عشان تتنظف قواعده في iptables. */
    fun deleteClient(ip: String): Client? = synchronized(lock) {
        val c = get(ip) ?: return@synchronized null
        writableDatabase.delete("clients", "ip=?", arrayOf(ip))
        markForgotten(ip)
        c
    }

    /**
     * العميل «الخارج» = مش مسجّل دخول ومش محظور واختفى من الشبكة من غير حركة،
     * بنشيله بعد المدة المضبوطة عشان قائمة الحالة/العملاء ما تتزحمش.
     */
    fun deleteStaleClients(minutes: Int): List<Client> = synchronized(lock) {
        if (minutes <= 0) return@synchronized emptyList()
        val cutoff = System.currentTimeMillis() - minutes * 60_000L
        val victims = all().filter { !it.authed && !it.blocked && it.lastSeen in 1..cutoff }
        victims.forEach {
            writableDatabase.delete("clients", "ip=?", arrayOf(it.ip))
            markForgotten(it.ip)
        }
        if (victims.isNotEmpty()) logEvent("-", "حذف ${victims.size} عميل غير متصل (أقدم من $minutes دقيقة)")
        victims
    }

    /** زر «حذف الخارج» — يشيل كل عميل مش مسجّل دخول ومش محظور، مهما كان آخر ظهور له. */
    fun deleteDisconnected(): List<Client> = synchronized(lock) {
        val victims = all().filter { !it.authed && !it.blocked }
        victims.forEach {
            writableDatabase.delete("clients", "ip=?", arrayOf(it.ip))
            markForgotten(it.ip)
        }
        if (victims.isNotEmpty()) logEvent("-", "حذف ${victims.size} عميل غير متصل يدوياً")
        victims
    }

    // ── المستخدمون ──────────────────────────────────────────────────────────

    fun users(): List<HotspotUser> = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM users ORDER BY name", null).use { c ->
            val out = mutableListOf<HotspotUser>()
            while (c.moveToNext()) out.add(userFrom(c))
            out
        }
    }

    fun user(name: String): HotspotUser? = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM users WHERE name=?", arrayOf(name)).use { c ->
            if (!c.moveToFirst()) null else userFrom(c)
        }
    }

    fun userById(id: Int): HotspotUser? = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM users WHERE id=?", arrayOf(id.toString())).use { c ->
            if (!c.moveToFirst()) null else userFrom(c)
        }
    }

    fun activeUserCount(name: String): Int = synchronized(lock) {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM clients WHERE authed=1 AND username=?", arrayOf(name)
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    fun saveUser(user: HotspotUser, oldName: String = user.name) {
        synchronized(lock) {
            val db = writableDatabase
            val old = db.rawQuery("SELECT * FROM users WHERE name=?", arrayOf(oldName)).use { c ->
                if (c.moveToFirst()) userFrom(c) else null
            }
            val storedPassword = Security.passwordForSave(user.password, old?.password.orEmpty())
            // تغيير الحصة أو الزمن = شحن جديد: يمسح الاستهلاك القديم ويفتح الحساب المعطّل تلقائياً.
            val recharge = old != null && (old.quotaMb != user.quotaMb || old.uptimeMin != user.uptimeMin)
            val usedBytes = if (recharge) 0L else user.usedBytes.takeIf { it > 0 } ?: old?.usedBytes ?: 0L
            val usedSeconds = if (recharge) 0L else user.usedSeconds.takeIf { it > 0 } ?: old?.usedSeconds ?: 0L
            val autoDisabled = if (recharge) false else if (user.autoDisabled) true else old?.autoDisabled ?: false
            val disabled = if (recharge) false else user.disabled
            val vals = arrayOf(
                user.name, storedPassword, user.profile, if (disabled) 1 else 0, user.mac, user.address,
                user.quotaMb, user.uptimeMin, user.expiresAt, user.comment,
                user.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(), user.lastLogin,
                usedBytes, usedSeconds, if (autoDisabled) 1 else 0
            )
            if (old != null) {
                db.execSQL(
                    """UPDATE users SET name=?,password=?,profile=?,disabled=?,mac=?,address=?,quota_mb=?,
                       uptime_min=?,expires_at=?,comment=?,created_at=?,last_login=?,used_bytes=?,used_seconds=?,
                       auto_disabled=? WHERE name=?""".trimIndent(),
                    vals + oldName
                )
            } else {
                db.execSQL(
                    """INSERT INTO users(name,password,profile,disabled,mac,address,quota_mb,uptime_min,
                       expires_at,comment,created_at,last_login,used_bytes,used_seconds,auto_disabled)
                       VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""".trimIndent(),
                    vals
                )
            }
        }
    }

    /** إزالة كلمة السر نهائياً — المستخدم يدخل باسمه فقط وتُخفى خانة السر في البوابة. */
    fun clearPassword(name: String) = synchronized(lock) {
        writableDatabase.execSQL("UPDATE users SET password='' WHERE name=?", arrayOf(name))
    }

    fun deleteUser(name: String) = synchronized(lock) {
        writableDatabase.execSQL("DELETE FROM users WHERE name=?", arrayOf(name))
    }

    fun setUserField(name: String, field: String, value: Any) {
        require(field in setOf(
            "disabled", "password", "profile", "quota_mb", "uptime_min", "expires_at", "comment",
            "used_bytes", "used_seconds", "auto_disabled"
        ))
        synchronized(lock) {
            val db = writableDatabase
            val v = if (field == "password") {
                Security.passwordForSave(value.toString(), user(name)?.password.orEmpty())
            } else value.toString()
            db.execSQL("UPDATE users SET $field=? WHERE name=?", arrayOf(v, name))
            // تفعيل حساب معطّل = شحن: يمسح الاستهلاك التراكمي عشان ما يتقفلش فوراً.
            if (field == "disabled" && v == "0") rechargeUser(name)
            if (field == "quota_mb" || field == "uptime_min") rechargeUser(name)
        }
    }

    /** إعادة شحن الحساب: صفر الاستهلاك التراكمي ورفع التعطيل التلقائي. */
    fun rechargeUser(name: String) = synchronized(lock) {
        writableDatabase.execSQL(
            "UPDATE users SET used_bytes=0, used_seconds=0, auto_disabled=0, disabled=0 WHERE name=?",
            arrayOf(name)
        )
    }

    /** تسجيل استهلاك الجلسة على الحساب (بايتات + ثواني) بشكل تراكمي. */
    fun consumeUserUsage(userId: Int, bytes: Long, seconds: Long) {
        if (userId <= 0 || (bytes <= 0 && seconds <= 0)) return
        synchronized(lock) {
            writableDatabase.execSQL(
                "UPDATE users SET used_bytes=used_bytes+?, used_seconds=used_seconds+? WHERE id=?",
                arrayOf(bytes.toString(), seconds.toString(), userId.toString())
            )
        }
    }

    fun disableUserAuto(name: String) = synchronized(lock) {
        writableDatabase.execSQL("UPDATE users SET disabled=1, auto_disabled=1 WHERE name=?", arrayOf(name))
    }

    // ── البروفايلات ─────────────────────────────────────────────────────────

    fun profiles(): List<UserProfile> = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM profiles ORDER BY name", null).use { c ->
            val out = mutableListOf<UserProfile>()
            while (c.moveToNext()) out.add(profileFrom(c))
            out
        }
    }

    fun profile(name: String): UserProfile {
        val p = synchronized(lock) {
            readableDatabase.rawQuery("SELECT * FROM profiles WHERE name=?", arrayOf(name)).use { c ->
                if (!c.moveToFirst()) null else profileFrom(c)
            }
        }
        if (p != null) return p
        return synchronized(lock) {
            readableDatabase.rawQuery("SELECT * FROM profiles WHERE name='default'", null).use { c ->
                if (!c.moveToFirst()) UserProfile() else profileFrom(c)
            }
        }
    }

    fun saveProfile(p: UserProfile) {
        val vals = arrayOf(
            p.name, p.downKbps, p.upKbps, p.shared.coerceAtLeast(1), p.quotaMb, p.uptimeMin,
            p.idleMin, p.validityDays, p.comment
        )
        synchronized(lock) {
            val db = writableDatabase
            val exists = db.rawQuery("SELECT 1 FROM profiles WHERE name=?", arrayOf(p.name)).use { it.count > 0 }
            if (exists) {
                db.execSQL(
                    """UPDATE profiles SET name=?,down_kbps=?,up_kbps=?,shared=?,quota_mb=?,uptime_min=?,
                       idle_min=?,validity_days=?,comment=? WHERE name=?""".trimIndent(), vals + p.name
                )
            } else {
                db.execSQL(
                    """INSERT INTO profiles(name,down_kbps,up_kbps,shared,quota_mb,uptime_min,idle_min,validity_days,comment)
                       VALUES(?,?,?,?,?,?,?,?,?)""".trimIndent(), vals
                )
            }
        }
    }

    fun deleteProfile(name: String) {
        if (name == "default") return
        synchronized(lock) {
            writableDatabase.execSQL("DELETE FROM profiles WHERE name=?", arrayOf(name))
            writableDatabase.execSQL("UPDATE users SET profile='default' WHERE profile=?", arrayOf(name))
        }
    }

    // ── Walled garden / حظر ─────────────────────────────────────────────────

    fun garden(): List<GardenRule> = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM garden ORDER BY id", null).use { c ->
            val out = mutableListOf<GardenRule>()
            while (c.moveToNext()) out.add(GardenRule(c.getInt(0), c.getString(1), c.getString(2), c.getString(3)))
            out
        }
    }

    fun addGarden(type: String, value: String, comment: String = "") {
        if (value.isBlank()) return
        synchronized(lock) {
            writableDatabase.execSQL(
                "INSERT INTO garden(type,value,comment) VALUES(?,?,?)", arrayOf(type, value.trim(), comment)
            )
        }
    }

    fun deleteGarden(id: Int) = synchronized(lock) {
        writableDatabase.execSQL("DELETE FROM garden WHERE id=?", arrayOf(id.toString()))
    }

    fun blocked(): List<BlockedHost> = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM blocked_hosts ORDER BY id", null).use { c ->
            val out = mutableListOf<BlockedHost>()
            while (c.moveToNext()) out.add(BlockedHost(c.getInt(0), c.getString(1), c.getString(2), c.getString(3)))
            out
        }
    }

    fun addBlocked(type: String, value: String, comment: String = "") {
        if (value.isBlank()) return
        synchronized(lock) {
            writableDatabase.execSQL(
                "INSERT OR REPLACE INTO blocked_hosts(type,value,comment) VALUES(?,?,?)",
                arrayOf(type, value.trim(), comment)
            )
        }
    }

    fun deleteBlocked(id: Int) = synchronized(lock) {
        writableDatabase.execSQL("DELETE FROM blocked_hosts WHERE id=?", arrayOf(id.toString()))
    }

    // ── فلترة DNS ────────────────────────────────────────────────────────────

    fun dnsFilters(): List<DnsFilter> = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM dns_filters ORDER BY value", null).use { c ->
            val out = mutableListOf<DnsFilter>()
            while (c.moveToNext()) out.add(DnsFilter(c.getInt(0), c.s("value"), c.s("comment")))
            out
        }
    }

    fun addDnsFilter(value: String, comment: String = "") {
        val v = value.trim().lowercase().trimEnd('.').removePrefix("*.")
        if (v.isBlank()) return
        synchronized(lock) {
            writableDatabase.execSQL(
                "INSERT OR REPLACE INTO dns_filters(value,comment) VALUES(?,?)", arrayOf(v, comment)
            )
        }
    }

    fun deleteDnsFilter(id: Int) = synchronized(lock) {
        writableDatabase.execSQL("DELETE FROM dns_filters WHERE id=?", arrayOf(id.toString()))
    }

    // ── تقارير الاستهلاك ─────────────────────────────────────────────────────

    fun logUsage(ip: String, username: String, profile: String, upDelta: Long, downDelta: Long) {
        if (upDelta <= 0 && downDelta <= 0) return
        synchronized(lock) {
            writableDatabase.execSQL(
                "INSERT INTO usage_log(ts,ip,username,profile,up,down) VALUES(?,?,?,?,?,?)",
                arrayOf(System.currentTimeMillis(), ip, username, profile, upDelta, downDelta)
            )
        }
    }

    fun usageDaily(days: Int = 7): List<DayUsage> = synchronized(lock) {
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        readableDatabase.rawQuery(
            """SELECT date(ts/1000,'unixepoch','localtime') day,
                      SUM(up) up, SUM(down) down
               FROM usage_log WHERE ts>=? GROUP BY day ORDER BY day""",
            arrayOf(cutoff.toString())
        ).use { c ->
            val out = mutableListOf<DayUsage>()
            while (c.moveToNext()) out.add(DayUsage(c.s("day"), c.l("up"), c.l("down")))
            out
        }
    }

    fun usageCsv(): String = buildString {
        append("time,ip,username,profile,upload_bytes,download_bytes\n")
        synchronized(lock) {
            readableDatabase.rawQuery(
                "SELECT ts,ip,username,profile,up,down FROM usage_log ORDER BY ts", null
            ).use { c ->
                while (c.moveToNext()) {
                    val t = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(c.l("ts")))
                    listOf(t, c.s("ip"), c.s("username"), c.s("profile"), c.l("up"), c.l("down"))
                        .joinToString(",") { "\"${it.toString().replace("\"", "\"\"")}\"" }
                        .let { append(it).append('\n') }
                }
            }
        }
    }

    fun clearOldUsage(days: Int = 90) = synchronized(lock) {
        writableDatabase.execSQL(
            "DELETE FROM usage_log WHERE ts<?",
            arrayOf((System.currentTimeMillis() - days * 86_400_000L).toString())
        )
    }

    fun clearHotspotData(includeUsage: Boolean = false) = synchronized(lock) {
        val db = writableDatabase
        listOf("users", "profiles", "garden", "blocked_hosts", "dns_filters", "vouchers", "login_attempts", "events")
            .forEach { db.execSQL("DELETE FROM $it") }
        if (includeUsage) db.execSQL("DELETE FROM usage_log")
    }

    // ── كوبونات الدخول (Vouchers) ────────────────────────────────────────────

    fun vouchers(): List<Voucher> = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM vouchers ORDER BY id DESC", null).use { c ->
            val out = mutableListOf<Voucher>()
            while (c.moveToNext()) out.add(voucherFrom(c))
            out
        }
    }

    fun voucher(code: String): Voucher? = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM vouchers WHERE code=?", arrayOf(code.trim().uppercase())).use { c ->
            if (c.moveToFirst()) voucherFrom(c) else null
        }
    }

    fun saveVoucher(v: Voucher): Boolean = synchronized(lock) {
        if (v.code.isBlank()) return false
        val exists = writableDatabase.rawQuery(
            "SELECT 1 FROM vouchers WHERE code=?", arrayOf(v.code.trim().uppercase())
        ).use { it.count > 0 }
        if (exists) return false
        writableDatabase.execSQL(
            """INSERT INTO vouchers(code,profile,quota_mb,uptime_min,max_uses,used,expires_at,disabled,comment,
               created_at,used_bytes,used_seconds,auto_disabled) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)""".trimIndent(),
            arrayOf(
                v.code.trim().uppercase(), v.profile, v.quotaMb, v.uptimeMin,
                v.maxUses.coerceAtLeast(1), v.used, v.expiresAt,
                if (v.disabled) 1 else 0, v.comment,
                v.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                v.usedBytes, v.usedSeconds, if (v.autoDisabled) 1 else 0,
            )
        )
        true
    }

    /** يولّد دفعة كوبونات ويرجّع القائمة. */
    fun generateVouchers(
        count: Int, prefix: String, profile: String, quotaMb: Int, uptimeMin: Int,
        maxUses: Int, validityDays: Int, comment: String,
    ): List<Voucher> {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = java.security.SecureRandom()
        val expires = if (validityDays > 0) System.currentTimeMillis() + validityDays * 86_400_000L else 0L
        val out = mutableListOf<Voucher>()
        synchronized(lock) {
            val db = writableDatabase
            repeat(count.coerceIn(1, 500)) {
                var code: String
                do {
                    val suffix = (0 until 6).map { chars[random.nextInt(chars.length)] }.joinToString("")
                    code = "${prefix.trim().uppercase()}-$suffix".trim('-')
                } while (db.rawQuery("SELECT 1 FROM vouchers WHERE code=?", arrayOf(code)).use { it.count > 0 })
                db.execSQL(
                    """INSERT INTO vouchers(code,profile,quota_mb,uptime_min,max_uses,used,expires_at,comment,created_at)
                       VALUES(?,?,?,?,?,?,?,?,?)""".trimIndent(),
                    arrayOf(code, profile, quotaMb, uptimeMin, maxUses.coerceAtLeast(1), 0, expires, comment,
                        System.currentTimeMillis())
                )
                out.add(Voucher(code = code, profile = profile, quotaMb = quotaMb,
                    uptimeMin = uptimeMin, maxUses = maxUses, expiresAt = expires,
                    comment = comment, createdAt = System.currentTimeMillis()))
            }
        }
        return out
    }

    /** استخدام كوبون لمرة: بيزود العدّاد ويرجّع null لو مستهلك أو منتهي. */
    fun consumeVoucher(code: String): Voucher? {
        val v = voucher(code) ?: return null
        if (!v.usable) return null
        synchronized(lock) {
            writableDatabase.execSQL(
                "UPDATE vouchers SET used=used+1 WHERE id=? AND used<max_uses", arrayOf(v.id.toString())
            )
        }
        return v.copy(used = v.used + 1)
    }

    fun deleteVoucher(id: Int) = synchronized(lock) {
        writableDatabase.execSQL("DELETE FROM vouchers WHERE id=?", arrayOf(id.toString()))
    }

    fun setVoucherField(id: Int, field: String, value: Any) {
        require(field in setOf(
            "disabled", "used", "max_uses", "quota_mb", "uptime_min",
            "used_bytes", "used_seconds", "auto_disabled"
        ))
        synchronized(lock) {
            writableDatabase.execSQL("UPDATE vouchers SET $field=? WHERE id=?", arrayOf(value.toString(), id.toString()))
            if (field == "disabled" && value.toString() == "0") rechargeVoucher(id)
            if (field == "quota_mb" || field == "uptime_min") rechargeVoucher(id)
        }
    }

    /** شحن الكرت: صفر الاستهلاك وعدد الاستخدامات ورفع التعطيل التلقائي. */
    fun rechargeVoucher(id: Int) = synchronized(lock) {
        writableDatabase.execSQL(
            "UPDATE vouchers SET used=0, used_bytes=0, used_seconds=0, auto_disabled=0, disabled=0 WHERE id=?",
            arrayOf(id.toString())
        )
    }

    fun consumeVoucherUsage(code: String, bytes: Long, seconds: Long) {
        if (code.isBlank() || (bytes <= 0 && seconds <= 0)) return
        synchronized(lock) {
            writableDatabase.execSQL(
                "UPDATE vouchers SET used_bytes=used_bytes+?, used_seconds=used_seconds+? WHERE code=?",
                arrayOf(bytes.toString(), seconds.toString(), code.trim().uppercase())
            )
        }
    }

    fun disableVoucherAuto(code: String) = synchronized(lock) {
        writableDatabase.execSQL(
            "UPDATE vouchers SET disabled=1, auto_disabled=1 WHERE code=?",
            arrayOf(code.trim().uppercase())
        )
    }

    // ── محاولات الدخول الفاشلة ───────────────────────────────────────────────

    fun lockInfo(ip: String): Pair<Int, Long> = synchronized(lock) {
        readableDatabase.rawQuery("SELECT fails,locked_until FROM login_attempts WHERE ip=?", arrayOf(ip)).use { c ->
            if (c.moveToFirst()) c.getInt(0) to c.getLong(1) else 0 to 0L
        }
    }

    fun isLocked(ip: String): Boolean {
        val (_, until) = lockInfo(ip)
        return until > System.currentTimeMillis()
    }

    fun recordFailedLogin(ip: String, maxFails: Int, lockMinutes: Int): Int {
        val now = System.currentTimeMillis()
        val (fails, until) = lockInfo(ip)
        val next = if (until > now) fails else fails + 1
        val lockedUntil = if (maxFails > 0 && next >= maxFails) now + lockMinutes * 60_000L else 0L
        synchronized(lock) {
            writableDatabase.execSQL(
                """INSERT INTO login_attempts(ip,fails,locked_until,last_fail) VALUES(?,?,?,?)
                   ON CONFLICT(ip) DO UPDATE SET fails=excluded.fails,
                     locked_until=excluded.locked_until, last_fail=excluded.last_fail""".trimIndent(),
                arrayOf(ip, next.toString(), lockedUntil.toString(), now.toString())
            )
        }
        return next
    }

    fun clearFailedLogins(ip: String) = synchronized(lock) {
        writableDatabase.execSQL("DELETE FROM login_attempts WHERE ip=?", arrayOf(ip))
    }

    fun logEvent(ip: String, text: String) {
        synchronized(lock) {
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            writableDatabase.execSQL(
                "INSERT INTO events(time,text) VALUES(?,?)",
                arrayOf(time, "$ip — $text")
            )
        }
    }

    fun events(limit: Int = 30): List<Event> = synchronized(lock) {
        readableDatabase.rawQuery(
            "SELECT time,text FROM events ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())
        ).use { c ->
            val out = mutableListOf<Event>()
            while (c.moveToNext()) out.add(Event(c.getString(0), c.getString(1)))
            out
        }
    }

    private fun clientFrom(c: android.database.Cursor) = Client(
        ip = c.s("ip"), mac = c.s("mac"), username = c.s("username"), token = c.s("token"),
        authed = c.i("authed") == 1, blocked = c.i("blocked") == 1, quotaMb = c.i("quota_mb"),
        bytesUp = c.l("bytes_up"), bytesDown = c.l("bytes_down"), lastSeen = c.l("last_seen"),
        userId = c.i("user_id"), profile = c.s("profile"), loginAt = c.l("login_at"),
        uptimeMin = c.i("uptime_min"), lastTraffic = c.l("last_traffic"),
        notice = c.s("notice"), chargedAt = c.l("charged_at"),
    )

    private fun userFrom(c: android.database.Cursor) = HotspotUser(
        id = c.i("id"), name = c.s("name"), password = c.s("password"), profile = c.s("profile"),
        disabled = c.i("disabled") == 1, mac = c.s("mac"), address = c.s("address"),
        quotaMb = c.i("quota_mb"), uptimeMin = c.i("uptime_min"), expiresAt = c.l("expires_at"),
        comment = c.s("comment"), createdAt = c.l("created_at"), lastLogin = c.l("last_login"),
        usedBytes = c.l("used_bytes"), usedSeconds = c.l("used_seconds"),
        autoDisabled = c.i("auto_disabled") == 1,
    )

    private fun profileFrom(c: android.database.Cursor) = UserProfile(
        name = c.s("name"), downKbps = c.i("down_kbps"), upKbps = c.i("up_kbps"), shared = c.i("shared"),
        quotaMb = c.i("quota_mb"), uptimeMin = c.i("uptime_min"), idleMin = c.i("idle_min"),
        validityDays = c.i("validity_days"), comment = c.s("comment"),
    )

    private fun voucherFrom(c: android.database.Cursor) = Voucher(
        id = c.i("id"), code = c.s("code"), profile = c.s("profile"), quotaMb = c.i("quota_mb"),
        uptimeMin = c.i("uptime_min"), maxUses = c.i("max_uses"), used = c.i("used"),
        expiresAt = c.l("expires_at"), disabled = c.i("disabled") == 1,
        comment = c.s("comment"), createdAt = c.l("created_at"),
        usedBytes = c.l("used_bytes"), usedSeconds = c.l("used_seconds"),
        autoDisabled = c.i("auto_disabled") == 1,
    )

    private fun android.database.Cursor.s(name: String): String = getString(getColumnIndexOrThrow(name)) ?: ""
    private fun android.database.Cursor.i(name: String): Int = getInt(getColumnIndexOrThrow(name))
    private fun android.database.Cursor.l(name: String): Long = getLong(getColumnIndexOrThrow(name))
}

object PortalStore {
    @Volatile
    lateinit var db: PortalDatabase
        private set

    fun init(context: Context) {
        if (!::db.isInitialized) db = PortalDatabase(context.applicationContext)
    }
}
