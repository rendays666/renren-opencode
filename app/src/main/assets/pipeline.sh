#!/data/data/com.renren/files/usr/bin/bash
set -e

export HOME="$HOME"
export PREFIX="$PREFIX"
mkdir -p "$HOME" "$PREFIX/tmp"
cd "$HOME"

step() { echo "@@P $1 $2"; }
say() { echo "==> $*"; }

step 10 "Memeriksa paket"
if [ ! -f "$HOME/.renren-apt" ]; then
  yes | pkg update -y || true
  step 18 "Memasang proot-distro"
  pkg install -y proot-distro curl
  touch "$HOME/.renren-apt"
fi

CONTAINERS="$PREFIX/var/lib/proot-distro/containers"
if [ -d "$CONTAINERS/ubuntu" ]; then
  step 40 "Ubuntu sudah siap"
elif [ -f "$HOME/rootfs.tar" ]; then
  step 30 "Mengekstrak rootfs impor"
  mkdir -p "$CONTAINERS"
  tar -xf "$HOME/rootfs.tar" -C "$CONTAINERS"
  rm -f "$HOME/rootfs.tar"
  step 55 "Rootfs selesai diekstrak"
else
  step 30 "Mengunduh Ubuntu"
  proot-distro install ubuntu
  step 55 "Ubuntu terpasang"
fi

if [ ! -f "$HOME/.renren-oc" ]; then
  step 60 "Memasang opencode"
  proot-distro login ubuntu -- bash -lc '
    export DEBIAN_FRONTEND=noninteractive
    apt-get update || true
    apt-get install -y ca-certificates curl ttyd || true
    curl -fsSL https://opencode.ai/install | bash
  '
  touch "$HOME/.renren-oc"
fi

step 95 "Menjalankan server opencode"
exec proot-distro login ubuntu -- bash -lc '
  export PATH=/root/.opencode/bin:$PATH
  export OPENCODE_PASSWORD=__PW__
  nohup ttyd -p 7681 -i 127.0.0.1 -b /__TK__ -W bash >/tmp/renren-ttyd.log 2>&1 &
  exec opencode serve --hostname 127.0.0.1 --port 4097 --cors https://appassets.androidplatform.net
'
