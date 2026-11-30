package com.spamcallfilter.telecom

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import com.spamcallfilter.R
import com.spamcallfilter.data.SettingsStore

/**
 * Quando há um app de Telefone padrão que trata SHOW_VOICEMAIL_NOTIFICATION, o sistema
 * deixa de mostrar o próprio aviso "Novo correio de voz" e passa a decisão para nós.
 * Com a opção ligada, simplesmente ignoramos; desligada, mostramos um aviso equivalente.
 */
class VoicemailNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_SHOW_VOICEMAIL_NOTIFICATION) return
        SettingsStore.init(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        val count = intent.getIntExtra(TelephonyManager.EXTRA_NOTIFICATION_COUNT, 0)
        if (SettingsStore.current.hideVoicemailNotification || count <= 0) {
            nm.cancel(ID_VOICEMAIL)
            return
        }
        nm.createNotificationChannel(
            NotificationChannel(CH_VOICEMAIL, "Correio de voz", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val n = Notification.Builder(context, CH_VOICEMAIL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Novo correio de voz")
            .setContentText(if (count == 1) "1 recado na caixa postal" else "$count recados na caixa postal")
            .setNumber(count)
            .build()
        runCatching { nm.notify(ID_VOICEMAIL, n) }
    }

    private companion object {
        const val CH_VOICEMAIL = "voicemail"
        const val ID_VOICEMAIL = 1002
    }
}
