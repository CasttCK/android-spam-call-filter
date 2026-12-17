@file:OptIn(ExperimentalFoundationApi::class)

package com.spamcallfilter.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spamcallfilter.data.CallKind
import com.spamcallfilter.data.ContactInfo
import com.spamcallfilter.data.ContactsRepository
import com.spamcallfilter.data.PhoneContact
import com.spamcallfilter.data.PhoneNumbers
import com.spamcallfilter.data.SettingsStore
import com.spamcallfilter.data.SystemCall

/** Faz a ligação pelo Telecom (o app é o Telefone padrão, então a tela de chamada é a nossa). */
fun placeCall(context: Context, number: String) {
    if (number.isBlank()) return
    if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
        Toast.makeText(context, "Conceda a permissão de ligar em Configurações", Toast.LENGTH_LONG).show()
        return
    }
    try {
        context.getSystemService(TelecomManager::class.java)
            .placeCall(Uri.fromParts("tel", number, null), Bundle())
    } catch (e: SecurityException) {
        Toast.makeText(context, "Sem permissão para ligar", Toast.LENGTH_SHORT).show()
    }
}

// ---------------------------------------------------------------- Ações (contatos / WhatsApp)

/** Abre o editor de contatos do sistema para criar um contato, já com o número preenchido. */
fun addContact(context: Context, number: String = "") {
    val intent = Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
        .putExtra("finishActivityOnSaveCompleted", true)
    if (number.isNotBlank()) intent.putExtra(ContactsContract.Intents.Insert.PHONE, number)
    startSafely(context, intent, "Nenhum app de contatos encontrado")
}

/** Abre o editor do sistema para o contato. */
fun editContact(context: Context, contactId: Long) {
    val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
    val intent = Intent(Intent.ACTION_EDIT).setDataAndType(uri, ContactsContract.Contacts.CONTENT_ITEM_TYPE)
        .putExtra("finishActivityOnSaveCompleted", true)
    startSafely(context, intent, "Nenhum app de contatos encontrado")
}

private const val WHATSAPP_PKG = "com.whatsapp"
private const val WHATSAPP_VOIP_MIME = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"

/**
 * Liga pelo WhatsApp. O WhatsApp não tem API pública de chamada: o caminho que funciona é abrir a
 * linha "Ligação de voz" que ele cria na agenda para contatos que usam WhatsApp. Se o número não
 * tiver essa linha (não está salvo ou não usa WhatsApp), abre a conversa com ele.
 */
fun callWhatsApp(context: Context, number: String) {
    val digits = PhoneNumbers.digits(number)
    if (digits.length < 8) {
        Toast.makeText(context, "Digite um número para ligar pelo WhatsApp", Toast.LENGTH_SHORT).show()
        return
    }
    findWhatsAppCallRow(context, digits)?.let { dataId ->
        val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, WHATSAPP_VOIP_MIME).setPackage(WHATSAPP_PKG)
        if (startSafely(context, intent, null)) return
    }
    val international = when {
        digits.startsWith("55") && digits.length >= 12 -> digits
        digits.startsWith("0") -> "55" + digits.trimStart('0')
        else -> "55$digits"
    }
    Toast.makeText(context, "Abrindo conversa: a ligação direta só funciona para contatos salvos com WhatsApp",
        Toast.LENGTH_LONG).show()
    startSafely(
        context,
        Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$international")).setPackage(WHATSAPP_PKG),
        "WhatsApp não está instalado",
    )
}

private fun findWhatsAppCallRow(context: Context, digits: String): Long? {
    if (!ContactsRepository.hasPermission(context)) return null
    val tail = digits.takeLast(8)
    return runCatching {
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID, ContactsContract.Data.DATA1),
            "${ContactsContract.Data.MIMETYPE} = ?", arrayOf(WHATSAPP_VOIP_MIME), null,
        )?.use { c ->
            while (c.moveToNext()) {
                // DATA1 = "5521987654321@s.whatsapp.net"
                val waDigits = PhoneNumbers.digits(c.getString(1)?.substringBefore('@'))
                if (waDigits.endsWith(tail)) return@use c.getLong(0)
            }
            null
        }
    }.getOrNull()
}

private fun startSafely(context: Context, intent: Intent, errorMessage: String?): Boolean = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    errorMessage?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    false
}

// ---------------------------------------------------------------- Teclado (layout estilo Samsung)

/** Sugestão do teclado: contato da agenda ou número das recentes que não está salvo. */
private sealed class Suggestion {
    data class Contact(val contact: PhoneContact) : Suggestion()
    data class Unsaved(val number: String) : Suggestion()
}

