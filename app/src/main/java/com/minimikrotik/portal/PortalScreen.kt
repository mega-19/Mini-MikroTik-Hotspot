@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.minimikrotik.portal

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

@Composable
fun PortalApp(
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    dynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
) {
    var tab by remember { mutableStateOf(0) }
    var webUrl by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Mini MikroTik", style = MaterialTheme.typography.titleLarge) },
                    actions = {
                        IconButton(onClick = { tab = 5 }) {
                            Icon(Icons.Filled.Settings, contentDescription = "الإعدادات")
                        }
                    },
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(Icons.Filled.Dashboard, contentDescription = null) },
                        label = { Text("الحالة") },
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(Icons.Filled.People, contentDescription = null) },
                        label = { Text("العملاء") },
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        icon = { Icon(Icons.Filled.Person, contentDescription = null) },
                        label = { Text("المستخدمون") },
                    )
                    NavigationBarItem(
                        selected = tab == 3,
                        onClick = { tab = 3 },
                        icon = { Icon(Icons.Filled.AccountCircle, contentDescription = null) },
                        label = { Text("البروفايلات") },
                    )
                    NavigationBarItem(
                        selected = tab == 4,
                        onClick = { tab = 4 },
                        icon = { Icon(Icons.Filled.BarChart, contentDescription = null) },
                        label = { Text("التقارير") },
                    )
                    NavigationBarItem(
                        selected = tab == 5,
                        onClick = { tab = 5 },
                        icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        label = { Text("الإعدادات") },
                    )
                }
            },
        ) { padding ->
            when (tab) {
                0 -> StatusScreen(
                    modifier = Modifier.padding(padding),
                    onStart = onStart,
                    onStop = onStop,
                    onOpenUrl = { webUrl = it },
                )
                1 -> ClientsScreen(modifier = Modifier.padding(padding))
                2 -> UsersScreen(modifier = Modifier.padding(padding))
                3 -> ProfilesScreen(modifier = Modifier.padding(padding))
                4 -> ReportsScreen(modifier = Modifier.padding(padding))
                5 -> SettingsScreen(
                    modifier = Modifier.padding(padding),
                    onRestart = onRestart,
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                    dynamicColor = dynamicColor,
                    onDynamicColorChange = onDynamicColorChange,
                )
            }
        }

        // دائرة تحميل موحّدة فوق كل الشاشات، وتمنع أي ضغطة تانية أثناء التنفيذ.
        if (PortalUi.busy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text("جارٍ التحميل...", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }

        // فتح صفحات البوابة والأدمن جوّه التطبيق نفسه بدل متصفح خارجي.
        webUrl?.let { url ->
            WebViewPanel(url = url, onClose = { webUrl = null })
        }
    }
}

