package com.ali.dar

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.io.File

/** Plays the adhan, wakes the screen, pauses other audio, restores volume after. */
class AdhanService : Service() {
    companion object {
        @Volatile var playing: String? = null
        @Volatile var since: Long = 0
        @Volatile private var instance: AdhanService? = null

        fun start(ctx: Context, prayer: String) {
            ctx.startForegroundService(Intent(ctx, AdhanService::class.java).putExtra("prayer", prayer))
        }

        fun stop() {
            val s = instance ?: return
            Handler(Looper.getMainLooper()).post { s.finish() }
        }

        fun audioFile(ctx: Context, type: String): File =
            File(ctx.filesDir, if (type == "fajr") "adhan_fajr.audio" else "adhan.audio")
    }

    private var player: MediaPlayer? = null
    private var wake: PowerManager.WakeLock? = null
    private var savedVolume = -1
    private var focus: AudioFocusRequest? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prayer = intent?.getStringExtra("prayer") ?: "dhuhr"
        val notif = Notification.Builder(this, App.CHANNEL_ADHAN)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Adhan")
            .setContentText(prayer.replaceFirstChar { it.uppercase() })
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(1, notif)
        }
        instance = this
        releasePlayer()
        play(prayer)
        return START_NOT_STICKY
    }

    private fun play(prayer: String) {
        val cfg = Config.load(this)
        playing = prayer
        since = System.currentTimeMillis()

        if (cfg.optBoolean("wakeScreen", true)) {
            try {
                val pm = getSystemService(PowerManager::class.java)
                @Suppress("DEPRECATION")
                val flags = PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE
                if (wake == null) {
                    wake = pm.newWakeLock(flags, "dar:adhan").apply { acquire(10 * 60 * 1000L) }
                }
            } catch (_: Exception) {
            }
            try {
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }

        val am = getSystemService(AudioManager::class.java)
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (savedVolume < 0) savedVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val pct = cfg.optInt("adhanVolume", 70).coerceIn(0, 100)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, (max * pct / 100.0).toInt().coerceAtLeast(1), 0)
        } catch (_: Exception) {
        }

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        if (focus == null) {
            focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs)
                .build()
                .also { am.requestAudioFocus(it) }
        }

        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(attrs)
            val custom = listOf(audioFile(this, prayer), audioFile(this, "normal"))
                .firstOrNull { it.exists() && it.length() > 0 }
            if (custom != null) {
                mp.setDataSource(custom.absolutePath)
            } else {
                val afd = resources.openRawResourceFd(R.raw.chime)
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
            }
            mp.setOnCompletionListener { finish() }
            mp.setOnErrorListener { _, _, _ -> finish(); true }
            mp.prepare()
            mp.start()
            player = mp
        } catch (e: Exception) {
            mp.release()
            finish()
        }
    }

    fun finish() {
        releasePlayer()
        val am = getSystemService(AudioManager::class.java)
        if (savedVolume >= 0) {
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0)
            } catch (_: Exception) {
            }
        }
        savedVolume = -1
        focus?.let { am.abandonAudioFocusRequest(it) }
        focus = null
        try {
            wake?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wake = null
        playing = null
        instance = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        AdhanScheduler.schedule(this)
    }

    private fun releasePlayer() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        player?.release()
        player = null
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }
}
