package com.ali.dar

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDate

object AdhanScheduler {
    val ADHAN_PRAYERS = listOf("fajr", "dhuhr", "asr", "maghrib", "isha")

    fun next(ctx: Context, now: Long = System.currentTimeMillis()): Pair<String, Long>? {
        val cfg = Config.load(ctx)
        val on = cfg.optJSONObject("adhanOn")
        val today = LocalDate.now()
        for (d in 0L..2L) {
            val t = PrayerCalc.times(cfg, today.plusDays(d))
            for (p in ADHAN_PRAYERS) {
                if (on != null && !on.optBoolean(p, true)) continue
                val ms = t[p] ?: continue
                if (ms > now + 1000) return p to ms
            }
        }
        return null
    }

    /** Keeps exactly one alarm set: the next adhan. */
    fun schedule(ctx: Context) {
        try { Announcer.schedule(ctx) } catch (_: Exception) {}
        val am = ctx.getSystemService(AlarmManager::class.java)
        val nxt = next(ctx)
        val intent = Intent(ctx, AdhanReceiver::class.java).putExtra("prayer", nxt?.first ?: "")
        val pi = PendingIntent.getBroadcast(
            ctx, 100, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(pi)
        if (nxt == null) return
        val show = PendingIntent.getActivity(
            ctx, 101, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nxt.second, pi)
            } else {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(nxt.second, show), pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nxt.second, pi)
        }
    }
}

class AdhanReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val prayer = intent.getStringExtra("prayer").orEmpty()
        if (prayer.isNotEmpty()) {
            try {
                AdhanService.start(ctx, prayer)
            } catch (_: Exception) {
            }
        }
        AdhanScheduler.schedule(ctx)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        AdhanScheduler.schedule(ctx)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED &&
            Config.load(ctx).optBoolean("launchOnBoot", true)
        ) {
            try {
                ctx.startActivity(
                    Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
    }
}