@Composable
private fun WebViewPanel(url: String, onClose: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        TopAppBar(
            title = { Text("صفحة البوابة", style = MaterialTheme.typography.titleMedium) },
            navigationIcon = {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                }
            },
        )
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = WebViewClient()
                    loadUrl(url)
                }
            },
            update = { view -> if (view.url != url) view.loadUrl(url) },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun StatusScreen(
    modifier: Modifier = Modifier,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val status by PortalController.status.collectAsState()
    // فكّ قفل زر تشغيل/إيقاف لما الخدمة توصل للحالة المطلوبة.
    LaunchedEffect(status.running) { PortalUi.sync(status.running) }
    // الأرقام بس بتتحدّث هنا — قائمة العملاء بقت في صفحة مستقلة عشان ما تبطّش الحالة.
    var clientCount by remember { mutableStateOf(0) }
    var activeCount by remember { mutableStateOf(0) }
    var blockedCount by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        PortalController.refresh()
        while (true) {
            val list = PortalStore.db.all()
            clientCount = list.size
            activeCount = list.count { it.authed && !it.blocked }
            blockedCount = list.count { it.blocked }
            delay(5000)
        }
    }

    val todayMb = runCatching {
        PortalStore.db.usageDaily(1).sumOf { (it.up + it.down).toDouble() } / 1048576.0
    }.getOrDefault(0.0)

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Mini MikroTik Hotspot", style = MaterialTheme.typography.titleSmall)
                    Text(
                        status.message.ifBlank { if (status.running) "البوابة شغالة" else "البوابة متوقفة" },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        status.gateway.ifBlank { PortalConfig.gatewayIp },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StateChip(if (status.root) "الروت ✅" else "الروت ❌", status.root)
                        StateChip(if (status.hotspot) "Hotspot شغال" else "Hotspot متوقف", status.hotspot)
                        StateChip(if (status.running) "الخدمة شغالة" else "الخدمة متوقفة", status.running)
                        StateChip(
                            "DHCP ${if (PortalConfig.dhcpEnabled) "مفعّل" else "متوقف"}",
                            PortalConfig.dhcpEnabled,
                        )
                    }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard("العملاء", clientCount.toString(), Modifier.weight(1f))
                StatCard("متصلين", activeCount.toString(), Modifier.weight(1f))
                StatCard("اليوم", "%.1f MB".format(todayMb), Modifier.weight(1f))
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("تفاصيل الشبكة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Info("الشبكة", PortalConfig.ssid)
                    Info("الواجهة", status.iface.ifBlank { "—" })
                    Info("البوابة", status.gateway.ifBlank { "—" })
                    Info("القناع", "/${PortalConfig.netPrefix}")
                    Info("الخروج", status.upstream.ifBlank { "—" })
                    Info("HTTP / DNS", "${PortalConfig.httpPort} / ${PortalConfig.dnsPort}")
                    Info("محظورون", blockedCount.toString())

                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Text(
                            "صفحة الدخول",
                            color = if (status.gateway.isNotBlank()) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = TextDecoration.Underline,
                            modifier = Modifier.clickable(enabled = status.gateway.isNotBlank()) {
                                if (status.portalUrl.isNotBlank()) onOpenUrl(status.portalUrl)
                            },
                        )
                        Text(
                            "لوحة الأدمن",
                            color = if (status.gateway.isNotBlank()) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = TextDecoration.Underline,
                            modifier = Modifier.clickable(enabled = status.gateway.isNotBlank()) {
                                if (status.adminUrl.isNotBlank()) onOpenUrl(status.adminUrl)
                            },
                        )
                    }
                }
            }
        }

        item {
            // زران بس في صفحة الحالة: تشغيل / إيقاف. باقي الإجراءات في التبويبات أو روابط نصية فوق.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { PortalUi.runUntil(true, onStart) },
                    modifier = Modifier.weight(1f).height(56.dp),
                    // بعد الضغط يتقفل لحد ما الخدمة تبدأ فعلاً، ومعاه دائرة التحميل.
                    enabled = !status.running && !PortalUi.busy,
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("تشغيل")
                }
                OutlinedButton(
                    onClick = { PortalUi.runUntil(false, onStop) },
                    modifier = Modifier.weight(1f).height(56.dp),
                    enabled = status.running && !PortalUi.busy,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("إيقاف")
                }
            }
        }

        item {
            Text(
                "العملاء وحذف غير المتصلين من تبويب «العملاء». الإعدادات من أيقونة الترس أعلى الشاشة.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ClientsScreen(modifier: Modifier = Modifier) {
    var clients by remember { mutableStateOf(PortalStore.db.all()) }
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            clients = PortalStore.db.all()
            delay(3000)
        }
    }

    fun refresh() {
        clients = PortalStore.db.all()
    }

    fun remove(removed: List<Client>) {
        removed.forEach { IptablesManager.forgetClient(it.ip, it.mac) }
        notice = if (removed.isEmpty()) "مفيش عملاء غير متصلين" else "اتشال ${removed.size} عميل"
        refresh()
    }

    val disconnected = clients.count { !it.authed && !it.blocked }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("العملاء", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard("الكل", clients.size.toString(), Modifier.weight(1f))
                StatCard("متصلين", clients.count { it.authed && !it.blocked }.toString(), Modifier.weight(1f))
                StatCard("خارج", disconnected.toString(), Modifier.weight(1f))
                StatCard("محظورين", clients.count { it.blocked }.toString(), Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { remove(PortalStore.db.deleteDisconnected()) },
                    modifier = Modifier.weight(1f),
                    enabled = disconnected > 0,
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null)
                    Text("  حذف الخارج")
                }
                OutlinedButton(
                    onClick = { remove(PortalStore.db.deleteStaleClients(PortalConfig.staleClientMinutes)) },
                    modifier = Modifier.weight(1f),
                    enabled = PortalConfig.staleClientMinutes > 0,
                ) { Text("حذف القدامى (${PortalConfig.staleClientMinutes} د)") }
            }
            if (PortalConfig.staleClientMinutes > 0) {
                Text(
                    "تلقائياً: أي عميل خارج واختفى من غير حركة يتشال بعد ${PortalConfig.staleClientMinutes} دقيقة. المدة تتعدّل من الإعدادات.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (notice.isNotBlank()) {
                Text(notice, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
            }
        }
        item { Text("القائمة (${clients.size})", style = MaterialTheme.typography.titleMedium) }
        if (clients.isEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Text("لا يوجد عملاء حالياً", modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(clients, key = { it.ip }) { c ->
            ClientCard(c, onAction = { action, value ->
                when (action) {
                    "kick" -> {
                        IptablesManager.revokeClient(c.ip, c.mac)
                        PortalStore.db.setField(c.ip, "authed", 0)
                        PortalStore.db.logEvent(c.ip, "طرد من التطبيق")
                    }
                    "block" -> {
                        IptablesManager.denyClient(c.ip, c.mac)
                        PortalStore.db.setField(c.ip, "blocked", 1)
                        PortalStore.db.setField(c.ip, "authed", 0)
                        PortalStore.db.logEvent(c.ip, "حظر من التطبيق")
                    }
                    "unblock" -> {
                        IptablesManager.revokeClient(c.ip, c.mac)
                        PortalStore.db.setField(c.ip, "blocked", 0)
                        PortalStore.db.setField(c.ip, "authed", 0)
                        PortalStore.db.logEvent(c.ip, "فك حظر من التطبيق")
                    }
                    "quota" -> {
                        PortalStore.db.setField(c.ip, "quota_mb", value.toIntOrNull()?.coerceAtLeast(0) ?: 0)
                        PortalStore.db.logEvent(c.ip, "تعديل الحصة")
                    }
                    "delete" -> remove(PortalStore.db.deleteClient(c.ip)?.let { listOf(it) } ?: emptyList())
                }
                refresh()
            })
        }
    }
}

@Composable
private fun StateChip(label: String, active: Boolean = true) {
    // شارة عرض فقط (مش زر) عشان صفحة الحالة مايبقاش فيها غير زري تشغيل/إيقاف.
    val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.12f),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    )) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Info(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ClientCard(c: Client, onAction: (String, String) -> Unit) {
    var quota by remember(c.ip) { mutableStateOf(c.quotaMb.toString()) }
    val used = (c.bytesUp + c.bytesDown) / 1048576.0
    val state = if (c.blocked) "محظور" else if (c.authed) "متصل" else "خارج"
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("${c.username} — $state", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                StateChip(state, active = state == "متصل")
            }
            Text(
                "IP: ${c.ip}   MAC: ${c.mac.ifBlank { "؟" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("الاستهلاك: %.2f MB (رفع %.2f · تنزيل %.2f)".format(
                used, c.bytesUp / 1048576.0, c.bytesDown / 1048576.0
            ), style = MaterialTheme.typography.bodySmall)
            val mins = if (c.loginAt > 0 && c.authed) (System.currentTimeMillis() - c.loginAt) / 60_000 else 0
            Text(
                "بروفايل: ${c.profile} · مدة الجلسة: $mins د",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (c.quotaMb > 0) {
                LinearProgressIndicator(
                    progress = { (used / c.quotaMb).coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { onAction("kick", "") }, label = { Text("طرد") })
                AssistChip(
                    onClick = { onAction(if (c.blocked) "unblock" else "block", "") },
                    label = { Text(if (c.blocked) "فك حظر" else "حظر") },
                )
                AssistChip(onClick = { onAction("delete", "") }, label = { Text("حذف") })
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = quota,
                    onValueChange = { quota = it },
                    label = { Text("الحصة MB") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                Button(onClick = { onAction("quota", quota) }) { Text("تطبيق") }
            }
        }
    }
}
