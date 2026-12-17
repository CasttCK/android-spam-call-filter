package com.spamcallfilter.ui

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spamcallfilter.data.PhoneNumbers
import com.spamcallfilter.telecom.CallManager
import com.spamcallfilter.telecom.CallUiState
import com.spamcallfilter.telecom.Phase
import kotlinx.coroutines.delay

/** Tela de chamada no estilo do discador Samsung. Fecha sozinha quando a chamada termina. */
class InCallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val state by CallManager.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.call, state.phase) {
                if (state.call == null || state.phase == Phase.ENDED) finish()
            }
            InCallScreen(state)
        }
    }
}

// Paleta fixa (a tela de chamada é sempre escura, como a da Samsung)
private val BgTop = Color(0xFF8E4E4C)
private val BgBottom = Color(0xFF4A3424)
private val Panel = Color(0xF02A1A18)
private val OnDark = Color.White
private val OnDarkDim = Color(0x99FFFFFF)
private val Disabled = Color(0x55FFFFFF)
private val EndRed = Color(0xFFE0352B)
private val AnswerGreen = Color(0xFF2EAD4B)

@Composable
private fun InCallScreen(s: CallUiState) {
    var keypadOpen by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgTop, BgBottom)))
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Header(s, typedDigits = if (keypadOpen) typed else "")
            Spacer(Modifier.weight(1f))

            val ringing = s.phase == Phase.RINGING
            if (ringing) {
                IncomingButtons()
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(40.dp))
                        .background(Panel)
                        .padding(vertical = 28.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (keypadOpen) {
                        Keypad { k -> typed += k; CallManager.pressKey(k) }
                    } else {
                        ControlGrid(
                            s,
                            onAddCall = {
                                context.startActivity(
                                    Intent(Intent.ACTION_DIAL).setClass(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            },
                            onKeypad = { keypadOpen = true },
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircleAction(Icons.Filled.CallEnd, "Desligar", EndRed, 88.dp) { CallManager.hangup() }
                        if (keypadOpen) {
                            TextButton(
                                onClick = { keypadOpen = false },
                                modifier = Modifier.align(Alignment.CenterEnd),
                            ) { Text("Ocultar", color = OnDark, fontSize = 16.sp) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun Header(s: CallUiState, typedDigits: String) {
    val contact by rememberContact(s.number)
    Spacer(Modifier.height(32.dp))
    Text(statusText(s), color = OnDarkDim, fontSize = 16.sp)
    Spacer(Modifier.height(20.dp))
    if (typedDigits.isNotEmpty()) {
        // Com o teclado aberto, mostra os dígitos digitados (como no Samsung)
        Text(typedDigits, color = OnDark, fontSize = 36.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    ContactAvatar(contact, 112.dp)
    Spacer(Modifier.height(16.dp))
    Text(
        contact?.name ?: PhoneNumbers.pretty(s.number),
        color = OnDark, fontSize = 32.sp, fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    if (contact != null) {
        Spacer(Modifier.height(4.dp))
        Text(PhoneNumbers.pretty(s.number), color = OnDarkDim, fontSize = 18.sp)
    }
}

@Composable
private fun statusText(s: CallUiState): String {
    // Cronômetro da chamada ativa
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.phase) {
        while (s.phase == Phase.ACTIVE) { now = System.currentTimeMillis(); delay(1000) }
    }
    return when (s.phase) {
        Phase.RINGING -> "Chamada recebida"
        Phase.DIALING -> "Chamando…"
        Phase.HOLDING -> "Em espera"
        Phase.ENDED -> "Chamada encerrada"
        Phase.ACTIVE -> if (s.connectedAt > 0) {
            val sec = ((now - s.connectedAt) / 1000).coerceAtLeast(0)
            if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60)
            else "%02d:%02d".format(sec / 60, sec % 60)
        } else "Em chamada"
    }
}

@Composable
private fun ControlGrid(s: CallUiState, onAddCall: () -> Unit, onKeypad: () -> Unit) {
    val live = s.phase == Phase.ACTIVE || s.phase == Phase.HOLDING
    Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
        Row(Modifier.fillMaxWidth()) {
            GridButton(Icons.Filled.Add, "Adicionar\nchamada", enabled = live, onClick = onAddCall)
            GridButton(
                Icons.Filled.Pause,
                if (s.phase == Phase.HOLDING) "Retomar\nchamada" else "Colocar chamada\nem espera",
                enabled = live && s.canHold, active = s.phase == Phase.HOLDING,
            ) { CallManager.toggleHold() }
            GridButton(
                Icons.Filled.Bluetooth, "Bluetooth",
                enabled = s.bluetoothAvailable, active = s.bluetooth,
            ) { CallManager.toggleBluetooth() }
        }
        Row(Modifier.fillMaxWidth()) {
            GridButton(Icons.AutoMirrored.Filled.VolumeUp, "Viva-voz", active = s.speaker) { CallManager.toggleSpeaker() }
            GridButton(Icons.Filled.MicOff, "Silenciar", enabled = s.phase != Phase.HOLDING, active = s.muted) {
                CallManager.toggleMute()
            }
            GridButton(Icons.Filled.Dialpad, "Teclado", enabled = s.phase == Phase.ACTIVE, onClick = onKeypad)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.GridButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (!enabled) Disabled else OnDark
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Ativo = círculo claro atrás do ícone (como o realce do Samsung)
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(if (active) Color(0x40FFFFFF) else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(34.dp), tint = tint) }
        Spacer(Modifier.height(8.dp))
        Text(label, color = tint, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 19.sp)
    }
}

@Composable
private fun Keypad(onKey: (Char) -> Unit) {
    val rows = listOf("123", "456", "789", "*0#")
    val sub = mapOf('2' to "ABC", '3' to "DEF", '4' to "GHI", '5' to "JKL", '6' to "MNO",
        '7' to "PQRS", '8' to "TUV", '9' to "WXYZ", '0' to "+")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { k ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { onKey(k) }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(k.toString(), color = OnDark, fontSize = 30.sp)
                        Text(sub[k] ?: " ", color = OnDarkDim, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun IncomingButtons() {
    Row(Modifier.fillMaxWidth().padding(bottom = 32.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircleAction(Icons.Filled.CallEnd, "Recusar", EndRed, 80.dp) { CallManager.hangup() }
            Spacer(Modifier.height(8.dp))
            Text("Recusar", color = OnDark)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircleAction(Icons.Filled.Call, "Atender", AnswerGreen, 80.dp) { CallManager.answer() }
            Spacer(Modifier.height(8.dp))
            Text("Atender", color = OnDark)
        }
    }
}

@Composable
private fun CircleAction(icon: ImageVector, label: String, color: Color, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(size * 0.42f), tint = Color.White) }
}
