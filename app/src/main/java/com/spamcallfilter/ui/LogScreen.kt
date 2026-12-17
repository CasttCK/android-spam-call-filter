package com.spamcallfilter.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spamcallfilter.data.CallEntry
import com.spamcallfilter.data.CallLogStore
import com.spamcallfilter.data.CallStatus
import com.spamcallfilter.data.PhoneNumbers
import com.spamcallfilter.data.SettingsStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LogFilter(val label: String) { ALL("Todas"), BLOCKED("Bloqueadas"), ALLOWED("Liberadas") }

/**
 * RF05 — registro das chamadas interceptadas pelo filtro.
 * Com [blockedOnly] mostra só as bloqueadas/silenciadas (aba Recentes > Bloqueadas).
 */
@Composable
fun LogScreen(modifier: Modifier = Modifier, blockedOnly: Boolean = false) {
    val entries by CallLogStore.entries.collectAsStateWithLifecycle()
    val settings by SettingsStore.state.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(LogFilter.ALL) }
    var selected by remember { mutableStateOf<CallEntry?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val shown = entries.filter {
        if (blockedOnly) return@filter it.status.blocked
        when (filter) {
            LogFilter.ALL -> true
            LogFilter.BLOCKED -> it.status.blocked
            LogFilter.ALLOWED -> !it.status.blocked
        }
    }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (blockedOnly) {
                Text(
                    "${shown.size} chamada(s) barrada(s) pelo filtro",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LogFilter.entries.forEach { f ->
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                }
            }
            Spacer(Modifier.weight(1f))
            if (shown.isNotEmpty()) TextButton(onClick = { confirmClear = true }) { Text("Limpar") }
        }
        HorizontalDivider()
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nada por aqui ainda.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.id }) { entry ->
                    Box(Modifier.clickable { selected = entry }.padding(horizontal = 16.dp)) {
                        CallEntryRow(entry)
                    }
                    HorizontalDivider(Modifier.padding(start = 56.dp))
                }
            }
        }
    }

    selected?.let { e ->
        val whitelisted = SettingsStore.isWhitelisted(e.number) && settings.whitelist.isNotEmpty()
        val blacklisted = SettingsStore.isBlacklisted(e.number) && settings.blacklist.isNotEmpty()
        AlertDialog(
            onDismissRequest = { selected = null },
            title = {
                val contact by rememberContact(e.number)
                Text(contact?.name?.let { "$it\n${PhoneNumbers.pretty(e.number)}" } ?: PhoneNumbers.pretty(e.number))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(e.status.label, fontWeight = FontWeight.SemiBold, color = statusColor(e.status))
                    Text(formatDate(e.timestamp))
                    if (e.detail.isNotBlank()) Text(e.detail, style = MaterialTheme.typography.bodySmall)
                    if (whitelisted) Text("Está na lista de permitidos.", color = AllowedGreen)
                    if (blacklisted) Text("Está na lista de bloqueio.", color = BlockedRed)
                }
            },
            confirmButton = {
                if (e.number.isNotBlank()) {
                    if (!whitelisted) {
                        TextButton(onClick = { SettingsStore.addToWhitelist(e.number); selected = null }) {
                            Text("Sempre permitir")
                        }
                    }
                    if (!blacklisted) {
                        TextButton(onClick = { SettingsStore.addToBlacklist(e.number); selected = null }) {
                            Text("Sempre bloquear")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { CallLogStore.remove(e.id); selected = null }) { Text("Apagar") }
            },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Limpar registro?") },
            text = { Text("As ${shown.size} entradas desta lista serão apagadas. As listas de permitidos/bloqueio não mudam.") },
            confirmButton = {
                TextButton(onClick = {
                    if (shown.size == entries.size) CallLogStore.clear() else shown.forEach { CallLogStore.remove(it.id) }
                    confirmClear = false
                }) { Text("Limpar") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
fun CallEntryRow(entry: CallEntry, compact: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = if (compact) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when {
                entry.status == CallStatus.SILENCED -> Icons.Filled.NotificationsOff
                entry.status.blocked -> Icons.Filled.Block
                else -> Icons.AutoMirrored.Filled.CallReceived
            },
            contentDescription = null,
            tint = statusColor(entry.status),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            val contact by rememberContact(entry.number)
            Text(
                contact?.name ?: PhoneNumbers.pretty(entry.number),
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
            )
            Text(
                if (contact != null) "${PhoneNumbers.pretty(entry.number)} · ${entry.status.label}" else entry.status.label,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor(entry.status),
            )
        }
        Text(
            formatDate(entry.timestamp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

fun statusColor(s: CallStatus) = when {
    s == CallStatus.SILENCED -> SilencedAmber
    s.blocked -> BlockedRed
    else -> AllowedGreen
}

fun formatDate(ts: Long): String =
    SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")).format(Date(ts))
