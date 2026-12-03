## v1.7
- Perbaikan tema Terang: tulisan brand "H.O.M.T" di topbar kini putih (sebelumnya hitam di atas topbar gelap sehingga tidak terlihat), item navigasi bawah lebih terbaca, dan ikon watermark kartu lebih tegas. Tema AMOLED & Kontras Tinggi: topbar dan navigasi bawah ikut hitam pekat.

## v1.6
- Pilihan tema aplikasi (tombol 🎨 di topbar sesudah login): Bawaan (Lotus Dark), AMOLED (hitam pekat, hemat baterai), Terang (Siang Lapangan — latar terang agar terbaca di bawah sinar matahari), dan Kontras Tinggi (Anti Silau). Tema mengubah tampilan web dan native serempak dan tersimpan untuk pembukaan berikutnya.

## v1.5
- Kunci aplikasi biometrik: saat aplikasi dibuka, verifikasi sidik jari / wajah / PIN perangkat diminta sebelum isi H.O.M.T ditampilkan (kunci otomatis lagi bila aplikasi ditinggalkan di latar lebih dari 2 menit). Perangkat tanpa biometrik/PIN terdaftar tidak dikunci agar tidak terkunci permanen.

## v1.4
- Pemeriksa update diperkuat: cek update kini menunggu 8 detik setelah aplikasi dibuka (jaringan sering belum siap tepat saat cold start) dan mencoba lagi sekali setelah 25 detik bila belum ada hasil. Sebelumnya cek yang gagal karena jaringan belum siap hilang diam-diam tanpa dialog.

## v1.3
- Rilis pembuktian update otomatis: aplikasi v1.2 akan menawarkan update ke versi ini lewat GitHub Releases.
- Kompatibel dengan web H.O.M.T terbaru (sw homt-v2.11): perbaikan Export PDF di aplikasi Android — blob PDF kini dikirim langsung ke jembatan native (HomtNative) dan export menunggu library jsPDF siap; Export Excel tidak berubah (sudah terverifikasi).

## v1.2
- Penyamaan versi dengan APK WebView (smali) v1.1: seluruh fitur terakhir sudah sejajar — back 2x keluar, swipe antar halaman sesuai role, file chooser galeri/kamera, jembatan export PDF/Excel ke folder Download + notifikasi, unduhan http/https via DownloadManager, izin notifikasi Android 13+.
- Kompatibel dengan web H.O.M.T terbaru (sw homt-v2.10): perbaikan banner sesi UNAUTHORIZED, filter kartu dashboard, label role IT — semuanya sisi web, dimuat otomatis oleh WebView tanpa perubahan native.
- Versi ini adalah rilis parity untuk build CI pertama (keystore pribadi), menggantikan APK uji testkey.

## v1.1
- Perbaikan export PDF/Excel: unduhan blob (jsPDF/SheetJS) kini ditangkap dan disimpan ke folder Download lewat jembatan native (HomtBridge), dengan notifikasi "Unduhan selesai" yang bisa diketuk untuk membuka file. Sebelumnya export di WebView gagal diam-diam tanpa file dan tanpa notifikasi.
- Izin notifikasi (Android 13+) diminta saat aplikasi dibuka.

## v1.0
- Rilis pertama H.O.M.T Android: pembungkus WebView untuk aplikasi web H.O.M.T (lotus-garden-hotel.github.io/RDV/H_O_M_T.html) dengan tema sama seperti web (latar #060B18, aksen cyan).
- Back 2x untuk keluar: mundur di riwayat WebView dulu; bila tidak ada riwayat, geser pertama hanya menampilkan peringatan "Geser sekali lagi untuk keluar", geser kedua dalam 2 detik baru keluar aplikasi.
- Gesture swipe kanan/kiri untuk pindah halaman mengikuti urutan tab bawah (Dashboard, Report, Defect, Projects, Analytics) sesuai hak role; diabaikan saat modal/lightbox terbuka atau swipe dimulai dari kolom input.
- Foto Before/After dari galeri/kamera (file chooser), unduhan lewat DownloadManager, panel offline + coba lagi, splash screen + ikon H.O.M.T.
- Login tetap memakai nama + role web (sesi tersimpan di localStorage WebView).
- Cek update otomatis dari GitHub Releases saat aplikasi dibuka.
