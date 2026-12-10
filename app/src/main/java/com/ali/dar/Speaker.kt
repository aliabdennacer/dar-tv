package com.ali.dar

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Speaks short announcements with the TV's built-in text-to-speech. */
object Speaker {
    private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    private val pending = ArrayList<Pair<String, String>>()
    private var onDone: (() -> Unit)? = null

    fun lang(ctx: Context): String {
        val cfg = Config.load(ctx)
        val v = cfg.optString("voiceLang", "auto")
        return if (v == "ar" || v == "en") v else if (cfg.optString("lang") == "ar") "ar" else "en"
    }

    @Synchronized
    fun say(ctx: Context, text: String, done: (() -> Unit)? = null) {
        if (text.isBlank()) { done?.invoke(); return }
        onDone = done
        val l = lang(ctx)
        val t = tts
        if (t != null && ready) { speakNow(t, text, l); return }
        pending.add(text to l)
        if (t == null) {
            tts = TextToSpeech(ctx.applicationContext) { status ->
                synchronized(this) {
                    ready = status == TextToSpeech.SUCCESS
                    val engine = tts ?: return@synchronized
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) { onDone?.invoke(); onDone = null }
                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) { onDone?.invoke(); onDone = null }
                    })
                    if (ready) pending.forEach { speakNow(engine, it.first, it.second) } else onDone?.invoke()
                    pending.clear()
                }
            }
        }
    }

    private fun speakNow(t: TextToSpeech, text: String, l: String) {
        val loc = if (l == "ar") Locale("ar") else Locale.US
        val ok = t.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE
        t.language = if (ok) loc else Locale.US
        t.speak(text, TextToSpeech.QUEUE_ADD, Bundle(), "dar-" + System.nanoTime())
    }
}
