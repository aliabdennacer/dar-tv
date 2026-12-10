package com.ali.dar

import android.service.dreams.DreamService
import android.webkit.WebView

/** Lets the dashboard run as the TV's screensaver (Settings → Screen saver → Dar Home). */
class DashboardDream : DreamService() {
    private var web: WebView? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = true
        val w = Web.create(this)
        web = w
        setContentView(w)
        Web.load(w, "&dream=1")
    }

    override fun onDetachedFromWindow() {
        web?.destroy()
        web = null
        super.onDetachedFromWindow()
    }
}
