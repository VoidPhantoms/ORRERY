package io.orrery.android

import android.app.Application
import io.orrery.android.notifications.LocalAlertScheduler

class OrreryApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        LocalAlertScheduler.createChannel(this)
    }
}
