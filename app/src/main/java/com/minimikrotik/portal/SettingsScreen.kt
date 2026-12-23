@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.minimikrotik.portal

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onRestart: () -> Unit,
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    dynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var ssid by remember { mutableStateOf(PortalConfig.ssid) }
    var band by remember { mutableStateOf(PortalConfig.band) }
    var upstream by remember { mutableStateOf(PortalConfig.upstreamMode) }
    var httpPort by remember { mutableStateOf(PortalConfig.httpPort.toString()) }
    var dnsPort by remember { mutableStateOf(PortalConfig.dnsPort.toString()) }
    var title by remember { mutableStateOf(PortalConfig.portalTitle) }
    var welcome by remember { mutableStateOf(PortalConfig.welcomeText) }
    var token by remember { mutableStateOf(PortalConfig.adminToken) }
    var interval by remember { mutableStateOf(PortalConfig.checkIntervalSec.toString()) }
    var staleMinutes by remember { mutableStateOf(PortalConfig.staleClientMinutes.toString()) }
    var allowGuest by remember { mutableStateOf(PortalConfig.allowGuest) }
    var enforceRates by remember { mutableStateOf(PortalConfig.enforceRates) }
    var gardenEnabled by remember { mutableStateOf(PortalConfig.gardenEnabled) }
    var dnsFiltering by remember { mutableStateOf(PortalConfig.dnsFiltering) }
    var clientIsolation by remember { mutableStateOf(PortalConfig.clientIsolation) }
    var maxLoginFails by remember { mutableStateOf(PortalConfig.maxLoginFails.toString()) }
    var loginLockMinutes by remember { mutableStateOf(PortalConfig.loginLockMinutes.toString()) }
    var guestProfile by remember { mutableStateOf(PortalConfig.guestProfile) }
    var radiusEnabled by remember { mutableStateOf(PortalConfig.radiusEnabled) }
    var radiusServer by remember { mutableStateOf(PortalConfig.radiusServer) }
    var radiusPort by remember { mutableStateOf(PortalConfig.radiusPort.toString()) }
    var radiusSecret by remember { mutableStateOf(PortalConfig.radiusSecret) }
    var radiusAccounting by remember { mutableStateOf(PortalConfig.radiusAccounting) }
    var radiusFallback by remember { mutableStateOf(PortalConfig.radiusFallbackLocal) }
    var saved by remember { mutableStateOf(false) }
    var backupStatus by remember { mutableStateOf("") }

    var loginCustom by remember { mutableStateOf(PortalTemplates.isCustom(PortalTemplates.LOGIN)) }
    var statusCustom by remember { mutableStateOf(PortalTemplates.isCustom(PortalTemplates.STATUS)) }
    var templateWhich by remember { mutableStateOf(PortalTemplates.LOGIN) }
    var templateHtml by remember { mutableStateOf(PortalTemplates.active(PortalTemplates.LOGIN)) }
    var templateStatus by remember { mutableStateOf("") }
    var pendingUpload by remember { mutableStateOf(PortalTemplates.LOGIN) }

    val pickTemplate = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        templateStatus = try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }.orEmpty()
            if (text.isBlank()) {
                "الملف فاضي"
            } else {
                PortalTemplates.save(pendingUpload, text)
                templateHtml = PortalTemplates.active(pendingUpload)
                loginCustom = PortalTemplates.isCustom(PortalTemplates.LOGIN)
                statusCustom = PortalTemplates.isCustom(PortalTemplates.STATUS)
                "تم رفع قالب ${if (pendingUpload == PortalTemplates.STATUS) "الحالة" else "الدخول"}"
            }
        } catch (e: Exception) {
            "فشل الرفع: ${e.message ?: "?"}"
        }
    }

    var garden by remember { mutableStateOf(PortalStore.db.garden()) }
    var gardenValue by remember { mutableStateOf("") }
    var gardenType by remember { mutableStateOf("ip") }
    var blocked by remember { mutableStateOf(PortalStore.db.blocked()) }
    var blockValue by remember { mutableStateOf("") }
    var blockType by remember { mutableStateOf("ip") }
    var dnsFilters by remember { mutableStateOf(PortalStore.db.dnsFilters()) }
    var dnsValue by remember { mutableStateOf("") }
    var dnsComment by remember { mutableStateOf("") }

    fun applyLiveConfig() {
        PortalConfig.allowGuest = allowGuest
        PortalConfig.enforceRates = enforceRates
        PortalConfig.gardenEnabled = gardenEnabled
        PortalConfig.dnsFiltering = dnsFiltering
        PortalConfig.clientIsolation = clientIsolation
        PortalConfig.maxLoginFails = maxLoginFails.toIntOrNull() ?: 5
        PortalConfig.loginLockMinutes = loginLockMinutes.toIntOrNull() ?: 10
        PortalConfig.guestProfile = guestProfile
        PortalConfig.radiusEnabled = radiusEnabled
        PortalConfig.radiusServer = radiusServer
        PortalConfig.radiusPort = radiusPort.toIntOrNull() ?: 1812
        PortalConfig.radiusSecret = radiusSecret
        PortalConfig.radiusAccounting = radiusAccounting
        PortalConfig.radiusFallbackLocal = radiusFallback
        IptablesManager.syncPolicies()
        IptablesManager.applyRates()
    }

    fun save() {
        PortalConfig.ssid = ssid
        PortalConfig.band = band
        PortalConfig.upstreamMode = upstream
        PortalConfig.httpPort = httpPort.toIntOrNull() ?: 8080
        PortalConfig.dnsPort = dnsPort.toIntOrNull() ?: 15353
        PortalConfig.portalTitle = title
        PortalConfig.welcomeText = welcome
        PortalConfig.adminToken = token
        PortalConfig.checkIntervalSec = interval.toIntOrNull() ?: 5
        PortalConfig.staleClientMinutes = staleMinutes.toIntOrNull() ?: 30
        PortalConfig.themeMode = themeMode
        PortalConfig.materialYou = dynamicColor
        applyLiveConfig()
        onThemeModeChange(themeMode)
        onDynamicColorChange(dynamicColor)
        saved = true
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("الإعدادات", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        SectionCard("الشبكة") {
            OutlinedTextField(
                value = ssid, onValueChange = { ssid = it },
                label = { Text("اسم الشبكة (SSID)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            Text("نطاق الـ AP", style = MaterialTheme.typography.labelLarge)
            ChipGroup(
                options = listOf("bridged" to "Bridged (واي فاي + AP)", "2" to "2.4GHz", "5" to "5GHz", "any" to "تلقائي"),
                selected = band,
                onSelect = { band = it },
            )
            Text("مصدر النت", style = MaterialTheme.typography.labelLarge)
            ChipGroup(
                options = listOf("auto" to "تلقائي", "wifi" to "واي فاي", "mobile" to "بيانات الجوال"),
                selected = upstream,
                onSelect = { upstream = it },
            )
        }

        SectionCard("عنوان الشبكة") {
            Text(
                "البوابة الحالية: ${PortalConfig.gatewayIp}/${PortalConfig.netPrefix}",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                "العنوان وتوزيع DHCP بيقوم بيهما Android hotspot، فمش قابلين للتعديل من هنا. " +
                    "إشعار الدخول بيرجع تلقائياً بعد قفل/فتح الواي فاي.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard("بوابة MikroTik") {
            SwitchRow("دخول الضيوف باسم فقط", "لما يتوقف، لازم كل عميل يسجل بحساب وكلمة سر", allowGuest) { allowGuest = it }
            SwitchRow("تطبيق حدود السرعة", "تقريبي عبر hashlimit لكل بروفايل", enforceRates) { enforceRates = it }
            SwitchRow("تفعيل Walled Garden", "السماح لعناوين محددة قبل تسجيل الدخول", gardenEnabled) { gardenEnabled = it }
            SwitchRow("تفعيل فلترة DNS", "حظر الدومينات وإجابة NXDOMAIN", dnsFiltering) { dnsFiltering = it }
            SwitchRow("عزل العملاء", "منع عملاء الـ AP من الوصول لبعضهم", clientIsolation) { clientIsolation = it }
            OutlinedTextField(
                value = maxLoginFails, onValueChange = { maxLoginFails = it.filter(Char::isDigit) },
                label = { Text("محاولات دخول فاشلة قبل القفل (0 = بدون قفل)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = loginLockMinutes, onValueChange = { loginLockMinutes = it.filter(Char::isDigit) },
                label = { Text("مدة القفل بالدقائق") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = guestProfile, onValueChange = { guestProfile = it },
                label = { Text("بروفايل الضيوف") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
        }

        SectionCard("Walled Garden") {
            ChipGroup(
                options = listOf("ip" to "IP/CIDR", "domain" to "نطاق"),
                selected = gardenType,
                onSelect = { gardenType = it },
            )
            OutlinedTextField(
                value = gardenValue, onValueChange = { gardenValue = it },
                label = { Text("القيمة (مثال: 1.2.3.0/24 أو example.com)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedButton(onClick = {
                if (gardenValue.isNotBlank()) {
                    PortalStore.db.addGarden(gardenType, gardenValue)
                    gardenValue = ""
                    garden = PortalStore.db.garden()
                    IptablesManager.syncPolicies()
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("إضافة") }
            garden.forEach { g ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("${g.type}: ${g.value}", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        PortalStore.db.deleteGarden(g.id)
                        garden = PortalStore.db.garden()
                        IptablesManager.syncPolicies()
                    }) { Text("حذف") }
                }
            }
        }

        SectionCard("قائمة الحظر") {
            ChipGroup(
                options = listOf("ip" to "IP", "mac" to "MAC"),
                selected = blockType,
                onSelect = { blockType = it },
            )
            OutlinedTextField(
                value = blockValue, onValueChange = { blockValue = it },
                label = { Text("القيمة") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedButton(onClick = {
                if (blockValue.isNotBlank()) {
                    PortalStore.db.addBlocked(blockType, blockValue)
                    blockValue = ""
                    blocked = PortalStore.db.blocked()
                    IptablesManager.syncPolicies()
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("إضافة") }
            blocked.forEach { b ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("${b.type}: ${b.value}", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        PortalStore.db.deleteBlocked(b.id)
                        blocked = PortalStore.db.blocked()
                        IptablesManager.syncPolicies()
                    }) { Text("حذف") }
                }
            }
        }

        SectionCard("فلترة DNS") {
            Text("الدومينات المحظورة (NXDOMAIN)", style = MaterialTheme.typography.labelLarge)
            OutlinedTextField(
                value = dnsValue, onValueChange = { dnsValue = it },
                label = { Text("مثال: facebook.com أو *.ads.example.com") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = dnsComment, onValueChange = { dnsComment = it },
                label = { Text("ملاحظة") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedButton(onClick = {
                if (dnsValue.isNotBlank()) {
                    PortalStore.db.addDnsFilter(dnsValue, dnsComment)
                    dnsValue = ""; dnsComment = ""
                    dnsFilters = PortalStore.db.dnsFilters()
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("إضافة") }
            dnsFilters.forEach { d ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(d.value, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        PortalStore.db.deleteDnsFilter(d.id)
                        dnsFilters = PortalStore.db.dnsFilters()
                    }) { Text("حذف") }
                }
            }
        }

        SectionCard("RADIUS") {
            SwitchRow("استخدام RADIUS", "التحقق من المستخدمين عبر سيرفر خارجي", radiusEnabled) { radiusEnabled = it }
            OutlinedTextField(
                value = radiusServer, onValueChange = { radiusServer = it },
                label = { Text("عنوان السيرفر") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = radiusPort, onValueChange = { radiusPort = it.filter(Char::isDigit) },
                label = { Text("المنفذ (1812)") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = radiusSecret, onValueChange = { radiusSecret = it },
                label = { Text("Shared Secret") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            SwitchRow("محاسبة RADIUS", "Start / Interim / Stop لكل جلسة", radiusAccounting) { radiusAccounting = it }
            SwitchRow("رجوع للمحليين", "لو السيرفر غير متاح، استخدم المستخدمين المحليين", radiusFallback) { radiusFallback = it }
        }

        SectionCard("الخادم") {
            OutlinedTextField(
                value = httpPort, onValueChange = { httpPort = it.filter(Char::isDigit) },
                label = { Text("منفذ HTTP الداخلي") },
                supportingText = { Text("العميل يطلب 80 والـ DNAT يحوله لهذا المنفذ") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = dnsPort, onValueChange = { dnsPort = it.filter(Char::isDigit) },
                label = { Text("منفذ DNS الداخلي") },
                supportingText = { Text("العميل يطلب 53 والـ DNAT يحوله لهذا المنفذ") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = title, onValueChange = { title = it },
                label = { Text("عنوان صفحة الدخول") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = welcome, onValueChange = { welcome = it },
                label = { Text("رسالة الترحيب") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = token, onValueChange = { token = it },
                label = { Text("رمز الأدمن (مشفّر في keystore)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
        }

        SectionCard("قوالب صفحات HTML") {
            Text(
                "عدّل صفحة الدخول وصفحة الحالة مباشرة، أو نزّل النسخة الافتراضية وعدّلها وارفعها. " +
                    "الرموز المتاحة: {{LOGIN_FORM}}، {{ERROR_BOX}}، {{TITLE}}، {{WELCOME}} للدخول — " +
                    "{{USERNAME}}، {{USED_MB}}، {{QUOTA}}، {{BAR}}، {{LOGOUT_FORM}} للحالة.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ChipGroup(
                options = listOf(
                    PortalTemplates.LOGIN to "صفحة الدخول${if (loginCustom) " (معدّلة)" else ""}",
                    PortalTemplates.STATUS to "صفحة الحالة${if (statusCustom) " (معدّلة)" else ""}",
                ),
                selected = templateWhich,
                onSelect = {
                    templateWhich = it
                    templateHtml = PortalTemplates.active(it)
                },
            )
            OutlinedTextField(
                value = templateHtml,
                onValueChange = { templateHtml = it },
                label = { Text("كود HTML للقالب") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 6,
                maxLines = 14,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    try {
                        PortalTemplates.save(templateWhich, templateHtml)
                        templateHtml = PortalTemplates.active(templateWhich)
                        loginCustom = PortalTemplates.isCustom(PortalTemplates.LOGIN)
                        statusCustom = PortalTemplates.isCustom(PortalTemplates.STATUS)
                        templateStatus = "تم حفظ القالب — لا يحتاج إعادة تشغيل"
                    } catch (e: Exception) {
                        templateStatus = "فشل الحفظ: ${e.message ?: "?"}"
                    }
                }, modifier = Modifier.weight(1f)) { Text("حفظ") }
                OutlinedButton(onClick = {
                    pendingUpload = templateWhich
                    pickTemplate.launch("text/html")
                }, modifier = Modifier.weight(1f)) { Text("رفع ملف") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    try {
                        templateStatus = "تم التنزيل: ${PortalTemplates.exportDefault(context, templateWhich)}"
                    } catch (e: Exception) {
                        templateStatus = "فشل التنزيل: ${e.message ?: "?"}"
                    }
                }, modifier = Modifier.weight(1f)) { Text("تنزيل الافتراضي") }
                OutlinedButton(onClick = {
                    PortalTemplates.reset(templateWhich)
                    templateHtml = PortalTemplates.active(templateWhich)
                    loginCustom = PortalTemplates.isCustom(PortalTemplates.LOGIN)
                    statusCustom = PortalTemplates.isCustom(PortalTemplates.STATUS)
                    templateStatus = "تمت إعادة القالب للافتراضي"
                }, modifier = Modifier.weight(1f)) { Text("إعادة للافتراضي") }
            }
            if (templateStatus.isNotBlank()) {
                Text(templateStatus, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
            }
        }

        SectionCard("المراقبة والعملاء") {
            OutlinedTextField(
                value = interval, onValueChange = { interval = it.filter(Char::isDigit) },
                label = { Text("فترة تحديث الحالة (ثانية)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            OutlinedTextField(
                value = staleMinutes, onValueChange = { staleMinutes = it.filter(Char::isDigit) },
                label = { Text("حذف العميل الخارج بعد (دقيقة) — 0 = بدون حذف تلقائي") },
                supportingText = { Text("افتراضي 30 دقيقة. الحذف اليدوي من تبويب العملاء.") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
        }

        SectionCard("النسخ الاحتياطي") {
            Text(
                "الملف في: ${BackupManager.backupFile(context).absolutePath}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    try {
                        val f = BackupManager.export(context)
                        backupStatus = "تم التصدير: ${f.name}"
                    } catch (e: Exception) {
                        backupStatus = "فشل التصدير: ${e.message ?: "?"}"
                    }
                }, modifier = Modifier.weight(1f)) { Text("تصدير") }
                OutlinedButton(onClick = {
                    try {
                        backupStatus = BackupManager.import(context)
                    } catch (e: Exception) {
                        backupStatus = "فشل الاستيراد: ${e.message ?: "?"}"
                    }
                }, modifier = Modifier.weight(1f)) { Text("استيراد") }
            }
            if (backupStatus.isNotBlank()) {
                Text(backupStatus, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
            }
            Text(
                "النسخة الاحتياطية بتشمل المستخدمين والبروفايلات والقوائم والإعدادات والقوالب المعدّلة. كلمات المرور مخزّنة مشفّرة (PBKDF2).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard("المظهر") {
            Text("الوضع", style = MaterialTheme.typography.labelLarge)
            ChipGroup(
                options = listOf("system" to "النظام", "light" to "فاتح", "dark" to "داكن"),
                selected = themeMode,
                onSelect = onThemeModeChange,
            )
            SwitchRow("Material You", "ألوان من خلفية الجهاز", dynamicColor, onDynamicColorChange)
        }

        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        )) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ملاحظة", style = MaterialTheme.typography.titleSmall)
                Text(
                    "تغيير IP البوابة أو القناع أو DHCP أو الاسم أو المنافذ أو النطاق أو RADIUS يحتاج إعادة تشغيل البوابة عشان يسري. المستخدمون والبروفايلات والقوائم تُطبّق فوراً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (saved) {
                    Text("تم الحفظ ✅", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Button(onClick = { save(); onRestart() }, modifier = Modifier.fillMaxWidth()) {
            Text("حفظ وإعادة تشغيل البوابة")
        }
        OutlinedButton(
            onClick = {
                PortalConfig.resetToDefaults()
                ssid = PortalConfig.ssid; band = PortalConfig.band; upstream = PortalConfig.upstreamMode
                httpPort = PortalConfig.httpPort.toString(); dnsPort = PortalConfig.dnsPort.toString()
                title = PortalConfig.portalTitle; welcome = PortalConfig.welcomeText
                token = PortalConfig.adminToken; interval = PortalConfig.checkIntervalSec.toString()
                staleMinutes = PortalConfig.staleClientMinutes.toString()
                allowGuest = PortalConfig.allowGuest; enforceRates = PortalConfig.enforceRates
                gardenEnabled = PortalConfig.gardenEnabled; dnsFiltering = PortalConfig.dnsFiltering
                clientIsolation = PortalConfig.clientIsolation
                maxLoginFails = PortalConfig.maxLoginFails.toString()
                loginLockMinutes = PortalConfig.loginLockMinutes.toString()
                guestProfile = PortalConfig.guestProfile
                radiusEnabled = PortalConfig.radiusEnabled; radiusServer = PortalConfig.radiusServer
                radiusPort = PortalConfig.radiusPort.toString(); radiusSecret = PortalConfig.radiusSecret
                radiusAccounting = PortalConfig.radiusAccounting; radiusFallback = PortalConfig.radiusFallbackLocal
                loginCustom = false; statusCustom = false
                templateHtml = PortalTemplates.active(templateWhich)
                templateStatus = "اتعادت كل الإعدادات والقوالب للافتراضي"
                onThemeModeChange(PortalConfig.themeMode); onDynamicColorChange(PortalConfig.materialYou)
                applyLiveConfig()
                saved = false
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("استعادة الإعدادات الافتراضية")
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun ChipGroup(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = selected == value,
                onClick = { onSelect(value) },
                label = { Text(label) },
            )
        }
    }
}
