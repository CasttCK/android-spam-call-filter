package com.spamcallfilter.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** O que fazer com chamadas de números fora da agenda. */
enum class FilterMode(val label: String, val description: String) {
    BLOCK(
        "Bloquear desconhecidos",
        "Rejeita direto qualquer número fora da agenda e da lista de permitidos."
    ),
    SILENCE(
        "Silenciar desconhecidos",
        "A chamada chega sem tocar nem vibrar. Você atende se quiser."
    ),
}

data class Settings(
    val filterEnabled: Boolean = true,
    val mode: FilterMode = FilterMode.BLOCK,
    val allowPrivateNumbers: Boolean = false,
    val allowRepeatedCaller: Boolean = true,
    val whitelist: Set<String> = emptySet(),
    val blacklist: Set<String> = emptySet(),
    val blockedDdds: Set<String> = emptySet(),
    val allowedDdds: Set<String> = emptySet(),
    val hideVoicemailNotification: Boolean = true,
)

/** Configurações persistidas em SharedPreferences e expostas como StateFlow para a UI. */
object SettingsStore {
    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow(Settings())
    val state: StateFlow<Settings> = _state.asStateFlow()
    val current: Settings get() = _state.value

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        _state.value = Settings(
            filterEnabled = prefs.getBoolean(K_ENABLED, true),
            mode = runCatching { FilterMode.valueOf(prefs.getString(K_MODE, null)!!) }
                .getOrDefault(FilterMode.BLOCK),
            allowPrivateNumbers = prefs.getBoolean(K_PRIVATE, false),
            allowRepeatedCaller = prefs.getBoolean(K_REPEAT, true),
            whitelist = prefs.getStringSet(K_WHITE, null)?.toSet() ?: emptySet(),
            blacklist = prefs.getStringSet(K_BLACK, null)?.toSet() ?: emptySet(),
            blockedDdds = prefs.getStringSet(K_DDD, null)?.toSet() ?: emptySet(),
            allowedDdds = prefs.getStringSet(K_DDD_ALLOW, null)?.toSet() ?: emptySet(),
            hideVoicemailNotification = prefs.getBoolean(K_HIDE_VM, true),
        )
    }

    @Synchronized
    fun update(transform: (Settings) -> Settings) {
        val s = transform(_state.value)
        _state.value = s
        prefs.edit()
            .putBoolean(K_ENABLED, s.filterEnabled)
            .putString(K_MODE, s.mode.name)
            .putBoolean(K_PRIVATE, s.allowPrivateNumbers)
            .putBoolean(K_REPEAT, s.allowRepeatedCaller)
            .putStringSet(K_WHITE, HashSet(s.whitelist))
            .putStringSet(K_BLACK, HashSet(s.blacklist))
            .putStringSet(K_DDD, HashSet(s.blockedDdds))
            .putStringSet(K_DDD_ALLOW, HashSet(s.allowedDdds))
            .putBoolean(K_HIDE_VM, s.hideVoicemailNotification)
            .apply()
    }

    fun isWhitelisted(number: String?) = current.whitelist.any { PhoneNumbers.same(it, number) }
    fun isBlacklisted(number: String?) = current.blacklist.any { PhoneNumbers.same(it, number) }

    fun addToWhitelist(number: String) {
        val key = PhoneNumbers.key(number).ifEmpty { return }
        update { s ->
            s.copy(
                whitelist = s.whitelist + key,
                blacklist = s.blacklist.filterNot { PhoneNumbers.same(it, key) }.toSet(),
            )
        }
    }

    fun addToBlacklist(number: String) {
        val key = PhoneNumbers.key(number).ifEmpty { return }
        update { s ->
            s.copy(
                blacklist = s.blacklist + key,
                whitelist = s.whitelist.filterNot { PhoneNumbers.same(it, key) }.toSet(),
            )
        }
    }

    fun isDddBlocked(number: String?) = PhoneNumbers.ddd(number)?.let { it in current.blockedDdds } == true

    fun isDddAllowed(number: String?) = PhoneNumbers.ddd(number)?.let { it in current.allowedDdds } == true

    private fun validDdd(input: String) =
        PhoneNumbers.digits(input).takeIf { it.length == 2 && it[0] != '0' && it[1] != '0' }

    /** Um DDD fica em só uma das listas: adicionar numa remove da outra. */
    fun addBlockedDdd(input: String) {
        val ddd = validDdd(input) ?: return
        update { s -> s.copy(blockedDdds = s.blockedDdds + ddd, allowedDdds = s.allowedDdds - ddd) }
    }

    fun addAllowedDdd(input: String) {
        val ddd = validDdd(input) ?: return
        update { s -> s.copy(allowedDdds = s.allowedDdds + ddd, blockedDdds = s.blockedDdds - ddd) }
    }

    fun removeBlockedDdd(ddd: String) = update { s -> s.copy(blockedDdds = s.blockedDdds - ddd) }
    fun removeAllowedDdd(ddd: String) = update { s -> s.copy(allowedDdds = s.allowedDdds - ddd) }

    fun removeFromWhitelist(key: String) = update { s -> s.copy(whitelist = s.whitelist - key) }
    fun removeFromBlacklist(key: String) = update { s -> s.copy(blacklist = s.blacklist - key) }

    private const val K_ENABLED = "filter_enabled"
    private const val K_MODE = "mode"
    private const val K_PRIVATE = "allow_private"
    private const val K_REPEAT = "allow_repeat"
    private const val K_WHITE = "whitelist"
    private const val K_BLACK = "blacklist"
    private const val K_DDD = "blocked_ddds"
    private const val K_DDD_ALLOW = "allowed_ddds"
    private const val K_HIDE_VM = "hide_voicemail_notification"
}
