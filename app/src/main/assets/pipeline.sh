#!/data/data/com.renren/files/usr/bin/bash
set -e

export HOME="$HOME"
export PREFIX="$PREFIX"
mkdir -p "$HOME" "$PREFIX/tmp"
cd "$HOME"

# proot-distro mendeteksi Termux dari env TERMUX__*. Tanpa ini ia menganggap
# host ini Linux biasa: container disimpan di ~/.local/share dan proot jalan
# tanpa --link2symlink/--sysvipc, sehingga dpkg gagal ("unable to make backup
# link ... Permission denied") dan Ubuntu terunduh ulang setiap kali.
export TERMUX_APP__PACKAGE_NAME=com.renren
export TERMUX__PREFIX="$PREFIX"
export TERMUX__HOME="$HOME"
export TERMUX_APP__DATA_DIR="$(dirname "$PREFIX")"
export TERMUX_APP__APP_VERSION_NAME="${TERMUX_APP__APP_VERSION_NAME:-2.0}"

step() { echo "@@P $1 $2"; }
say() { echo "==> $*"; }

# Paket repo Termux berisi path /data/data/com.termux, jadi dpkg asli tidak bisa
# mengekstraknya di prefix com.renren. Wrapper ini menulis ulang .deb sebelum unpack.
setup_dpkg() {
  local real="$PREFIX/bin/dpkg.real"
  if [ ! -x "$real" ] && [ -f "$PREFIX/bin/dpkg" ]; then
    "$PREFIX/bin/dpkg-divert" --package renren-dpkg-wrapper --add --rename \
      --divert "$real" "$PREFIX/bin/dpkg" >/dev/null 2>&1 || true
    if [ ! -x "$real" ] && [ -f "$PREFIX/bin/dpkg" ]; then mv -f "$PREFIX/bin/dpkg" "$real"; fi
  fi
  cat > "$PREFIX/bin/dpkg" <<'DPKG_WRAPPER'
#!/data/data/com.renren/files/usr/bin/bash
set -u
PREFIX="${PREFIX:-/data/data/com.renren/files/usr}"
PATH="$PREFIX/bin:$PATH"
OLD=com.termux
NEW=com.renren
REAL="$PREFIX/bin/dpkg.real"

rewrite_deb() {
  local deb="$1" tmp l t s
  tmp=$(mktemp -d "$PREFIX/tmp/dpkg-rw.XXXXXX") || return 1
  if ! "$PREFIX/bin/dpkg-deb" -R "$deb" "$tmp/pkg"; then rm -rf "$tmp"; return 1; fi
  if [ -d "$tmp/pkg/data/data/$OLD" ]; then
    mv "$tmp/pkg/data/data/$OLD" "$tmp/pkg/data/data/$NEW"
  fi
  grep -rlZ --binary-files=text -F "/data/data/$OLD" "$tmp/pkg" 2>/dev/null \
    | xargs -0 -r sed -i "s|/data/data/com\.termux|/data/data/com.renren|g"
  while IFS= read -r -d '' l; do
    t=$(readlink "$l" 2>/dev/null) || continue
    case "$t" in *"$OLD"*) ln -snf "${t//$OLD/$NEW}" "$l" ;; esac
  done < <(find "$tmp/pkg" -type l -print0)
  for s in preinst postinst prerm postrm config triggers; do
    [ -f "$tmp/pkg/DEBIAN/$s" ] && chmod 0755 "$tmp/pkg/DEBIAN/$s"
  done
  if ! "$PREFIX/bin/dpkg-deb" -b "$tmp/pkg" "$tmp/out.deb" >/dev/null 2>&1; then
    rm -rf "$tmp"; return 1
  fi
  echo "$tmp/out.deb"
}

install=0
recursive=0
for a in "$@"; do
  case "$a" in
    --unpack|--install|-i|--extract|-x) install=1 ;;
    --recursive|-R) recursive=1 ;;
  esac
done

