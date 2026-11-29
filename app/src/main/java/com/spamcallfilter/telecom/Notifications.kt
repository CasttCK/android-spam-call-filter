package com.spamcallfilter.telecom

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.spamcallfilter.R
import com.spamcallfilter.data.PhoneNumbers
import com.spamcallfilter.ui.InCallActivity

object Notifications {
    const val CH_CALL = "incoming_call"
    const val ID_CALL = 1001

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel("challenge") // canal do antigo modo desafio
        nm.createNotificationChannel(
            NotificationChannel(CH_CALL, "Chamadas", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Chamada recebida / em andamento"
                setSound(null, null) // o toque é tocado pelo Ringer
                enableVibration(false)
            }
        )
    }

    private fun inCallIntent(context: Context) = PendingIntent.getActivity(
        context, 0,
        Intent(context, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(context: Context, action: String, code: Int) = PendingIntent.getBroadcast(
        context, code,
        Intent(context, CallActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Notificação de chamada recebida com tela cheia (padrão do Android para apps de telefone). */
    fun incoming(
        context: Context,
        number: String,
        title: String = "Chamada recebida",
        withActions: Boolean = true,
        fullScreen: Boolean = true,
    ): Notification {
        val content = inCallIntent(context)
        val b = Notification.Builder(context, CH_CALL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(PhoneNumbers.pretty(number))
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(content)
        if (fullScreen) b.setFullScreenIntent(content, true)
        if (withActions) {
            // Os botões agem sobre a chamada principal (CallManager)
            b.addAction(Notification.Action.Builder(null, "Recusar", action(context, CallActionReceiver.ACTION_HANGUP, 1)).build())
            b.addAction(Notification.Action.Builder(null, "Atender", action(context, CallActionReceiver.ACTION_ANSWER, 2)).build())
        }
        return b.build()
    }

    fun ongoing(context: Context, number: String): Notification =
        Notification.Builder(context, CH_CALL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Em chamada")
            .setContentText(PhoneNumbers.pretty(number))
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(inCallIntent(context))
            .addAction(Notification.Action.Builder(null, "Desligar", action(context, CallActionReceiver.ACTION_HANGUP, 1)).build())
            .build()

    fun show(context: Context, id: Int, n: Notification) {
        runCatching { context.getSystemService(NotificationManager::class.java).notify(id, n) }
    }

    fun cancel(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java).cancel(id)
    }
}
