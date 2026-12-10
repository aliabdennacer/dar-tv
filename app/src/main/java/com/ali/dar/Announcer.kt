package com.ali.dar

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/** Spoken announcements: "Asr in 10 minutes" and an optional morning briefing. */
object Announcer {
    private val EN = mapOf("fajr" to "Fajr", "dhuhr" to "Dhuhr", "asr" to "Asr", "maghrib" to "Maghrib", "isha" to "Isha")
    private val AR = mapOf("fajr" to "الفجر", "dhuhr" to "الظهر", "asr" to "العصر", "maghrib" to "المغرب", "isha" to "العشاء")

    /** Next event: Pair(kind, prayer) at time. */
    fun next(ctx: Context, now: Long = System.currentTimeMillis()): Triple<String, String, Long>? {
        val cfg = Config.load(ctx)
        val before = cfg.optInt("announceBefore", 10)
        val events = ArrayList<Triple<String, String, Long>>()
        val today = LocalDate.now()
        for (d in 0L..1L) {
            val date = today.plusDays(d)
            if (before > 0) {
                val t = PrayerCalc.times(cfg, date)
                for (p in AdhanScheduler.ADHAN_PRAYERS) {
                    val at = (t[p] ?: continue) - before * 60000L
                    if (at > now + 1000) events.add(Triple("prayer", p, at))
                }
            }
            val bt = cfg.optString("briefingTime").trim()
            if (bt.matches(Regex("\\d{1,2}:\\d{2}"))) {
                val lt = LocalTime.parse(bt.padStart(5, '0'))
                val at = date.atTime(lt).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                if (at > now + 1000) events.add(Triple("briefing", "", at))
            }
        }
        return events.minByOrNull { it.third }
    }

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val n = next(ctx)
        val intent = Intent(ctx, AnnounceReceiver::class.java)
            .putExtra("kind", n?.first ?: "").putExtra("prayer", n?.second ?: "")
        val pi = PendingIntent.getBroadcast(ctx, 200, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.cancel(pi)
        if (n == null) return
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n.third, pi)
            else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n.third, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n.third, pi)
        }
    }

    fun prayerText(ctx: Context, prayer: String): String {
        val m = Config.load(ctx).optInt("announceBefore", 10)
        return if (Speaker.lang(ctx) == "ar") "بقيت $m دقائق على أذان ${AR[prayer] ?: ""}"
        else "${EN[prayer] ?: prayer} prayer in $m minutes."
    }

    /** Built off the main thread: weather, today's events and the next prayer. */
    fun briefingText(ctx: Context): String {
        val cfg = Config.load(ctx)
        val ar = Speaker.lang(ctx) == "ar"
        val sb = StringBuilder()
        val time = SimpleDateFormat(if (cfg.optBoolean("clock24")) "HH:mm" else "h:mm a", Locale.US).format(Date())
        sb.append(if (ar) "صباح الخير. الساعة الآن $time. " else "Good morning. It's $time. ")
        try {
            val u = URL("https://api.open-meteo.com/v1/forecast?latitude=${cfg.optDouble("lat")}&longitude=${cfg.optDouble("lng")}" +
                "&current=temperature_2m&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1")
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 5000; c.readTimeout = 5000
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val now = Math.round(j.getJSONObject("current").getDouble("temperature_2m"))
            val hi = Math.round(j.getJSONObject("daily").getJSONArray("temperature_2m_max").getDouble(0))
            sb.append(if (ar) "درجة الحرارة $now، والعظمى اليوم $hi. " else "It's $now degrees, with a high of $hi today. ")
        } catch (_: Exception) {}
        try {
            val evs = CalendarFeed.events(ctx).optJSONArray("events")
            val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val end = start + 86400000L
            val today = ArrayList<String>()
            if (evs != null) for (i in 0 until evs.length()) {
                val e = evs.getJSONObject(i)
                val s = e.optLong("start")
                if (s in start until end) {
                    val at = if (e.optBoolean("allDay")) "" else (if (ar) " الساعة " else " at ") +
                        SimpleDateFormat(if (cfg.optBoolean("clock24")) "HH:mm" else "h:mm a", Locale.US).format(Date(s))
                    today.add(e.optString("title") + at)
                }
            }
            if (today.isNotEmpty()) sb.append(if (ar) "مواعيد اليوم: " else "Today: ").append(today.take(4).joinToString(", ")).append(". ")
        } catch (_: Exception) {}
        val nx = AdhanScheduler.next(ctx)
        if (nx != null) {
            val t = SimpleDateFormat(if (cfg.optBoolean("clock24")) "HH:mm" else "h:mm a", Locale.US).format(Date(nx.second))
            sb.append(if (ar) "الصلاة القادمة ${AR[nx.first]} الساعة $t." else "Next prayer is ${EN[nx.first]} at $t.")
        }
        return sb.toString()
    }
}

class AnnounceReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val kind = intent.getStringExtra("kind").orEmpty()
        val prayer = intent.getStringExtra("prayer").orEmpty()
        val result = goAsync()
        thread {
            try {
                val text = when (kind) {
                    "prayer" -> Announcer.prayerText(ctx, prayer)
                    "briefing" -> Announcer.briefingText(ctx)
                    else -> ""
                }
                val latch = java.util.concurrent.CountDownLatch(1)
                Speaker.say(ctx, text) { latch.countDown() }
                latch.await(25, java.util.concurrent.TimeUnit.SECONDS)
            } catch (_: Exception) {
            } finally {
                Announcer.schedule(ctx)
                result.finish()
            }
        }
    }
}