args=("$@")
replaced=()
if [ "$install" = 1 ]; then
  for i in "${!args[@]}"; do
    a="${args[$i]}"
    if [ -f "$a" ] && [ "${a##*.}" = "deb" ]; then
      if out=$(rewrite_deb "$a"); then
        args[$i]="$out"
        replaced+=("$(dirname "$out")")
      fi
    elif [ "$recursive" = 1 ] && [ -d "$a" ]; then
      for d in "$a"/*.deb; do
        [ -f "$d" ] || continue
        if out=$(rewrite_deb "$d"); then
          mv -f "$out" "$d"
          rm -rf "$(dirname "$out")"
        fi
      done
    fi
  done
fi

"$REAL" "${args[@]}"
rc=$?
for d in "${replaced[@]}"; do rm -rf "$d"; done
exit $rc
DPKG_WRAPPER
  chmod 755 "$PREFIX/bin/dpkg"
}
setup_dpkg

step 10 "Memeriksa paket"
if [ ! -f "$HOME/.renren-apt" ]; then
  yes | pkg update -y || true
  step 18 "Memasang proot-distro"
  pkg install -y proot-distro curl
  touch "$HOME/.renren-apt"
fi

CONTAINERS="$PREFIX/var/lib/proot-distro/containers"
OLD_CONTAINERS="$HOME/.local/share/proot-distro/containers"

# Build lama salah mendeteksi Termux dan menaruh container di ~/.local/share.
# Pindahkan sekali supaya tidak perlu unduh Ubuntu lagi. Aman karena build lama
# juga tidak memakai --link2symlink, jadi tidak ada symlink .l2s yang rusak.
if [ ! -d "$CONTAINERS/ubuntu" ] && [ -d "$OLD_CONTAINERS/ubuntu" ] &&
   [ ! -e "$OLD_CONTAINERS/ubuntu/rootfs/.l2s" ]; then
  step 25 "Memindahkan Ubuntu lama"
  mkdir -p "$CONTAINERS"
  mv "$OLD_CONTAINERS/ubuntu" "$CONTAINERS/ubuntu"
  rmdir "$OLD_CONTAINERS" 2>/dev/null || true
fi

if [ -d "$CONTAINERS/ubuntu" ]; then
  step 40 "Ubuntu sudah siap"
elif [ -n "${ROOTFS_SRC:-}" ] || [ -f "$HOME/rootfs.tar" ]; then
  step 30 "Mengekstrak rootfs impor"
  SRC="${ROOTFS_SRC:-$HOME/rootfs.tar}"
  mkdir -p "$CONTAINERS"
  rm -rf "$CONTAINERS"/.import-*
  TMP="$CONTAINERS/.import-$$"
  mkdir -p "$TMP"
  tar -xf "$SRC" -C "$TMP"
  rm -rf "$CONTAINERS/ubuntu"
  mv "$TMP/ubuntu" "$CONTAINERS/ubuntu"
  rm -rf "$TMP"
  if [ -z "${ROOTFS_SRC:-}" ]; then rm -f "$HOME/rootfs.tar"; fi
  step 55 "Rootfs selesai diekstrak"
else
  step 30 "Mengunduh Ubuntu"
  proot-distro install ubuntu
  step 55 "Ubuntu terpasang"
fi

if ! proot-distro login ubuntu -- bash -lc '
      test -x /root/.opencode/bin/opencode && command -v ttyd >/dev/null
    '; then
  step 62 "Memasang paket Ubuntu"
  proot-distro login ubuntu -- bash -lc '
    set -e
    export DEBIAN_FRONTEND=noninteractive
    dpkg --configure -a || true
    apt-get -f install -y || true
    apt-get update
    apt-get install -y ca-certificates curl ttyd
  '

  step 78 "Memasang opencode"
  proot-distro login ubuntu -- bash -lc '
    set -e
    f=$(mktemp)
    curl -fsSL https://opencode.ai/install -o "$f"
    bash "$f" --no-modify-path
    rm -f "$f"
    test -x /root/.opencode/bin/opencode
  '
  step 88 "opencode terpasang"
fi
rm -f "$HOME/.renren-oc"

step 95 "Menjalankan server opencode"
exec proot-distro login ubuntu -- bash -lc '
  export PATH=/root/.opencode/bin:$PATH
  export OPENCODE_PASSWORD=__PW__
  nohup ttyd -p 7681 -i 127.0.0.1 -b /__TK__ -W bash >/tmp/renren-ttyd.log 2>&1 &
  exec opencode serve --hostname 127.0.0.1 --port 4097 --cors https://appassets.androidplatform.net
'
