package com.spamcallfilter.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spamcallfilter.data.FilterMode
import com.spamcallfilter.data.PhoneNumbers
import com.spamcallfilter.data.SettingsStore
import com.spamcallfilter.telecom.CallDecider
import com.spamcallfilter.telecom.Decision
import com.spamcallfilter.data.ContactsChecker
import androidx.compose.ui.platform.LocalContext
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton

@Composable
fun SettingsScreen(status: SystemStatus, actions: SetupActions, modifier: Modifier = Modifier) {
    val settings by SettingsStore.state.collectAsStateWithLifecycle()

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Section("Números fora da agenda") {
            FilterMode.entries.forEach { mode ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = settings.mode == mode,
                            role = Role.RadioButton,
                            onClick = { SettingsStore.update { it.copy(mode = mode) } },
                        )
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    RadioButton(selected = settings.mode == mode, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                        Text(mode.description, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        GroupHeader("Liberar", "Regras que deixam a ligação tocar.", AllowedGreen)

        Section("Exceções") {
            ToggleRow(
                "Liberar quem insistir",
                "Se um número barrado ligar de novo em até ${CallDecider.REPEAT_WINDOW_MS / 60_000} min, deixa tocar " +
                    "(robôs raramente repetem o mesmo número; pessoas sim).",
                settings.allowRepeatedCaller,
            ) { v -> SettingsStore.update { it.copy(allowRepeatedCaller = v) } }
            ToggleRow(
                "Permitir números ocultos",
                "Chamadas sem identificação de número.",
                settings.allowPrivateNumbers,
            ) { v -> SettingsStore.update { it.copy(allowPrivateNumbers = v) } }
        }

        NumberListSection(
            title = "Sempre permitir (${settings.whitelist.size})",
            hint = "Ex.: banco, entregas, escola. Sempre tocam, mesmo fora da agenda.",
            numbers = settings.whitelist,
            onAdd = SettingsStore::addToWhitelist,
            onRemove = SettingsStore::removeFromWhitelist,
        )

        DddSection(
            title = "Liberar por DDD",
            hint = "Números fora da agenda destes DDDs tocam normalmente (ex.: o DDD da sua cidade). " +
                "A lista \"Sempre bloquear\" continua valendo.",
            ddds = settings.allowedDdds,
            onAdd = SettingsStore::addAllowedDdd,
            onRemove = SettingsStore::removeAllowedDdd,
        )

        GroupHeader("Bloquear", "Regras que barram a ligação.", BlockedRed)

        NumberListSection(
            title = "Sempre bloquear (${settings.blacklist.size})",
            hint = "Bloqueados mesmo que estejam na agenda.",
            numbers = settings.blacklist,
            onAdd = SettingsStore::addToBlacklist,
            onRemove = SettingsStore::removeFromBlacklist,
        )

        DddSection(
            title = "Bloquear por DDD",
            hint = "Barra ligações de números fora da agenda vindos destes DDDs. Contatos e a lista " +
                "\"Sempre permitir\" continuam tocando.",
            ddds = settings.blockedDdds,
            onAdd = SettingsStore::addBlockedDdd,
            onRemove = SettingsStore::removeBlockedDdd,
        )

        GroupHeader("Outros", null, MaterialTheme.colorScheme.onSurfaceVariant)

        VoicemailSection()

        TestNumberSection()

        Section("Privacidade") {
            Text(
                "Tudo é processado e guardado apenas neste aparelho. O app não tem acesso à internet.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Título de grupo (Liberar / Bloquear / Outros) acima dos cartões. */
@Composable
private fun GroupHeader(title: String, subtitle: String?, color: Color) {
    Column(Modifier.padding(top = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(Modifier.padding(top = 6.dp), color = color.copy(alpha = 0.4f))
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** Diagnóstico: mostra o que o app faria com um número, sem precisar receber uma ligação. */
@Composable
private fun TestNumberSection() {
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    Section("Testar um número") {
        Text(
            "Digite um número (ex.: de um contato) para ver se ele tocaria ou seria barrado.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it; result = null },
                label = { Text("Número") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.weight(1f),
            )
            TextButton(enabled = input.isNotBlank(), onClick = {
                val inContacts = when (ContactsChecker.isInContacts(context, input)) {
                    true -> "sim"; false -> "não"; null -> "não foi possível ler a agenda"
                }
                val verdict = when (val d = CallDecider.decide(context, input)) {
                    is Decision.Allow -> "TOCA — ${d.status.label}"
                    is Decision.Block -> "BLOQUEADA — ${d.status.label}" + if (d.detail.isNotBlank()) " (${d.detail})" else ""
                    Decision.Silence -> "CHEGA SEM TOCAR — Silenciada"
                }
                result = "Na agenda: $inContacts\nResultado: $verdict"
            }) { Text("Testar") }
        }
        result?.let {
            Text(it, color = if (it.contains("TOCA")) AllowedGreen else BlockedRed)
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun NumberListSection(
    title: String,
    hint: String,
    numbers: Set<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    Section(title) {
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Número com DDD") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                enabled = PhoneNumbers.digits(input).length >= 8,
                onClick = { onAdd(input); input = "" },
            ) { Text("Adicionar") }
        }
        numbers.sorted().forEach { n ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(PhoneNumbers.pretty(n), modifier = Modifier.weight(1f))
                IconButton(onClick = { onRemove(n) }) { Icon(Icons.Filled.Close, "Remover") }
            }
        }
    }
}

/**
 * A caixa postal é um desvio de chamada feito pela operadora: o app não consegue barrá-la
 * chamada a chamada. O que dá para fazer é enviar os códigos GSM (MMI) que ligam/desligam o desvio.
 */
@Composable
private fun VoicemailSection() {
    val context = LocalContext.current
    var confirm by rememberSaveable { mutableStateOf(false) }
    val settings by SettingsStore.state.collectAsStateWithLifecycle()
    Section("Caixa postal") {
        Text(
            "Ligações barradas costumam cair na caixa postal da operadora, e o robô deixa recado. " +
                "Desativar a caixa postal impede isso, mas vale para TODAS as ligações (inclusive contatos) " +
                "e também desliga qualquer desvio de chamada que você tenha configurado.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ToggleRow(
            "Ocultar aviso de correio de voz",
            "Esconde a notificação \"Novo correio de voz\" (funciona com este app como Telefone padrão). " +
                "Os recados continuam na operadora, só deixam de aparecer.",
            settings.hideVoicemailNotification,
        ) { v -> SettingsStore.update { it.copy(hideVoicemailNotification = v) } }
        Button(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Desativar caixa postal")
        }
        OutlinedButton(onClick = { sendMmi(context, CHECK_VOICEMAIL) }, modifier = Modifier.fillMaxWidth()) {
            Text("Verificar se está ativa")
        }
        Text(
            "Para reativar, use o código ou o app da sua operadora (ex.: Vivo *8486, Claro/TIM *144).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Desativar caixa postal?") },
            text = { Text("Será enviado o código $DISABLE_ALL_FORWARDING para a operadora. Ninguém mais poderá deixar recado.") },
            confirmButton = {
                TextButton(onClick = { confirm = false; sendMmi(context, DISABLE_ALL_FORWARDING) }) { Text("Desativar") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

private const val DISABLE_ALL_FORWARDING = "##002#"
private const val CHECK_VOICEMAIL = "*#62#"

/** Envia o código direto (somos o discador padrão); sem permissão, abre o discador com o código preenchido. */
private fun sendMmi(context: Context, code: String) {
    val uri = Uri.fromParts("tel", code, null)
    if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
        try {
            context.getSystemService(TelecomManager::class.java).placeCall(uri, Bundle())
            return
        } catch (_: SecurityException) { }
    }
    context.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun DddSection(
    title: String,
    hint: String,
    ddds: Set<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    val valid = input.length == 2 && input[0] != '0' && input[1] != '0'
    Section("$title (${ddds.size})") {
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { v -> input = v.filter { it.isDigit() }.take(2) },
                label = { Text("DDD (ex.: 11)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            TextButton(enabled = valid, onClick = { onAdd(input); input = "" }) {
                Text("Adicionar")
            }
        }
        ddds.sorted().forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("DDD $d", modifier = Modifier.weight(1f))
                IconButton(onClick = { onRemove(d) }) { Icon(Icons.Filled.Close, "Remover") }
            }
        }
    }
}
