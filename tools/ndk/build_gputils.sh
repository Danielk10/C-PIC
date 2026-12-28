#!/usr/bin/env bash
# Compila gputils 1.5.2 (gpasm, gplink, gplib, ...) para una ABI de C-PIC.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
source "$root/tools/ndk/common.sh"
source "$root/tools/ndk/abi.sh"
select_android_abi "${1:?Uso: build_gputils.sh <abi>}"

fetch_archive gputils-1.5.2.tar.bz2 8fb8820b31d7c1f7c776141ccb3c4f06f40af915da6374128d752d1eee3addf2 \
    https://sourceforge.net/projects/gputils/files/gputils/1.5.0/gputils-1.5.2.tar.bz2/download
ensure_extracted gputils-1.5.2 "$ARCHIVE_PATH"

rm -rf "$build_dir/gputils"
mkdir -p "$build_dir/gputils"
cd "$build_dir/gputils"

cflags="-fPIC -fPIE -Oz -ffile-prefix-map=$destdir="
ldflags="-pie -Wl,-z,max-page-size=16384 -Wl,--build-id=sha1"

echo "=== [$abi] gputils 1.5.2 ==="
# Android < 26 no tiene nl_langinfo; forzamos el formato de fecha alternativo.
run_logged configure.log "$CPIC_SRC_CACHE/gputils-1.5.2/configure" \
    --host="$triple" --prefix="$APP_PREFIX" \
    ac_cv_header_langinfo_h=no \
    CC="$cc" CXX="$cxx" AR="$ar" RANLIB="$ranlib" STRIP="$strip" \
    CFLAGS="$cflags" LDFLAGS="$ldflags"
run_logged make.log make -j"$JOBS"
run_logged install.log make DESTDIR="$destdir" install
echo "=== [$abi] gputils instalado en $stage_usr/bin ==="
