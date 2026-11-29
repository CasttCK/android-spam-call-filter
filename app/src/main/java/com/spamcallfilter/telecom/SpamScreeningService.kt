package com.spamcallfilter.telecom

import android.telecom.Call
import android.telecom.CallScreeningService
import com.spamcallfilter.data.CallLogStore
import com.spamcallfilter.data.SettingsStore

/**
 * Chamado pelo sistema para cada chamada recebida, ANTES de tocar (orientado a evento, RNF03).
 * Precisa do papel ROLE_CALL_SCREENING (ou ROLE_DIALER).
 */
class SpamScreeningService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(details, allow())
            return
        }

        val number = details.handle?.schemeSpecificPart
        val decision = try {
            SettingsStore.init(applicationContext)
            CallDecider.decide(applicationContext, number)
        } catch (e: Exception) {
            Decision.Allow(com.spamcallfilter.data.CallStatus.ALLOWED_UNVERIFIED) // falha segura
        }

        when (decision) {
            is Decision.Allow -> {
                CallLogStore.add(number, decision.status)
                respondToCall(details, allow())
            }
            is Decision.Block -> {
                CallLogStore.add(number, decision.status, decision.detail)
                respondToCall(
                    details,
                    CallResponse.Builder()
                        .setDisallowCall(true)
                        .setRejectCall(true)
                        .setSkipCallLog(false)
                        .setSkipNotification(true)
                        .build()
                )
            }
            Decision.Silence -> {
                CallLogStore.add(number, com.spamcallfilter.data.CallStatus.SILENCED)
                CallVerdicts.mark(number, Verdict.SILENCE)
                respondToCall(details, CallResponse.Builder().setSilenceCall(true).build())
            }
        }
    }

    private fun allow() = CallResponse.Builder().build()
}
