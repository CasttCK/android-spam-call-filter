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

        NumberListSection(
            title = "Sempre bloquear (${settings.blacklist.size})",
            hint = "Bloqueados mesmo que estejam na agenda.",
            numbers = settings.blacklist,
            onAdd = SettingsStore::addToBlacklist,
            onRemove = SettingsStore::removeFromBlacklist,
        )

        TestNumberSection()

        Section("Privacidade") {
            Text(
                "Tudo é processado e guardado apenas neste aparelho. O app não tem acesso à internet.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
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
