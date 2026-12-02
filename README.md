# Renren OpenCode

Satu APK untuk memakai **opencode** di Android. Tidak perlu install Termux, tidak perlu
setting apa pun selain menekan tombol pertama kali.

## Cara kerja

```
APK (applicationId com.renren, targetSdk 28)
 ├─ UI chat ala Claude (WebView) + tab terminal
 ├─ Foreground service + wake lock
 └─ Bootstrap Termux yang sudah di-relokasi ke package ini
      └─ proot-distro → Ubuntu
           └─ opencode serve di 127.0.0.1:4097
```

Bootstrap Termux resmi memakai path `/data/data/com.termux/files/usr`. Script
`scripts/relocate.py` mengganti `com.termux` menjadi `com.renren` (panjang sama,
aman untuk binary ELF) saat build, jadi binary Termux berjalan di package ini
tanpa mengganggu Termux yang sudah terpasang.

## Pertama kali buka

1. Buka aplikasi. Runtime disiapkan otomatis, log tampil di layar.
2. Unduhan pertama: paket Termux, rootfs Ubuntu, lalu opencode.
3. Setelah server hidup, chat siap dipakai.

APK ~35 MB. Unduhan pertama ~150 MB.

## Batasan

- `targetSdk 28` wajib, supaya binary bisa dieksekusi dari folder aplikasi.
  Konsekuensinya APK ini hanya untuk sideload, tidak bisa ke Play Store.
- APK ditandatangani debug; update perlu uninstall dulu.
- Terminal memakai `ttyd` di `127.0.0.1:7681` dengan base path acak.
- Server hanya mendengarkan `127.0.0.1`.

## Build

GitHub Actions (`.github/workflows/build.yml`):

1. unduh bootstrap Termux aarch64,
2. relokasi ke `com.renren`,
3. `gradle :app:assembleDebug`,
4. unggah ke Release `latest`.
