package com.ali.dar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

/**
 * Telegram bot: family members send photos, messages, shopping items and log taps
 * to the TV from anywhere. Only chats approved on the phone page are accepted.
 */
object Telegram {
    /** Chats that wrote to the bot but are not approved yet: id -> name. */
    val pending = LinkedHashMap<Long, String>()
    @Volatile var status = "off"

    fun start(ctx: Context, onMessage: (String) -> Unit) {
        thread(isDaemon = true, name = "dar-telegram") {
            var offset = 0L
            var lastToken = ""
            while (true) {
                val token = Config.load(ctx).optString("telegramToken").trim()
                if (token.isEmpty()) { status = "off"; Thread.sleep(10000); continue }
                if (token != lastToken) { offset = 0L; lastToken = token }
                try {
                    val res = call(token, "getUpdates?timeout=40&offset=$offset", 50000)
                    if (!res.optBoolean("ok")) { status = "error: " + res.optString("description"); Thread.sleep(15000); continue }
                    status = "ok"
                    val arr = res.optJSONArray("result") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val u = arr.getJSONObject(i)
                        offset = u.optLong("update_id") + 1
                        val m = u.optJSONObject("message") ?: continue
                        try { handle(ctx, token, m, onMessage) } catch (_: Exception) {}
                    }
                } catch (e: Exception) {
                    status = "error: " + (e.message ?: "network")
                    Thread.sleep(10000)
                }
            }
        }
    }

    private fun call(token: String, method: String, timeout: Int = 15000): JSONObject {
        val c = URL("https://api.telegram.org/bot$token/$method").openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = timeout
        val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        return JSONObject(stream.bufferedReader().use { it.readText() })
    }

    private fun reply(token: String, chat: Long, text: String) {
        try { call(token, "sendMessage?chat_id=$chat&text=" + URLEncoder.encode(text, "UTF-8")) } catch (_: Exception) {}
    }

    private fun allowed(ctx: Context, chat: Long): Boolean {
        val a = Config.load(ctx).optJSONArray("telegramChats") ?: return false
        for (i in 0 until a.length()) if (a.optJSONObject(i)?.optLong("id") == chat) return true
        return false
    }

    private fun handle(ctx: Context, token: String, m: JSONObject, onMessage: (String) -> Unit) {
        val chat = m.getJSONObject("chat").getLong("id")
        val from = m.optJSONObject("from")?.optString("first_name") ?: "Family"
        if (!allowed(ctx, chat)) {
            synchronized(pending) { pending[chat] = from }
            reply(token, chat, "Salam $from! To use this bot, open the Dar settings page on your phone and approve \"$from\" under Telegram.")
            return
        }
        val photos = m.optJSONArray("photo")
        if (photos != null && photos.length() > 0) {
            val fileId = photos.getJSONObject(photos.length() - 1).getString("file_id")
            val path = call(token, "getFile?file_id=$fileId").getJSONObject("result").getString("file_path")
            val dir = File(ctx.filesDir, "photos").apply { mkdirs() }
            val name = "p_${m.optLong("date") * 1000}_tg${m.optLong("message_id")}.jpg"
            val c = URL("https://api.telegram.org/file/bot$token/$path").openConnection() as HttpURLConnection
            c.connectTimeout = 15000; c.readTimeout = 30000
            val tmp = File(dir, "$name.part")
            c.inputStream.use { inp -> tmp.outputStream().use { inp.copyTo(it) } }
            tmp.renameTo(File(dir, name))
            reply(token, chat, "📷 Photo added to the TV")
            return
        }
        val text = m.optString("text").trim()
        if (text.isEmpty()) return
        val cmd = text.substringBefore(' ').lowercase().removePrefix("/").substringBefore('@')
        val arg = text.substringAfter(' ', "").trim()
        when (cmd) {
            "start", "help" -> reply(token, chat,
                "Send a photo → it goes on the TV.\nSend any text → it shows on the TV.\n" +
                "/shop milk · /todo call bank\n/feed /diaper /sleep /wake /meds → family log\n" +
                "/juz 12 → Quran khatm progress\n/say text → the TV speaks it\n/stop → stop TV sound")
            "shop", "todo" -> {
                if (arg.isEmpty()) { reply(token, chat, "Write the item after /$cmd"); return }
                val key = if (cmd == "shop") "shopping" else "todo"
                val arr = Config.load(ctx).optJSONArray(key) ?: JSONArray()
                arr.put(arg)
                Config.save(ctx, JSONObject().put(key, arr))
                reply(token, chat, "✅ Added: $arg")
            }
            in FamilyLog.TYPES -> {
                FamilyLog.add(ctx, cmd)
                reply(token, chat, "📝 Logged: $cmd")
            }
            "juz" -> {
                val n = arg.toIntOrNull()
                if (n == null || n !in 0..30) { reply(token, chat, "Send /juz followed by 0–30"); return }
                Config.save(ctx, JSONObject().put("khatm", n))
                reply(token, chat, "📖 Khatm: $n / 30")
            }
            "say" -> { Speaker.say(ctx, arg); reply(token, chat, "🔊 Speaking on the TV") }
            "stop" -> { onMessage("\u0000stop"); reply(token, chat, "■ Sound stopped") }
            else -> { onMessage("$from: $text"); reply(token, chat, "📺 Shown on the TV") }
        }
    }
}
