package com.spamcallfilter

import android.app.Application
import com.spamcallfilter.data.CallLogStore
import com.spamcallfilter.data.SettingsStore
import com.spamcallfilter.telecom.Notifications

class SpamFilterApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsStore.init(this)
        CallLogStore.init(this)
        Notifications.createChannels(this)
    }
}
