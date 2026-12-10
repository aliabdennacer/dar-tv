package com.ali.dar

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class App : Application() {
    companion object {
        const val PORT = 8765
        const val CHANNEL_ADHAN = "adhan"
    }

    lateinit var server: DashboardServer
        private set

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ADHAN, "Adhan", NotificationManager.IMPORTANCE_LOW)
        )
        server = DashboardServer(this, PORT)
        server.start()
        AdhanScheduler.schedule(this)
        Telegram.start(this) { text ->
            if (text == "\u0000stop") server.stopSound() else server.showMessage(text, 300)
        }
        Motion.start(this)
    }
}
