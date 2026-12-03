package com.spamcallfilter.ui

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spamcallfilter.data.CallLogStore
import com.spamcallfilter.data.SettingsStore
import java.util.Calendar

@Composable
fun HomeScreen(
    status: SystemStatus,
    actions: SetupActions,
    onOpenLog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings by SettingsStore.state.collectAsStateWithLifecycle()
    val entries by CallLogStore.entries.collectAsStateWithLifecycle()

    val startOfDay = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val weekAgo = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
    val blockedToday = entries.count { it.status.blocked && it.timestamp >= startOfDay }
    val blockedWeek = entries.count { it.status.blocked && it.timestamp >= weekAgo }
    val blockedTotal = entries.count { it.status.blocked }

    // As 3 etapas da "Configuração do sistema" precisam estar OK.
    val ready = status.missingPermissions.isEmpty() && status.screeningRole && status.dialerRole
    var showSetupNeeded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // RF04 — chave geral
        val on = settings.filterEnabled && ready
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (on) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Shield, null,
                    Modifier.size(40.dp),
                    tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (on) "Filtro ativo" else "Filtro desligado",
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (!ready) "Conclua as 3 etapas da configuração abaixo"
                        else settings.mode.label,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Switch(
                    checked = on,
                    onCheckedChange = { v ->
                        if (ready) SettingsStore.update { it.copy(filterEnabled = v) }
                        else showSetupNeeded = true
                    },
                )
            }
        }

        if (showSetupNeeded) {
            val needPerms = status.missingPermissions.isNotEmpty()
            AlertDialog(
                onDismissRequest = { showSetupNeeded = false },
                title = { Text("Configuração necessária") },
                text = {
                    Text(
                        "Para ativar ou desativar o filtro, o app precisa:\n\n" +
                            (if (needPerms) "• das permissões (contatos, telefone, notificações)\n" else "") +
                            (if (!status.screeningRole) "• ser o app de triagem de chamadas\n" else "") +
                            (if (!status.dialerRole) "• ser definido como app de Telefone padrão\n" else "") +
                            "\nDepois disso o botão fica liberado.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showSetupNeeded = false
                        when {
                            needPerms -> actions.requestPermissions()
                            !status.screeningRole -> actions.requestScreeningRole()
                            else -> actions.requestDialerRole()
                        }
                    }) {
                        Text(
                            when {
                                needPerms -> "Conceder permissões"
                                !status.screeningRole -> "Ativar triagem"
                                else -> "Definir como padrão"
                            },
                        )
                    }
                },
                dismissButton = { TextButton(onClick = { showSetupNeeded = false }) { Text("Agora não") } },
            )
        }

        // Estatísticas
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Bloqueadas", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Hoje", blockedToday, Modifier.weight(1f))
                StatCard("Semana", blockedWeek, Modifier.weight(1f))
                StatCard("Total", blockedTotal, Modifier.weight(1f))
            }
        }

        // RF01 — configuração do sistema
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Configuração do sistema", style = MaterialTheme.typography.titleMedium)
                SetupRow(
                    ok = status.missingPermissions.isEmpty(),
                    title = "Permissões",
                    subtitle = if (status.missingPermissions.isEmpty()) "Todas concedidas"
                    else "Faltam ${status.missingPermissions.size}: " +
                        status.missingPermissions.joinToString { it.substringAfterLast('.') },
                    action = "Conceder", onAction = actions.requestPermissions,
                )
                SetupRow(
                    ok = status.screeningRole,
                    title = "Triagem de chamadas",
                    subtitle = if (status.screeningRole) "App definido como filtro de chamadas"
                    else "Necessário para ligar o filtro.",
                    action = "Ativar", onAction = actions.requestScreeningRole,
                )
                SetupRow(
                    ok = status.dialerRole,
                    title = "Telefone padrão",
                    subtitle = if (status.dialerRole) "Usando a tela de chamada deste app"
                    else "Necessário para ligar o filtro.",
                    action = "Definir", onAction = actions.requestDialerRole,
                )
            }
        }

        // Últimas chamadas (RF05 — prévia)
        Card {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Últimas chamadas", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onOpenLog) { Text("Ver tudo") }
                }
                if (entries.isEmpty()) {
                    Text("Nenhuma chamada interceptada ainda.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    entries.take(5).forEach { CallEntryRow(it, compact = true) }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: Int, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = BlockedRed)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun SetupRow(
    ok: Boolean,
    title: String,
    subtitle: String,
    action: String,
    onAction: () -> Unit,
    warn: Boolean = false,
) {
    // A linha inteira é clicável: mesmo já configurado, abre a tela do sistema para alterar
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onAction).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning, null,
            tint = when {
                ok -> AllowedGreen
                warn -> MaterialTheme.colorScheme.outline
                else -> SilencedAmber
            },
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!ok) {
            FilledTonalButton(onClick = onAction) { Text(action) }
        } else {
            TextButton(onClick = onAction) { Text("Alterar") }
        }
    }
}

