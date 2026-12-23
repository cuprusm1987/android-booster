# Android Booster APK (Kotlin)

Aplikasi Android native (Dark Mode) untuk:
- **Hapus Cache** (`pm trim-caches 999G` + `drop_caches` otomatis saat mode Root)
- **Hapus File Sampah Aman** (`.tmp`, `.temp`, `.log`, thumbnails `DCIM/Pictures/Movies`, folder kosong)
- **Stop Background App Non-Penting** (`am kill-all` + `force-stop` + `appops RUN_IN_BACKGROUND ignore` di mode Root; `killBackgroundProcesses` di mode Non-Root)
- **Whitelist Aplikasi Penting** (WhatsApp, Telegram, Telepon, SMS, Jam, Launcher, Play Services)
- **Live RAM & Storage + Auto-Copy Log**

## Cara Build Jadi File `.apk` (Paling Mudah - Tanpa Android Studio!)
1. Buat repository baru di GitHub (bebas private/public).
2. Extract ZIP ini lalu upload semua isinya ke repository tersebut (pastikan folder `.github/workflows/build-apk.yml` ikut ter-upload).
3. Buka tab **Actions** di GitHub → tunggu ~2 menit sampai selesai hijau.
4. Download **`AndroidBooster-debug-apk`** → extract → install **`app-debug.apk`** di HP Android!

## Cara Build Lokal (Opsional)
Buka folder ini di **Android Studio** → `Build → Build Bundle(s) / APK(s) → Build APK(s)`.
