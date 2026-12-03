package com.lotus.homt

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.PermissionRequest
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * H.O.M.T — pembungkus WebView untuk aplikasi web H.O.M.T
 * (https://lotus-garden-hotel.github.io/RDV/H_O_M_T.html).
 *
 * Tema mengikuti web: latar #060B18, aksen cyan #06B6D4.
 * Fitur native: splash screen, progress bar, pemilih file + kamera untuk
 * foto Before/After, unduhan lewat DownloadManager, panel offline + coba
 * lagi, Back 2x untuk keluar, gesture swipe kanan/kiri untuk pindah
 * halaman (dashboard/report/defects/projects/analytics sesuai role),
 * cek update GitHub Releases.
 */
class MainActivity : FragmentActivity() {

    private lateinit var root: FrameLayout
    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private var theme: HomtTheme = HomtTheme.LOTUS
    private lateinit var errorPanel: LinearLayout
    private lateinit var lockPanel: LinearLayout
    private var unlocked = false
    private var backgroundedAt = 0L
    private var updateCheckStarted = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var lastBackMs = 0L
    private var cameraUri: Uri? = null

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val cb = fileCallback ?: return@registerForActivityResult
            fileCallback = null
            if (result.resultCode != Activity.RESULT_OK) {
                cb.onReceiveValue(null)
                return@registerForActivityResult
            }
            val data = result.data
            val uris = mutableListOf<Uri>()
            when {
                data?.clipData != null -> {
                    val clip = data.clipData!!
                    for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
                }
                data?.data != null -> uris.add(data.data!!)
                cameraUri != null -> uris.add(cameraUri!!)
            }
            cb.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
            cameraUri = null
        }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        theme = HomtTheme.fromName(
            getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_THEME, null)
        )
        val bg = theme.nativeBg
        root = FrameLayout(this).apply { setBackgroundColor(bg) }

        webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(bg)
        }
        root.addView(webView)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP
            )
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#06B6D4"))
            visibility = View.GONE
        }
        root.addView(progress)

        errorPanel = buildErrorPanel(theme)
        root.addView(errorPanel)

        lockPanel = buildLockPanel(theme)
        root.addView(lockPanel)

        setContentView(root)
        applyWindowColors(theme)

        // Kunci biometrik: isi WebView disembunyikan sampai verifikasi lolos.
        if (lockRequired()) {
            webView.visibility = View.INVISIBLE
            lockPanel.visibility = View.VISIBLE
            window.decorView.post { if (!unlocked) showBiometricPrompt() }
        } else {
            unlocked = true
        }

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = "$userAgentString LotusHOMT/${BuildConfig.VERSION_NAME}"
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                val scheme = url.scheme ?: return false
                if (scheme == "http" || scheme == "https") {
                    return if (url.host == ADMIN_HOST) false else {
                        openExternal(url)
                        true
                    }
                }
                openExternal(url)
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                progress.visibility = View.GONE
                // Pasang gesture swipe + penangkap unduhan blob (idempoten di JS).
                view.evaluateJavascript(SWIPE_JS, null)
                view.evaluateJavascript(EXPORT_JS, null)
                // Terapkan tema tersimpan + tombol pemilih tema di topbar web.
                view.evaluateJavascript(theme.cssJs(), null)
                view.evaluateJavascript(THEME_BUTTON_JS, null)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showError()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                // Web H.O.M.T tidak memakai getUserMedia; foto diambil lewat
                // pemilih file/kamera native. Tolak semua permintaan media.
                request.deny()
            }

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (newProgress in 1..99) {
                    progress.visibility = View.VISIBLE
                    progress.progress = newProgress
                } else {
                    progress.visibility = View.GONE
                }
            }

            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val galleryIntent = params.createIntent()
                val chooser = Intent(Intent.ACTION_CHOOSER).apply {
                    putExtra(Intent.EXTRA_INTENT, galleryIntent)
                    putExtra(Intent.EXTRA_TITLE, "Pilih foto")
                    cameraIntent()?.let { putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(it)) }
                }
                return try {
                    fileChooserLauncher.launch(chooser)
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    false
                }
            }

            override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ -> result.confirm() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton("OK") { _, _ -> result.confirm() }
                    .setNegativeButton("Batal") { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }

            override fun onJsPrompt(
                view: WebView, url: String?, message: String?, defaultValue: String?, result: JsPromptResult
            ): Boolean {
                val input = android.widget.EditText(this@MainActivity).apply { setText(defaultValue ?: "") }
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setView(input)
                    .setPositiveButton("OK") { _, _ -> result.confirm(input.text.toString()) }
                    .setNegativeButton("Batal") { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }
        }

        webView.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            // blob:/data: ditangani HomtBridge via JS (DownloadManager tidak
            // bisa membaca blob).
            if (url.startsWith("blob:") || url.startsWith("data:")) return@DownloadListener
            try {
                val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val req = DownloadManager.Request(Uri.parse(url)).apply {
                    setMimeType(mimeType)
                    addRequestHeader("User-Agent", userAgent)
                    CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                    setTitle(name)
                }
                (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                Toast.makeText(this, "Mengunduh $name…", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal mengunduh file.", Toast.LENGTH_SHORT).show()
            }
        })

        webView.addJavascriptInterface(HomtBridge(this), "HomtNative")

        // Izin notifikasi (Android 13+) agar notifikasi unduhan tampil.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!unlocked) {
                    val nowLocked = System.currentTimeMillis()
                    if (nowLocked - lastBackMs < 2000L) finish()
                    else {
                        lastBackMs = nowLocked
                        Toast.makeText(this@MainActivity, "Geser sekali lagi untuk keluar", Toast.LENGTH_SHORT).show()
                    }
                    return
                }
                if (::webView.isInitialized && webView.canGoBack()) {
                    webView.goBack()
                    lastBackMs = 0L
                    return
                }
                // Tidak ada riwayat WebView: geser pertama hanya peringatan,
                // geser kedua dalam 2 detik baru keluar aplikasi.
                val now = System.currentTimeMillis()
                if (now - lastBackMs < 2000L) finish()
                else {
                    lastBackMs = now
                    Toast.makeText(this@MainActivity, "Geser sekali lagi untuk keluar", Toast.LENGTH_SHORT).show()
                }
            }
        })

        if (savedInstanceState == null) {
            webView.loadUrl(ADMIN_URL)
            if (unlocked) {
                updateCheckStarted = true
                checkUpdate()
            }
        } else {
            webView.restoreState(savedInstanceState)
        }
    }

    // ── Tema ─────────────────────────────────────────────────────────
    fun showThemeDialog() {
        val themes = HomtTheme.values()
        val labels = themes.map { it.label }.toTypedArray()
        val checked = themes.indexOf(theme)
        AlertDialog.Builder(this)
            .setTitle(R.string.theme_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                applyTheme(themes[which])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.lock_cancel, null)
            .show()
    }

    private fun applyTheme(newTheme: HomtTheme) {
        theme = newTheme
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(PREF_THEME, newTheme.name).apply()
        applyWindowColors(newTheme)
        if (::root.isInitialized) root.setBackgroundColor(newTheme.nativeBg)
        if (::webView.isInitialized) {
            webView.setBackgroundColor(newTheme.nativeBg)
            webView.evaluateJavascript(newTheme.cssJs(), null)
        }
        if (::progress.isInitialized) {
            progress.progressTintList =
                android.content.res.ColorStateList.valueOf(newTheme.accent)
        }
        // Bangun ulang panel agar warnanya mengikuti tema.
        if (::root.isInitialized) {
            if (::errorPanel.isInitialized) {
                val wasVisible = errorPanel.visibility == View.VISIBLE
                root.removeView(errorPanel)
                errorPanel = buildErrorPanel(newTheme)
                if (wasVisible) errorPanel.visibility = View.VISIBLE
                root.addView(errorPanel)
            }
            if (::lockPanel.isInitialized) {
                root.removeView(lockPanel)
                lockPanel = buildLockPanel(newTheme)
                if (!unlocked) lockPanel.visibility = View.VISIBLE
                root.addView(lockPanel)
            }
        }
        Toast.makeText(this, getString(R.string.theme_applied, newTheme.label), Toast.LENGTH_SHORT).show()
    }

    private fun applyWindowColors(t: HomtTheme) {
        window.statusBarColor = t.nativeBg
        window.navigationBarColor = t.nativeBg
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = t.lightBars
        controller.isAppearanceLightNavigationBars = t.lightBars
    }

    // ── Kunci biometrik ──────────────────────────────────────────────
    // Aktif hanya bila perangkat punya biometrik / PIN terdaftar; tanpa
    // itu aplikasi tidak dikunci (menghindari terkunci permanen).
    @Suppress("DEPRECATION")
    private fun lockRequired(): Boolean {
        val manager = BiometricManager.from(this)
        val result = if (Build.VERSION.SDK_INT >= 30) {
            manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            manager.canAuthenticate()
        }
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun buildLockPanel(t: HomtTheme): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(t.nativeBg)
            setPadding(dp(32), dp(32), dp(32), dp(32))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        panel.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply { bottomMargin = dp(16) }
        })
        panel.addView(TextView(this).apply {
            text = getString(R.string.lock_title)
            setTextColor(t.nativeTitle)
            textSize = 18f
            gravity = Gravity.CENTER
        })
        panel.addView(TextView(this).apply {
            text = getString(R.string.lock_msg)
            setTextColor(t.nativeMsg)
            textSize = 13f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(20) }
        })
        panel.addView(Button(this).apply {
            text = getString(R.string.lock_button)
            setOnClickListener { showBiometricPrompt() }
        })
        return panel
    }

    private fun showBiometricPrompt() {
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlock()
                }
                // Gagal/error: tetap terkunci; pengguna bisa coba lagi
                // lewat tombol di panel kunci.
            }
        )
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.lock_prompt_title))
            .setSubtitle(getString(R.string.lock_prompt_subtitle))
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .setNegativeButtonText(getString(R.string.lock_cancel))
        }
        try {
            prompt.authenticate(builder.build())
        } catch (e: Exception) {
            // Prompt tidak bisa ditampilkan (mis. konfigurasi perangkat):
            // jangan sampai pengguna terkunci permanen.
            unlock()
        }
    }

    private fun unlock() {
        unlocked = true
        backgroundedAt = 0L
        if (::lockPanel.isInitialized) lockPanel.visibility = View.GONE
        if (::webView.isInitialized) webView.visibility = View.VISIBLE
        if (!updateCheckStarted) {
            updateCheckStarted = true
            checkUpdate()
        }
    }

    private fun lockNow() {
        unlocked = false
        if (::webView.isInitialized) webView.visibility = View.INVISIBLE
        if (::lockPanel.isInitialized) lockPanel.visibility = View.VISIBLE
        showBiometricPrompt()
    }

    private fun buildErrorPanel(t: HomtTheme): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(t.nativeBg)
            setPadding(dp(32), dp(32), dp(32), dp(32))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        panel.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply { bottomMargin = dp(16) }
        })
        panel.addView(TextView(this).apply {
            text = getString(R.string.offline_title)
            setTextColor(t.nativeTitle)
            textSize = 18f
            gravity = Gravity.CENTER
        })
        panel.addView(TextView(this).apply {
            text = getString(R.string.offline_msg)
            setTextColor(t.nativeMsg)
            textSize = 13f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(20) }
        })
        panel.addView(Button(this).apply {
            text = getString(R.string.retry)
            setOnClickListener {
                errorPanel.visibility = View.GONE
                webView.reload()
            }
        })
        return panel
    }

    private fun showError() {
        errorPanel.visibility = View.VISIBLE
    }

    private fun cameraIntent(): Intent? = try {
        val photo = File(cacheDir, "camera_${System.currentTimeMillis()}.jpg")
        cameraUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", photo)
        Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, cameraUri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } catch (e: Exception) {
        null
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka tautan ini.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkUpdate() {
        CoroutineScope(Dispatchers.IO).launch {
            // Jaringan sering belum siap tepat saat aplikasi dibuka (WiFi baru
            // menyambung / HP baru bangun) sehingga cek pertama gagal diam-diam.
            // Beri jeda agar jaringan stabil, lalu coba lagi sekali bila belum
            // ada hasil.
            delay(8_000)
            var info = UpdateChecker.check()
            if (info == null) {
                delay(25_000)
                info = UpdateChecker.check()
            }
            val found = info ?: return@launch
            withContext(Dispatchers.Main) {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("${getString(R.string.update_title)}: v${found.versionName}")
                    .setMessage(found.changelog)
                    .setPositiveButton(R.string.update_now) { _, _ -> downloadUpdate(found) }
                    .setNegativeButton(R.string.update_later, null)
                    .show()
            }
        }
    }

    private fun downloadUpdate(info: UpdateChecker.UpdateInfo) {
        if (!UpdateChecker.canInstall(this)) {
            UpdateChecker.openInstallPermission(this)
            Toast.makeText(this, "Izinkan instalasi dari aplikasi ini, lalu coba lagi.", Toast.LENGTH_LONG).show()
            return
        }
        val dialog = AlertDialog.Builder(this)
            .setMessage(getString(R.string.downloading))
            .setCancelable(false)
            .create()
        dialog.show()
        CoroutineScope(Dispatchers.IO).launch {
            val file = runCatching { UpdateChecker.download(this@MainActivity, info) { } }.getOrNull()
            withContext(Dispatchers.Main) {
                dialog.dismiss()
                if (file != null) UpdateChecker.install(this@MainActivity, file)
                else Toast.makeText(this@MainActivity, "Gagal mengunduh update.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::webView.isInitialized) webView.saveState(outState)
    }

    override fun onPause() {
        if (::webView.isInitialized) webView.onPause()
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        if (unlocked) backgroundedAt = System.currentTimeMillis()
    }

    override fun onStart() {
        super.onStart()
        if (unlocked && backgroundedAt > 0L &&
            System.currentTimeMillis() - backgroundedAt > RELOCK_AFTER_MS) {
            lockNow()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) webView.onResume()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val ADMIN_HOST = "lotus-garden-hotel.github.io"
        const val ADMIN_URL = "https://lotus-garden-hotel.github.io/RDV/H_O_M_T.html"
        const val REQ_NOTIF = 2002
        const val RELOCK_AFTER_MS = 120_000L // kunci ulang sesudah 2 menit di latar
        const val PREFS = "homt_prefs"
        const val PREF_THEME = "theme"

        // Tombol pemilih tema di topbar web, di samping tombol keluar.
        // Topbar baru ada sesudah login (SPA tanpa reload), jadi pemasangan
        // dicoba berkala sampai berhasil.
        const val THEME_BUTTON_JS = "(function(){if(window.__homtThemeBtn)return;window.__homtThemeBtn=1;var n=0;var t=setInterval(function(){n++;var a=document.querySelector('.topbar-actions');if(a&&!a.querySelector('.homt-theme-btn')){var b=document.createElement('div');b.className='icon-btn homt-theme-btn';b.title='Tema';b.textContent='\uD83C\uDFA8';b.style.cssText='display:flex;align-items:center;justify-content:center;font-size:16px;cursor:pointer';b.onclick=function(){if(window.HomtNative&&window.HomtNative.openThemeSettings)window.HomtNative.openThemeSettings();};a.insertBefore(b,a.firstChild);}if(n>120)clearInterval(t);},1000);})();"

        // Gesture swipe kanan/kiri -> pindah halaman sesuai urutan tab bawah
        // dan hak role (ROLE_ACCESS) di web. Diabaikan saat modal/lightbox
        // terbuka atau swipe dimulai dari input. Ambang: >=80px horizontal,
        // dominan horizontal 2x vertikal, selesai <600ms.
        const val SWIPE_JS = """(function(){if(window.__homtSwipe)return;window.__homtSwipe=1;var sx=0,sy=0,st=0;document.addEventListener('touchstart',function(e){var t=e.changedTouches[0];sx=t.clientX;sy=t.clientY;st=Date.now();},{passive:true});document.addEventListener('touchend',function(e){var t=e.changedTouches[0];var dx=t.clientX-sx;var dy=t.clientY-sy;if(Date.now()-st>600)return;if(Math.abs(dx)<80||Math.abs(dx)<Math.abs(dy)*2)return;if(document.querySelector('[id${'$'}=-modal].open,#lightbox.open'))return;var g=e.target;if(g&&g.closest&&g.closest('input,textarea,select'))return;if(typeof STATE==='undefined'||typeof ROLE_ACCESS==='undefined'||typeof showPage!=='function')return;var tabs=['dashboard','report','defects','projects','analytics'].filter(function(p){return (ROLE_ACCESS[STATE.role]||[]).indexOf(p)>=0;});var cur=document.querySelector('.page.active');if(!cur)return;var i=tabs.indexOf(cur.id.replace('page-',''));if(i<0)return;var n=dx<0?i+1:i-1;if(n<0||n>=tabs.length)return;showPage(tabs[n]);},{passive:true});})();"""

        // Penangkap unduhan blob (export PDF/Excel): cegat klik <a download>
        // ber-URL blob:/data:, baca isinya, kirim ke HomtBridge untuk disimpan.
        const val EXPORT_JS = """(function(){if(window.__homtExport)return;window.__homtExport=1;document.addEventListener('click',function(e){var a=e.target&&e.target.closest?e.target.closest('a[download]'):null;if(!a)return;var h=a.getAttribute('href')||'';if(h.indexOf('blob:')!==0&&h.indexOf('data:')!==0)return;if(!window.HomtNative||!window.HomtNative.saveFile)return;e.preventDefault();var nm=a.getAttribute('download')||'homt-export';fetch(h).then(function(r){return r.blob();}).then(function(b){var fr=new FileReader();fr.onload=function(){window.HomtNative.saveFile(String(fr.result),nm,b.type||'');};fr.onerror=function(){window.HomtNative.saveFile('','','');};fr.readAsDataURL(b);}).catch(function(){window.HomtNative.saveFile('','','');});},true);})();"""
    }
}
