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
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spamcallfilter.data.CallLogStore
import com.spamcallfilter.data.ContactsRepository
import com.spamcallfilter.data.PhoneContact
import com.spamcallfilter.data.SystemCall
import com.spamcallfilter.data.SystemCallLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/** Pedido vindo de fora (ACTION_DIAL / tel:): abre o Teclado com o número preenchido. */
data class DialRequest(val number: String, val id: Long = System.nanoTime())

class MainActivity : ComponentActivity() {
    private val dialRequest = mutableStateOf<DialRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent { SpamFilterTheme { MainScreen(dialRequest.value) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_DIAL || intent?.action == Intent.ACTION_VIEW) {
            dialRequest.value = DialRequest(intent.data?.schemeSpecificPart.orEmpty())
        }
    }
}

private object Tab { const val DIALPAD = 0; const val RECENTS = 1; const val CONTACTS = 2; const val SETTINGS = 3 }

/** Permissões em tempo de execução que o app usa (RF01). */
val RUNTIME_PERMISSIONS: List<String> = buildList {
    add(Manifest.permission.READ_CONTACTS)
    add(Manifest.permission.READ_CALL_LOG)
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
fun MainScreen(dialRequest: DialRequest? = null) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(Tab.DIALPAD) }
    var recentsTab by rememberSaveable { mutableIntStateOf(0) }   // 0 = Chamadas, 1 = Bloqueadas
    var settingsTab by rememberSaveable { mutableIntStateOf(0) }  // 0 = Proteção, 1 = Regras
    var dialNumber by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(dialRequest) {
        dialRequest?.let { dialNumber = it.number; tab = Tab.DIALPAD }
    }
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

    // Agenda e histórico do sistema: recarregados ao voltar para o app e a cada chamada filtrada.
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }
    val filtered by CallLogStore.entries.collectAsStateWithLifecycle()
    var contacts by remember { mutableStateOf<List<PhoneContact>?>(null) }
    var normalCalls by remember { mutableStateOf<List<SystemCall>?>(null) }
    LaunchedEffect(resumeTick, status.missingPermissions) {
        contacts = withContext(Dispatchers.IO) { ContactsRepository.loadAll(context) }
    }
    LaunchedEffect(resumeTick, filtered, status.missingPermissions) {
        normalCalls = withContext(Dispatchers.IO) { SystemCallLog.loadNormal(context, filtered) }
    }

    var focusSearch by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    val recentNumbers = remember(normalCalls) { normalCalls.orEmpty().map { it.number }.filter { it.isNotBlank() } }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            when (tab) {
                                Tab.DIALPAD -> "Telefone"
                                Tab.RECENTS -> "Recentes"
                                Tab.CONTACTS -> "Contatos"
                                else -> "Configurações"
                            },
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    actions = {
                        if (tab == Tab.DIALPAD || tab == Tab.CONTACTS) {
                            IconButton(onClick = { addContact(context, if (tab == Tab.DIALPAD) dialNumber else "") }) {
                                Icon(Icons.Filled.Add, "Novo contato")
                            }
                            IconButton(onClick = { tab = Tab.CONTACTS; focusSearch++ }) {
                                Icon(Icons.Filled.Search, "Pesquisar contatos")
                            }
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "Mais opções") }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Configurações") },
                                    onClick = { menuOpen = false; tab = Tab.SETTINGS; settingsTab = 0 },
                                )
                                DropdownMenuItem(
                                    text = { Text("Chamadas bloqueadas") },
                                    onClick = { menuOpen = false; tab = Tab.RECENTS; recentsTab = 1 },
                                )
                            }
                        }
                    },
                )
                if (tab == Tab.RECENTS) {
                    TabRow(selectedTabIndex = recentsTab) {
                        Tab(recentsTab == 0, { recentsTab = 0 }, text = { Text("Chamadas") })
                        Tab(recentsTab == 1, { recentsTab = 1 }, text = { Text("Bloqueadas") })
                    }
                }
                if (tab == Tab.SETTINGS) {
                    TabRow(selectedTabIndex = settingsTab) {
                        Tab(settingsTab == 0, { settingsTab = 0 }, text = { Text("Proteção") })
                        Tab(settingsTab == 1, { settingsTab = 1 }, text = { Text("Regras") })
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == Tab.DIALPAD, { tab = Tab.DIALPAD },
                    { Icon(Icons.Filled.Dialpad, null) }, label = { Text("Teclado") })
                NavigationBarItem(tab == Tab.RECENTS, { tab = Tab.RECENTS },
                    { Icon(Icons.Filled.History, null) }, label = { Text("Recentes") })
                NavigationBarItem(tab == Tab.CONTACTS, { tab = Tab.CONTACTS },
                    { Icon(Icons.Filled.Contacts, null) }, label = { Text("Contatos") })
                NavigationBarItem(tab == Tab.SETTINGS, { tab = Tab.SETTINGS },
                    { Icon(Icons.Filled.Settings, null) }, label = { Text("Configurações") })
            }
        },
    ) { padding ->
        val mod = Modifier.padding(padding)
        when (tab) {
            Tab.DIALPAD -> DialpadScreen(dialNumber, { dialNumber = it }, contacts.orEmpty(), recentNumbers, mod)
            Tab.RECENTS ->
                if (recentsTab == 0) NormalCallsList(normalCalls, mod)
                else LogScreen(modifier = mod, blockedOnly = true)
            Tab.CONTACTS -> ContactsScreen(contacts, focusSearch, mod)
            else ->
                if (settingsTab == 0) {
                    HomeScreen(status, actions, onOpenLog = { tab = Tab.RECENTS; recentsTab = 1 }, modifier = mod)
                } else {
                    SettingsScreen(status, actions, modifier = mod)
                }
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
