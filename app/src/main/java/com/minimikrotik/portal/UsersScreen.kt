@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.minimikrotik.portal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun UsersScreen(modifier: Modifier = Modifier) {
    var users by remember { mutableStateOf(PortalStore.db.users()) }
    var vouchers by remember { mutableStateOf(PortalStore.db.vouchers()) }
    var editing by remember { mutableStateOf<HotspotUser?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var showVoucherDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<HotspotUser?>(null) }

    fun reload() {
        users = PortalStore.db.users()
        vouchers = PortalStore.db.vouchers()
        IptablesManager.syncPolicies()
        IptablesManager.applyRates()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("المستخدمون", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("${users.size} حساب", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = {
                    editing = null
                    showEditor = true
                }) { Text("إضافة") }
            }
        }

        item {
            VoucherSection(
                vouchers = vouchers,
                onGenerate = { showVoucherDialog = true },
                onReload = { reload() },
            )
        }

        items(users, key = { it.id }) { u ->
            val state = when {
                u.disabled -> "معطّل"
                u.expired -> "منتهي"
                else -> "فعّال"
            }
            val sessions = PortalStore.db.active().count { it.username == u.name }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${u.name} — $state${if (u.autoDisabled) " (تلقائي)" else ""}",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "بروفايل: ${u.profile} · حصة: ${if (u.quotaMb > 0) "${u.quotaMb} MB" else "غير محدودة"} · " +
                            "مستهلك: %.1f MB / %d د · جلسات: $sessions".format(u.usedMb, u.usedMinutes),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (u.password.isBlank()) {
                        AssistChip(onClick = {}, enabled = false, label = { Text("بدون كلمة سر — خانة السر مخفية") })
                    }
                    if (u.mac.isNotBlank() || u.address.isNotBlank() || u.comment.isNotBlank()) {
                        Text(
                            listOfNotNull(
                                u.mac.takeIf { it.isNotBlank() }?.let { "MAC: $it" },
                                u.address.takeIf { it.isNotBlank() }?.let { "IP: $it" },
                                u.comment.takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // الأزرار تتحرك لسطر جديد على الشاشات الصغيرة بدل ما تتزاحق وتصعب الضغط عليها.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AssistChip(onClick = {
                            PortalStore.db.setUserField(u.name, "disabled", if (u.disabled) 0 else 1)
                            if (!u.disabled) PortalStore.db.active().filter { it.username == u.name }.forEach {
                                IptablesManager.revokeClient(it.ip, it.mac)
                                PortalStore.db.logout(it.ip)
                                PortalStore.db.logEvent(it.ip, "تعطيل الحساب")
                            }
                            reload()
                        }, label = { Text(if (u.disabled) "تفعيل" else "تعطيل") })
                        AssistChip(onClick = {
                            PortalStore.db.rechargeUser(u.name)
                            PortalStore.db.logEvent(u.name, "شحن الحساب")
                            reload()
                        }, label = { Text("شحن") })
                        AssistChip(onClick = {
                            editing = u
                            showEditor = true
                        }, label = { Text("تعديل") })
                        AssistChip(onClick = {
                            PortalStore.db.active().filter { it.username == u.name }.forEach {
                                IptablesManager.revokeClient(it.ip, it.mac)
                                PortalStore.db.logout(it.ip)
                                PortalStore.db.logEvent(it.ip, "طرد من إدارة المستخدمين")
                            }
                            reload()
                        }, enabled = sessions > 0, label = { Text("طرد الجلسات") })
                        OutlinedButton(
                            onClick = { pendingDelete = u },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        ) { Text("حذف المستخدم") }
                    }
                }
            }
        }
    }

    if (showEditor) {
        UserEditor(
            user = editing,
            onDismiss = { showEditor = false },
            onSave = { u, oldName, clearPassword ->
                PortalStore.db.saveUser(u, oldName)
                if (clearPassword) PortalStore.db.clearPassword(u.name)
                showEditor = false
                reload()
            },
        )
    }

    if (showVoucherDialog) {
        VoucherDialog(
            onDismiss = { showVoucherDialog = false },
            onDone = { reload(); showVoucherDialog = false },
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("حذف المستخدم") },
            text = { Text("متأكد إنك عايز تحذف «${target.name}»؟ كل جلساته النشطة هتتقفل.") },
            confirmButton = {
                Button(onClick = {
                    PortalStore.db.deleteUser(target.name)
                    PortalStore.db.active().filter { it.username == target.name }.forEach {
                        IptablesManager.revokeClient(it.ip, it.mac)
                        PortalStore.db.logout(it.ip)
                    }
                    pendingDelete = null
                    reload()
                }) { Text("حذف") }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingDelete = null }) { Text("إلغاء") }
            },
        )
    }
}

