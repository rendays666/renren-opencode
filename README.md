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

1. Buka aplikasi. Runtime disiapkan otomatis, progres tampil dalam persen.
2. Kalau sudah ada rootfs lama, aplikasi memakainya — tidak mengunduh Ubuntu/opencode lagi.
3. Kalau belum, unduhan pertama: paket Termux, rootfs Ubuntu, lalu opencode.

APK ~35 MB.

### Memakai rootfs yang sudah ada (opsional, hemat ~140 MB)

Sekali di Termux yang lama:

```sh
tar -C $PREFIX/var/lib/proot-distro/containers -cf /sdcard/Download/renren-rootfs.tar ubuntu
```

Lalu buka aplikasi. Kalau file tidak terdeteksi, tekan **Impor file** dan pilih
`renren-rootfs.tar` dari folder Download. opencode, login model, config, dan
riwayat sesi ikut terbawa.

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
