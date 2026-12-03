package com.lotus.homt

import android.graphics.Color

/**
 * Tema aplikasi H.O.M.T. Setiap tema membawa warna native (latar, teks
 * panel, aksen, warna bar sistem) dan override variabel CSS web
 * (:root) yang disuntikkan ke WebView, sehingga tampilan web dan
 * native berubah serempak.
 *
 * - LOTUS   : bawaan web (navy gelap).
 * - AMOLED  : hitam pekat, hemat baterai di layar AMOLED.
 * - TERANG  : latar terang untuk keterbacaan di lapangan siang hari.
 * - KONTRAS : kontras tinggi anti silau untuk kerja luar ruangan.
 */
enum class HomtTheme(
    val label: String,
    val nativeBg: Int,
    val nativeTitle: Int,
    val nativeMsg: Int,
    val accent: Int,
    val lightBars: Boolean,
    val cssVars: String,
    val extraCss: String = ""
) {
    LOTUS(
        "Bawaan (Lotus Dark)",
        Color.parseColor("#060B18"), Color.parseColor("#F0F9FF"),
        Color.parseColor("#94A3B8"), Color.parseColor("#06B6D4"),
        false, ""
    ),
    AMOLED(
        "AMOLED (Hitam Pekat)",
        Color.BLACK, Color.parseColor("#F0F9FF"),
        Color.parseColor("#9CA3AF"), Color.parseColor("#06B6D4"),
        false,
        "--bg-0:#000000;--bg-1:#050505;--bg-2:#0a0a0a;--bg-3:#161616;" +
            "--border:rgba(255,255,255,0.10);--shadow-card:none;--shadow-glow:none;",
        ".topbar{background:rgba(0,0,0,0.95)!important}" +
            ".bottom-nav{background:rgba(0,0,0,0.97)!important}"
    ),
    TERANG(
        "Terang (Siang Lapangan)",
        Color.parseColor("#F4F6FB"), Color.parseColor("#0F172A"),
        Color.parseColor("#475569"), Color.parseColor("#0891B2"),
        true,
        "--bg-0:#f4f6fb;--bg-1:#ffffff;--bg-2:#eef1f8;--bg-3:#e2e8f5;" +
            "--border:rgba(15,23,42,0.10);--border-active:rgba(37,99,235,0.45);" +
            "--accent-blue:#2563eb;--accent-cyan:#0891b2;--accent-amber:#d97706;" +
            "--accent-red:#dc2626;--accent-green:#059669;--accent-purple:#7c3aed;" +
            "--text-0:#0f172a;--text-1:#475569;--text-2:#64748b;" +
            "--status-open:#dc2626;--status-inprogress:#d97706;--status-waiting:#7c3aed;" +
            "--status-resolved:#2563eb;--status-closed:#059669;" +
            "--shadow-card:0 4px 24px rgba(15,23,42,0.10);--shadow-glow:none;",
        ".topbar-brand{color:#ffffff!important}" +
            ".bottom-nav .nav-item{color:#94a3b8!important}" +
            ".bottom-nav .nav-item.active{color:#60a5fa!important}" +
            ".metric-icon{opacity:0.35!important}"
    ),
    KONTRAS(
        "Kontras Tinggi (Anti Silau)",
        Color.BLACK, Color.WHITE,
        Color.parseColor("#E8E8E8"), Color.parseColor("#22D3EE"),
        false,
        "--bg-0:#000000;--bg-1:#000000;--bg-2:#0d0d0d;--bg-3:#1c1c1c;" +
            "--border:rgba(255,255,255,0.35);--border-active:rgba(34,211,238,0.6);" +
            "--accent-blue:#60a5fa;--accent-cyan:#22d3ee;--accent-amber:#fbbf24;" +
            "--accent-red:#f87171;--accent-green:#34d399;--accent-purple:#c4b5fd;" +
            "--text-0:#ffffff;--text-1:#e8e8e8;--text-2:#c8c8c8;" +
            "--status-open:#f87171;--status-inprogress:#fbbf24;--status-waiting:#c4b5fd;" +
            "--status-resolved:#60a5fa;--status-closed:#34d399;" +
            "--shadow-card:none;--shadow-glow:none;",
        ".topbar{background:rgba(0,0,0,0.95)!important}" +
            ".bottom-nav{background:rgba(0,0,0,0.97)!important}"
    );

    /** JS yang memasang/mengosongkan override CSS tema di halaman web. */
    fun cssJs(): String =
        "(function(){var s=document.getElementById('homt-theme');" +
            "if(!s){s=document.createElement('style');s.id='homt-theme';" +
            "document.head.appendChild(s);}s.textContent='" +
            (if (cssVars.isEmpty()) "" else ":root{$cssVars}") + extraCss + "';})();"

    companion object {
        fun fromName(name: String?): HomtTheme =
            values().firstOrNull { it.name == name } ?: LOTUS
    }
}