@Composable
fun DialpadScreen(
    number: String,
    onNumberChange: (String) -> Unit,
    contacts: List<PhoneContact>,
    recentNumbers: List<String>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val digits = PhoneNumbers.digits(number)
    val suggestions = remember(digits, contacts, recentNumbers) {
        if (digits.length < 2) return@remember emptyList()
        val fromContacts = contacts.filter { it.matchesDialpad(digits) }.take(30)
        val known = fromContacts.flatMap { c -> c.numbers.map { PhoneNumbers.key(it.number) } }.toSet()
        val unsaved = recentNumbers.asSequence()
            .filter { PhoneNumbers.digits(it).contains(digits) }
            .distinctBy { PhoneNumbers.key(it) }
            .filter { PhoneNumbers.key(it) !in known && contacts.none { c -> c.numbers.any { n -> PhoneNumbers.same(n.number, it) } } }
            .take(10)
            .map { Suggestion.Unsaved(it) }
            .toList()
        fromContacts.map { Suggestion.Contact(it) } + unsaved
    }
    var picking by remember { mutableStateOf<PhoneContact?>(null) }

    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Contatos compatíveis com o que foi digitado (tocar = ligar)
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(suggestions, key = {
                when (it) { is Suggestion.Contact -> "c${it.contact.id}"; is Suggestion.Unsaved -> "n${it.number}" }
            }) { s ->
                when (s) {
                    is Suggestion.Contact -> SuggestionRow(
                        avatar = { ContactAvatar(ContactInfo(s.contact.name, s.contact.photoUri), 48.dp) },
                        title = highlightName(s.contact, digits),
                        trailing = highlightDigits(matchingNumber(s.contact, digits), digits),
                        onClick = { callContact(context, s.contact) { picking = it } },
                    )
                    is Suggestion.Unsaved -> SuggestionRow(
                        avatar = { ContactAvatar(null, 48.dp) },
                        title = highlightDigits(s.number, digits),
                        trailing = AnnotatedString("Não salvo"),
                        onClick = { placeCall(context, s.number) },
                    )
                }
            }
        }

        // Número digitado: grande, diminui conforme cresce
        Box(Modifier.fillMaxWidth().height(96.dp).padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            Text(
                number,
                fontSize = when {
                    number.length <= 10 -> 52.sp
                    number.length <= 14 -> 40.sp
                    else -> 30.sp
                },
                fontWeight = FontWeight.Light,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }

        // Teclas: só texto, sem círculo
        val keys = listOf(
            "1" to null, "2" to "ABC", "3" to "DEF",
            "4" to "GHI", "5" to "JKL", "6" to "MNO",
            "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
            "*" to null, "0" to "+", "#" to null,
        )
        keys.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                row.forEach { (k, sub) ->
                    DialKey(
                        digit = k,
                        sub = sub,
                        voicemailIcon = k == "1",
                        modifier = Modifier.weight(1f),
                        onClick = { onNumberChange(number + k) },
                        onLongClick = when (k) {
                            "0" -> ({ onNumberChange(number + "+") })
                            "1" -> ({ if (number.isEmpty()) callVoicemail(context) else onNumberChange(number + "1") })
                            else -> null
                        },
                    )
                }
            }
        }

        // Linha de baixo: WhatsApp | Ligar | Apagar
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                IconButton(onClick = { callWhatsApp(context, number) }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Chat, "Ligar pelo WhatsApp",
                        Modifier.size(32.dp), tint = AllowedGreen)
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                FilledIconButton(
                    onClick = { placeCall(context, number) },
                    modifier = Modifier.size(80.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = SamsungCallGreen, contentColor = Color.White,
                    ),
                ) { Icon(Icons.Filled.Call, "Ligar", Modifier.size(36.dp)) }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (number.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = { onNumberChange(number.dropLast(1)) },
                                onLongClick = { onNumberChange("") },
                            ),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Filled.Backspace, "Apagar (segure para limpar)", Modifier.size(30.dp)) }
                }
            }
        }
    }
    picking?.let { NumberPicker(it, onDismiss = { picking = null }) }
}

private val SamsungCallGreen = Color(0xFF1DB86C)
private val MatchGreen = Color(0xFF3DDC97)

