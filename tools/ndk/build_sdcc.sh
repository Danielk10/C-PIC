#!/usr/bin/env bash
# Compila SDCC 4.5.0 + sdcpp/cc1 + gputils-compatible tools + todos los ucsim.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
source "$root/tools/ndk/common.sh"
source "$root/tools/ndk/abi.sh"
select_android_abi "${1:?Uso: build_sdcc.sh <abi>}"
prepare_boost_headers

fetch_archive sdcc-4.5.0.tar.bz2 d5030437fb436bb1d93a8dbdbfb46baaa60613318f4fb3f5871d72815d1eed80 \
    https://sourceforge.net/projects/sdcc/files/sdcc/4.5.0/sdcc-src-4.5.0.tar.bz2/download
ensure_extracted sdcc-4.5.0 "$ARCHIVE_PATH"

# ASlink debe reconocer libsdld*.so (nombre empaquetado en Android).
if ! grep -q 'strstr(sdldname, tgt\[i\]\.str)' "$CPIC_SRC_CACHE/sdcc-4.5.0/sdas/linksrc/sdld.c"; then
    patch -d "$CPIC_SRC_CACHE/sdcc-4.5.0" -p1 < "$root/tools/ndk/patches/sdcc-4.5.0-sdld-android.patch"
fi

rm -rf "$build_dir/sdcc"
mkdir -p "$build_dir/sdcc"
cd "$build_dir/sdcc"

unlocked="-Dfputc_unlocked=fputc -Dputc_unlocked=putc -Dgetc_unlocked=getc -Dgetchar_unlocked=getchar -Dputchar_unlocked=putchar -Dclearerr_unlocked=clearerr -Dfeof_unlocked=feof -Dferror_unlocked=ferror -Dfflush_unlocked=fflush"
cflags="-fPIC -fPIE -Oz -ffile-prefix-map=$destdir= $unlocked"
cxxflags="$cflags -I$DEPS_INCLUDE"
ldflags="-L$stage_usr/lib -Wl,-rpath-link,$stage_usr/lib -pie -Wl,-z,max-page-size=16384 -Wl,--build-id=sha1"
cppflags="-I$stage_usr/include -I$DEPS_INCLUDE"

echo "=== [$abi] SDCC 4.5.0 ==="
run_logged configure.log "$CPIC_SRC_CACHE/sdcc-4.5.0/configure" \
    --host="$triple" --prefix="$APP_PREFIX" \
    --enable-libgc --without-isl --disable-device-lib --disable-ucsim --without-ccache \
    --disable-option-checking \
    CC="$cc" CXX="$cxx" AR="$ar" RANLIB="$ranlib" STRIP="$strip" \
    CFLAGS="$cflags" CXXFLAGS="$cxxflags" LDFLAGS="$ldflags" CPPFLAGS="$cppflags"
run_logged make.log make -j"$JOBS"
run_logged install.log make DESTDIR="$destdir" install

echo "=== [$abi] ucsim completo (22 simuladores) ==="
rm -rf "$build_dir/sim/ucsim"
mkdir -p "$build_dir/sim/ucsim"
cd "$build_dir/sim/ucsim"
run_logged configure.log "$CPIC_SRC_CACHE/sdcc-4.5.0/sim/ucsim/configure" \
    --prefix="$APP_PREFIX" --host="$triple" \
    --disable-in-sdcc --disable-feapp --disable-serio --disable-option-checking \
    CC="$cc" CXX="$cxx" AR="$ar" RANLIB="$ranlib" STRIP="$strip" \
    CFLAGS="$cflags" CXXFLAGS="$cxxflags" LDFLAGS="$ldflags" CPPFLAGS="$cppflags -I$stage_usr/include/ncursesw"
# configure busca -lpanel y -lcurses sin el sufijo de caracteres anchos.
# Usar las bibliotecas wide que distribuimos también con el depurador.
run_logged make.log make -j"$JOBS" CURSES_LIBS="-lpanelw -lncursesw"
run_logged install.log make DESTDIR="$destdir" CURSES_LIBS="-lpanelw -lncursesw" install
echo "=== [$abi] SDCC y ucsim instalados en $stage_usr ==="
