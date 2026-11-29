package com.minimikrotik.portal

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

object PortalServer {
    private lateinit var context: Context

    private const val CSS = """
:root{color-scheme:dark;--bg:#0b1220;--panel:#121d31;--panel2:#16243b;--line:#263651;--text:#e8eefc;--muted:#93a4bf;--accent:#48d6c2;--accent2:#6aa7ff;--danger:#ff8a8a;--warn:#fbbf72}
*{box-sizing:border-box}
body{margin:0;min-height:100vh;background:radial-gradient(circle at 90% 0%,#173c53 0,transparent 38%),var(--bg);color:var(--text);font-family:system-ui,"Segoe UI",Tahoma,sans-serif;direction:rtl;font-size:14px;line-height:1.6}
a{color:var(--accent);text-decoration:none}a:hover{text-decoration:underline}
[hidden]{display:none!important}
.linkbtn{display:inline-block;padding:9px 12px;border-radius:11px;background:#223652;border:1px solid var(--line);font-size:11px;font-weight:800;white-space:nowrap}
.linkbtn:hover{background:#2c4468;text-decoration:none}
.shell{max-width:1180px;margin:0 auto;padding:22px 18px 60px}
.topbar{display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:12px;padding:16px 18px;border:1px solid var(--line);border-radius:20px;background:linear-gradient(135deg,#16243b,#101a2b);margin-bottom:18px;box-shadow:0 18px 44px #0005}
.brand{display:flex;align-items:center;gap:12px;font-weight:800;font-size:15px}
.brand .mark{width:40px;height:40px;border-radius:13px;background:linear-gradient(135deg,var(--accent),var(--accent2));display:grid;place-items:center;color:#04121c;font-size:21px}
.brand small{display:block;color:var(--muted);font-size:10px;font-weight:600}
.pills{display:flex;flex-wrap:wrap;gap:8px}
.pill{padding:7px 11px;border-radius:999px;background:#0d1728;border:1px solid var(--line);font-size:11px;color:var(--muted)}
.pill b{color:var(--accent);margin-left:4px}
nav{display:flex;flex-wrap:wrap;gap:7px;margin-bottom:18px}
nav a{padding:8px 12px;border-radius:11px;background:#101a2b;border:1px solid var(--line);font-size:11px;font-weight:700}
nav a:hover{background:#182842;text-decoration:none}
.panel{background:linear-gradient(180deg,#14203a,#101a2b);border:1px solid var(--line);border-radius:20px;padding:20px;margin-bottom:18px;box-shadow:0 16px 40px #0004;scroll-margin-top:16px}
.panel>h2{margin:0;font-size:17px}
.sec-head{display:flex;align-items:flex-start;justify-content:space-between;gap:12px;margin-bottom:16px}
.sec-head p{margin:3px 0 0;color:var(--muted);font-size:11px}
h3{font-size:13px;margin:20px 0 8px;color:var(--accent2)}
input,select,textarea,button{font:inherit;font-size:13px}
input,select,textarea{background:#0b1525;color:var(--text);border:1px solid var(--line);border-radius:11px;padding:10px 12px;outline:none;max-width:100%}
input:focus,select:focus,textarea:focus{border-color:var(--accent);box-shadow:0 0 0 3px #48d6c222}
input[type=checkbox]{width:16px;height:16px;accent-color:var(--accent);padding:0}
button{cursor:pointer;border:0;border-radius:11px;padding:9px 13px;font-weight:800;background:#223652;color:var(--text);transition:.16s}
button:hover{filter:brightness(1.14)}
button.primary{background:linear-gradient(135deg,var(--accent),var(--accent2));color:#04121c}
button.danger{background:#47222e;color:#ffb7c1;border:1px solid #6a3242}
button.small{padding:5px 9px;font-size:11px;border-radius:8px;margin:2px}
button[disabled]{opacity:.5;cursor:not-allowed}
label.check{display:inline-flex;align-items:center;gap:7px;margin:4px 14px 4px 0;font-size:12px;color:var(--muted);cursor:pointer}
label.check span{white-space:nowrap}
.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(165px,1fr));gap:9px;margin:10px 0}
.row-form{display:flex;flex-wrap:wrap;gap:8px;align-items:center;margin-bottom:12px}
.row-form input,.row-form select{flex:1 1 150px}
.table-wrap{overflow-x:auto;border:1px solid var(--line);border-radius:14px;margin-top:12px}
table{width:100%;border-collapse:collapse;font-size:12px;min-width:620px}
th,td{padding:10px 11px;border-bottom:1px solid #223149;text-align:right;vertical-align:top}
th{background:#0d1728;color:var(--muted);font-size:10px;font-weight:800;white-space:nowrap}
tr:last-child td{border-bottom:0}
tr:hover td{background:#ffffff05}
.small,.muted{font-size:11px;color:var(--muted)}
.badge{display:inline-block;padding:2px 8px;border-radius:99px;background:#123a36;color:var(--accent);font-size:10px;font-weight:800}
.badge.off{background:#3b2630;color:#ffb7c1}
.badge.warn{background:#3d3320;color:var(--warn)}
code{background:#0a1322;border:1px solid var(--line);border-radius:7px;padding:2px 6px;font-size:11px;color:#bcd0f5;word-break:break-all}
details{margin-top:6px;border-top:1px dashed #263651;padding-top:8px}
summary{cursor:pointer;color:var(--accent);font-size:11px;font-weight:800;list-style:none}
summary::-webkit-details-marker{display:none}
summary:before{content:"＋ ";font-weight:900}
details[open] summary:before{content:"－ "}
.bar{height:8px;background:#0a1322;border:1px solid var(--line);border-radius:99px;overflow:hidden;margin-top:6px}
.bar div{height:100%;background:linear-gradient(90deg,var(--accent),var(--accent2))}
.err{background:#4a1f29;border:1px solid #7d3542;color:#ffd9de;padding:12px 14px;border-radius:13px;margin-bottom:14px}
.ok{background:#143a30;border:1px solid #215c4b;color:#bbf7d0;padding:12px 14px;border-radius:13px;margin-bottom:14px}
.empty{text-align:center;color:var(--muted);padding:20px;font-size:12px}
.foot{text-align:center;color:#64748b;font-size:11px;margin-top:20px}
.template-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:12px}
.template-card{background:#0d1728;border:1px solid var(--line);border-radius:14px;padding:14px}
.template-card h3{margin:0 0 4px}
.template-card p{margin:0 0 12px;color:var(--muted);font-size:11px}
.template-card .row-form{margin:0}
.template-card button{flex:1 1 auto;padding:8px;font-size:11px}
@media(max-width:620px){.shell{padding:12px 10px 40px}.panel{padding:14px}.topbar{padding:13px}.brand{font-size:13px}}
"""

    fun start(stop: AtomicBoolean, context: Context) {
        this.context = context.applicationContext
        val pool: ExecutorService = Executors.newCachedThreadPool()
        ServerSocket(PortalConfig.httpPort, 50, null).use { server ->
            while (!stop.get()) {
                try {
                    val socket = server.accept()
                    pool.execute(Handler(socket))
                } catch (_: Exception) {
                    break
                }
            }
        }
        pool.shutdownNow()
    }

