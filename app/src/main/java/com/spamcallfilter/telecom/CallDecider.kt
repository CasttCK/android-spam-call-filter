package com.spamcallfilter.telecom

import android.app.role.RoleManager
import android.content.Context
import com.spamcallfilter.data.CallLogStore
import com.spamcallfilter.data.CallStatus
import com.spamcallfilter.data.ContactsChecker
import com.spamcallfilter.data.FilterMode
import com.spamcallfilter.data.PhoneNumbers
import com.spamcallfilter.data.SettingsStore

sealed class Decision {
    data class Allow(val status: CallStatus) : Decision()
    data class Block(val status: CallStatus, val detail: String = "") : Decision()
    data object Silence : Decision()
}

/** Regras centrais (seção 3 do PRD). Função pura sobre o estado atual — fácil de testar e de ajustar. */
object CallDecider {
    /** Se a mesma pessoa ligar de novo dentro desta janela após ser barrada, deixa passar. */
    const val REPEAT_WINDOW_MS = 5 * 60 * 1000L

    fun decide(context: Context, number: String?): Decision {
        val s = SettingsStore.current

        // Sem os dois papéis o filtro é considerado desligado (igual ao que a tela mostra).
        if (!s.filterEnabled || !isDefaultDialer(context) || !isScreeningApp(context)) return Decision.Allow(CallStatus.ALLOWED_FILTER_OFF)
        if (SettingsStore.isBlacklisted(number)) return Decision.Block(CallStatus.BLOCKED_BLACKLIST)

        if (number.isNullOrBlank()) {
            return if (s.allowPrivateNumbers) Decision.Allow(CallStatus.ALLOWED_WHITELIST)
            else Decision.Block(CallStatus.BLOCKED_PRIVATE)
        }

        when (ContactsChecker.isInContacts(context, number)) {
            true -> return Decision.Allow(CallStatus.ALLOWED_CONTACT)
            null -> return Decision.Allow(CallStatus.ALLOWED_UNVERIFIED) // na dúvida, nunca bloqueia
            false -> Unit
        }

        if (SettingsStore.isWhitelisted(number)) return Decision.Allow(CallStatus.ALLOWED_WHITELIST)

        // DDD bloqueado: barra sempre (mesmo no modo silenciar e sem a exceção de "quem insistir").
        if (SettingsStore.isDddBlocked(number)) {
            return Decision.Block(CallStatus.BLOCKED_DDD, "DDD ${PhoneNumbers.ddd(number)}")
        }
        // DDD liberado: desconhecidos deste DDD tocam normalmente.
        if (SettingsStore.isDddAllowed(number)) return Decision.Allow(CallStatus.ALLOWED_DDD)

        if (s.allowRepeatedCaller && CallLogStore.recentlyRejected(number, REPEAT_WINDOW_MS)) {
            return Decision.Allow(CallStatus.ALLOWED_REPEAT)
        }

        return when (s.mode) {
            FilterMode.BLOCK -> Decision.Block(CallStatus.BLOCKED_SCREENING)
            FilterMode.SILENCE -> Decision.Silence
        }
    }

    fun isScreeningApp(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true

    fun isDefaultDialer(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_DIALER) == true
}
