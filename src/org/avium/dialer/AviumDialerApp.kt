package org.avium.dialer

import android.app.Application
import org.avium.dialer.telecom.CallNotificationManager

class AviumDialerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CallNotificationManager.ensureChannels(this)
    }
}
