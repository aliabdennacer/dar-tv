package com.ali.dar

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Small cached fetcher for a few known sites, used by the dashboard and phone page. */
object Proxy {
    private val HOSTS = setOf(
        "www.aljazeera.com", "www.aljazeera.net", "aljazeera.net",
        "www.mp3quran.net", "mp3quran.net",
        "www.thesportsdb.com"
    )
    private const val TTL = 5 * 60 * 1000L
    private const val MAX = 3 * 1024 * 1024

    private class Entry(val at: Long, val type: String, val body: ByteArray)

    private val cache = HashMap<String, Entry>()

    fun allowed(ctx: Context, u: String): Boolean {
        if (!u.startsWith("https://")) return false
        val host = try { URL(u).host.lowercase() } catch (_: Exception) { return false }
        if (host in HOSTS) return true
        val news = Config.load(ctx).optString("newsUrl").trim()
        val newsHost = try { if (news.isEmpty()) "" else URL(news).host.lowercase() } catch (_: Exception) { "" }
        return newsHost.isNotEmpty() && host == newsHost
    }

    fun get(u: String): Pair<String, ByteArray> {
        synchronized(cache) {
            val e = cache[u]
            if (e != null && System.currentTimeMillis() - e.at < TTL) return e.type to e.body
        }
        var url = URL(u)
        repeat(5) {
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) DarHome/1.0")
            c.setRequestProperty("Accept", "*/*")
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: throw IOException("Bad redirect")
                url = URL(url, loc)
                c.disconnect()
                if (url.protocol != "https") throw IOException("Insecure redirect")
            } else {
                if (code != 200) throw IOException("HTTP $code")
                val type = c.contentType ?: "application/octet-stream"
                val buf = ByteArrayOutputStream()
                c.inputStream.use { inp ->
                    val chunk = ByteArray(16384)
                    while (true) {
                        val n = inp.read(chunk)
                        if (n < 0) break
                        buf.write(chunk, 0, n)
                        if (buf.size() > MAX) throw IOException("Too large")
                    }
                }
                val body = buf.toByteArray()
                synchronized(cache) {
                    if (cache.size > 30) cache.clear()
                    cache[u] = Entry(System.currentTimeMillis(), type, body)
                }
                return type to body
            }
        }
        throw IOException("Too many redirects")
    }
}
