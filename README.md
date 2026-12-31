# Lalx Live Overlay (Vertical Mini Card)

## 1. Patch bot Termux (`~/live-bot`)
Salin `bot-patch/overlay.js` ke `~/live-bot/src/overlay.js`, lalu jalankan:
```bash
cd ~/live-bot
node /path/ke/bot-patch/patch_index.js
node src/index.js
```
Cek endpoint: `http://127.0.0.1:3000/api/status`

## 2. Build APK lewat GitHub Actions
1. Buat repo baru di GitHub (private/public bebas).
2. Upload semua isi folder ini (termasuk folder `.github/workflows/build.yml`).
3. Buka tab **Actions** di repo GitHub, tunggu workflow **Build Android APK** selesai (~2 menit).
4. Download artifact **LalxOverlay-APK**, ekstrak, lalu install `app-debug.apk`.
