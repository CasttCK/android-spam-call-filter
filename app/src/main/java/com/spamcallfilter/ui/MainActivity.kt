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
import androidx.compose.material3.ExperimentalMaterial3Api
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
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refresh() }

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
            if (status.screeningRole || status.dialerRole) openDefaultApps()
            else rm?.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)?.let(roleLauncher::launch)
        },
        requestDialerRole = {
            if (status.dialerRole) openDefaultApps()
            else rm?.createRequestRoleIntent(RoleManager.ROLE_DIALER)?.let(roleLauncher::launch)
        },
    )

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
