#!/usr/bin/env bash
# Compila PICsim (commit fijado) con el NDK para una ABI de C-PIC.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
source "$root/tools/ndk/common.sh"
source "$root/tools/ndk/abi.sh"
select_android_abi "${1:?Uso: build_picsim.sh <abi>}"

PICSIM_COMMIT="3ee791875e15097a2d219c6afe08a8eadc17b673"
fetch_archive picsim.tar.gz 3e7af19dda49dea32967c0c0de5086f565c3c7fb46b7389e96eb927659ded682 \
    "https://github.com/lcgamboa/picsim/archive/${PICSIM_COMMIT}.tar.gz"

rm -rf "$build_dir/picsim"
mkdir -p "$build_dir/picsim"
tar -xf "$ARCHIVE_PATH" --strip-components=1 -C "$build_dir/picsim"
cd "$build_dir/picsim"

cflags_lib="-fPIC -Oz -ffile-prefix-map=$destdir= -fsigned-char -D_GNU_SOURCE -I../include -I."
cflags_cli="-fPIE -Oz -ffile-prefix-map=$destdir= -fsigned-char -D_GNU_SOURCE -I../include -I."
ldflags="-pie -Wl,-z,max-page-size=16384 -Wl,--build-id=sha1"

echo "=== [$abi] PICsim $PICSIM_COMMIT ==="
run_logged lib.log make -C src libpicsim.a CC="$cc" AR="$ar" RANLIB="$ranlib" FLAGS="$cflags_lib"
(
    cd src
    run_logged link.log "$cc" $cflags_cli $ldflags picsim.c libpicsim.a -o picsim -lm
)

mkdir -p "$stage_usr/bin" "$stage_usr/include/picsim" \
    "$stage_usr/share/doc/picsim" "$stage_usr/share/picsim/examples/pic16f628a"
"$strip" --strip-unneeded src/picsim
install -m 0755 src/picsim "$stage_usr/bin/picsim"
install -m 0644 include/*.h "$stage_usr/include/picsim/"
for f in COPYING README.md VERSION; do
    [[ -f "$f" ]] && install -m 0644 "$f" "$stage_usr/share/doc/picsim/$f"
done
for f in sdcc.hex sdcc.asm sdcc.c; do
    [[ -f "examples/sdcc/$f" ]] && install -m 0644 "examples/sdcc/$f" "$stage_usr/share/picsim/examples/pic16f628a/$f"
done
echo "=== [$abi] PICsim instalado en $stage_usr/bin/picsim ==="
