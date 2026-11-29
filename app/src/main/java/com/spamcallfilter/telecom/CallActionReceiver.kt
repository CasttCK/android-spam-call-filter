package com.spamcallfilter.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.spamcallfilter.ui.InCallActivity

/** Botões "Atender"/"Recusar" da notificação. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_ANSWER -> {
                CallManager.answer()
                context.startActivity(
                    Intent(context, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            ACTION_HANGUP -> CallManager.hangup()
        }
    }

    companion object {
        const val ACTION_ANSWER = "com.spamcallfilter.ANSWER"
        const val ACTION_HANGUP = "com.spamcallfilter.HANGUP"
    }
}
