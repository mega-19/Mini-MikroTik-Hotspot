@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.minimikrotik.portal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
fun ProfilesScreen(modifier: Modifier = Modifier) {
    var profiles by remember { mutableStateOf(PortalStore.db.profiles()) }
    var editing by remember { mutableStateOf<UserProfile?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    fun reload() {
        profiles = PortalStore.db.profiles()
        IptablesManager.applyRates()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("البروفايلات", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("حدود السرعة والحصص والجلسات", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { editing = null; showEditor = true }) { Text("إضافة") }
            }
        }

        items(profiles, key = { it.name }) { p ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "تنزيل ${p.downKbps} kb/s · رفع ${p.upKbps} kb/s · أجهزة: ${p.shared}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        listOfNotNull(
                            p.quotaMb.takeIf { it > 0 }?.let { "حصة $it MB" },
                            p.uptimeMin.takeIf { it > 0 }?.let { "جلسة $it د" },
                            p.idleMin.takeIf { it > 0 }?.let { "خمول $it د" },
                            p.validityDays.takeIf { it > 0 }?.let { "صلاحية $it يوم" },
                            p.comment.takeIf { it.isNotBlank() },
                        ).joinToString(" · ").ifBlank { "بدون قيود إضافية" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = { editing = p; showEditor = true }, label = { Text("تعديل") })
                        AssistChip(
                            onClick = {
                                PortalStore.db.deleteProfile(p.name)
                                reload()
                            },
                            enabled = p.name != "default",
                            label = { Text("حذف") },
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        ProfileEditor(
            profile = editing,
            onDismiss = { showEditor = false },
            onSave = { p ->
                PortalStore.db.saveProfile(p)
                showEditor = false
                reload()
            },
        )
    }
}

@Composable
private fun ProfileEditor(
    profile: UserProfile?,
    onDismiss: () -> Unit,
    onSave: (UserProfile) -> Unit,
) {
    var name by remember(profile) { mutableStateOf(profile?.name.orEmpty()) }
    var down by remember(profile) { mutableStateOf((profile?.downKbps ?: 0).toString()) }
    var up by remember(profile) { mutableStateOf((profile?.upKbps ?: 0).toString()) }
    var shared by remember(profile) { mutableStateOf((profile?.shared ?: 1).toString()) }
    var quota by remember(profile) { mutableStateOf((profile?.quotaMb ?: 0).toString()) }
    var uptime by remember(profile) { mutableStateOf((profile?.uptimeMin ?: 0).toString()) }
    var idle by remember(profile) { mutableStateOf((profile?.idleMin ?: 0).toString()) }
    var validity by remember(profile) { mutableStateOf((profile?.validityDays ?: 0).toString()) }
    var comment by remember(profile) { mutableStateOf(profile?.comment.orEmpty()) }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (profile == null) "بروفايل جديد" else "تعديل ${profile.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("الاسم") }, singleLine = true)
                OutlinedTextField(value = down, onValueChange = { down = it.filter(Char::isDigit) }, label = { Text("تنزيل kb/s (0 = غير محدود)") }, singleLine = true)
                OutlinedTextField(value = up, onValueChange = { up = it.filter(Char::isDigit) }, label = { Text("رفع kb/s (0 = غير محدود)") }, singleLine = true)
                OutlinedTextField(value = shared, onValueChange = { shared = it.filter(Char::isDigit) }, label = { Text("عدد الأجهزة المشتركة") }, singleLine = true)
                OutlinedTextField(value = quota, onValueChange = { quota = it.filter(Char::isDigit) }, label = { Text("الحصة MB") }, singleLine = true)
                OutlinedTextField(value = uptime, onValueChange = { uptime = it.filter(Char::isDigit) }, label = { Text("الزمن المسموح بالدقائق") }, singleLine = true)
                OutlinedTextField(value = idle, onValueChange = { idle = it.filter(Char::isDigit) }, label = { Text("مهلة الخمول بالدقائق") }, singleLine = true)
                OutlinedTextField(value = validity, onValueChange = { validity = it.filter(Char::isDigit) }, label = { Text("صلاحية الحساب بالأيام") }, singleLine = true)
                OutlinedTextField(value = comment, onValueChange = { comment = it }, label = { Text("ملاحظة") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) return@Button
                onSave(
                    UserProfile(
                        name = name.trim(),
                        downKbps = down.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        upKbps = up.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        shared = shared.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                        quotaMb = quota.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        uptimeMin = uptime.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        idleMin = idle.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        validityDays = validity.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        comment = comment,
                    )
                )
            }) { Text("حفظ") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}
