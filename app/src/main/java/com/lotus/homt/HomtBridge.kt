package com.lotus.homt

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileOutputStream

/**
 * Jembatan JS -> native untuk unduhan blob (export PDF jsPDF / Excel XLSX).
 * WebView tidak bisa mengunduh blob: URL sendiri; JS membaca blob sebagai
 * data URL lalu memanggil saveFile(). File ditulis ke folder Download dan
 * notifikasi "Unduhan selesai" ditampilkan (tap notifikasi = buka file).
 */
class HomtBridge(private val ctx: Context) {

    /** Dipanggil tombol tema (🎨) di topbar web untuk membuka pemilih tema native. */
    @JavascriptInterface
    fun openThemeSettings() {
        (ctx as? MainActivity)?.let { act -> act.runOnUiThread { act.showThemeDialog() } }
    }

    @JavascriptInterface
    fun saveFile(dataUrl: String?, fileName: String?, mimeType: String?) {
        try {
            if (dataUrl.isNullOrEmpty()) { fail(); return }
            val b64 = dataUrl.substringAfter(",", dataUrl)
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            var name = fileName?.takeIf { it.isNotBlank() } ?: "homt-export"
            name = name.replace("/", "_").replace("\\", "_")
            val mime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
            val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val u = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: run { fail(); return }
                ctx.contentResolver.openOutputStream(u)?.use { it.write(bytes) }
                    ?: run { fail(); return }
                u
            } else {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val f = File(dir, name)
                FileOutputStream(f).use { it.write(bytes) }
                Uri.fromFile(f)
            }
            showNotification("Unduhan selesai", name, uri, mime)
        } catch (e: Exception) {
            fail()
        }
    }

    private fun fail() =
        showNotification("Export gagal", "File tidak dapat disimpan. Coba lagi.", null, "")

    private fun showNotification(title: String, text: String, uri: Uri?, mime: String) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Unduhan H.O.M.T", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val builder = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
            if (uri != null) {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val pi = PendingIntent.getActivity(
                    ctx, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                builder.setContentIntent(pi)
            }
            nm.notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), builder.build())
        } catch (e: Exception) {
            // Notifikasi gagal tidak boleh menjatuhkan aplikasi.
        }
    }

    companion object { const val CHANNEL = "homt_downloads" }
}
