package com.minimikrotik.portal

import android.content.Context
import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONArray

/**
 * قوالب صفحات البوابة. القالب المعدّل يُحفظ في SharedPreferences عبر PortalConfig،
 * والنسخة الافتراضية مدمجة هنا ومتاحة للتنزيل من التطبيق أو من /api/templates.
 */
object PortalTemplates {
    const val LOGIN = "login"
    const val STATUS = "status"

    private val TOKEN = Regex("\\{\\{\\s*([A-Z0-9_]+)\\s*\\}\\}")

    fun normalize(which: String): String = if (which == STATUS) STATUS else LOGIN

    fun default(which: String): String = when (normalize(which)) {
        STATUS -> DEFAULT_STATUS
        else -> DEFAULT_LOGIN
    }

    fun active(which: String): String {
        val custom = when (normalize(which)) {
            STATUS -> PortalConfig.statusTemplate
            else -> PortalConfig.loginTemplate
        }
        return custom.ifBlank { default(which) }
    }

    fun isCustom(which: String): Boolean = active(which) != default(which)

    fun save(which: String, html: String) {
        val value = html.trim().ifBlank { return }
        when (normalize(which)) {
            STATUS -> PortalConfig.statusTemplate = value
            else -> PortalConfig.loginTemplate = value
        }
    }

    fun reset(which: String) {
        when (normalize(which)) {
            STATUS -> PortalConfig.statusTemplate = ""
            else -> PortalConfig.loginTemplate = ""
        }
    }

    fun hasToken(which: String, token: String): Boolean =
        active(which).contains("{{$token}}")

    fun render(which: String, values: Map<String, String>): String =
        TOKEN.replace(active(which)) { m -> values[m.groupValues[1]] ?: "" }

