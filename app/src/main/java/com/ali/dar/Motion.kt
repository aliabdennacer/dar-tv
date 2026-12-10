package com.ali.dar

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Reads motion from the IP Webcam app (sensors.json?sense=motion_active).
 * Motion after an idle period wakes the TV and brings the dashboard back.
 */
object Motion {
    @Volatile var lastMotion = 0L
    @Volatile var ok = false

    fun start(ctx: Context) {
        thread(isDaemon = true, name = "dar-motion") {
            while (true) {
                val cfg = Config.load(ctx)
                val cam = cfg.optString("cameraUrl").trim()
                if (!cfg.optBoolean("motionWake") || cam.isEmpty()) { ok = false; Thread.sleep(10000); continue }
                try {
                    val u = URL(cam)
                    val base = "${u.protocol}://${u.host}${if (u.port > 0) ":" + u.port else ""}"
                    val c = URL("$base/sensors.json?sense=motion_active").openConnection() as HttpURLConnection
                    c.connectTimeout = 2000; c.readTimeout = 2000
                    val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                    val v = j.getJSONObject("motion_active").getJSONArray("data").getJSONArray(0).getJSONArray(1).getDouble(0)
                    ok = true
                    if (v > 0.5) {
                        val now = System.currentTimeMillis()
                        val idleMs = cfg.optInt("motionIdleMinutes", 15) * 60000L
                        if (now - lastMotion > idleMs) wake(ctx)
                        lastMotion = now
                    }
                } catch (_: Exception) { ok = false }
                Thread.sleep(2000)
            }
        }
    }

    private fun wake(ctx: Context) {
        try {
            val pm = ctx.getSystemService(PowerManager::class.java)
            @Suppress("DEPRECATION")
            val wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "dar:motion")
            wl.acquire(30000)
        } catch (_: Exception) {}
        try {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {}
    }
}
