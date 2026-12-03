package com.lotus.homt

import android.app.Application
import android.webkit.CookieManager
import android.webkit.WebView

class HomtApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Sesi login H.O.M.T disimpan halaman web di localStorage; cookie
        // diterima agar sesi tetap hidup antar buka aplikasi.
        CookieManager.getInstance().setAcceptCookie(true)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
    }
}
