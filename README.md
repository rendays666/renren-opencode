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

Paket yang dipasang lewat `pkg`/`apt` juga ditulis ulang sebelum unpack oleh
wrapper `dpkg`, karena arsip repo Termux menyimpan path `com.termux` di dalamnya.

## Pertama kali buka

1. Buka aplikasi. Runtime disiapkan otomatis, progres tampil dalam persen.
2. Kalau sudah ada rootfs lama, aplikasi memakainya — tidak mengunduh Ubuntu/opencode lagi.
3. Kalau belum, unduhan pertama: rootfs Ubuntu, lalu opencode. Bootstrap
   Termux (~33 MB) sudah ikut di dalam APK.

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
- APK ditandatangani dengan keystore tetap. Update bisa menimpa versi lama
  tanpa uninstall dan data runtime tetap ada.
- Terminal memakai `ttyd` di `127.0.0.1:7681` dengan base path acak 128-bit.
  Auth tidak dipasang karena WebSocket ttyd tidak membawa header Basic dari
  WebView; proteksinya loopback + path rahasia.
- Server hanya mendengarkan `127.0.0.1` dan memakai `OPENCODE_PASSWORD`.

## Update

- Cara termudah: pasang [Obtainium](https://github.com/ImranR98/Obtainium),
  tambahkan repo `rendays666/renren-opencode`, lalu pilih APK dari release.
- Atau buka **Pengaturan → Update** di app, unduh APK dari GitHub Releases,
  lalu install seperti biasa.
- Selama signature sama dan `versionCode` naik, Android menginstall menimpa
  tanpa menghapus data.

## Build

GitHub Actions (`.github/workflows/build.yml`):

1. baca `VERSION_CODE` / `VERSION_NAME` dari nomor run,
2. decode keystore dari Secrets,
3. unduh bootstrap Termux aarch64,
4. relokasi ke `com.renren`,
5. `gradle :app:assembleDebug`,
6. unggah ke Release bertag `v2.0.<run>`.

Secrets yang diperlukan: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`,
`KEY_PASSWORD`. Simpan salinan keystore di luar GitHub; kalau hilang, update
berikutnya harus uninstall.

Buat keystore sekali. Tanpa PC, jalankan di tab **Terminal** app (Ubuntu):

```sh
apt-get update && apt-get install -y openjdk-17-jre-headless python3
keytool -genkeypair -v -keystore /root/renren-release.jks -alias renren \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass 'PASSWORD_KUAT' -keypass 'PASSWORD_KUAT' \
  -dname "CN=Renren OpenCode, O=Renren, C=ID"
base64 -w0 /root/renren-release.jks > /root/renren-release.txt
cd /root && python3 -m http.server 8080 --bind 127.0.0.1
```

Buka Chrome ke `http://127.0.0.1:8080/renren-release.txt`, lalu salin isi file
itu ke Secret `KEYSTORE_BASE64` lewat GitHub di browser. Unduh juga
`http://127.0.0.1:8080/renren-release.jks` dan simpan di tempat aman — kalau
file ini hilang, update berikutnya harus uninstall.

Isi Secrets: `KEYSTORE_BASE64` = isi file `.txt`, `KEYSTORE_PASSWORD` dan
`KEY_PASSWORD` = password tadi, `KEY_ALIAS` = `renren`. Jangan commit `.jks`.
`PASSWORD_KUAT` jangan dipakai di tempat lain.

## Mengukur lag

App mencatat waktu ke `runtime.log` dengan awalan `[timing]`. Lihat lewat
**Pengaturan → Log**. Yang dicatat: `service start`, `bootstrap ready`,
`rootfs ready`, `process start`, `ui init`, `server ready`, `prompt sent`,
`first token`, `execution done`. Selisih antar baris = durasi tahap itu.

## Migrasi sekali ke signature baru

Karena APK lama ditandatangani debug acak, perpindahan ke keystore tetap butuh
satu kali uninstall. **Jangan uninstall sebelum file tar ada di Downloads.**
Urutannya: buat keystore → isi Secrets → build APK baru → backup → uninstall →
install APK baru → impor. Backup dulu lewat Terminal di app lama:

1. Buka tab **Terminal**.
2. Hentikan server dulu supaya database sesi tidak berubah saat disalin
   (UI chat akan terputus, itu normal):
   ```sh
   pkill -f 'opencode serve' || true
   ```
3. Jalankan (butuh ruang kosong ~2× ukuran rootfs):
   ```sh
   apt-get update && apt-get install -y python3
   cd / && tar --exclude=./proc --exclude=./sys --exclude=./dev \
     --exclude=./tmp --exclude=./run --exclude=./sdcard \
     --exclude=./storage --exclude=./mnt --exclude=./media \
     --exclude=./var/cache/apt --exclude=./var/lib/apt/lists \
     --transform='s|^\./|ubuntu/rootfs/|' -czf /tmp/renren-rootfs.tar.gz .
   tar -tzf /tmp/renren-rootfs.tar.gz | grep -m1 '^ubuntu/rootfs/' || echo 'STRUKTUR SALAH'
   cd /tmp && python3 -m http.server 8080 --bind 127.0.0.1
   ```
   Harus muncul baris `ubuntu/rootfs/...`. Kalau yang muncul `STRUKTUR SALAH`,
   jangan lanjut — tar salah struktur dan restore akan gagal.
4. Buka Chrome di HP ke `http://127.0.0.1:8080/renren-rootfs.tar.gz`,
   biarkan terunduh ke Downloads.
5. Uninstall app lama, install APK baru.
6. Buka app, izinkan akses file kalau diminta. Runtime otomatis menemukan
   `renren-rootfs.tar.gz` di Download dan mengekstraknya (progres terlihat).
   Jangan tutup app sampai ekstrak selesai. Tombol **Impor file** hanya perlu
   kalau nama file berbeda atau file dipindah dari Download.
   Kalau app terlanjur mengunduh Ubuntu, uninstall lalu ulangi setelah file
   tar ada di Download dan izin file diberikan.

Tar itu berisi rootfs Ubuntu, `opencode`, config, sesi, dan project di dalam
rootfs. File di `/sdcard` di luar rootfs tidak ikut; backup manual kalau perlu.
Setelah unduhan selesai, matikan `python3 -m http.server` (Ctrl+C) supaya file
tidak terus terbuka. Setelah restore, app tetap butuh internet sekali untuk
`pkg install proot-distro` di Termux — rootfs dan opencode tidak diunduh ulang.
