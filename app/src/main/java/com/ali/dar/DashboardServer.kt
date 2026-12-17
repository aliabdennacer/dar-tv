package com.ali.dar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.time.LocalDate
import java.util.TimeZone
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Tiny HTTP server on the TV. The TV screen (WebView) and your phone both talk to it.
 *  - http://TV-IP:8765/        dashboard
 *  - http://TV-IP:8765/phone   settings page for your phone
 */
class DashboardServer(private val ctx: Context, private val port: Int) {
    private val pool = Executors.newFixedThreadPool(8)
    @Volatile private var message: JSONObject? = null
    @Volatile private var player: JSONObject? = null

    fun showMessage(text: String, secs: Int) {
        message = JSONObject().put("text", text.take(300)).put("until", System.currentTimeMillis() + secs * 1000L)
    }

    fun stopSound() { player = null }

    private val photosDir: File
        get() = File(ctx.filesDir, "photos").apply { mkdirs() }

    fun start() {
        thread(isDaemon = true, name = "dar-http") {
            while (true) {
                try {
                    ServerSocket().use { ss ->
                        ss.reuseAddress = true
                        ss.bind(InetSocketAddress(port))
                        while (true) {
                            val s = ss.accept()
                            pool.execute { handle(s) }
                        }
                    }
                } catch (_: Exception) {
                    Thread.sleep(3000)
                }
            }
        }
    }

    private class Req(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val body: InputStream
    ) {
        fun text(): String = body.readBytes().toString(Charsets.UTF_8)
    }

