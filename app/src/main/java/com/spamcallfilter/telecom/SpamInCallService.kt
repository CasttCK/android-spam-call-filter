package com.spamcallfilter.telecom

import android.content.Intent
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import com.spamcallfilter.data.CallLogStore
import com.spamcallfilter.data.SettingsStore
import com.spamcallfilter.ui.InCallActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Vinculado pelo sistema quando o app é o Telefone padrão (ROLE_DIALER).
 * Gerencia todas as chamadas: tela de chamada, toque e chamadas silenciadas.
 */
class SpamInCallService : InCallService() {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val silenced = HashSet<Call>()

    override fun onCreate() {
        super.onCreate()
        SettingsStore.init(applicationContext)
        CallLogStore.init(applicationContext)
        CallManager.service = this
        CallManager.reset() // descarta qualquer estado de uma instância anterior do serviço
    }

    override fun onDestroy() {
        Ringer.stop()
        scope.cancel()
        if (CallManager.service == this) CallManager.service = null
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        val number = call.details.handle?.schemeSpecificPart.orEmpty()

        // Usa a direção (e não só o estado) para reconhecer chamadas recebidas: em alguns aparelhos
        // a chamada chega aqui ainda em STATE_NEW e antes era tratada como "efetuada" — sem tocar.
        val incoming = call.details.callDirection == Call.Details.DIRECTION_INCOMING &&
            call.state != Call.STATE_ACTIVE && call.state != Call.STATE_HOLDING
        if (!incoming) {
            // Chamada efetuada (ou já em andamento)
            CallManager.track(call)
            showInCallUi()
            Notifications.show(this, Notifications.ID_CALL, Notifications.ongoing(this, number))
            return
        }

        // "Ocupado" = existe OUTRA chamada viva neste serviço. Antes usava o estado global do
        // CallManager, que podia guardar uma chamada antiga já encerrada e fazer a próxima chamada
        // (mesmo de um contato) cair como "em espera", sem tocar.
        val busy = calls.any { it != call && it.state != Call.STATE_DISCONNECTED }
        if (!busy) CallManager.reset()
        val verdict = CallVerdicts.consume(number)

        // Já existe outra chamada em curso: aparece como "em espera"
        if (busy) {
            if (verdict == Verdict.SILENCE) silenced += call
            Notifications.show(
                this, Notifications.ID_CALL + 1,
                Notifications.incoming(this, number, "Chamada em espera", withActions = false, fullScreen = false),
            )
            return
        }

        when (verdict) {
            Verdict.SILENCE -> {
                // Chega sem tocar: só aparece a notificação (sem tela cheia).
                CallManager.track(call)
                Notifications.show(this, Notifications.ID_CALL, Notifications.incoming(this, number, "Chamada silenciada", fullScreen = false))
            }
            null -> {
                CallManager.track(call)
                ringForUser(number)
            }
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        silenced.remove(call)
        val wasMain = CallManager.state.value.call == call
        CallManager.untrack(call)
        if (wasMain) {
            Ringer.stop()
            Notifications.cancel(this, Notifications.ID_CALL)
            // Se havia uma chamada em espera, ela passa a ser a principal
            calls.firstOrNull { it != call }?.let { next ->
                CallManager.track(next)
                Notifications.cancel(this, Notifications.ID_CALL + 1)
                val n = next.details.handle?.schemeSpecificPart.orEmpty()
                if (next.state == Call.STATE_RINGING) {
                    if (next in silenced) {
                        Notifications.show(this, Notifications.ID_CALL, Notifications.incoming(this, n, "Chamada silenciada", fullScreen = false))
                    } else {
                        ringForUser(n)
                    }
                }
            }
        } else {
            Notifications.cancel(this, Notifications.ID_CALL + 1)
        }
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        CallManager.onAudioStateChanged(audioState)
    }

    /** Toca e mostra a tela de chamada recebida. */
    fun ringForUser(number: String, title: String = "Chamada recebida") {
        Ringer.start(this)
        Notifications.show(this, Notifications.ID_CALL, Notifications.incoming(this, number, title))
        showInCallUi()
    }

    fun showInCallUi() {
        runCatching {
            startActivity(
                Intent(this, InCallActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            )
        }
    }

}
