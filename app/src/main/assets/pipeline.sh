#!/data/data/com.renren/files/usr/bin/bash
set -e

export HOME="$HOME"
export PREFIX="$PREFIX"
mkdir -p "$HOME" "$PREFIX/tmp"
cd "$HOME"

say() { echo "==> $*"; }

if [ ! -f "$HOME/.renren-apt" ]; then
  say "Memperbarui paket Termux"
  yes | pkg update -y || true
  say "Memasang proot-distro"
  pkg install -y proot-distro curl
  touch "$HOME/.renren-apt"
fi

ROOTFS="$PREFIX/var/lib/proot-distro/installed-rootfs/ubuntu"
if [ ! -d "$ROOTFS" ]; then
  say "Mengunduh Ubuntu"
  proot-distro install ubuntu
fi

if [ ! -f "$HOME/.renren-oc" ]; then
  say "Memasang opencode di dalam Ubuntu"
  proot-distro login ubuntu -- bash -lc 'export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get install -y ca-certificates curl ttyd && curl -fsSL https://opencode.ai/install | bash'
  touch "$HOME/.renren-oc"
fi

say "Menjalankan server opencode"
exec proot-distro login ubuntu -- bash -lc '
  export PATH=/root/.opencode/bin:$PATH
  export OPENCODE_PASSWORD=__PW__
  nohup ttyd -p 7681 -i 127.0.0.1 -b /__TK__ -W bash >/tmp/renren-ttyd.log 2>&1 &
  exec opencode serve --hostname 127.0.0.1 --port 4097 --cors https://appassets.androidplatform.net
'
