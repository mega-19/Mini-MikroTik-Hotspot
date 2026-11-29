@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.minimikrotik.portal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
fun ReportsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var days by remember { mutableStateOf(7) }
    var rows by remember { mutableStateOf(PortalStore.db.usageDaily(days)) }
    var csvPath by remember { mutableStateOf("") }

    LaunchedEffect(days) { rows = PortalStore.db.usageDaily(days) }

    val totalUp = rows.sumOf { it.up }
    val totalDown = rows.sumOf { it.down }
    val max = (rows.maxOfOrNull { it.up + it.down } ?: 1L).coerceAtLeast(1L)

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("التقارير", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7, 14, 30).forEach { n ->
                    FilterChip(selected = days == n, onClick = { days = n },
                        label = { Text("$n يوم") })
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الاستهلاك اليومي", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "الإجمالي: ${"%.2f".format((totalUp + totalDown) / 1048576.0)} MB",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "رفع ${"%.2f".format(totalUp / 1048576.0)} MB · تنزيل ${"%.2f".format(totalDown / 1048576.0)} MB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().height(150.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rows.forEach { d ->
                            val total = d.up + d.down
                            val upRatio = d.up.toFloat() / max
                            val downRatio = d.down.toFloat() / max
                            Column(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                verticalArrangement = Arrangement.Bottom,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                                    Row(Modifier.fillMaxHeight()) {
                                        Box(
                                            Modifier.fillMaxHeight(upRatio.coerceAtMost(1f))
                                                .width(10.dp)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                        Box(
                                            Modifier.fillMaxHeight(downRatio.coerceAtMost(1f))
                                                .width(10.dp)
                                                .background(MaterialTheme.colorScheme.tertiary)
                                        )
                                    }
                                }
                                Text(d.day.takeLast(5), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (rows.isEmpty()) Text("لا توجد بيانات بعد", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            OutlinedButton(onClick = {
                try {
                    csvPath = BackupManager.exportCsv(context).absolutePath
                } catch (e: Exception) {
                    csvPath = "فشل التصدير: ${e.message ?: "?"}"
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("تصدير CSV") }
            if (csvPath.isNotBlank()) {
                Text(csvPath, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item { Text("تفاصيل الأيام (${rows.size})", style = MaterialTheme.typography.titleMedium) }

        items(rows, key = { it.day }) { d ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(d.day, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "↑ ${"%.1f".format(d.up / 1048576.0)} · ↓ ${"%.1f".format(d.down / 1048576.0)} MB",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