    private class Handler(private val socket: Socket) : Runnable {
        /** قراءة سطر بدون BufferedReader عشان ما يبلعش بايتات الـ body. */
        private fun readLineRaw(input: InputStream): String {
            val out = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b < 0 || b == '\n'.code) break
                if (b != '\r'.code) out.write(b)
            }
            return String(out.toByteArray(), Charsets.UTF_8)
        }

        override fun run() {
            socket.use { s ->
                try {
                    s.soTimeout = 15_000
                    val input = s.getInputStream()
                    val requestLine = readLineRaw(input)
                    if (requestLine.isBlank()) return
                    val parts = requestLine.split(Regex("\\s+"), limit = 3)
                    if (parts.size < 2) return
                    val method = parts[0].uppercase()
                    val target = parts[1]

                    var length = 0
                    var cookie = ""
                    var apiToken = ""
                    var referer = ""
                    var host = ""
                    while (true) {
                        val line = readLineRaw(input)
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            length = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                        if (line.startsWith("Cookie:", ignoreCase = true)) {
                            cookie = line.substringAfter(":").trim()
                        }
                        if (line.startsWith("X-Admin-Token:", ignoreCase = true)) {
                            apiToken = line.substringAfter(":").trim()
                        }
                        if (line.startsWith("Referer:", ignoreCase = true)) {
                            referer = line.substringAfter(":").trim()
                        }
                        if (line.startsWith("Host:", ignoreCase = true)) {
                            host = line.substringAfter(":").trim()
                        }
                    }
                    // Content-Length بالبايتات، مش بالحروف — essential للعربي.
                    val body = if (length > 0) {
                        val bytes = ByteArray(length)
                        var total = 0
                        while (total < length) {
                            val n = input.read(bytes, total, length - total)
                            if (n < 0) break
                            total += n
                        }
                        String(bytes, 0, total, Charsets.UTF_8)
                    } else ""

                    val uri = Uri.parse(target)
                    val path = uri.path ?: "/"
                    val clientIp = (s.remoteSocketAddress as? InetSocketAddress)
                        ?.address?.hostAddress ?: "127.0.0.1"
                    val mac = NetworkInfo.macFor(clientIp)
                    PortalStore.db.ensureClient(clientIp, mac)

                    dispatch(method, path, uri, body, clientIp, cookie, apiToken, referer, host)
                } catch (e: Exception) {
                    android.util.Log.e("PortalServer", "request failed", e)
                }
            }
        }

        private fun dispatch(
            method: String, path: String, uri: Uri, body: String, ip: String, cookie: String,
            apiToken: String = "", referer: String = "", host: String = "",
        ) {
            val dest = destinationOf(uri, referer, host)
            when {
                path.startsWith("/api/") -> apiDispatch(method, path, uri, body, apiToken)

                path == "/style.css" -> respond(200, CSS, "text/css; charset=utf-8")

                path in PROBES && (method == "GET" || method == "HEAD") ->
                    probeResponse(path, method, ip, dest)

                path == "/" || path == "/login" -> when (method) {
                    "GET" -> {
                        val c = PortalStore.db.get(ip)
                        // العميل المتصل بالفعل لما يفتح البوابة مباشرة لازم يشوف صفحة الحالة،
                        // مش نموذج دخول تاني (ده اللي كان بيخلي الاستهلاك مخفي لحد ما يعمل login).
                        if (c != null && c.authed && !c.blocked) {
                            var token = uri.getQueryParameter("token").orEmpty()
                                .ifBlank { cookieToken(cookie) }
                            if (token.isBlank() || token != c.token) {
                                token = c.token.ifBlank {
                                    newToken().also { PortalStore.db.setField(ip, "token", it) }
                                }
                            }
                            val setCookie = if (cookieToken(cookie) == token) null else
                                "mh_token=$token; Path=/; Max-Age=86400; SameSite=Lax"
                            respond(200, mePage(c, token), cookie = setCookie)
                        } else {
                            // رسالة انتهاء الحصة/الصلاحية تفضل ظاهرة لحد ما الدخول ينجح.
                            val stored = PortalStore.db.peekNotice(ip)
                            val err = uri.getQueryParameter("err").orEmpty().ifBlank { stored }
                            respond(200, loginPage(err, dest))
                        }
                    }
                    "POST" -> {
                        val form = parseForm(body)
                        doLogin(form, ip, form["dest"].orEmpty().ifBlank { dest })
                    }
                    else -> redirect("/login")
                }

                path == "/me" -> {
                    val token = uri.getQueryParameter("token").orEmpty()
                        .ifBlank { cookieToken(cookie) }
                    val client = PortalStore.db.byToken(token)
                    if (client == null || !client.authed) redirect("/login")
                    else respond(200, mePage(client, token))
                }

                path == "/logout" && method == "POST" -> {
                    val token = parseForm(body)["token"].orEmpty().ifBlank { cookieToken(cookie) }
                    val client = PortalStore.db.byToken(token)
                    if (client != null) {
                        IptablesManager.revokeClient(client.ip, client.mac)
                        PortalStore.db.logout(client.ip)
                    }
                    redirect("/", cookie = "mh_token=; Path=/; Max-Age=0")
                }

                path == "/admin" -> when (method) {
                    "GET" -> {
                        if (uri.getQueryParameter("token") == PortalConfig.adminToken ||
                            cookieToken(cookie) == PortalConfig.adminToken
                        ) respond(200, adminPage())
                        else respond(401, errorPage(401, "الوصول مرفوض", "رمز الأدمن غير صحيح أو منتهي."))
                    }
                    "POST" -> doAdmin(parseForm(body), uri, cookie)
                    else -> redirect("/")
                }

                else -> redirect("/")
            }
        }

        private fun doLogin(form: Map<String, String>, ip: String, dest: String) {
            val client = PortalStore.db.get(ip) ?: run {
                PortalStore.db.ensureClient(ip)
                PortalStore.db.get(ip)!!
            }
            val name = form["username"]?.trim().orEmpty()
            val password = form["password"].orEmpty()
            val token = newToken()
            val cookie = "mh_token=$token; Path=/; Max-Age=86400; SameSite=Lax"

            // الحصة والزمن تراكميون، فمنع الدخول مش لازم يزيد محاولات الفشل.
            fun fail(msg: String, countFailure: Boolean = true) {
                if (!countFailure) {
                    redirect("/login?err=${enc(msg)}&dest=${enc(dest)}")
                    return
                }
                val max = PortalConfig.maxLoginFails
                if (max > 0) {
                    val (_, until) = PortalStore.db.lockInfo(ip)
                    val now = System.currentTimeMillis()
                    if (until > now) {
                        val mins = ((until - now) / 60_000L).coerceAtLeast(1)
                        redirect("/login?err=${enc("محاولات غلط كتير — الرجوع بعد $mins دقيقة")}&dest=${enc(dest)}")
                        return
                    }
                    val n = PortalStore.db.recordFailedLogin(ip, max, PortalConfig.loginLockMinutes)
                    val tail = if (n >= max) " — اتقفل الحساب ${PortalConfig.loginLockMinutes} دقيقة" else " ($n/$max)"
                    redirect("/login?err=${enc(msg + tail)}&dest=${enc(dest)}")
                } else {
                    redirect("/login?err=${enc(msg)}&dest=${enc(dest)}")
                }
            }

            fun blockedUserMessage(u: HotspotUser, quota: Int, uptime: Int): String = when {
                u.expired -> "انتهت صلاحية الحساب — الحساب اتعطّل، راجع الأدمن"
                quota > 0 && u.usedBytes >= quota * 1048576L ->
                    "انتهت الحصة ($quota MB) — الحساب اتعطّل، راجع الأدمن"
                uptime > 0 && u.usedSeconds >= uptime * 60L ->
                    "انتهى الزمن المسموح ($uptime دقيقة) — الحساب اتعطّل، راجع الأدمن"
                else -> "الحساب معطّل — راجع الأدمن"
            }

            fun finish(label: String, userId: Int, profileName: String, quota: Int, uptime: Int) {
                PortalStore.db.clearFailedLogins(ip)
                // العدّادات تبدأ من الصفر بعد ما قواعد العميل اتشالت عند انتهاء الجلسة السابقة،
                // فلا بد نقرأ قيم iptables الحالية عشان حساب الفرق في PortalStats يصح.
                val (up, down) = IptablesManager.counters()[ip] ?: (0L to 0L)
                PortalStore.db.login(
                    ip, label, token, userId, profileName, quota, uptime, up, down,
                )
                IptablesManager.allowClient(ip, client.mac)
                IptablesManager.applyRates()
                redirect(afterLogin(dest, token), cookie = cookie)
            }

            fun tryVoucher(): Boolean {
                val codes = listOf(name, password).map { it.trim().uppercase() }.filter { it.isNotBlank() }
                val found = codes.firstNotNullOfOrNull { PortalStore.db.voucher(it) } ?: return false
                val p = PortalStore.db.profile(found.profile)
                val quota = if (found.quotaMb > 0) found.quotaMb else p.quotaMb
                val uptime = if (found.uptimeMin > 0) found.uptimeMin else p.uptimeMin
                val problem = when {
                    found.disabled -> if (found.autoDisabled)
                        "الكرت معطّل — انتهت الحصة أو الزمن أو الصلاحية، راجع الأدمن" else "الكرت معطّل — راجع الأدمن"
                    found.expired -> {
                        PortalStore.db.disableVoucherAuto(found.code)
                        "انتهت صلاحية الكرت — الكرت اتعطّل"
                    }
                    found.used >= found.maxUses -> {
                        PortalStore.db.disableVoucherAuto(found.code)
                        "الكرت مستهلك"
                    }
                    quota > 0 && found.usedBytes >= quota * 1048576L -> {
                        PortalStore.db.disableVoucherAuto(found.code)
                        "انتهت حصة الكرت ($quota MB) — الكرت اتعطّل"
                    }
                    uptime > 0 && found.usedSeconds >= uptime * 60L -> {
                        PortalStore.db.disableVoucherAuto(found.code)
                        "انتهى زمن الكرت ($uptime دقيقة) — الكرت اتعطّل"
                    }
                    !found.usable -> "الكرت غير صالح"
                    else -> null
                }
                if (problem != null) {
                    fail(problem, countFailure = false)
                    return true
                }
                val v = PortalStore.db.consumeVoucher(found.code) ?: run {
                    fail("الكرت مستهلك", countFailure = false)
                    return true
                }
                finish(
                    // سالب = جلسة خارجية (كوبون)، ما تعاملش كضيف في مراقبة الجلسات.
                    "كوبون:${v.code}", -1, p.name, quota, uptime,
                )
                PortalStore.db.logEvent(ip, "دخول بكوبون ${v.code}")
                return true
            }

            if (PortalConfig.maxLoginFails > 0 && PortalStore.db.isLocked(ip)) {
                fail("البوابة مقفولة مؤقتاً")
                return
            }

            if (name.isBlank()) {
                if (!PortalConfig.allowGuest) {
                    fail("لازم تكتب اسم مستخدم")
                    return
                }
                grantGuest(client, "ضيف", token, dest)
                return
            }

            if (PortalConfig.radiusEnabled && PortalConfig.radiusServer.isNotBlank()) {
                val r = RadiusClient.authenticate(
                    name, password, client.mac, NetworkInfo.detect().gateway
                )
                if (r.reachable) {
                    if (!r.accepted) {
                        fail(r.message.ifBlank { "رفض RADIUS: كلمة السر غلط" })
                        return
                    }
                    val profileName = r.profile.ifBlank {
                        PortalStore.db.user(name)?.profile ?: PortalConfig.guestProfile
                    }
                    val radiusProfile = PortalStore.db.profile(profileName)
                    val minutes = if (r.sessionTimeoutMin > 0) r.sessionTimeoutMin else radiusProfile.uptimeMin
                    // سالب = جلسة RADIUS خارجية؛ ما تتقفلش لأن الدخول الضيوف متوقف.
                    finish(name, -2, radiusProfile.name, radiusProfile.quotaMb, minutes)
                    PortalStore.db.logEvent(ip, "دخول RADIUS ($profileName)")
                    RadiusClient.accounting(token, name, client.mac, ip, 1, 0, 0, 0)
                    return
                }
                if (!PortalConfig.radiusFallbackLocal) {
                    fail("سيرفر RADIUS غير متاح")
                    return
                }
            }

            val user = PortalStore.db.user(name)
            if (user == null) {
                if (tryVoucher()) return
                if (PortalConfig.allowGuest && password.isBlank()) {
                    grantGuest(client, name, token, dest)
                } else {
                    fail("اسم المستخدم غير موجود")
                }
                return
            }

            val profile = PortalStore.db.profile(user.profile)
            val quota = if (user.quotaMb > 0) user.quotaMb else profile.quotaMb
            val uptime = if (user.uptimeMin > 0) user.uptimeMin else profile.uptimeMin
            // إعادة دخول من نفس الجهاز/الـ IP لا تحسب ضمن حد الأجهزة المشتركة
            val ownSessions = PortalStore.db.active().filter { s ->
                (s.userId == user.id || s.username.equals(user.name, ignoreCase = true)) &&
                    (s.ip == ip || (client.mac.isNotBlank() && s.mac.equals(client.mac, ignoreCase = true)))
            }
            val reLogin = ownSessions.isNotEmpty()
            when {
                user.disabled -> {
                    fail(blockedUserMessage(user, quota, uptime), countFailure = false)
                    return
                }
                !Security.verifyPassword(user.password, password) -> {
                    if (tryVoucher()) return
                    fail("كلمة السر غلط"); return
                }
                user.mac.isNotBlank() && !user.mac.equals(client.mac, ignoreCase = true) -> {
                    fail("هذا الحساب مرتبط بجهاز آخر (MAC)"); return
                }
                user.address.isNotBlank() && user.address != ip -> {
                    fail("هذا الحساب مرتبط بعنوان IP آخر"); return
                }
                user.expired -> {
                    PortalStore.db.disableUserAuto(user.name)
                    fail("انتهت صلاحية الحساب — الحساب اتعطّل", countFailure = false)
                    return
                }
                quota > 0 && user.usedBytes >= quota * 1048576L -> {
                    PortalStore.db.disableUserAuto(user.name)
                    fail("انتهت الحصة ($quota MB) — الحساب اتعطّل", countFailure = false)
                    return
                }
                uptime > 0 && user.usedSeconds >= uptime * 60L -> {
                    PortalStore.db.disableUserAuto(user.name)
                    fail("انتهى الزمن المسموح ($uptime دقيقة) — الحساب اتعطّل", countFailure = false)
                    return
                }
                !reLogin && PortalStore.db.activeUserCount(user.name) >= profile.shared -> {
                    fail("عدد الأجهزة المسموحة لهذا الحساب اكتمل"); return
                }
                else -> {
                    ownSessions.filter { it.ip != ip }.forEach {
                        IptablesManager.revokeClient(it.ip, it.mac)
                        PortalStore.db.logout(it.ip)
                    }
                    PortalStore.db.logout(ip)
                    var expiry = user.expiresAt
                    if (profile.validityDays > 0 && expiry == 0L) {
                        expiry = System.currentTimeMillis() + profile.validityDays * 86_400_000L
                        PortalStore.db.setUserField(user.name, "expires_at", expiry)
                    }
                    finish(user.name, user.id, user.profile, quota, uptime)
                }
            }
        }

        private fun grantGuest(client: Client, name: String, token: String, dest: String) {
            val profile = PortalStore.db.profile(PortalConfig.guestProfile)
            PortalStore.db.clearFailedLogins(client.ip)
            val (up, down) = IptablesManager.counters()[client.ip] ?: (0L to 0L)
            IptablesManager.allowClient(client.ip, client.mac)
            PortalStore.db.login(
                client.ip, name, token, 0, profile.name, profile.quotaMb, profile.uptimeMin, up, down,
            )
            IptablesManager.applyRates()
            redirect(afterLogin(dest, token),
                cookie = "mh_token=$token; Path=/; Max-Age=86400; SameSite=Lax")
        }

        private fun doAdmin(form: Map<String, String>, uri: Uri, cookie: String) {
            val token = form["token"] ?: uri.getQueryParameter("token").orEmpty().ifBlank { cookieToken(cookie) }
            if (token != PortalConfig.adminToken) {
                respond(401, errorPage(401, "الوصول مرفوض", "رمز الأدمن غير صحيح، رجّع واكتبه تاني."))
                return
            }
            val db = PortalStore.db
            val action = form["action"].orEmpty()
            val ip = form["ip"].orEmpty()
            val back = "/admin?token=${enc(PortalConfig.adminToken)}"

            when (action) {
                "kick" -> db.get(ip)?.let {
                    IptablesManager.revokeClient(it.ip, it.mac)
                    db.logout(it.ip); db.logEvent(it.ip, "طرد من الأدمن")
                }
                "block" -> db.get(ip)?.let {
                    IptablesManager.denyClient(it.ip, it.mac)
                    db.setField(it.ip, "blocked", 1); db.setField(it.ip, "authed", 0)
                    db.logEvent(it.ip, "حظر من الأدمن")
                }
                "unblock" -> db.get(ip)?.let {
                    db.setField(it.ip, "blocked", 0); db.logEvent(it.ip, "فك حظر")
                }
                "quota" -> {
                    val mb = form["mb"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                    db.setField(ip, "quota_mb", mb); db.logEvent(ip, "حصة يدوية $mb MB")
                }
                "client_del" -> db.deleteClient(ip)?.let { IptablesManager.forgetClient(it.ip, it.mac) }
                "clients_clean" -> db.deleteDisconnected().forEach {
                    IptablesManager.forgetClient(it.ip, it.mac)
                }

                "user_add", "user_save" -> {
                    val old = form["old_name"].orEmpty().ifBlank { form["name"].orEmpty() }
                    val name = form["name"].orEmpty().trim()
                    if (name.isNotBlank()) {
                        val days = form["expire_days"]?.toLongOrNull()?.coerceAtLeast(0) ?: 0
                        val existing = db.user(old)
                        db.saveUser(
                            HotspotUser(
                                id = existing?.id ?: 0,
                                name = name,
                                password = if (form["no_password"] == "1") "" else form["password"].orEmpty(),
                                profile = form["profile"].orEmpty().ifBlank { "default" },
                                disabled = form["disabled"] == "1",
                                mac = form["mac"].orEmpty().trim(),
                                address = form["address"].orEmpty().trim(),
                                quotaMb = form["quota_mb"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                                uptimeMin = form["uptime_min"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                                expiresAt = if (days > 0) System.currentTimeMillis() + days * 86_400_000L else 0L,
                                comment = form["comment"].orEmpty(),
                                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                                lastLogin = existing?.lastLogin ?: 0,
                            ),
                            oldName = old,
                        )
                        if (form["no_password"] == "1") db.clearPassword(name)
                        db.logEvent(ip.ifBlank { "-" }, if (form["no_password"] == "1") "بدون كلمة سر: $name" else "حفظ المستخدم $name")
                    }
                }
                "user_del" -> {
                    val name = form["name"].orEmpty()
                    db.deleteUser(name)
                    db.logEvent(ip.ifBlank { "-" }, "حذف المستخدم $name")
                }
                "user_toggle" -> {
                    val u = db.user(form["name"].orEmpty())
                    if (u != null) db.setUserField(u.name, "disabled", if (u.disabled) 0 else 1)
                }
                "user_recharge" -> {
                    val name = form["name"].orEmpty()
                    if (name.isNotBlank()) {
                        db.rechargeUser(name)
                        db.logEvent(ip.ifBlank { "-" }, "شحن الحساب $name")
                    }
                }

                "profile_add", "profile_save" -> {
                    val name = form["name"].orEmpty().trim()
                    if (name.isNotBlank()) db.saveProfile(
                        UserProfile(
                            name = name,
                            downKbps = form["down"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            upKbps = form["up"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            shared = form["shared"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            quotaMb = form["quota"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            uptimeMin = form["uptime"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            idleMin = form["idle"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            validityDays = form["validity"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            comment = form["comment"].orEmpty(),
                        )
                    )
                }
                "profile_del" -> db.deleteProfile(form["name"].orEmpty())

                "garden_add" -> {
                    val v = form["value"].orEmpty().trim()
                    if (v.isNotBlank()) db.addGarden(
                        if (form["type"] == "domain") "domain" else "ip", v, form["comment"].orEmpty()
                    )
                    IptablesManager.syncPolicies()
                }
                "garden_del" -> {
                    db.deleteGarden(form["id"]?.toIntOrNull() ?: -1)
                    IptablesManager.syncPolicies()
                }
                "block_add" -> {
                    val v = form["value"].orEmpty().trim()
                    if (v.isNotBlank()) db.addBlocked(
                        if (form["type"] == "mac") "mac" else "ip", v, form["comment"].orEmpty()
                    )
                    IptablesManager.syncPolicies()
                }
                "block_del" -> {
                    db.deleteBlocked(form["id"]?.toIntOrNull() ?: -1)
                    IptablesManager.syncPolicies()
                }
                "dns_add" -> {
                    val v = form["value"].orEmpty().trim()
                    if (v.isNotBlank()) db.addDnsFilter(v, form["comment"].orEmpty())
                }
                "dns_del" -> db.deleteDnsFilter(form["id"]?.toIntOrNull() ?: -1)

                "voucher_generate" -> {
                    val count = form["count"]?.toIntOrNull()?.coerceIn(1, 100) ?: 1
                    val made = db.generateVouchers(
                        count = count, prefix = form["prefix"].orEmpty(),
                        profile = form["profile"].orEmpty().ifBlank { "default" },
                        quotaMb = form["quota_mb"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        uptimeMin = form["uptime_min"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        maxUses = form["max_uses"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                        validityDays = form["validity"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        comment = form["comment"].orEmpty(),
                    )
                    db.logEvent("-", "توليد ${made.size} كوبون")
                }
                "voucher_del" -> db.deleteVoucher(form["id"]?.toIntOrNull() ?: -1)
                "voucher_toggle" -> {
                    val id = form["id"]?.toIntOrNull() ?: -1
                    val v = db.vouchers().firstOrNull { it.id == id }
                    if (v != null) db.setVoucherField(id, "disabled", if (v.disabled) 0 else 1)
                }
                "voucher_recharge" -> {
                    val id = form["id"]?.toIntOrNull() ?: -1
                    if (id > 0) {
                        db.rechargeVoucher(id)
                        db.logEvent(ip.ifBlank { "-" }, "شحن كوبون #$id")
                    }
                }
                "unlock_ip" -> db.clearFailedLogins(form["unlock_ip"].orEmpty())

                "template_reset" -> {
                    val which = form["which"].orEmpty()
                    if (which == "all") {
                        PortalTemplates.reset(PortalTemplates.LOGIN)
                        PortalTemplates.reset(PortalTemplates.STATUS)
                    } else PortalTemplates.reset(which)
                    db.logEvent("-", "إعادة قالب ${if (which == "all") "كل الصفحات" else which} للافتراضي")
                }

                "config" -> {
                    PortalConfig.allowGuest = form["allow_guest"] == "1"
                    PortalConfig.enforceRates = form["enforce_rates"] == "1"
                    PortalConfig.gardenEnabled = form["garden_enabled"] == "1"
                    PortalConfig.dnsFiltering = form["dns_filtering"] == "1"
                    PortalConfig.clientIsolation = form["client_isolation"] == "1"
                    PortalConfig.maxLoginFails = form["max_login_fails"]?.toIntOrNull() ?: 5
                    PortalConfig.loginLockMinutes = form["login_lock_minutes"]?.toIntOrNull() ?: 10
                    PortalConfig.staleClientMinutes = form["stale_client_minutes"]?.toIntOrNull() ?: 30
                    PortalConfig.guestProfile = form["guest_profile"].orEmpty().ifBlank { "default" }
                    PortalConfig.radiusEnabled = form["radius_enabled"] == "1"
                    PortalConfig.radiusServer = form["radius_server"].orEmpty()
                    PortalConfig.radiusPort = form["radius_port"]?.toIntOrNull() ?: 1812
                    PortalConfig.radiusSecret = form["radius_secret"].orEmpty()
                    PortalConfig.radiusAccounting = form["radius_accounting"] == "1"
                    PortalConfig.radiusFallbackLocal = form["radius_fallback"] == "1"
                    IptablesManager.syncPolicies(); IptablesManager.applyRates()
                }
            }
            IptablesManager.applyRates()
            redirect(back)
        }

        // ── REST API ─────────────────────────────────────────────────────────

        private fun apiDispatch(method: String, path: String, uri: Uri, body: String, apiToken: String) {
            val supplied = apiToken.ifBlank { uri.getQueryParameter("token").orEmpty() }
            if (supplied != PortalConfig.adminToken) {
                respond(401, "{\"error\":\"unauthorized\"}", "application/json; charset=utf-8")
                return
            }
            val db = PortalStore.db
            val payload = try { JSONObject(body.ifBlank { "{}" }) } catch (_: Exception) { JSONObject() }

            fun userJson(u: HotspotUser) = JSONObject().apply {
                put("id", u.id); put("name", u.name); put("profile", u.profile)
                put("disabled", u.disabled); put("expired", u.expired)
                put("quota_mb", u.quotaMb); put("uptime_min", u.uptimeMin)
                put("expires_at", u.expiresAt); put("mac", u.mac); put("address", u.address)
                put("comment", u.comment); put("last_login", u.lastLogin)
                put("used_bytes", u.usedBytes); put("used_seconds", u.usedSeconds)
                put("auto_disabled", u.autoDisabled)
                put("no_password", u.password.isBlank())
            }
            fun profileJson(p: UserProfile) = JSONObject().apply {
                put("name", p.name); put("down_kbps", p.downKbps); put("up_kbps", p.upKbps)
                put("shared", p.shared); put("quota_mb", p.quotaMb); put("uptime_min", p.uptimeMin)
                put("idle_min", p.idleMin); put("validity_days", p.validityDays); put("comment", p.comment)
            }
            fun clientJson(c: Client) = JSONObject().apply {
                put("ip", c.ip); put("mac", c.mac); put("username", c.username)
                put("authed", c.authed); put("blocked", c.blocked); put("profile", c.profile)
                put("bytes_up", c.bytesUp); put("bytes_down", c.bytesDown)
                put("login_at", c.loginAt); put("quota_mb", c.quotaMb)
                put("user_id", c.userId) // >0 محلي، -1 كوبون، -2 RADIUS، 0 ضيف
            }
            fun json(o: JSONObject) = respond(200, o.toString(), "application/json; charset=utf-8")
            fun array(list: List<JSONObject>) = json(JSONObject().put("items", JSONArray(list)))
            fun ok(message: String) = json(JSONObject().put("ok", true).put("message", message))

            when (path) {
                "/api/status" -> json(JSONObject().apply {
                    put("version", 7); put("running", true)
                    put("gateway", PortalConfig.gatewayIp)
                    put("net_prefix", PortalConfig.netPrefix)
                    put("dhcp_enabled", PortalConfig.dhcpEnabled)
                    put("users", db.users().size); put("profiles", db.profiles().size)
                    put("clients", db.all().size); put("active", db.active().size)
                    put("dns_filters", db.dnsFilters().size); put("vouchers", db.vouchers().size)
                    put("client_isolation", PortalConfig.clientIsolation)
                    put("max_login_fails", PortalConfig.maxLoginFails)
                    put("stale_client_minutes", PortalConfig.staleClientMinutes)
                    put("login_template_custom", PortalTemplates.isCustom(PortalTemplates.LOGIN))
                    put("status_template_custom", PortalTemplates.isCustom(PortalTemplates.STATUS))
                })

                "/api/users" -> when (method) {
                    "GET" -> array(db.users().map(::userJson))
                    "POST", "PUT" -> {
                        if (payload.optString("action") == "recharge") {
                            val n = payload.optString("name").ifBlank { uri.getQueryParameter("name").orEmpty() }
                            if (n.isBlank()) { respond(400, "{\"error\":\"name required\"}", "application/json"); return }
                            db.rechargeUser(n)
                            ok("recharged:$n")
                            return
                        }
                        val old = payload.optString("old_name").ifBlank { payload.optString("name") }
                        val name = payload.optString("name").trim()
                        if (name.isBlank()) {
                            respond(400, "{\"error\":\"name required\"}", "application/json")
                            return
                        }
                        val existing = db.user(old)
                        db.saveUser(
                            HotspotUser(
                                id = existing?.id ?: 0, name = name,
                                password = payload.optString("password"),
                                profile = payload.optString("profile", "default"),
                                disabled = payload.optBoolean("disabled"),
                                mac = payload.optString("mac"), address = payload.optString("address"),
                                quotaMb = payload.optInt("quota_mb"), uptimeMin = payload.optInt("uptime_min"),
                                expiresAt = payload.optLong("expires_at"), comment = payload.optString("comment"),
                                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                                lastLogin = existing?.lastLogin ?: 0,
                            ), old
                        )
                        if (payload.optBoolean("no_password")) db.clearPassword(name)
                        ok("saved:$name")
                    }
                    "DELETE" -> {
                        val name = uri.getQueryParameter("name").orEmpty().ifBlank { payload.optString("name") }
                        db.deleteUser(name); db.active().filter { it.username == name }.forEach {
                            IptablesManager.revokeClient(it.ip, it.mac); db.logout(it.ip)
                        }
                        ok("deleted:$name")
                    }
                    else -> respond(405, "{\"error\":\"method\"}", "application/json")
                }

                "/api/profiles" -> when (method) {
                    "GET" -> array(db.profiles().map(::profileJson))
                    "POST", "PUT" -> {
                        val name = payload.optString("name").trim()
                        if (name.isBlank()) { respond(400, "{\"error\":\"name required\"}", "application/json"); return }
                        db.saveProfile(
                            UserProfile(
                                name = name, downKbps = payload.optInt("down_kbps"),
                                upKbps = payload.optInt("up_kbps"),
                                shared = payload.optInt("shared", 1).coerceAtLeast(1),
                                quotaMb = payload.optInt("quota_mb"), uptimeMin = payload.optInt("uptime_min"),
                                idleMin = payload.optInt("idle_min"), validityDays = payload.optInt("validity_days"),
                                comment = payload.optString("comment"),
                            )
                        )
                        IptablesManager.applyRates()
                        ok("saved:$name")
                    }
                    "DELETE" -> {
                        val name = uri.getQueryParameter("name").orEmpty().ifBlank { payload.optString("name") }
                        db.deleteProfile(name); IptablesManager.applyRates(); ok("deleted:$name")
                    }
                    else -> respond(405, "{\"error\":\"method\"}", "application/json")
                }

                "/api/clients" -> when (method) {
                    "GET" -> array(db.all().map(::clientJson))
                    "POST" -> {
                        val ip = payload.optString("ip")
                        val action = payload.optString("action")
                        if (action == "delete" || action == "clean_disconnected") {
                            val removed = if (action == "clean_disconnected") db.deleteDisconnected()
                            else db.deleteClient(ip)?.let { listOf(it) } ?: emptyList()
                            removed.forEach { IptablesManager.forgetClient(it.ip, it.mac) }
                            ok("removed ${removed.size}")
                            return
                        }
                        val c = db.get(ip)
                        if (c == null) { respond(404, "{\"error\":\"client not found\"}", "application/json"); return }
                        when (action) {
                            "kick" -> { IptablesManager.revokeClient(c.ip, c.mac); db.logout(c.ip) }
                            "block" -> {
                                IptablesManager.denyClient(c.ip, c.mac)
                                db.setField(c.ip, "blocked", 1); db.setField(c.ip, "authed", 0)
                            }
                            "unblock" -> { db.setField(c.ip, "blocked", 0); IptablesManager.revokeClient(c.ip, c.mac) }
                            "quota" -> db.setField(c.ip, "quota_mb", payload.optInt("quota_mb"))
                            else -> { respond(400, "{\"error\":\"action\"}", "application/json"); return }
                        }
                        db.logEvent(ip, "API: $action")
                        ok("done")
                    }
                    "DELETE" -> {
                        val ip = uri.getQueryParameter("ip").orEmpty()
                        val removed = if (ip.isNotBlank()) {
                            db.deleteClient(ip)?.let { listOf(it) } ?: emptyList()
                        } else db.deleteDisconnected()
                        removed.forEach { IptablesManager.forgetClient(it.ip, it.mac) }
                        ok("removed ${removed.size}")
                    }
                    else -> respond(405, "{\"error\":\"method\"}", "application/json")
                }

                "/api/dns-filters" -> when (method) {
                    "GET" -> array(db.dnsFilters().map {
                        JSONObject().put("id", it.id).put("value", it.value).put("comment", it.comment)
                    })
                    "POST" -> {
                        db.addDnsFilter(payload.optString("value"), payload.optString("comment"))
                        ok("added")
                    }
                    "DELETE" -> {
                        val id = uri.getQueryParameter("id")?.toIntOrNull() ?: payload.optInt("id")
                        db.deleteDnsFilter(id); ok("deleted")
                    }
                    else -> respond(405, "{\"error\":\"method\"}", "application/json")
                }

                "/api/vouchers" -> when (method) {
                    "GET" -> array(db.vouchers().map { v ->
                        JSONObject().apply {
                            put("id", v.id); put("code", v.code); put("profile", v.profile)
                            put("quota_mb", v.quotaMb); put("uptime_min", v.uptimeMin)
                            put("max_uses", v.maxUses); put("used", v.used)
                            put("expires_at", v.expiresAt); put("disabled", v.disabled)
                            put("comment", v.comment); put("created_at", v.createdAt)
                            put("used_bytes", v.usedBytes); put("used_seconds", v.usedSeconds)
                            put("auto_disabled", v.autoDisabled)
                            put("usable", v.usable)
                        }
                    })
                    "POST" -> {
                        if (payload.optString("action") == "recharge") {
                            val id = uri.getQueryParameter("id")?.toIntOrNull() ?: payload.optInt("id")
                            if (id <= 0) { respond(400, "{\"error\":\"id required\"}", "application/json"); return }
                            db.rechargeVoucher(id)
                            ok("recharged:$id")
                            return
                        }
                        val made = if (payload.has("count")) {
                            db.generateVouchers(
                                count = payload.optInt("count", 1),
                                prefix = payload.optString("prefix"),
                                profile = payload.optString("profile", "default"),
                                quotaMb = payload.optInt("quota_mb"), uptimeMin = payload.optInt("uptime_min"),
                                maxUses = payload.optInt("max_uses", 1),
                                validityDays = payload.optInt("validity_days"),
                                comment = payload.optString("comment"),
                            )
                        } else {
                            val v = Voucher(
                                code = payload.optString("code"), profile = payload.optString("profile", "default"),
                                quotaMb = payload.optInt("quota_mb"), uptimeMin = payload.optInt("uptime_min"),
                                maxUses = payload.optInt("max_uses", 1), expiresAt = payload.optLong("expires_at"),
                                disabled = payload.optBoolean("disabled"), comment = payload.optString("comment"),
                            )
                            if (db.saveVoucher(v)) listOf(v) else {
                                respond(400, "{\"error\":\"duplicate code\"}", "application/json")
                                return
                            }
                        }
                        json(JSONObject().put("ok", true).put("created", made.size)
                            .put("codes", JSONArray(made.map { it.code })))
                    }
                    "DELETE" -> {
                        val id = uri.getQueryParameter("id")?.toIntOrNull() ?: payload.optInt("id")
                        db.deleteVoucher(id); ok("deleted")
                    }
                    else -> respond(405, "{\"error\":\"method\"}", "application/json")
                }

                "/api/lockouts" -> when (method) {
                    "GET" -> array(db.all().mapNotNull { c ->
                        val (fails, until) = db.lockInfo(c.ip)
                        if (fails == 0 && until == 0L) null else JSONObject().apply {
                            put("ip", c.ip); put("fails", fails); put("locked_until", until)
                        }
                    })
                    "POST", "DELETE" -> {
                        val ip = uri.getQueryParameter("ip").orEmpty().ifBlank { payload.optString("ip") }
                        if (ip.isBlank()) {
                            respond(400, "{\"error\":\"ip required\"}", "application/json")
                            return
                        }
                        db.clearFailedLogins(ip); ok("unlocked:$ip")
                    }
                    else -> respond(405, "{\"error\":\"method\"}", "application/json")
                }

                "/api/events" -> array(db.events(100).map {
                    JSONObject().put("time", it.time).put("text", it.text)
                })

                "/api/backup" -> when (method) {
                    "GET" -> {
                        val f = BackupManager.export(PortalServer.context)
                        json(JSONObject().put("ok", true).put("file", f.absolutePath))
                    }
                    "POST" -> {
                        val msg = BackupManager.import(PortalServer.context)
                        ok(msg)
                    }
                    else -> respond(405, "{\"error\":\"method\"}", "application/json")
                }

                "/api/usage" -> when (method) {
                    "GET" -> {
                        val days = uri.getQueryParameter("days")?.toIntOrNull() ?: 7
                        array(db.usageDaily(days).map {
                            JSONObject().put("day", it.day).put("up", it.up).put("down", it.down)
                        })
                    }
                    else -> respond(405, "{\"error\":\"method\"}", "application/json")
                }

                "/api/templates" -> when (method) {
                    "GET" -> {
                        val download = uri.getQueryParameter("download").orEmpty()
                        if (download.isNotBlank()) {
                            val current = download.endsWith("-current")
                            val raw = download.removeSuffix("-current").removeSuffix("-default")
                            val key = PortalTemplates.normalize(raw)
                            val html = if (current) PortalTemplates.active(key) else PortalTemplates.default(key)
                            val file = if (key == PortalTemplates.STATUS) {
                                if (current) "minimikrotik-status.html" else "minimikrotik-status.default.html"
                            } else {
                                if (current) "minimikrotik-login.html" else "minimikrotik-login.default.html"
                            }
                            respond(200, html, "text/html; charset=utf-8",
                                contentDisposition = "attachment; filename=\"$file\"")
                        } else {
                            json(JSONObject().apply {
                                put("login_custom", PortalTemplates.isCustom(PortalTemplates.LOGIN))
                                put("status_custom", PortalTemplates.isCustom(PortalTemplates.STATUS))
                                put("login_html", PortalTemplates.active(PortalTemplates.LOGIN))
                                put("status_html", PortalTemplates.active(PortalTemplates.STATUS))
                            })
                        }
                    }
                    "POST", "PUT" -> {
                        val key = PortalTemplates.normalize(payload.optString("which"))
                        val reset = payload.optBoolean("reset") || payload.optString("action") == "reset"
                        if (reset) {
                            PortalTemplates.reset(key)
                        } else {
                            val html = payload.optString("html")
                            if (html.isBlank()) {
                                respond(400, "{\"error\":\"html required\"}", "application/json")
                                return
                            }
                            PortalTemplates.save(key, html)
                        }
                        ok(if (reset) "reset:$key" else "saved:$key")
                    }
                    "DELETE" -> {
                        val key = PortalTemplates.normalize(
                            uri.getQueryParameter("which").orEmpty().ifBlank { payload.optString("which") }
                        )
                        PortalTemplates.reset(key)
                        ok("reset:$key")
                    }
                    else -> respond(405, "{\"error\":\"method\"}", "application/json")
                }

                "/api/config" -> when (method) {
                    "GET" -> json(JSONObject(PortalConfig.snapshot()).apply {
                        put("admin_token", PortalConfig.adminToken)
                    })
                    "POST", "PUT" -> {
                        try {
                            val map = HashMap<String, Any>()
                            payload.keys().forEach { k -> map[k] = payload.get(k) }
                            // العنوان وDHCP بتاع Android hotspot: بنتجاهلهم لو جوا من API قديم.
                            listOf("gateway_ip", "net_prefix", "dhcp_enabled",
                                "dhcp_pool_start", "dhcp_pool_end").forEach { map.remove(it) }
                            val restartNetwork = (map.containsKey("http_port") &&
                                (map["http_port"] as? Number)?.toInt() != PortalConfig.httpPort) ||
                                (map.containsKey("dns_port") &&
                                    (map["dns_port"] as? Number)?.toInt() != PortalConfig.dnsPort)
                            PortalConfig.patch(map)
                            IptablesManager.syncPolicies(); IptablesManager.applyRates()
                            ok(if (restartNetwork) "config saved — أعد تشغيل الخدمة عشان المنافذ تسري" else "config saved")
                        } catch (e: Exception) {
                            respond(500,
                                JSONObject().put("error", e.message ?: "config failed").toString(),
                                "application/json; charset=utf-8")
                        }
                    }
                    else -> respond(405, "{\"error\":\"method\"}", "application/json")
                }

                else -> respond(404, "{\"error\":\"not found\"}", "application/json")
            }
        }

        private fun respond(
            status: Int,
            body: String,
            ctype: String = "text/html; charset=utf-8",
            location: String? = null,
            headOnly: Boolean = false,
            cookie: String? = null,
            contentDisposition: String? = null,
        ) {
            val bytes = if (headOnly) ByteArray(0) else body.toByteArray(Charsets.UTF_8)
            val out = DataOutputStream(socket.getOutputStream())
            out.writeBytes("HTTP/1.1 $status ${reason(status)}\r\n")
            if (location != null) out.writeBytes("Location: $location\r\n")
            if (cookie != null) out.writeBytes("Set-Cookie: $cookie\r\n")
            if (contentDisposition != null) out.writeBytes("Content-Disposition: $contentDisposition\r\n")
            out.writeBytes("Content-Type: $ctype\r\n")
            out.writeBytes("Content-Length: ${bytes.size}\r\n")
            out.writeBytes("Cache-Control: no-store\r\n")
            out.writeBytes("Connection: close\r\n\r\n")
            out.write(bytes)
            out.flush()
        }

        private fun redirect(location: String, cookie: String? = null) {
            respond(302, "", location = location, headOnly = true, cookie = cookie)
        }

        /**
         * فحوصات اكتشاف الإنترنت (NCSI على ويندوز / generate_204 على أندرويد).
         * المهم: لما العميل مش مسجّل دخول لازم نرجّع 302 للبوابة — ده بالظبط اللي بيطلّع
         * إشعار «سجّل الدخول للشبكة» في ويندوز بعد قفل/فتح الواي فاي أو إعادة الاتصال.
         * ولما يكون مسجّل دخول نرجّع إجابة نجاح عشان الإشعار ما يظهرش تاني.
         */
        private fun probeResponse(path: String, method: String, ip: String, dest: String) {
            val authed = PortalStore.db.get(ip)?.authed == true
            if (!authed) {
                redirect("/?dest=" + enc(dest.ifBlank { "/" }))
                return
            }
            val head = method == "HEAD"
            when (path) {
                "/generate_204" -> respond(204, "", headOnly = true)
                "/connecttest.txt" -> respond(200, "Microsoft Connect Test", "text/plain", headOnly = head)
                "/ncsi.txt" -> respond(200, "Microsoft NCSI", "text/plain", headOnly = head)
                else -> respond(200, "OK", "text/plain", headOnly = head)
            }
        }

        private fun reason(code: Int) = when (code) {
            200 -> "OK"; 204 -> "No Content"; 302 -> "Found"
            400 -> "Bad Request"; 401 -> "Unauthorized"
            403 -> "Forbidden"; 404 -> "Not Found"; 405 -> "Method Not Allowed"
            500 -> "Server Error"; else -> "Error"
        }
    }

    private val PROBES = setOf(
        "/connecttest.txt", "/generate_204", "/ncsi.txt", "/redirect", "/hotspot-detect.html"
    )

    private fun newToken(): String =
        ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private fun cookieToken(cookie: String): String =
        cookie.split(";").map { it.trim() }.firstOrNull { it.startsWith("mh_token=") }
            ?.substringAfter("=").orEmpty()

    private fun parseForm(body: String): Map<String, String> = buildMap {
        body.split("&").filter { it.isNotBlank() }.forEach { part ->
            val kv = part.split("=", limit = 2)
            val k = URLDecoder.decode(kv[0], "UTF-8")
            val v = URLDecoder.decode(kv.getOrNull(1).orEmpty(), "UTF-8")
            put(k, v)
        }
    }

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    /** وجهة آمنة داخل الموقع فقط — منع إعادة توجيه لمواقع خارجية. */
    private fun safeTarget(raw: String, host: String): String? {
        val value = raw.trim()
        if (value.isBlank() || value.startsWith("//")) return null
        val u = Uri.parse(value)
        if (!u.host.isNullOrBlank()) {
            val requestHost = host.substringBefore(":")
            if (requestHost.isBlank() || !u.host.equals(requestHost, ignoreCase = true)) return null
        }
        val path = u.path.orEmpty()
        if (!path.startsWith("/")) return null
        return if (u.query != null) "$path?${u.query}" else path
    }

    /** العنوان الأصلي اللي العميل كان بيطلبه قبل ما البوابة تعترضه. */
    private fun destinationOf(uri: Uri, referer: String, host: String): String {
        val keys = listOf("dest", "dst", "redirect", "redirect_uri", "next", "r", "url")
        val explicit = keys.firstNotNullOfOrNull { k ->
            uri.getQueryParameter(k)?.let { safeTarget(it, host) }
        }
        if (explicit != null) return explicit
        return safeTarget(referer, host) ?: "/"
    }

    /** بعد الدخول: نرجّع للصفحة المطلوبة، أو لصفحة المستخدم لو null. */
    private fun afterLogin(dest: String, token: String): String {
        val target = safeTarget(dest, "") ?: return "/me?token=$token"
        val path = Uri.parse(target).path.orEmpty()
        if (path == "/" || path == "/login" || path == "/logout" ||
            path == "/style.css" || path in PROBES
        ) return "/me?token=$token"
        if (path == "/me") return "/me"
        return target
    }

    private fun esc(value: String) = value
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&#39;")

    private fun mb(bytes: Long) = "%.2f".format(bytes / 1048576.0)

    private fun date(ms: Long): String = if (ms <= 0) "—" else
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ms))

    private fun profileOptions(selected: String): String = PortalStore.db.profiles().joinToString("") { p ->
        "<option value='${esc(p.name)}' ${if (p.name == selected) "selected" else ""}>${esc(p.name)}</option>"
    }

    private fun noPasswordNames(): List<String> =
        PortalStore.db.users().filter { it.password.isBlank() }.map { it.name } +
            PortalStore.db.vouchers().filter { it.usable }.map { it.code }

    private fun errorPage(code: Int, title: String, message: String) = """
<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>$code · ${esc(title)}</title><link rel="stylesheet" href="/style.css"></head>
<body><div class="shell"><section class="panel">
<div class="err"><b>$code</b> — ${esc(message)}</div>
<h2>${esc(title)}</h2>
<p class="muted">رجّع للصفحة الرئيسية أو راجع رمز الدخول.</p>
<p><a href="/">العودة للبوابة ←</a></p>
</section></div></body></html>
"""

    private fun loginPage(err: String = "", dest: String = "/") = buildString {
        val key = PortalTemplates.LOGIN
        val form = PortalTemplates.loginForm(dest, noPasswordNames())
        val hints = buildList {
            if (PortalConfig.allowGuest) {
                add("<b>ضيوف:</b> اكتب أي اسم وسيب كلمة السر فاضية، أو فعّل \"دخول بدون كلمة سر\".")
            }
            if (PortalConfig.maxLoginFails > 0) {
                add("بعد ${PortalConfig.maxLoginFails} محاولات غلط، العميل يتقفل ${PortalConfig.loginLockMinutes} دقيقة.")
            }
            if (PortalTemplates.isCustom(key)) {
                add("قالب مخصّص نشط — أصلّحه من الإعدادات أو اعمل reset للافتراضي.")
            }
        }.joinToString("<br>")

        val values = mapOf(
            "PAGE_TITLE" to esc(PortalConfig.portalTitle),
            "TITLE" to esc(PortalConfig.portalTitle),
            "WELCOME" to esc(PortalConfig.welcomeText),
            "ERROR_BOX" to PortalTemplates.errorBox(err),
            "LOGIN_FORM" to form,
            "GUEST_HINT" to if (PortalConfig.allowGuest)
                "مفيش حساب؟ اكتب اسمك واختار \"دخول بدون كلمة سر\"." else "كل الحسابات تحتاج اسم وكلمة سر.",
            "HINTS" to if (hints.isBlank()) "" else """<p class="hint">$hints</p>""",
            "FOOTER" to "Mini MikroTik Hotspot" + if (PortalTemplates.isCustom(key)) " · قالب معدّل" else "",
        )
        val rendered = PortalTemplates.render(key, values)
        val hasForm = PortalTemplates.hasToken(key, "LOGIN_FORM") ||
            PortalTemplates.active(key).contains("<form", ignoreCase = true)
        if (hasForm) {
            append(rendered)
        } else {
            val rescue = """<div style="max-width:460px;margin:0 auto 24px;padding:18px;border:1px solid #7d3542;border-radius:16px;background:#4a1f29">""" +
                """<p class="small">القالب الحالي ما فيهوش نموذج دخول — ضيف <code>{{LOGIN_FORM}}</code> أو استخدم الافتراضي.</p>""" +
                form + "</div>"
            val fixed = when {
                rendered.contains("</body>", ignoreCase = true) ->
                    rendered.replace("</body>", rescue + "</body>", ignoreCase = true)
                rendered.contains("</html>", ignoreCase = true) ->
                    rendered.replace("</html>", rescue + "</html>", ignoreCase = true)
                else -> rendered + rescue
            }
            append(fixed)
        }
    }

    private fun mePage(c: Client, token: String) = buildString {
        val key = PortalTemplates.STATUS
        val sessionUsed = (c.bytesUp + c.bytesDown) / 1048576.0
        val totalUsed = when {
            c.userId > 0 -> PortalStore.db.userById(c.userId)?.usedMb ?: sessionUsed
            c.userId == -1 -> c.username.removePrefix("كوبون:")
                .takeIf { it != c.username }?.let { PortalStore.db.voucher(it)?.usedMb } ?: sessionUsed
            else -> sessionUsed
        }
        val percent = if (c.quotaMb > 0) ((totalUsed / c.quotaMb) * 100).toInt().coerceIn(0, 100) else 0
        val quota = if (c.quotaMb > 0) "${c.quotaMb} MB" else "غير محدود"
        val remaining = if (c.quotaMb > 0)
            "${(c.quotaMb - totalUsed).toInt().coerceAtLeast(0)} MB" else "بدون حد"
        val profile = PortalStore.db.profile(c.profile)
        val speed = if (profile.downKbps > 0 || profile.upKbps > 0)
            "↓ ${profile.downKbps} kb/s · ↑ ${profile.upKbps} kb/s" else "غير محدودة"
        val gw = NetworkInfo.detect().gateway.ifBlank { "192.168.63.156" }
        val link = "http://$gw/me?token=$token"

        val values = mapOf(
            "PAGE_TITLE" to "حالتي — ${esc(PortalConfig.portalTitle)}",
            "TITLE" to esc(PortalConfig.portalTitle),
            "USERNAME" to esc(c.username),
            "IP" to esc(c.ip),
            "MAC" to esc(c.mac.ifBlank { "—" }),
            "PROFILE" to esc(c.profile),
            "USED_MB" to "%.2f".format(totalUsed),
            "SESSION_MB" to "%.2f".format(sessionUsed),
            "QUOTA" to esc(quota),
            "PERCENT" to percent.toString(),
            "REMAINING" to esc(remaining),
            "BAR" to PortalTemplates.meter(percent),
            "UP_MB" to "%.2f".format(c.bytesUp / 1048576.0),
            "DOWN_MB" to "%.2f".format(c.bytesDown / 1048576.0),
            "SPEED" to esc(speed),
            "GATEWAY" to esc(PortalConfig.gatewayIp),
            "PERMALINK" to esc(link),
            "LOGOUT_FORM" to PortalTemplates.logoutForm(c.token),
            "FOOTER" to "الجلسة مرتبطة بهذا الجهاز · Mini MikroTik" +
                if (PortalTemplates.isCustom(key)) " · قالب معدّل" else "",
        )
        append(PortalTemplates.render(key, values))
    }

    // ── أدوات لوحة الأدمن ───────────────────────────────────────────────────

    private fun hiddenField(name: String, value: String, extra: String = ""): String =
        "<input type='hidden' name='$name' value='${esc(value)}' $extra>"

    private fun inputField(
        name: String, placeholder: String, value: String = "",
        type: String = "text", extra: String = "",
    ): String = "<input name='$name' type='$type' value='${esc(value)}' placeholder='${esc(placeholder)}' $extra>"

    private fun checkHtml(name: String, label: String, checked: Boolean, extra: String = ""): String =
        "<label class='check'><input type='checkbox' name='$name' value='1' " +
            "${if (checked) "checked" else ""} $extra><span>$label</span></label>"

    private fun sectionHtml(id: String, title: String, subtitle: String, body: String): String = """
        <section class="panel" id="$id">
          <div class="sec-head"><div><h2>$title</h2><p>$subtitle</p></div></div>
          $body
        </section>
    """.trimIndent()

    private fun tableHtml(headers: List<String>, rows: String, empty: String): String = buildString {
        val cols = headers.size.coerceAtLeast(1)
        append("<div class='table-wrap'><table><thead><tr>")
        headers.forEach { append("<th>${esc(it)}</th>") }
        append("</tr></thead><tbody>")
        append(rows.ifBlank { "<tr><td class='empty' colspan='$cols'>$empty</td></tr>" })
        append("</tbody></table></div>")
    }

    private fun badge(text: String, kind: String = ""): String =
        "<span class='badge ${kind}'>${esc(text)}</span>"

    private fun userBadges(u: HotspotUser): String = buildList {
        add(if (u.disabled) badge(if (u.autoDisabled) "معطّل تلقائياً" else "معطّل", "off")
            else if (u.expired) badge("منتهي", "warn") else badge("فعّال"))
        if (u.password.isBlank()) add(badge("بدون كلمة سر", "warn"))
    }.joinToString(" ")

    private fun adminPage() = buildString {
        val db = PortalStore.db
        val t = enc(PortalConfig.adminToken)
        val tok = PortalConfig.adminToken
        val active = db.active()

        append("<!doctype html><html lang='ar' dir='rtl'><head><meta charset='utf-8'>")
        append("<meta name='viewport' content='width=device-width,initial-scale=1'>")
        append("<title>Mini MikroTik · لوحة التحكم</title><link rel='stylesheet' href='/style.css'></head><body>")
        append("<div class='shell'>")

        append("""
        <header class="topbar">
          <div class="brand"><span class="mark">⌁</span><span>MINI MIKROTIK
            <small>Hotspot · User Manager</small></span></div>
          <div class="pills">
            <span class="pill">جلسات <b>${active.size}</b></span>
            <span class="pill">مستخدمون <b>${db.users().size}</b></span>
            <span class="pill">بروفايلات <b>${db.profiles().size}</b></span>
            <span class="pill">كوبونات <b>${db.vouchers().size}</b></span>
          </div>
        </header>
        <nav>
          <a href="#active">الجلسات</a><a href="#users">المستخدمون</a><a href="#profiles">البروفايلات</a>
          <a href="#vouchers">الكوبونات</a><a href="#lists">قوائم الشبكة</a>
          <a href="#config">الإعدادات</a><a href="#templates">القوالب</a><a href="#log">السجل</a>
        </nav>
        """.trimIndent())

        // ── الجلسات النشطة
        val sessionRows = active.joinToString("") { c ->
            val used = (c.bytesUp + c.bytesDown) / 1048576.0
            val mins = if (c.loginAt > 0) (System.currentTimeMillis() - c.loginAt) / 60_000 else 0
            """
            <tr>
              <td><b>${esc(c.username)}</b><div class="small">${esc(c.profile)}</div></td>
              <td><code>${esc(c.ip)}</code></td><td class="small">${esc(c.mac.ifBlank { "—" })}</td>
              <td>%.2f MB</td><td>$mins د</td>
              <td><form method='post' action='/admin' class='row-form' style='margin:0'>
                ${hiddenField("token", tok)}${hiddenField("ip", c.ip)}
                <button class='small danger' name='action' value='kick'>طرد</button>
                <button class='small' name='action' value='block'>حظر</button>
                <input name='mb' type='number' value='${c.quotaMb}' style='width:78px' title='الحصة MB'>
                <button class='small' name='action' value='quota'>حصة</button>
                <button class='small danger' name='action' value='client_del'>حذف</button>
              </form></td>
            </tr>
            """.format(used).trimIndent()
        }
        append(sectionHtml(
            "active", "الجلسات النشطة", "طرد أو حظر أي عميل وتعديل حصته أثناء التشغيل.",
            tableHtml(listOf("المستخدم", "IP", "MAC", "استهلاك", "مدة", "إجراء"), sessionRows, "لا توجد جلسات متصلة الآن"),
        ))
        append("""
          <form method='post' action='/admin' style='margin:-6px 0 18px'>
            ${hiddenField("token", tok)}${hiddenField("action", "clients_clean")}
            <button class='small danger'>حذف العملاء غير المتصلين (${db.all().count { !it.authed && !it.blocked }})</button>
          </form>
        """.trimIndent())

        // ── المستخدمون
        val addUser = """
        <details><summary>إضافة مستخدم جديد</summary>
          <form method='post' action='/admin'>
            ${hiddenField("token", tok)}${hiddenField("action", "user_add")}
            <div class="grid">
              ${inputField("name", "اسم المستخدم", extra = "required")}
              ${inputField("profile", "البروفايل", "default")}
              ${inputField("quota_mb", "الحصة MB", type = "number")}
              ${inputField("uptime_min", "الزمن التراكمي د", type = "number")}
              ${inputField("expire_days", "ينتهي بعد أيام", type = "number")}
              ${inputField("mac", "MAC مرتبط (اختياري)")}
              ${inputField("address", "IP مرتبط (اختياري)")}
            </div>
            ${inputField("comment", "ملاحظة")}
            ${checkHtml("no_password", "بدون كلمة سر (تُخفى خانة السر في البوابة)", false, "data-nopass='pw-new'")}
            <div id="pw-new" class="field">${inputField("password", "كلمة السر", type = "password")}</div>
            <button class="primary" type="submit">إضافة مستخدم</button>
          </form>
        </details>
        """
        val userRows = db.users().joinToString("") { u ->
            """
            <tr>
              <td><b>${esc(u.name)}</b><div class="small">${esc(u.comment)}</div></td>
              <td>${esc(u.profile)}</td><td>${userBadges(u)}</td>
              <td>${if (u.quotaMb > 0) "${u.quotaMb} MB" else "—"}</td>
              <td class="small">${"%.1f MB · %d د".format(u.usedMb, u.usedMinutes)}</td>
              <td class="small">${date(u.expiresAt)}</td><td class="small">${date(u.lastLogin)}</td>
              <td>
                <form method='post' action='/admin' class='row-form' style='margin:0'>
                  ${hiddenField("token", tok)}${hiddenField("name", u.name)}
                  <button class='small' name='action' value='user_toggle'>${if (u.disabled) "تفعيل" else "تعطيل"}</button>
                  <button class='small' name='action' value='user_recharge'>شحن</button>
                  <button class='small danger' name='action' value='user_del'>حذف</button>
                </form>
                <details><summary>تعديل ${esc(u.name)}</summary>
                  <form method='post' action='/admin'>
                    ${hiddenField("token", tok)}${hiddenField("action", "user_save")}${hiddenField("old_name", u.name)}
                    <div class="grid">
                      ${inputField("name", "الاسم", u.name, extra = "required")}
                      ${inputField("profile", "البروفايل", u.profile)}
                      ${inputField("quota_mb", "الحصة MB", u.quotaMb.toString(), "number")}
                      ${inputField("uptime_min", "الزمن التراكمي د", u.uptimeMin.toString(), "number")}
                      ${inputField("expire_days", "أيام من الآن (0 = بدون)", type = "number")}
                      ${inputField("mac", "MAC", u.mac)}
                      ${inputField("address", "IP", u.address)}
                    </div>
                    ${inputField("comment", "ملاحظة", u.comment)}
                    ${checkHtml("disabled", "معطّل", u.disabled)}
                    ${checkHtml("no_password", "بدون كلمة سر", u.password.isBlank(), "data-nopass='pw-u-${u.id}'")}
                    <div id="pw-u-${u.id}" class="field" ${if (u.password.isBlank()) "hidden" else ""}>
                      ${inputField("password", "كلمة سر جديدة (فاضية = احتفظ بالحالية)", type = "password")}
                    </div>
                    <button class="primary small" type="submit">حفظ التعديلات</button>
                  </form>
                </details>
              </td>
            </tr>
            """.trimIndent()
        }
        append(sectionHtml(
            "users", "المستخدمون", "حسابات محلية بكلمة سر PBKDF2، أو بحساب باسم فقط.",
            addUser + tableHtml(
                listOf("الاسم", "بروفايل", "الحالة", "حصة", "استهلاك تراكمي", "ينتهي", "آخر دخول", "إجراء"),
                userRows, "لا يوجد مستخدمون — أضف أول حساب.",
            ),
        ))

        // ── البروفايلات
        val addProfile = """
        <details><summary>إضافة بروفايل</summary>
          <form method='post' action='/admin'>
            ${hiddenField("token", tok)}${hiddenField("action", "profile_add")}
            <div class="grid">
              ${inputField("name", "الاسم", extra = "required")}
              ${inputField("down", "تنزيل kb/s", type = "number")}
              ${inputField("up", "رفع kb/s", type = "number")}
              ${inputField("shared", "أجهزة مشتركة", "1", "number")}
              ${inputField("quota", "حصة MB", type = "number")}
              ${inputField("uptime", "الزمن التراكمي د", type = "number")}
              ${inputField("idle", "خمول د", type = "number")}
              ${inputField("validity", "صلاحية أيام", type = "number")}
            </div>
            ${inputField("comment", "ملاحظة")}
            <button class="primary" type="submit">إضافة بروفايل</button>
          </form>
        </details>
        """
        val profileRows = db.profiles().joinToString("") { p ->
            """
            <tr>
              <td><b>${esc(p.name)}</b><div class="small">${esc(p.comment)}</div></td>
              <td>↓ ${p.downKbps} · ↑ ${p.upKbps}</td><td>${p.shared}</td>
              <td>${if (p.quotaMb > 0) "${p.quotaMb} MB" else "—"}</td>
              <td>${p.uptimeMin}/${p.idleMin} د</td>
              <td>${if (p.validityDays > 0) "${p.validityDays} يوم" else "—"}</td>
              <td>
                ${if (p.name != "default") """
                  <form method='post' action='/admin' style='display:inline'>
                    ${hiddenField("token", tok)}${hiddenField("name", p.name)}${hiddenField("action", "profile_del")}
                    <button class='small danger' type='submit'>حذف</button>
                  </form>""" else ""}
                <details><summary>تعديل</summary>
                  <form method='post' action='/admin'>
                    ${hiddenField("token", tok)}${hiddenField("action", "profile_save")}${hiddenField("name", p.name)}
                    <div class="grid">
                      ${inputField("down", "تنزيل", p.downKbps.toString(), "number")}
                      ${inputField("up", "رفع", p.upKbps.toString(), "number")}
                      ${inputField("shared", "مشترك", p.shared.toString(), "number")}
                      ${inputField("quota", "حصة", p.quotaMb.toString(), "number")}
                      ${inputField("uptime", "زمن", p.uptimeMin.toString(), "number")}
                      ${inputField("idle", "خمول", p.idleMin.toString(), "number")}
                      ${inputField("validity", "صلاحية", p.validityDays.toString(), "number")}
                    </div>
                    ${inputField("comment", "ملاحظة", p.comment)}
                    <button class="primary small" type="submit">حفظ</button>
                  </form>
                </details>
              </td>
            </tr>
            """.trimIndent()
        }
        append(sectionHtml(
            "profiles", "البروفايلات", "السرعة والحصة وعدد الأجهزة ومدة الصلاحية لكل مجموعة.",
            addProfile + tableHtml(
                listOf("الاسم", "السرعة", "مشترك", "حصة", "زمن/خمول", "صلاحية", "إجراء"),
                profileRows, "لا توجد بروفايلات",
            ),
        ))

        // ── الكوبونات
        val addVoucher = """
        <details><summary>توليد كوبونات</summary>
          <form method='post' action='/admin'>
            ${hiddenField("token", tok)}${hiddenField("action", "voucher_generate")}
            <div class="grid">
              ${inputField("prefix", "بادئة (مثال VIP)")}
              ${inputField("count", "العدد", "1", "number")}
              ${inputField("profile", "البروفايل", "default")}
              ${inputField("quota_mb", "حصة MB", type = "number")}
              ${inputField("uptime_min", "الزمن التراكمي د", type = "number")}
              ${inputField("max_uses", "أقصى استخدام", "1", "number")}
              ${inputField("validity", "صلاحية أيام", type = "number")}
            </div>
            ${inputField("comment", "ملاحظة")}
            <button class="primary" type="submit">توليد</button>
          </form>
        </details>
        <p class="small">اكتب الكود في خانة اسم المستخدم أو كلمة السر — خانة السر تُخفى تلقائياً للكوبونات الصالحة.</p>
        """
        val voucherRows = db.vouchers().joinToString("") { v ->
            val state = if (v.disabled) badge(if (v.autoDisabled) "معطّل تلقائياً" else "معطّل", "off")
            else if (v.expired) badge("منتهي", "warn")
            else if (v.usable) badge("صالح") else badge("مستهلك", "warn")
            """
            <tr>
              <td><code>${esc(v.code)}</code><div class="small">${esc(v.comment)}</div></td>
              <td>${esc(v.profile)}</td><td>${v.used}/${v.maxUses}</td>
              <td class="small">${"%.1f MB · %d د".format(v.usedMb, v.usedMinutes)}</td>
              <td class="small">${date(v.expiresAt)}</td><td>$state</td>
              <td><form method='post' action='/admin' class='row-form' style='margin:0'>
                ${hiddenField("token", tok)}${hiddenField("id", v.id.toString())}
                <button class='small' name='action' value='voucher_toggle'>${if (v.disabled) "تفعيل" else "تعطيل"}</button>
                <button class='small' name='action' value='voucher_recharge'>شحن</button>
                <button class='small danger' name='action' value='voucher_del'>حذف</button>
              </form></td>
            </tr>
            """.trimIndent()
        }
        append(sectionHtml(
            "vouchers", "كوبونات الدخول", "دخول مؤقت بكود بدون إنشاء حساب.",
            addVoucher + tableHtml(
                listOf("الكود", "بروفايل", "استخدام", "استهلاك تراكمي", "ينتهي", "الحالة", "إجراء"),
                voucherRows, "لا يوجد كوبونات",
            ),
        ))

        // ── قوائم الشبكة
        val gardenRows = db.garden().joinToString("") { g ->
            """
            <tr><td>${esc(g.type)}</td><td><code>${esc(g.value)}</code></td><td>${esc(g.comment)}</td>
            <td><form method='post' action='/admin' style='margin:0'>
              ${hiddenField("token", tok)}${hiddenField("action", "garden_del")}${hiddenField("id", g.id.toString())}
              <button class='small danger'>حذف</button></form></td></tr>
            """.trimIndent()
        }
        val blockRows = db.blocked().joinToString("") { b ->
            """
            <tr><td>${esc(b.type)}</td><td><code>${esc(b.value)}</code></td><td>${esc(b.comment)}</td>
            <td><form method='post' action='/admin' style='margin:0'>
              ${hiddenField("token", tok)}${hiddenField("action", "block_del")}${hiddenField("id", b.id.toString())}
              <button class='small danger'>حذف</button></form></td></tr>
            """.trimIndent()
        }
        val dnsRows = db.dnsFilters().joinToString("") { d ->
            """
            <tr><td><code>${esc(d.value)}</code></td><td>${esc(d.comment)}</td>
            <td><form method='post' action='/admin' style='margin:0'>
              ${hiddenField("token", tok)}${hiddenField("action", "dns_del")}${hiddenField("id", d.id.toString())}
              <button class='small danger'>حذف</button></form></td></tr>
            """.trimIndent()
        }
        val lists = buildString {
            append("<h3>Walled Garden</h3>")
            append("<form method='post' action='/admin' class='row-form'>")
            append(hiddenField("token", tok)).append(hiddenField("action", "garden_add"))
            append("<select name='type'><option value='ip'>IP / CIDR</option><option value='domain'>نطاق</option></select>")
            append(inputField("value", "1.2.3.0/24 أو example.com"))
            append(inputField("comment", "ملاحظة"))
            append("<button type='submit'>إضافة</button></form>")
            append(tableHtml(listOf("النوع", "القيمة", "ملاحظة", "حذف"), gardenRows, "فاضي"))

            append("<h3>قائمة الحظر</h3>")
            append("<form method='post' action='/admin' class='row-form'>")
            append(hiddenField("token", tok)).append(hiddenField("action", "block_add"))
            append("<select name='type'><option value='ip'>IP</option><option value='mac'>MAC</option></select>")
            append(inputField("value", "القيمة")).append(inputField("comment", "ملاحظة"))
            append("<button type='submit'>إضافة</button></form>")
            append(tableHtml(listOf("النوع", "القيمة", "ملاحظة", "حذف"), blockRows, "فاضي"))

            append("<h3>فلترة DNS</h3>")
            append("<p class='small'>حظر الدومينات والنطاقات الفرعية — مثال: facebook.com أو *.ads.example.com</p>")
            append("<form method='post' action='/admin' class='row-form'>")
            append(hiddenField("token", tok)).append(hiddenField("action", "dns_add"))
            append(inputField("value", "example.com", extra = "required"))
            append(inputField("comment", "ملاحظة"))
            append("<button type='submit'>إضافة</button></form>")
            append(tableHtml(listOf("الدومين", "ملاحظة", "حذف"), dnsRows, "فاضي"))
        }
        append(sectionHtml("lists", "قوائم الشبكة", "استثناءات قبل الدخول، حظر أجهزة، ودومينات محجوبة.", lists))

        // ── الإعدادات + RADIUS في نموذج واحد
        val locked = db.all().mapNotNull { c ->
            val (fails, _) = db.lockInfo(c.ip)
            if (fails > 0) c.ip to fails else null
        }
        val lockButtons = if (locked.isEmpty()) "<p class='small'>لا يوجد عملاء مقفولين.</p>" else
            locked.joinToString("") { (ip, fails) ->
                "<form method='post' action='/admin' style='display:inline;margin:2px'>" +
                    hiddenField("token", tok) + hiddenField("action", "unlock_ip") +
                    hiddenField("unlock_ip", ip) +
                    "<button class='small'>فك قفل $ip ($fails)</button></form>"
            }
        val settings = buildString {
            append("<form method='post' action='/admin'>")
            append(hiddenField("token", tok)).append(hiddenField("action", "config"))
            append("<h3>عنوان الشبكة</h3>")
            append("<p class='small'>البوابة الحالية: <b>${PortalConfig.gatewayIp}/${PortalConfig.netPrefix}</b>. " +
                "العنوان وتوزيع DHCP بيقوم بيهما Android hotspot، فمش قابلين للتعديل من هنا.</p>")
            append("<h3>البوابة</h3><div>")
            append(checkHtml("allow_guest", "دخول الضيوف", PortalConfig.allowGuest))
            append(checkHtml("enforce_rates", "تطبيق حدود السرعة", PortalConfig.enforceRates))
            append(checkHtml("garden_enabled", "تفعيل Walled Garden", PortalConfig.gardenEnabled))
            append(checkHtml("dns_filtering", "تفعيل فلترة DNS", PortalConfig.dnsFiltering))
            append(checkHtml("client_isolation", "عزل العملاء عن بعضهم", PortalConfig.clientIsolation))
            append("</div><div class='grid'>")
            append(inputField("max_login_fails", "محاولات فاشلة قبل القفل (0 = بدون)", PortalConfig.maxLoginFails.toString(), "number"))
            append(inputField("login_lock_minutes", "مدة القفل دقائق", PortalConfig.loginLockMinutes.toString(), "number"))
            append(inputField("stale_client_minutes", "حذف العميل الخارج بعد دقائق (0 = لا)", PortalConfig.staleClientMinutes.toString(), "number"))
            append("<select name='guest_profile'>${profileOptions(PortalConfig.guestProfile)}</select>")
            append("</div>")
            append("<h3>RADIUS</h3>")
            append(checkHtml("radius_enabled", "استخدام RADIUS", PortalConfig.radiusEnabled))
            append(checkHtml("radius_accounting", "محاسبة Start/Interim/Stop", PortalConfig.radiusAccounting))
            append(checkHtml("radius_fallback", "الرجوع للمستخدمين المحليين لو السيرفر مش متاح", PortalConfig.radiusFallbackLocal))
            append("<div class='grid'>")
            append(inputField("radius_server", "IP السيرفر", PortalConfig.radiusServer))
            append(inputField("radius_port", "المنفذ", PortalConfig.radiusPort.toString(), "number"))
            append(inputField("radius_secret", "Shared Secret", PortalConfig.radiusSecret, "password"))
            append("</div>")
            append("<button class='primary' type='submit'>حفظ الإعدادات</button></form>")
            append("<h3>عملاء مقفولين</h3>$lockButtons")
        }
        append(sectionHtml("config", "إعدادات Hotspot و RADIUS", "كل الإعدادات في نموذج واحد — التغيير يُطبّق فوراً.", settings))

        // ── القوالب
        fun templateCard(which: String, title: String, description: String): String {
            val custom = PortalTemplates.isCustom(which)
            val suffix = if (which == PortalTemplates.STATUS) "status" else "login"
            return """
            <div class="template-card">
              <h3>$title ${if (custom) badge("معدّل", "warn") else badge("افتراضي")}</h3>
              <p>$description</p>
              <div class="row-form">
                <a class="linkbtn" href="/api/templates?download=$suffix&token=$t">تنزيل الافتراضي</a>
                <a class="linkbtn" href="/api/templates?download=$suffix-current&token=$t">تنزيل الحالي</a>
                <form method='post' action='/admin' style='margin:0'>
                  ${hiddenField("token", tok)}${hiddenField("action", "template_reset")}${hiddenField("which", which)}
                  <button class='small danger' type='submit'>إعادة للافتراضي</button>
                </form>
              </div>
            </div>
            """.trimIndent()
        }
        append(sectionHtml(
            "templates", "قوالب صفحات HTML", "عدّل القالب من التطبيق أو ارفعه عبر /api/templates، واستخدم الرموز الجاهزة للحفاظ على النماذج.",
            "<div class='template-grid'>" +
                templateCard(PortalTemplates.LOGIN, "صفحة الدخول", "الرموز: {{TITLE}} {{WELCOME}} {{ERROR_BOX}} {{LOGIN_FORM}} {{HINTS}}") +
                templateCard(PortalTemplates.STATUS, "صفحة الحالة", "الرموز: {{USERNAME}} {{USED_MB}} {{QUOTA}} {{BAR}} {{LOGOUT_FORM}}") +
                "</div>",
        ))

        // ── السجل
        val eventRows = db.events().joinToString("") {
            "<tr><td class='small'>${esc(it.time)}</td><td>${esc(it.text)}</td></tr>"
        }
        append(sectionHtml(
            "log", "سجل الأحداث", "آخر عمليات الدخول والطرد والإدارة.",
            tableHtml(listOf("الوقت", "الحدث"), eventRows, "السجل فاضي") +
                "<p class='small'>رمز الأدمن: <code>${esc(PortalConfig.adminToken)}</code></p>",
        ))

        append("<p class='foot'>Mini MikroTik Hotspot · الإصدار 0.3</p>")
        append("<script>")
        append("""
        document.querySelectorAll('[data-nopass]').forEach(function (box) {
          var target = document.getElementById(box.getAttribute('data-nopass'));
          function sync() {
            if (!target) { return; }
            target.hidden = box.checked;
            target.style.display = box.checked ? 'none' : '';
            var input = target.querySelector('input');
            if (input) { input.disabled = box.checked; if (box.checked) { input.value = ''; } }
          }
          box.addEventListener('change', sync);
          sync();
        });
        """.trimIndent())
        append("</script>")
        append("</div></body></html>")
    }
}
