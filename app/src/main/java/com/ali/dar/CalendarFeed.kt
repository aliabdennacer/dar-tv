package com.ali.dar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Reads a Google Calendar "secret address in iCal format" and returns the next 3 weeks. */
object CalendarFeed {
    private var cacheUrl = ""
    private var cacheAt = 0L
    private var cache = JSONArray()

    @Synchronized
    fun events(ctx: Context): JSONObject {
        val url = Config.load(ctx).optString("icsUrl").trim().replace("webcal://", "https://")
        if (url.isEmpty()) return JSONObject().put("configured", false).put("events", JSONArray())
        val now = System.currentTimeMillis()
        if (url != cacheUrl || now - cacheAt > 10 * 60 * 1000) {
            try {
                cache = parse(fetch(url))
                cacheUrl = url
                cacheAt = now
            } catch (e: Exception) {
                return JSONObject().put("configured", true).put("events", cache).put("error", e.toString())
            }
        }
        return JSONObject().put("configured", true).put("events", cache)
    }

    private fun fetch(start: String): String {
        var u = URL(start)
        repeat(5) {
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 20000
            val code = c.responseCode
            if (code in 300..399) {
                u = URL(u, c.getHeaderField("Location"))
                c.disconnect()
            } else {
                if (code != 200) throw IOException("HTTP $code")
                return c.inputStream.bufferedReader().use { it.readText() }
            }
        }
        throw IOException("Too many redirects")
    }

    private class Dt(val allDay: Boolean, val ms: Long)

    private fun parseDt(v: String, params: String, zone: ZoneId): Dt? = try {
        if (v.length == 8 || (params.contains("VALUE=DATE") && !params.contains("DATE-TIME"))) {
            val d = LocalDate.parse(v.take(8), DateTimeFormatter.BASIC_ISO_DATE)
            Dt(true, d.atStartOfDay(zone).toInstant().toEpochMilli())
        } else {
            val ldt = LocalDateTime.parse(v.take(15), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"))
            val tzid = Regex("TZID=\"?([^;:\"]+)").find(params)?.groupValues?.get(1)
            val z: ZoneId = when {
                v.endsWith("Z") -> ZoneOffset.UTC
                tzid != null -> try { ZoneId.of(tzid) } catch (_: Exception) { zone }
                else -> zone
            }
            Dt(false, ldt.atZone(z).toInstant().toEpochMilli())
        }
    } catch (_: Exception) {
        null
    }

    private fun parse(text: String): JSONArray {
        val lines = ArrayList<String>()
        for (l in text.replace("\r\n", "\n").split("\n")) {
            if ((l.startsWith(" ") || l.startsWith("\t")) && lines.isNotEmpty()) {
                lines[lines.size - 1] = lines[lines.size - 1] + l.substring(1)
            } else {
                lines.add(l)
            }
        }
        val zone = ZoneId.systemDefault()
        val from = LocalDate.now(zone)
        val to = from.plusDays(21)
        val out = ArrayList<JSONObject>()
        var ev: HashMap<String, String>? = null
        val wanted = setOf("SUMMARY", "DTSTART", "DTEND", "RRULE", "STATUS")
        for (l in lines) {
            if (l == "BEGIN:VEVENT") {
                ev = HashMap()
                continue
            }
            val cur = ev ?: continue
            if (l == "END:VEVENT") {
                expand(cur, from, to, zone, out)
                ev = null
                continue
            }
            val c = l.indexOf(':')
            if (c <= 0) continue
            val keyPart = l.substring(0, c)
            val key = keyPart.substringBefore(';').uppercase()
            if (key in wanted) {
                cur[key] = l.substring(c + 1)
                cur[key + "_P"] = keyPart
            }
        }
        val arr = JSONArray()
        out.sortedBy { it.optLong("start") }.take(40).forEach { arr.put(it) }
        return arr
    }

    private fun expand(
        e: Map<String, String>, from: LocalDate, to: LocalDate, zone: ZoneId, out: MutableList<JSONObject>
    ) {
        if (e["STATUS"] == "CANCELLED") return
        val startRaw = e["DTSTART"] ?: return
        val start = parseDt(startRaw, e["DTSTART_P"] ?: "", zone) ?: return
        val end = e["DTEND"]?.let { parseDt(it, e["DTEND_P"] ?: "", zone) }
        val dur = if (end != null) end.ms - start.ms else 0L
        val title = (e["SUMMARY"] ?: "").replace("\\,", ",").replace("\\;", ";").replace("\\n", " ")
        val fromMs = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val toMs = to.atStartOfDay(zone).toInstant().toEpochMilli()

        fun add(ms: Long) {
            if (ms + maxOf(dur, 1L) > fromMs && ms < toMs) {
                out.add(
                    JSONObject().put("title", title).put("start", ms)
                        .put("end", ms + dur).put("allDay", start.allDay)
                )
            }
        }

        val rrule = e["RRULE"]
        if (rrule == null) {
            add(start.ms)
            return
        }
        val rp = HashMap<String, String>()
        for (p in rrule.split(";")) {
            val i = p.indexOf('=')
            if (i > 0) rp[p.substring(0, i).uppercase()] = p.substring(i + 1)
        }
        val freq = rp["FREQ"] ?: return
        val interval = (rp["INTERVAL"]?.toLongOrNull() ?: 1L).coerceAtLeast(1L)
        val count = rp["COUNT"]?.toIntOrNull()
        val untilDt = rp["UNTIL"]?.let { parseDt(it, "", zone) }
        val untilMs = untilDt?.let { it.ms + if (it.allDay) 86_399_999L else 0L }
        val startZdt = Instant.ofEpochMilli(start.ms).atZone(zone)
        var i = 0L
        while (i < 40000) {
            val occ = when (freq) {
                "DAILY" -> startZdt.plusDays(i * interval)
                "WEEKLY" -> startZdt.plusWeeks(i * interval)
                "MONTHLY" -> startZdt.plusMonths(i * interval)
                "YEARLY" -> startZdt.plusYears(i * interval)
                else -> return
            }
            val ms = occ.toInstant().toEpochMilli()
            if (ms >= toMs) break
            if (untilMs != null && ms > untilMs) break
            if (count != null && i >= count) break
            add(ms)
            i++
        }
    }
}
