package com.ali.dar

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

object Web {
    @SuppressLint("SetJavaScriptEnabled")
    fun create(ctx: Context): WebView {
        val w = WebView(ctx)
        w.setBackgroundColor(Color.BLACK)
        with(w.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.isFocusable = true
        w.isFocusableInTouchMode = true
        w.webViewClient = object : WebViewClient() {
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                // The local server may still be starting: try again shortly.
                if (request.isForMainFrame) view.postDelayed({ view.reload() }, 3000)
            }
        }
        return w
    }

    fun load(w: WebView, extra: String = "") {
        w.loadUrl("http://127.0.0.1:${App.PORT}/?tv=1$extra")
    }
}
