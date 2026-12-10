package com.ali.dar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Quick taps from the phone or Telegram: feed, diaper, sleep, wake, medicine. */
object FamilyLog {
    val TYPES = listOf("feed", "diaper", "sleep", "wake", "meds")

    @Synchronized
    fun add(ctx: Context, type: String, at: Long = System.currentTimeMillis()): JSONObject {
        val cfg = Config.load(ctx)
        val old = cfg.optJSONArray("log") ?: JSONArray()
        val entry = JSONObject().put("id", at.toString(36) + (0..999).random()).put("type", type).put("at", at)
        val arr = JSONArray().put(entry)
        for (i in 0 until minOf(old.length(), 149)) arr.put(old.get(i))
        Config.save(ctx, JSONObject().put("log", arr))
        return entry
    }

    @Synchronized
    fun remove(ctx: Context, id: String) {
        val old = Config.load(ctx).optJSONArray("log") ?: return
        val arr = JSONArray()
        for (i in 0 until old.length()) { val e = old.getJSONObject(i); if (e.optString("id") != id) arr.put(e) }
        Config.save(ctx, JSONObject().put("log", arr))
    }
}
