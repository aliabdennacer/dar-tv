package com.ali.dar

import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/**
 * Prayer time calculation (same astronomy as PrayTimes.org).
 * Verified against the Qatar Awqaf timetable for Doha.
 */
object PrayerCalc {
    val NAMES = listOf("fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha")

    class Method(val fajr: Double, val isha: Double, val ishaMinutes: Int = 0)

    val METHODS = mapOf(
        "qatar" to Method(18.0, 0.0, 90),
        "umm_al_qura" to Method(18.5, 0.0, 90),
        "morocco" to Method(19.0, 17.0),
        "mwl" to Method(18.0, 17.0),
        "egypt" to Method(19.5, 17.5),
        "karachi" to Method(18.0, 18.0),
        "isna" to Method(15.0, 15.0),
        "dubai" to Method(18.2, 18.2),
        "kuwait" to Method(18.0, 17.5)
    )

    private fun dsin(d: Double) = sin(Math.toRadians(d))
    private fun dcos(d: Double) = cos(Math.toRadians(d))
    private fun dtan(d: Double) = tan(Math.toRadians(d))
    private fun fix(a: Double, b: Double) = a - b * floor(a / b)

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private class Sun(val decl: Double, val eqt: Double)

    private fun sun(jd: Double): Sun {
        val d = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * d, 360.0)
        val q = fix(280.459 + 0.98564736 * d, 360.0)
        val l = fix(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g), 360.0)
        val e = 23.439 - 0.00000036 * d
        val ra = fix(Math.toDegrees(atan2(dcos(e) * dsin(l), dcos(l))) / 15.0, 24.0)
        val decl = Math.toDegrees(asin(dsin(e) * dsin(l)))
        return Sun(decl, q / 15.0 - ra)
    }

    /** Returns epoch millis for each prayer on the given local date. */
    fun times(cfg: JSONObject, date: LocalDate): Map<String, Long> {
        val lat = cfg.optDouble("lat", 25.2854)
        val lng = cfg.optDouble("lng", 51.531)
        val method = METHODS[cfg.optString("method", "qatar")] ?: METHODS.getValue("qatar")
        val asrFactor = if (cfg.optString("asr") == "hanafi") 2.0 else 1.0
        val jdBase = julian(date.year, date.monthValue, date.dayOfMonth) - lng / (15.0 * 24.0)

        fun midDay(t: Double): Double = fix(12.0 - sun(jdBase + t).eqt, 24.0)

        fun angleTime(angle: Double, t: Double, ccw: Boolean): Double {
            val decl = sun(jdBase + t).decl
            val noon = midDay(t)
            val x = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
            val tt = Math.toDegrees(acos(x.coerceIn(-1.0, 1.0))) / 15.0
            return if (ccw) noon - tt else noon + tt
        }

        fun asrTime(t: Double): Double {
            val decl = sun(jdBase + t).decl
            val angle = -Math.toDegrees(atan(1.0 / (asrFactor + dtan(abs(lat - decl)))))
            return angleTime(angle, t, false)
        }

        var fajr = 5.0
        var sunrise = 6.0
        var dhuhr = 12.0
        var asr = 13.0
        var sunset = 18.0
        var isha = 18.0
        repeat(2) {
            val nf = angleTime(method.fajr, fajr / 24, true)
            val nsr = angleTime(0.833, sunrise / 24, true)
            val nd = midDay(dhuhr / 24)
            val na = asrTime(asr / 24)
            val nss = angleTime(0.833, sunset / 24, false)
            val ni = if (method.ishaMinutes > 0) nss + method.ishaMinutes / 60.0
            else angleTime(method.isha, isha / 24, false)
            fajr = nf; sunrise = nsr; dhuhr = nd; asr = na; sunset = nss; isha = ni
        }
        val local = mapOf(
            "fajr" to fajr, "sunrise" to sunrise, "dhuhr" to dhuhr,
            "asr" to asr, "maghrib" to sunset, "isha" to isha
        )
        val adjust = cfg.optJSONObject("adjust")
        val midnightUtc = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val out = LinkedHashMap<String, Long>()
        for (n in NAMES) {
            val utcHours = local.getValue(n) - lng / 15.0
            var ms = midnightUtc + (utcHours * 3600000.0).roundToLong()
            ms = Math.floorDiv(ms + 30000L, 60000L) * 60000L
            ms += (adjust?.optInt(n, 0) ?: 0) * 60000L
            out[n] = ms
        }
        return out
    }
}