@Composable
private fun VoucherSection(
    vouchers: List<Voucher>,
    onGenerate: () -> Unit,
    onReload: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("كوبونات الدخول", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${vouchers.count { it.usable }} صالح من ${vouchers.size} كوبون",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = onGenerate) { Text("توليد") }
            }
            vouchers.take(5).forEach { v ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "${v.code} · ${v.used}/${v.maxUses} · %.1f MB".format(v.usedMb) +
                            " · ${if (v.expired) "منتهي" else if (v.disabled) "معطّل" else "صالح"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            PortalStore.db.rechargeVoucher(v.id)
                            onReload()
                        }) { Text("شحن") }
                        OutlinedButton(onClick = {
                            PortalStore.db.deleteVoucher(v.id)
                            onReload()
                        }) { Text("حذف") }
                    }
                }
            }
            if (vouchers.size > 5) {
                Text("و${vouchers.size - 5} كوبونات أخرى في صفحة الأدمن /api/vouchers",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun VoucherDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    var prefix by remember { mutableStateOf("VIP") }
    var count by remember { mutableStateOf("1") }
    var profile by remember { mutableStateOf("default") }
    var quota by remember { mutableStateOf("0") }
    var uptime by remember { mutableStateOf("0") }
    var uses by remember { mutableStateOf("1") }
    var validity by remember { mutableStateOf("0") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("توليد كوبونات") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = prefix, onValueChange = { prefix = it }, label = { Text("البادئة") }, singleLine = true)
                OutlinedTextField(value = count, onValueChange = { count = it.filter(Char::isDigit) }, label = { Text("العدد (1-500)") }, singleLine = true)
                OutlinedTextField(value = profile, onValueChange = { profile = it }, label = { Text("البروفايل") }, singleLine = true)
                OutlinedTextField(value = quota, onValueChange = { quota = it.filter(Char::isDigit) }, label = { Text("الحصة MB") }, singleLine = true)
                OutlinedTextField(value = uptime, onValueChange = { uptime = it.filter(Char::isDigit) }, label = { Text("الزمن التراكمي بالدقائق") }, singleLine = true)
                OutlinedTextField(value = uses, onValueChange = { uses = it.filter(Char::isDigit) }, label = { Text("أقصى عدد استخدام") }, singleLine = true)
                OutlinedTextField(value = validity, onValueChange = { validity = it.filter(Char::isDigit) }, label = { Text("ينتهي بعد أيام (0 = أبداً)") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                PortalStore.db.generateVouchers(
                    count = count.toIntOrNull()?.coerceIn(1, 500) ?: 1,
                    prefix = prefix,
                    profile = profile.ifBlank { "default" },
                    quotaMb = quota.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                    uptimeMin = uptime.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                    maxUses = uses.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                    validityDays = validity.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                    comment = "من الواجهة",
                )
                onDone()
            }) { Text("توليد") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun UserEditor(
    user: HotspotUser?,
    onDismiss: () -> Unit,
    onSave: (HotspotUser, String, Boolean) -> Unit,
) {
    var name by remember(user) { mutableStateOf(user?.name.orEmpty()) }
    var noPassword by remember(user) { mutableStateOf(user?.password.isNullOrBlank() ?: true) }
    var password by remember(user) { mutableStateOf("") }
    var profile by remember(user) { mutableStateOf(user?.profile ?: "default") }
    var quota by remember(user) { mutableStateOf((user?.quotaMb ?: 0).toString()) }
    var uptime by remember(user) { mutableStateOf((user?.uptimeMin ?: 0).toString()) }
    var days by remember(user) {
        mutableStateOf(
            user?.expiresAt?.takeIf { it > System.currentTimeMillis() }
                ?.let { ((it - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(1).toString() }
                ?: "0"
        )
    }
    var mac by remember(user) { mutableStateOf(user?.mac.orEmpty()) }
    var address by remember(user) { mutableStateOf(user?.address.orEmpty()) }
    var comment by remember(user) { mutableStateOf(user?.comment.orEmpty()) }
    var disabled by remember(user) { mutableStateOf(user?.disabled ?: false) }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (user == null) "مستخدم جديد" else "تعديل ${user.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("الاسم") }, singleLine = true)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("بدون كلمة سر", style = MaterialTheme.typography.titleSmall)
                        Text("خانة السر تختفي في بوابة الدخول لهذا المستخدم", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = noPassword, onCheckedChange = { noPassword = it })
                }
                if (!noPassword) {
                    OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("كلمة سر جديدة (اتركها فاضية للاحتفاظ)") }, singleLine = true)
                }
                OutlinedTextField(value = profile, onValueChange = { profile = it }, label = { Text("البروفايل") }, singleLine = true)
                OutlinedTextField(value = quota, onValueChange = { quota = it.filter(Char::isDigit) }, label = { Text("الحصة MB (0 = غير محدود)") }, singleLine = true)
                OutlinedTextField(value = uptime, onValueChange = { uptime = it.filter(Char::isDigit) }, label = { Text("الزمن التراكمي بالدقائق") }, singleLine = true)
                Text(
                    "الحصة والزمن تراكميان على كل الجلسات. تغيير أي منهما أو زر «شحن» يصفّر الاستهلاك ويفتح الحساب المعطّل.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(value = days, onValueChange = { days = it.filter(Char::isDigit) }, label = { Text("ينتهي بعد أيام (0 = أبداً)") }, singleLine = true)
                OutlinedTextField(value = mac, onValueChange = { mac = it }, label = { Text("MAC مرتبط (اختياري)") }, singleLine = true)
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("IP مرتبط (اختياري)") }, singleLine = true)
                OutlinedTextField(value = comment, onValueChange = { comment = it }, label = { Text("ملاحظة") }, singleLine = true)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("معطّل")
                    Switch(checked = disabled, onCheckedChange = { disabled = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) return@Button
                val d = days.toLongOrNull()?.coerceAtLeast(0) ?: 0
                onSave(
                    HotspotUser(
                        id = user?.id ?: 0,
                        name = name.trim(),
                        password = if (noPassword) "" else password,
                        profile = profile.ifBlank { "default" },
                        disabled = disabled,
                        mac = mac.trim(),
                        address = address.trim(),
                        quotaMb = quota.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        uptimeMin = uptime.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        expiresAt = if (d > 0) System.currentTimeMillis() + d * 86_400_000L else 0L,
                        comment = comment,
                        createdAt = user?.createdAt ?: System.currentTimeMillis(),
                        lastLogin = user?.lastLogin ?: 0,
                        usedBytes = user?.usedBytes ?: 0,
                        usedSeconds = user?.usedSeconds ?: 0,
                        autoDisabled = user?.autoDisabled ?: false,
                    ),
                    user?.name.orEmpty(),
                    noPassword,
                )
            }) { Text("حفظ") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}
