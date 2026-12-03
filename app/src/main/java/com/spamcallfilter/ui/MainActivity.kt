package com.spamcallfilter.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SpamFilterTheme { MainScreen() } }
    }
}

/** Permissões em tempo de execução que o app usa (RF01). */
val RUNTIME_PERMISSIONS: List<String> = buildList {
    add(Manifest.permission.READ_CONTACTS)
    add(Manifest.permission.READ_PHONE_STATE)
    add(Manifest.permission.ANSWER_PHONE_CALLS)
    add(Manifest.permission.CALL_PHONE)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}

data class SystemStatus(
    val screeningRole: Boolean,
    val dialerRole: Boolean,
    val missingPermissions: List<String>,
)

fun readSystemStatus(context: Context): SystemStatus {
    val rm = context.getSystemService(RoleManager::class.java)
    return SystemStatus(
        screeningRole = rm?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true,
        dialerRole = rm?.isRoleHeld(RoleManager.ROLE_DIALER) == true,
        missingPermissions = RUNTIME_PERMISSIONS.filter {
            context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(readSystemStatus(context)) }
    val refresh = { status = readSystemStatus(context) }

    // Reavalia papéis/permissões sempre que o usuário volta para o app
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refresh() }
    // Papel pedido por último. Se voltar sem ele, provavelmente o Android bloqueou por
    // "configurações restritas" (app instalado fora da Play Store, Android 13+).
    var pendingRole by rememberSaveable { mutableStateOf<String?>(null) }
    var showRestrictedHelp by rememberSaveable { mutableStateOf(false) }
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refresh()
        val role = pendingRole
        pendingRole = null
        val held = role != null && context.getSystemService(RoleManager::class.java)?.isRoleHeld(role) == true
        if (role != null && !held && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) showRestrictedHelp = true
    }

    val rm = context.getSystemService(RoleManager::class.java)
    // Tela "Apps padrão" do sistema (Telefone, Identificação de chamadas e spam…).
    // Usada quando o papel já é do app: o pedido do RoleManager não abre nada nesse caso.
    val openDefaultApps = {
        val intents = listOf(
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        intents.firstOrNull { runCatching { roleLauncher.launch(it) }.isSuccess }
        Unit
    }
    val actions = SetupActions(
        requestPermissions = {
            if (status.missingPermissions.isNotEmpty()) {
                permLauncher.launch(status.missingPermissions.toTypedArray())
            } else {
                // Tudo concedido: abre a tela de permissões do app para poder revogar/alterar
                roleLauncher.launch(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                )
            }
        },
        requestScreeningRole = {
            if (status.screeningRole) openDefaultApps()
            else rm?.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)?.let { pendingRole = RoleManager.ROLE_CALL_SCREENING; roleLauncher.launch(it) }
        },
        requestDialerRole = {
            if (status.dialerRole) openDefaultApps()
            else rm?.createRequestRoleIntent(RoleManager.ROLE_DIALER)?.let { pendingRole = RoleManager.ROLE_DIALER; roleLauncher.launch(it) }
        },
    )

    if (showRestrictedHelp) {
        RestrictedSettingsDialog(
            onOpenAppInfo = {
                showRestrictedHelp = false
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                )
            },
            onDismiss = { showRestrictedHelp = false },
        )
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Spam Call Filter") }) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Filled.Home, null) }, label = { Text("Início") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.AutoMirrored.Filled.List, null) }, label = { Text("Registro") })
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Filled.Settings, null) }, label = { Text("Ajustes") })
            }
        },
    ) { padding ->
        val mod = Modifier.padding(padding)
        when (tab) {
            0 -> HomeScreen(status, actions, onOpenLog = { tab = 1 }, modifier = mod)
            1 -> LogScreen(modifier = mod)
            else -> SettingsScreen(status, actions, modifier = mod)
        }
    }
}

class SetupActions(
    val requestPermissions: () -> Unit,
    val requestScreeningRole: () -> Unit,
    val requestDialerRole: () -> Unit,
)

/**
 * Android 13+: apps instalados por APK (fora de lojas) têm "configurações restritas" e não podem
 * receber papéis como Telefone padrão até o usuário liberar nas informações do app.
 */
@Composable
private fun RestrictedSettingsDialog(onOpenAppInfo: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Não foi possível definir") },
        text = {
            Text(
                "Se apareceu \"Acesso negado ao app\" ou \"Configuração restrita\", o Android bloqueou " +
                    "porque o app foi instalado fora da Play Store. Para liberar:\n\n" +
                    "1. Toque em \"Abrir informações do app\".\n" +
                    "2. Toque nos três pontos (⋮), no canto superior direito.\n" +
                    "3. Escolha \"Permitir configurações restritas\" e confirme.\n" +
                    "4. Volte aqui e tente de novo.\n\n" +
                    "Não aparece a opção nos três pontos? Em celulares Samsung, desative o " +
                    "\"Bloqueador automático\" (Configurações > Segurança e privacidade), " +
                    "reinstale o app e tente outra vez.",
            )
        },
        confirmButton = { TextButton(onClick = onOpenAppInfo) { Text("Abrir informações do app") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}