    /** تنزيل النسخة الافتراضية إلى مجلد Downloads عشان تُعدّل وتُرفع تاني. */
    fun exportDefault(context: Context, which: String): String {
        val key = normalize(which)
        val name = if (key == STATUS) "minimikrotik-status.default.html"
        else "minimikrotik-login.default.html"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/html")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("تعذّر إنشاء ملف في Downloads")
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(default(key).toByteArray(Charsets.UTF_8))
        } ?: error("تعذّر فتح ملف Downloads للكتابة")
        return "Downloads/$name"
    }

    // ── أدوات بناء القيم ──────────────────────────────────────────────────────

    fun html(value: String): String = value
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&#39;")

    fun errorBox(message: String): String = if (message.isBlank()) "" else
        """<div class="alert" role="alert"><span>!</span><p>${html(message)}</p></div>"""

    /**
     * نموذج الدخول كامل، ويتضمن JavaScript يخفي خانة كلمة السر تلقائياً:
     * - لو المستخدم/الكوبون في قائمة "بدون كلمة سر".
     * - أو لو المستخدم اختار "دخول بدون كلمة سر".
     */
    fun loginForm(dest: String, noPasswordNames: List<String>): String {
        val names = JSONArray(noPasswordNames.map { it.lowercase() }).toString()
        return """
        <form id="loginForm" method="post" action="/login" autocomplete="on">
          <input type="hidden" name="dest" value="${html(dest)}">
          <label class="field">
            <span>اسم المستخدم أو كود الكوبون</span>
            <input id="portalUser" name="username" type="text" inputmode="text"
                   placeholder="مثال: room101 أو VIP42" autocomplete="username" autofocus required>
          </label>
          <div class="field" id="passwordRow">
            <span>كلمة السر</span>
            <input id="portalPass" name="password" type="password"
                   placeholder="اتركها فاضية لو مش ليك كلمة سر" autocomplete="current-password">
          </div>
          <label class="checkline">
            <input id="noPasswordToggle" type="checkbox" onchange="mhSyncPassword()">
            <span>دخول بدون كلمة سر</span>
          </label>
          <button class="primary" type="submit">دخول <span aria-hidden="true">←</span></button>
        </form>
        <script id="mhNoPass" type="application/json">$names</script>
        <script>
        (function () {
          var list = [];
          try { list = JSON.parse(document.getElementById('mhNoPass').textContent || '[]'); } catch (e) { list = []; }
          var user = document.getElementById('portalUser');
          var pass = document.getElementById('portalPass');
          var row = document.getElementById('passwordRow');
          var toggle = document.getElementById('noPasswordToggle');
          var manual = false;
          function sync() {
            var name = (user && user.value || '').trim().toLowerCase();
            var automatic = list.indexOf(name) !== -1;
            var hide = manual || automatic;
            if (toggle) { toggle.checked = hide; toggle.disabled = automatic; }
            if (row) { row.hidden = hide; row.style.display = hide ? 'none' : ''; }
            if (pass) {
              pass.disabled = hide;
              pass.required = false;
              if (hide) { pass.value = ''; }
            }
          }
          if (user) { user.addEventListener('input', sync); user.addEventListener('change', sync); }
          if (toggle) { toggle.addEventListener('change', function () { manual = toggle.checked; sync(); }); }
          sync();
        })();
        </script>
        """.trimIndent()
    }

    fun meter(percent: Int): String {
        val p = percent.coerceIn(0, 100)
        return """<div class="meter" role="progressbar" aria-valuenow="$p" aria-valuemin="0" aria-valuemax="100"><i style="width:$p%"></i></div>"""
    }

    fun logoutForm(token: String): String = """
        <form method="post" action="/logout" class="logout">
          <input type="hidden" name="token" value="${html(token)}">
          <button class="ghost" type="submit">تسجيل الخروج وإغلاق الجلسة</button>
        </form>
    """.trimIndent()

    // ── القوالب الافتراضية ───────────────────────────────────────────────────

    private const val DEFAULT_LOGIN = """
<!doctype html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="theme-color" content="#0b1220">
<title>{{PAGE_TITLE}}</title>
<style>
:root{color-scheme:dark;--bg:#0b1220;--panel:#121d31;--line:#263651;--text:#e8eefc;--muted:#93a4bf;--accent:#48d6c2;--accent2:#6aa7ff;--danger:#ff8a8a}
*{box-sizing:border-box}
body{margin:0;min-height:100vh;background:radial-gradient(circle at 85% 0%,#183557 0,transparent 42%),radial-gradient(circle at 0% 90%,#123b39 0,transparent 38%),var(--bg);color:var(--text);font-family:system-ui,"Segoe UI",Tahoma,sans-serif;display:grid;place-items:center;padding:22px}
.shell{width:min(460px,100%);animation:rise .4s ease-out}
@keyframes rise{from{opacity:0;transform:translateY(14px)}to{opacity:1;transform:none}}
.brand{display:flex;align-items:center;gap:11px;margin-bottom:22px;color:var(--accent);font-size:13px;font-weight:700;letter-spacing:.2px}
.brand .mark{width:38px;height:38px;border-radius:13px;background:linear-gradient(135deg,var(--accent),var(--accent2));display:grid;place-items:center;color:#04121c;font-size:20px;box-shadow:0 10px 26px #48d6c233}
h1{margin:0 0 10px;font-size:clamp(24px,6vw,31px);line-height:1.35;letter-spacing:-.4px}
.lead{margin:0;color:var(--muted);font-size:14px;line-height:1.8}
.panel{margin-top:20px;background:linear-gradient(180deg,#16243b,#111b2d);border:1px solid var(--line);border-radius:22px;padding:22px;box-shadow:0 24px 60px #0006}
.alert{display:flex;gap:10px;align-items:flex-start;margin:16px 0 0;padding:13px 15px;border-radius:14px;background:#4a1f29;border:1px solid #7d3542;color:#ffd9de;font-size:13px;line-height:1.7}
.alert span{flex:0 0 22px;height:22px;border-radius:50%;display:grid;place-items:center;background:#ff8a8a;color:#3b0d14;font-weight:900}
.alert p{margin:0}
.field{display:block;margin-bottom:15px}
.field>span{display:block;margin-bottom:7px;font-size:12px;color:var(--muted);font-weight:600}
input[type=text],input[type=password]{width:100%;padding:13px 14px;border-radius:13px;border:1px solid var(--line);background:#0b1525;color:var(--text);font:inherit;font-size:14px;outline:none;transition:.18s}
input:focus{border-color:var(--accent);box-shadow:0 0 0 3px #48d6c222}
.checkline{display:flex;align-items:center;gap:8px;margin:-3px 0 17px;font-size:12px;color:var(--muted);cursor:pointer}
.checkline input{accent-color:var(--accent);width:16px;height:16px}
button{font:inherit;cursor:pointer;border:0;border-radius:13px;padding:13px 16px;font-weight:800;width:100%;transition:.18s}
button.primary{background:linear-gradient(135deg,var(--accent),var(--accent2));color:#04121c;box-shadow:0 12px 26px #48d6c233}
button.primary:hover{filter:brightness(1.08);transform:translateY(-1px)}
button[disabled]{opacity:.55;cursor:not-allowed}
.hint{margin:14px 0 0;font-size:11px;line-height:1.8;color:var(--muted)}
.hint b{color:var(--accent)}
.foot{margin-top:16px;text-align:center;font-size:11px;color:#64748b}
</style>
</head>
<body>
<main class="shell">
  <div class="brand"><span class="mark">⌁</span><span>MINI MIKROTIK · HOTSPOT</span></div>
  <section>
    <h1>{{TITLE}}</h1>
    <p class="lead">{{WELCOME}}</p>
  </section>
  {{ERROR_BOX}}
  <section class="panel">
    {{LOGIN_FORM}}
    <p class="hint" id="guestHint">{{GUEST_HINT}}</p>
  </section>
  {{HINTS}}
  <div class="foot">{{FOOTER}}</div>
</main>
</body>
</html>
"""

    private const val DEFAULT_STATUS = """
<!doctype html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="theme-color" content="#0b1220">
<title>{{PAGE_TITLE}}</title>
<style>
:root{color-scheme:dark;--bg:#0b1220;--panel:#121d31;--line:#263651;--text:#e8eefc;--muted:#93a4bf;--accent:#48d6c2;--accent2:#6aa7ff}
*{box-sizing:border-box}
body{margin:0;min-height:100vh;background:radial-gradient(circle at 90% 0%,#173c53 0,transparent 40%),radial-gradient(circle at 0% 100%,#123b39 0,transparent 36%),var(--bg);color:var(--text);font-family:system-ui,"Segoe UI",Tahoma,sans-serif;display:grid;place-items:center;padding:22px}
.shell{width:min(520px,100%);animation:rise .35s ease-out}
@keyframes rise{from{opacity:0;transform:translateY(12px)}to{opacity:1;transform:none}}
.top{display:flex;align-items:center;gap:9px;margin-bottom:18px;padding:10px 14px;border:1px solid #21504a;border-radius:999px;background:#102a2a;width:max-content;color:var(--accent);font-size:12px;font-weight:700}
.top i{width:8px;height:8px;border-radius:50%;background:var(--accent);box-shadow:0 0 0 5px #48d6c22a}
h1{margin:0 0 6px;font-size:clamp(23px,6vw,29px)}
.lead{margin:0 0 18px;color:var(--muted);font-size:13px;line-height:1.7}
.panel{background:linear-gradient(180deg,#16243b,#101a2b);border:1px solid var(--line);border-radius:22px;padding:22px;box-shadow:0 24px 60px #0006}
.stats{display:grid;grid-template-columns:repeat(3,1fr);gap:10px;margin-bottom:20px}
.stat{padding:14px 12px;border-radius:15px;background:#0d1728;border:1px solid var(--line);text-align:center}
.stat b{display:block;font-size:17px;margin-bottom:4px;color:var(--accent)}
.stat small{font-size:10px;color:var(--muted)}
.stat:first-child b{color:var(--accent2)}
.meter{height:10px;border-radius:99px;background:#0a1322;border:1px solid var(--line);overflow:hidden;margin:4px 0 6px}
.meter i{display:block;height:100%;border-radius:99px;background:linear-gradient(90deg,var(--accent),var(--accent2))}
.meterlabel{display:flex;justify-content:space-between;font-size:11px;color:var(--muted);margin-bottom:18px}
.rows{display:grid;gap:0;margin-bottom:20px}
.row{display:flex;justify-content:space-between;gap:12px;padding:11px 0;border-bottom:1px solid #223149;font-size:12px}
.row:last-child{border-bottom:0}
.row span{color:var(--muted)}
.row b{font-weight:600;text-align:left;word-break:break-all}
code{background:#0a1322;border:1px solid var(--line);border-radius:7px;padding:2px 6px;font-size:11px;color:#bcd0f5}
button{font:inherit;cursor:pointer;border:0;border-radius:13px;padding:12px 16px;font-weight:800;width:100%}
button.ghost{background:#2a1a24;border:1px solid #5c2f3d;color:#ffb7c1}
button.ghost:hover{background:#3a202c}
.note{margin-top:14px;text-align:center;font-size:11px;color:#64748b;line-height:1.7}
</style>
</head>
<body>
<main class="shell">
  <div class="top"><i></i><span>جلسة متصلة · {{PROFILE}}</span></div>
  <h1>مرحباً {{USERNAME}} 👋</h1>
  <p class="lead">ده ملخص جلستك الحالية على شبكة {{TITLE}}. الاستهلاك بيتحدّث تلقائياً مع كل فحص.</p>
  <section class="panel">
    <div class="stats">
      <div class="stat"><b>{{USED_MB}}</b><small>استهلاك MB</small></div>
      <div class="stat"><b>{{QUOTA}}</b><small>الحصة المسموحة</small></div>
      <div class="stat"><b>{{PERCENT}}%</b><small>نسبة الاستخدام</small></div>
    </div>
    {{BAR}}
    <div class="meterlabel"><span>المتبقي</span><span>{{REMAINING}}</span></div>
    <div class="rows">
      <div class="row"><span>رفع</span><b>{{UP_MB}} MB</b></div>
      <div class="row"><span>تنزيل</span><b>{{DOWN_MB}} MB</b></div>
      <div class="row"><span>السرعة</span><b>{{SPEED}}</b></div>
      <div class="row"><span>البوابة</span><b><code>{{GATEWAY}}</code></b></div>
      <div class="row"><span>العنوان</span><b><code>{{IP}}</code></b></div>
      <div class="row"><span>الجهاز</span><b><code>{{MAC}}</code></b></div>
      <div class="row"><span>صفحتك الدائمة</span><b><code>{{PERMALINK}}</code></b></div>
    </div>
    {{LOGOUT_FORM}}
  </section>
  <div class="note">{{FOOTER}}</div>
</main>
</body>
</html>
"""
}