    private class Limited(private val src: InputStream, private var remaining: Long) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val b = src.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val n = src.read(b, off, minOf(len.toLong(), remaining).toInt())
            if (n > 0) remaining -= n
            return n
        }
    }

    private fun readLine(inp: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = inp.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
            if (buf.size() > 16384) return null
        }
        return buf.toString("UTF-8")
    }

    private fun decode(s: String): String = try {
        URLDecoder.decode(s, "UTF-8")
    } catch (_: Exception) {
        s
    }

    private fun handle(socket: Socket) {
        socket.use { s ->
            try {
                s.soTimeout = 60000
                val inp = BufferedInputStream(s.getInputStream())
                val out = BufferedOutputStream(s.getOutputStream())
                val line = readLine(inp) ?: return
                val parts = line.split(" ")
                if (parts.size < 2) return
                var length = 0L
                while (true) {
                    val h = readLine(inp) ?: break
                    if (h.isEmpty()) break
                    val i = h.indexOf(':')
                    if (i > 0 && h.substring(0, i).trim().equals("content-length", true)) {
                        length = h.substring(i + 1).trim().toLongOrNull() ?: 0L
                    }
                }
                val raw = parts[1]
                val qi = raw.indexOf('?')
                val path = decode(if (qi >= 0) raw.substring(0, qi) else raw)
                val query = HashMap<String, String>()
                if (qi >= 0) {
                    for (kv in raw.substring(qi + 1).split("&")) {
                        val j = kv.indexOf('=')
                        if (j > 0) query[decode(kv.substring(0, j))] = decode(kv.substring(j + 1))
                    }
                }
                route(Req(parts[0].uppercase(), path, query, Limited(inp, length)), out)
                out.flush()
            } catch (_: Exception) {
            }
        }
    }

    // ---------- responses ----------

    private fun send(out: OutputStream, code: Int, type: String, body: ByteArray, cache: Boolean = false) {
        val status = when (code) {
            200 -> "OK"; 400 -> "Bad Request"; 404 -> "Not Found"; 502 -> "Bad Gateway"; else -> "Error"
        }
        val head = "HTTP/1.1 $code $status\r\n" +
            "Content-Type: $type\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: ${if (cache) "max-age=86400" else "no-store"}\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray())
        out.write(body)
    }

    private fun json(out: OutputStream, obj: Any) =
        send(out, 200, "application/json; charset=utf-8", obj.toString().toByteArray())

    private fun ok(out: OutputStream) = json(out, JSONObject().put("ok", true))

    private fun notFound(out: OutputStream) = send(out, 404, "text/plain", "Not found".toByteArray())

    private fun mime(name: String): String = when (name.substringAfterLast('.').lowercase()) {
        "html" -> "text/html; charset=utf-8"
        "js" -> "application/javascript; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "json" -> "application/json"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "woff2" -> "font/woff2"
        "woff" -> "font/woff"
        "mp3" -> "audio/mpeg"
        else -> "application/octet-stream"
    }

    private fun asset(out: OutputStream, path: String) {
        if (path.contains("..")) return notFound(out)
        try {
            val bytes = ctx.assets.open(path).use { it.readBytes() }
            send(out, 200, mime(path), bytes)
        } catch (_: Exception) {
            notFound(out)
        }
    }

    private fun sendFile(out: OutputStream, f: File) {
        val head = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: ${mime(f.name)}\r\n" +
            "Content-Length: ${f.length()}\r\n" +
            "Cache-Control: max-age=86400\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray())
        f.inputStream().use { it.copyTo(out) }
    }

    private fun safeName(name: String): String {
        val n = name.replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.').take(80)
        return n.ifEmpty { "file" }
    }

    private fun saveStream(body: InputStream, dest: File) {
        val tmp = File(dest.parentFile, dest.name + ".part")
        tmp.outputStream().use { body.copyTo(it) }
        if (dest.exists()) dest.delete()
        tmp.renameTo(dest)
    }

    // ---------- routes ----------

    private fun route(r: Req, out: OutputStream) {
        when {
            r.path == "/" || r.path == "/index.html" -> asset(out, "web/index.html")
            r.path == "/phone" || r.path == "/phone/" -> asset(out, "web/phone.html")
            r.path.startsWith("/web/") -> asset(out, r.path.removePrefix("/"))

            r.path == "/api/state" -> json(out, state())

            r.path == "/api/config" && r.method == "POST" -> {
                Config.save(ctx, JSONObject(r.text()))
                AdhanScheduler.schedule(ctx)
                ok(out)
            }

            r.path == "/api/photos" && r.method == "PUT" -> {
                val name = safeName(r.query["name"] ?: "photo_${System.currentTimeMillis()}.jpg")
                saveStream(r.body, File(photosDir, name))
                json(out, JSONObject().put("ok", true).put("name", name))
            }

            r.path == "/api/photos" && r.method == "DELETE" -> {
                File(photosDir, safeName(r.query["name"] ?: "")).delete()
                ok(out)
            }

            r.path.startsWith("/photos/") -> {
                val f = File(photosDir, safeName(r.path.removePrefix("/photos/")))
                if (f.isFile) sendFile(out, f) else notFound(out)
            }

            r.path == "/api/adhan-audio" && r.method == "PUT" -> {
                saveStream(r.body, AdhanService.audioFile(ctx, r.query["type"] ?: "normal"))
                ok(out)
            }

            r.path == "/api/adhan-audio" && r.method == "DELETE" -> {
                AdhanService.audioFile(ctx, r.query["type"] ?: "normal").delete()
                ok(out)
            }

            r.path == "/api/adhan/test" -> {
                try {
                    AdhanService.start(ctx, r.query["prayer"] ?: "dhuhr")
                    ok(out)
                } catch (e: Exception) {
                    json(out, JSONObject().put("ok", false).put("error", e.toString()))
                }
            }

            r.path == "/api/adhan/stop" -> {
                AdhanService.stop()
                ok(out)
            }

            r.path == "/api/message" && r.method == "POST" -> {
                val m = JSONObject(r.text())
                val secs = m.optInt("seconds", 60).coerceIn(5, 24 * 3600)
                message = JSONObject()
                    .put("text", m.optString("text").take(300))
                    .put("until", System.currentTimeMillis() + secs * 1000L)
                ok(out)
            }

            r.path == "/api/message" && r.method == "DELETE" -> {
                message = null
                ok(out)
            }

            r.path == "/api/calendar" -> json(out, CalendarFeed.events(ctx))

            r.path == "/api/log" && r.method == "POST" -> {
                val type = JSONObject(r.text()).optString("type")
                if (type !in FamilyLog.TYPES) send(out, 400, "text/plain", "Unknown type".toByteArray())
                else json(out, JSONObject().put("ok", true).put("entry", FamilyLog.add(ctx, type)))
            }

            r.path == "/api/log" && r.method == "DELETE" -> {
                FamilyLog.remove(ctx, r.query["id"].orEmpty())
                ok(out)
            }

            r.path == "/api/say" -> {
                Speaker.say(ctx, JSONObject(r.text().ifEmpty { "{}" }).optString("text").take(400))
                ok(out)
            }

            r.path == "/api/times" -> {
                val cfg = Config.load(ctx)
                val days = (r.query["days"]?.toIntOrNull() ?: 7).coerceIn(1, 31)
                val arr = JSONArray()
                val d0 = LocalDate.now()
                for (i in 0 until days) {
                    val d = d0.plusDays(i.toLong())
                    val t = JSONObject()
                    PrayerCalc.times(cfg, d).forEach { (k, v) -> t.put(k, v) }
                    arr.put(JSONObject().put("date", d.toString()).put("times", t))
                }
                json(out, JSONObject().put("days", arr))
            }

            r.path == "/api/telegram" -> {
                val pend = JSONArray()
                synchronized(Telegram.pending) { Telegram.pending.forEach { (id, name) -> pend.put(JSONObject().put("id", id).put("name", name)) } }
                json(out, JSONObject().put("status", Telegram.status).put("pending", pend))
            }

            r.path == "/api/telegram/approve" && r.method == "POST" -> {
                val b = JSONObject(r.text())
                val id = b.optLong("id")
                val arr = Config.load(ctx).optJSONArray("telegramChats") ?: JSONArray()
                arr.put(JSONObject().put("id", id).put("name", b.optString("name")))
                Config.save(ctx, JSONObject().put("telegramChats", arr))
                synchronized(Telegram.pending) { Telegram.pending.remove(id) }
                ok(out)
            }

            // Sound on the TV: Quran radio, white noise, lullaby (played by the dashboard)
            r.path == "/api/player" && r.method == "POST" -> {
                val p = JSONObject(r.text())
                val mins = p.optInt("minutes", 0)
                p.put("since", System.currentTimeMillis())
                p.put("until", if (mins > 0) System.currentTimeMillis() + mins * 60000L else 0L)
                player = p
                ok(out)
            }

            r.path == "/api/player" && r.method == "DELETE" -> {
                player = null
                ok(out)
            }

            // Fetches news, football and radio lists for the dashboard (browsers block these directly)
            r.path == "/api/proxy" -> {
                val u = r.query["u"].orEmpty()
                if (!Proxy.allowed(ctx, u)) {
                    send(out, 400, "text/plain", "Not allowed".toByteArray())
                } else {
                    try {
                        val res = Proxy.get(u)
                        send(out, 200, res.first, res.second)
                    } catch (e: Exception) {
                        send(out, 502, "text/plain", e.toString().toByteArray())
                    }
                }
            }

            else -> notFound(out)
        }
    }

    private fun state(): JSONObject {
        val cfg = Config.load(ctx)
        val today = LocalDate.now()
        fun toJson(m: Map<String, Long>) = JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }

        val photos = JSONArray()
        photosDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".part") }
            ?.sortedBy { it.lastModified() }
            ?.forEach { photos.put(it.name) }

        val msg = message?.takeIf { it.optLong("until") > System.currentTimeMillis() }
        val nxt = AdhanScheduler.next(ctx)

        return JSONObject()
            .put("now", System.currentTimeMillis())
            .put("tz", TimeZone.getDefault().id)
            .put("config", cfg)
            .put(
                "prayers", JSONObject()
                    .put("today", toJson(PrayerCalc.times(cfg, today)))
                    .put("tomorrow", toJson(PrayerCalc.times(cfg, today.plusDays(1))))
            )
            .put(
                "adhan", JSONObject()
                    .put("playing", AdhanService.playing ?: JSONObject.NULL)
                    .put("since", AdhanService.since)
            )
            .put(
                "nextAdhan",
                if (nxt == null) JSONObject.NULL
                else JSONObject().put("prayer", nxt.first).put("at", nxt.second)
            )
            .put("photos", photos)
            .put("message", msg ?: JSONObject.NULL)
            .put("player", currentPlayer() ?: JSONObject.NULL)
            .put("phoneUrl", "http://${localIp() ?: "TV-IP"}:$port/phone")
            .put(
                "audio", JSONObject()
                    .put("normal", AdhanService.audioFile(ctx, "normal").exists())
                    .put("fajr", AdhanService.audioFile(ctx, "fajr").exists())
            )
            .put("motion", JSONObject().put("last", Motion.lastMotion).put("ok", Motion.ok))
            .put("version", BuildConfig.VERSION_NAME)
    }

    private fun currentPlayer(): JSONObject? {
        val p = player ?: return null
        val until = p.optLong("until", 0L)
        if (until > 0 && until < System.currentTimeMillis()) {
            player = null
            return null
        }
        return p
    }

    private fun localIp(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
    } catch (_: Exception) {
        null
    }
}