@Composable
private fun DialKey(
    digit: String,
    sub: String?,
    voicemailIcon: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    Column(
        modifier
            .height(78.dp)
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(digit, fontSize = 36.sp, fontWeight = FontWeight.Light, lineHeight = 38.sp)
        when {
            voicemailIcon -> Icon(Icons.Filled.Voicemail, "Correio de voz (segure)", Modifier.height(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
            sub != null -> Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 15.sp)
            else -> Spacer(Modifier.height(15.dp))
        }
    }
}

@Composable
private fun SuggestionRow(
    avatar: @Composable () -> Unit,
    title: AnnotatedString,
    trailing: AnnotatedString,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        avatar()
        Spacer(Modifier.size(20.dp))
        Text(title, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.size(12.dp))
        Text(trailing, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** O número do contato que bate com o digitado (ou o primeiro). */
private fun matchingNumber(c: PhoneContact, digits: String): String =
    c.numbers.firstOrNull { PhoneNumbers.digits(it.number).contains(digits) }?.number ?: c.numbers.first().number

/** Mostra o número só com dígitos (e "+"), com o trecho digitado em verde. */
private fun highlightDigits(number: String, digits: String): AnnotatedString {
    val shown = (if (number.trim().startsWith("+")) "+" else "") + PhoneNumbers.digits(number)
    val i = if (digits.isEmpty()) -1 else shown.indexOf(digits)
    return buildAnnotatedString {
        append(shown)
        if (i >= 0) addStyle(SpanStyle(color = MatchGreen), i, i + digits.length)
    }
}

/** Destaca no nome as letras que batem com as teclas digitadas (busca T9). */
private fun highlightName(c: PhoneContact, digits: String): AnnotatedString = buildAnnotatedString {
    append(c.name)
    if (c.t9Name.length != c.name.length) return@buildAnnotatedString
    var start = 0
    c.t9Name.split(' ').forEach { word ->
        if (word.startsWith(digits)) {
            addStyle(SpanStyle(color = MatchGreen), start, start + digits.length)
            return@buildAnnotatedString
        }
        start += word.length + 1
    }
}

/** Segurar o 1: liga para o correio de voz. */
private fun callVoicemail(context: Context) {
    if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return
    runCatching {
        context.getSystemService(TelecomManager::class.java)
            .placeCall(Uri.fromParts("voicemail", "", null), Bundle())
    }
}

// ---------------------------------------------------------------- Contatos

@Composable
fun ContactsScreen(contacts: List<PhoneContact>?, focusSearch: Int = 0, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<PhoneContact?>(null) }
    val filtered = remember(query, contacts) { contacts.orEmpty().filter { it.matches(query) } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(focusSearch) { if (focusSearch > 0) runCatching { focus.requestFocus() } }

    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("Pesquisar contatos") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
        )
        when {
            !ContactsRepository.hasPermission(context) ->
                EmptyMessage("Permita o acesso aos contatos em Configurações.")
            contacts == null -> EmptyMessage("Carregando…")
            filtered.isEmpty() ->
                EmptyMessage(if (query.isBlank()) "Nenhum contato com telefone." else "Nenhum resultado.")
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
                var lastInitial: Char? = null
                filtered.forEach { c ->
                    val initial = c.name.firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() } ?: '#'
                    if (query.isBlank() && initial != lastInitial) {
                        lastInitial = initial
                        item(key = "h_$initial") {
                            Text(
                                initial.toString(),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
                            )
                        }
                    }
                    // Tocar no contato abre o menu de ações (não liga direto)
                    item(key = c.id) { ContactRow(c, onClick = { selected = c }) }
                }
            }
        }
    }
    selected?.let { ContactActionsSheet(it, onDismiss = { selected = null }) }
}

/** Menu do contato: ligar (por número), WhatsApp e editar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContactActionsSheet(c: PhoneContact, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ContactAvatar(ContactInfo(c.name, c.photoUri), 72.dp)
            Spacer(Modifier.height(8.dp))
            Text(c.name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(8.dp))
            c.numbers.forEach { n ->
                ListItem(
                    headlineContent = { Text(PhoneNumbers.pretty(n.number)) },
                    supportingContent = { Text(n.label) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { onDismiss(); callWhatsApp(context, n.number) }) {
                                Icon(Icons.AutoMirrored.Filled.Chat, "WhatsApp", Modifier.size(24.dp),
                                    tint = AllowedGreen)
                            }
                            IconButton(onClick = { onDismiss(); placeCall(context, n.number) }) {
                                Icon(Icons.Filled.Call, "Ligar", tint = AllowedGreen)
                            }
                        }
                    },
                    modifier = Modifier.clickable { onDismiss(); placeCall(context, n.number) },
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            ListItem(
                leadingContent = { Icon(Icons.Filled.Call, null, tint = AllowedGreen) },
                headlineContent = { Text(if (c.numbers.size == 1) "Ligar" else "Ligar para o principal") },
                modifier = Modifier.clickable { onDismiss(); placeCall(context, c.numbers.first().number) },
            )
            ListItem(
                leadingContent = { Icon(Icons.Filled.Edit, null) },
                headlineContent = { Text("Editar contato") },
                modifier = Modifier.clickable { onDismiss(); editContact(context, c.id) },
            )
        }
    }
}

/** Um número só: liga direto. Vários: pergunta qual. */
private fun callContact(context: Context, c: PhoneContact, ask: (PhoneContact) -> Unit) {
    if (c.numbers.size == 1) placeCall(context, c.numbers[0].number) else ask(c)
}

