# Auto Scroll — APK pertama

Aplikasi Android untuk scroll otomatis di semua aplikasi (TikTok, Instagram,
browser, dan lainnya), dipicu deteksi wajah/mata lewat kamera depan
menggunakan OpenCV (Haar cascade).

## Cara kerja

- **Pemicu:** kamera depan (CameraX) → OpenCV `haarcascade_frontalface_default`
  + `haarcascade_eye`. Wajah terdeteksi = scroll jalan sesuai jeda;
  wajah tidak terlihat = jeda.
- **Cakupan:** semua aplikasi, lewat `AccessibilityService` + `dispatchGesture()`.
- **Kontrol:** tombol melayang (Jeda/Lanjut/Berhenti) + pengaturan jeda
  antar scroll (1–10 detik) dan jarak tiap scroll (200–1000 px).
- **Privasi:** semua pemrosesan kamera terjadi di perangkat. Tidak ada
  video atau gambar yang dikirim ke mana pun.

## Build

Setiap push ke `main` menjalankan GitHub Actions: JDK 17 + Gradle 8.7,
unduh OpenCV Android SDK 4.9.0 resmi, lalu `gradle assembleDebug`.
APK hasil build diunggah sebagai artifact dan sebagai release `v1.0.0`.

## Cara pasang di HP (sideload)

1. Unduh `app-debug.apk` dari release/artifact.
2. Buka file-nya, izinkan **"Install aplikasi tidak dikenal"** untuk
   browser/file manager yang dipakai.
3. Buka aplikasi **Auto Scroll**, ikuti 3 langkah setup di layar pertama:
   - Aktifkan layanan **Aksesibilitas** → pilih "Auto Scroll".
   - Izinkan **tombol melayang** (overlay).
   - Izinkan **kamera depan**.
4. **Android 13+:** kalau layanan Aksesibilitas tidak bisa diaktifkan,
   buka **Info Aplikasi → ikon titik tiga → "Izinkan setelan yang
   dibatasi"**, lalu aktifkan lagi layanannya.
5. Atur jeda dan jarak scroll, ketuk **Mulai Auto Scroll**.
6. Pindah ke aplikasi apa pun (mis. TikTok) — layar akan bergeser
   sendiri selama wajahmu terlihat kamera depan.
7. Berhenti: ketuk **Jeda** di tombol melayang, atau **Berhenti** di
   tombol melayang / notifikasi / aplikasi.

## Batasan yang diketahui

- APK ini **sideload** (bukan Play Store): API Aksesibilitas berisiko
  ditolak kalau diajukan ke Play Store.
- Beberapa merek HP agresif mematikan layanan latar belakang — kalau
  scroll tiba-tiba berhenti, buka lagi aplikasinya dan ketuk Mulai.
- Deteksi wajah butuh cahaya yang cukup; di tempat gelap, scroll akan
  sering jeda.

## Spesifikasi

- Kotlin + Gradle, minSdk 26, targetSdk 34
- CameraX 1.3.4, OpenCV 4.9.0 (Haar cascade), Material Components
