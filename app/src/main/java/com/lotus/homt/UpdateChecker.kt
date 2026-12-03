package com.lotus.homt

import android.content.Context
import android.content.Intent
import android.util.Log
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Update online lewat GitHub Releases (pola sama dengan Lotus Installer).
 *
 * Format Release yang diharapkan (dibuat otomatis oleh workflow CI):
 * - tag: v<versionName> (mis. v1.1)
 * - body: baris pertama "versionCode: <angka>", baris berikutnya changelog
 * - asset: file .apk
 *
 * Update hanya bisa menimpa aplikasi lama bila ditandatangani kunci yang
 * sama — karena itu CI menandatangani APK rilis dengan keystore tetap
 * dari GitHub Secrets (lihat PANDUAN-SETUP.md).
 */
object UpdateChecker {
    // Ganti bila nama repo berbeda.
    const val GITHUB_REPO = "kangd14n86/H.O.M.T-Mobile"
    private const val TAG = "HomtUpdate"

    data class UpdateInfo(
        val versionName: String,
        val versionCode: Int,
        val changelog: String,
        val apkUrl: String
    )

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "LotusHOMT/${BuildConfig.VERSION_NAME}")
        Log.d(TAG, "GET $url -> HTTP ${conn.responseCode}")
        return conn.inputStream.bufferedReader().use { it.readText() }
    }

    /** Kembalikan info update bila ada versi lebih baru, null bila tidak ada/gagal. */
    fun check(): UpdateInfo? = runCatching {
        val json = JSONObject(get("https://api.github.com/repos/$GITHUB_REPO/releases/latest"))
        val tag = json.optString("tag_name").removePrefix("v")
        val body = json.optString("body")
        val lines = body.lineSequence().toList()
        val codeLine = lines.firstOrNull { it.startsWith("versionCode:") }
        val code = codeLine?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0
        val changelog = lines.filter { !it.startsWith("versionCode:") }.joinToString("\n").trim()
        val assets = json.optJSONArray("assets")
        var apkUrl = ""
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                if (a.optString("name").endsWith(".apk")) {
                    apkUrl = a.optString("browser_download_url")
                    break
                }
            }
        }
        if (apkUrl.isBlank()) return null
        val newer = when {
            code > 0 -> code > BuildConfig.VERSION_CODE
            else -> compareVersions(tag, BuildConfig.VERSION_NAME) > 0
        }
        Log.d(TAG, "tag=$tag code=$code current=${BuildConfig.VERSION_CODE} newer=$newer apk=${apkUrl.isNotBlank()}")
        if (newer) UpdateInfo(tag.ifBlank { "?" }, code, changelog.ifBlank { "(tanpa catatan)" }, apkUrl) else null
    }.onFailure { Log.d(TAG, "check gagal: ${it.javaClass.simpleName}: ${it.message}") }.getOrNull()

    private fun compareVersions(a: String, b: String): Int {
        val pa = a.split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = (pa.getOrNull(i) ?: 0) - (pb.getOrNull(i) ?: 0)
            if (d != 0) return d
        }
        return 0
    }

    /** Unduh APK update ke cache, laporkan progres persen lewat callback. */
    fun download(ctx: Context, info: UpdateInfo, onProgress: (Int) -> Unit): File {
        val dst = File(ctx.cacheDir, "homt-update-${info.versionName}.apk")
        val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 60_000
        conn.setRequestProperty("User-Agent", "LotusHOMT/${BuildConfig.VERSION_NAME}")
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            dst.outputStream().use { output ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    if (total > 0) onProgress((done * 100 / total).toInt())
                }
            }
        }
        return dst
    }

    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
    }
}
