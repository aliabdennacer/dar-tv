package com.ali.dar

import android.content.Context
import org.json.JSONObject

/** All settings live in one JSON object, edited from the phone page. */
object Config {
    private const val PREFS = "dar"
    private const val KEY = "config"

    private const val DEFAULTS = """
    {
      "city": "Doha", "lat": 25.2854, "lng": 51.5310,
      "method": "qatar", "asr": "shafi",
      "adjust": {"fajr": 0, "sunrise": 0, "dhuhr": 0, "asr": 0, "maghrib": 0, "isha": 0},
      "iqama": {"fajr": 25, "dhuhr": 20, "asr": 20, "maghrib": 10, "isha": 20},
      "adhanOn": {"fajr": true, "dhuhr": true, "asr": true, "maghrib": true, "isha": true},
      "adhanVolume": 70,
      "wakeScreen": true,
      "launchOnBoot": true,
      "lang": "en",
      "clock24": false,
      "secondTz": "Africa/Casablanca",
      "secondLabel": "Casablanca",
      "photoSeconds": 12,
      "cameraUrl": "",
      "cameraMode": "off",
      "icsUrl": "",
      "nightStart": "23:30",
      "nightEnd": "04:00",
      "hijriOffset": 0,
      "currencies": "MAD,USD",
      "showVerse": true,
      "shopping": [],
      "todo": [],
      "reminders": [],
      "countdowns": [],
      "showNews": true,
      "newsUrl": "",
      "wordOfDay": true,
      "occasions": true,
      "panelSeconds": 20,
      "teamId": "",
      "teamName": "",
      "liveSky": true,
      "telegramToken": "",
      "telegramChats": [],
      "announceBefore": 10,
      "voiceLang": "auto",
      "briefingTime": "",
      "speakReminders": true,
      "logName": "Baby",
      "log": [],
      "khatm": 0,
      "ramadanPreview": false,
      "motionWake": false,
      "motionIdleMinutes": 15,
      "theme": "gold",
      "glassBlur": "auto"
    }
    """

    private fun merge(into: JSONObject, from: JSONObject) {
        val keys = from.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val dv = into.opt(k)
            val sv = from.get(k)
            if (dv is JSONObject && sv is JSONObject) {
                val inner = sv.keys()
                while (inner.hasNext()) {
                    val kk = inner.next()
                    dv.put(kk, sv.get(kk))
                }
            } else {
                into.put(k, sv)
            }
        }
    }

    @Synchronized
    fun load(ctx: Context): JSONObject {
        val result = JSONObject(DEFAULTS)
        val saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        if (saved != null) {
            try {
                merge(result, JSONObject(saved))
            } catch (_: Exception) {
            }
        }
        return result
    }

    @Synchronized
    fun save(ctx: Context, patch: JSONObject) {
        val cur = load(ctx)
        merge(cur, patch)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, cur.toString()).apply()
    }
}
