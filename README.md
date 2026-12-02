# Renren OpenCode

APK Android ringan untuk memakai **opencode** yang berjalan di Ubuntu (proot-distro) di Termux.
Satu ikon: chat ala Claude + tab terminal, tanpa perlu ngetik command.

## Isi

- `app/` — aplikasi Android (Kotlin, WebView, tanpa dependency AndroidX).
- `app/src/main/assets/index.html` — UI chat: streaming, blok kode + tombol salin, lampiran gambar/file.
- `.github/workflows/build.yml` — build APK otomatis dan unggah ke Release `latest`.

## Cara pakai

1. **Termux dari F-Droid** (jangan dari Play Store).
2. Sekali saja di Termux:
   ```sh
   pkg install proot-distro tmux
   termux-setup-storage
   echo 'allow-external-apps=true' >> ~/.termux/termux.properties
   ```
   Lalu tutup-tutup Termux (force stop) supaya setelan aktif.
3. Pastikan Ubuntu + opencode sudah ada:
   ```sh
   proot-distro login ubuntu
   opencode --version
   ```
4. Opsional, untuk tab Terminal di dalam aplikasi:
   ```sh
   proot-distro login ubuntu -- bash -lc 'apt-get update && apt-get install -y ttyd'
   ```
5. Ambil APK dari halaman **Releases** repo ini, install, buka aplikasi.
6. Ketuk **Nyalakan server** pada layar kosong. Tunggu sampai titik hijau menyala.

Aplikasi akan mengirim perintah ke Termux (`RUN_COMMAND`) untuk menjalankan:

```
opencode serve --hostname 127.0.0.1 --port 4097 --cors https://appassets.androidplatform.net
```

di dalam Ubuntu, lewat sesi `tmux` bernama `renren`.

## Catatan

- APK ditandatangani debug. Untuk update, uninstall dulu versi lama.
- Password server dibuat acak di perangkat dan hanya tersimpan di app + proses server lokal.
- Terminal memakai `ttyd` di `127.0.0.1:7681` dengan base path acak, hanya bisa diakses dari perangkat itu.
- Server hanya mendengarkan `127.0.0.1`, tidak terbuka ke jaringan.
- Kalau tombol nyala server tidak bereaksi: cek `allow-external-apps=true`, lalu restart Termux.