@Composable
private fun ContactRow(c: PhoneContact, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { ContactAvatar(ContactInfo(c.name, c.photoUri), 44.dp) },
        headlineContent = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val first = c.numbers.first()
            val more = if (c.numbers.size > 1) "  +${c.numbers.size - 1}" else ""
            Text("${first.label} · ${PhoneNumbers.pretty(first.number)}$more", maxLines = 1)
        },
    )
}

@Composable
private fun NumberPicker(c: PhoneContact, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(c.name) },
        text = {
            Column {
                c.numbers.forEach { n ->
                    ListItem(
                        modifier = Modifier.clickable { onDismiss(); placeCall(context, n.number) },
                        headlineContent = { Text(PhoneNumbers.pretty(n.number)) },
                        supportingContent = { Text(n.label) },
                        trailingContent = { Icon(Icons.Filled.Call, "Ligar", tint = AllowedGreen) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ---------------------------------------------------------------- Recentes (chamadas comuns)

@Composable
fun NormalCallsList(calls: List<SystemCall>?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf<SystemCall?>(null) }
    when {
        !com.spamcallfilter.data.SystemCallLog.hasPermission(context) ->
            EmptyMessage("Permita o acesso ao histórico de chamadas em Configurações.", modifier)
        calls == null -> EmptyMessage("Carregando…", modifier)
        calls.isEmpty() -> EmptyMessage("Nenhuma ligação ainda.", modifier)
        else -> LazyColumn(modifier.fillMaxSize()) {
            items(calls, key = { it.id }) { call ->
                SystemCallRow(call, onClick = { selected = call }, onCall = { placeCall(context, call.number) })
                HorizontalDivider(Modifier.padding(start = 72.dp))
            }
        }
    }
    selected?.let { call ->
        val contact by rememberContact(call.number)
        val name = contact?.name ?: call.cachedName
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(name?.let { "$it\n${PhoneNumbers.pretty(call.number)}" } ?: PhoneNumbers.pretty(call.number)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(kindLabel(call.kind), fontWeight = FontWeight.SemiBold, color = kindColor(call.kind))
                    Text(formatDate(call.date))
                    if (call.durationSec > 0) Text("Duração: ${formatDuration(call.durationSec)}")
                }
            },
            confirmButton = {
                if (call.number.isNotBlank()) {
                    TextButton(onClick = { selected = null; placeCall(context, call.number) }) { Text("Ligar") }
                    if (contact == null) {
                        TextButton(onClick = { SettingsStore.addToBlacklist(call.number); selected = null }) {
                            Text("Bloquear número")
                        }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Fechar") } },
        )
    }
}

@Composable
private fun SystemCallRow(call: SystemCall, onClick: () -> Unit, onCall: () -> Unit) {
    val contact by rememberContact(call.number)
    val name = contact?.name ?: call.cachedName
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { ContactAvatar(contact, 44.dp) },
        headlineContent = {
            Text(
                name ?: PhoneNumbers.pretty(call.number),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (call.kind == CallKind.MISSED) BlockedRed else MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(kindIcon(call.kind), null, Modifier.size(16.dp), tint = kindColor(call.kind))
                Spacer(Modifier.size(6.dp))
                Text(
                    (if (name != null) PhoneNumbers.pretty(call.number) + " · " else "") + formatDate(call.date),
                    maxLines = 1,
                )
            }
        },
        trailingContent = {
            if (call.number.isNotBlank()) {
                IconButton(onClick = onCall) { Icon(Icons.Filled.Call, "Ligar", tint = AllowedGreen) }
            }
        },
    )
}

private fun kindIcon(k: CallKind) = when (k) {
    CallKind.OUTGOING -> Icons.AutoMirrored.Filled.CallMade
    CallKind.MISSED -> Icons.AutoMirrored.Filled.CallMissed
    CallKind.REJECTED -> Icons.Filled.CallEnd
    else -> Icons.AutoMirrored.Filled.CallReceived
}

private fun kindLabel(k: CallKind) = when (k) {
    CallKind.INCOMING -> "Recebida"
    CallKind.OUTGOING -> "Efetuada"
    CallKind.MISSED -> "Perdida"
    CallKind.REJECTED -> "Recusada"
    CallKind.OTHER -> "Chamada"
}

private fun kindColor(k: CallKind) = when (k) {
    CallKind.MISSED, CallKind.REJECTED -> BlockedRed
    CallKind.OUTGOING -> Color(0xFF1565C0)
    else -> AllowedGreen
}

private fun formatDuration(sec: Long): String =
    if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec % 3600 / 60, sec % 60)
    else "%d:%02d".format(sec / 60, sec % 60)

@Composable
private fun EmptyMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
