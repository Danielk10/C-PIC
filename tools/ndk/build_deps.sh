#!/usr/bin/env bash
# Compila libiconv, bdwgc, ncurses, readline y libfl para una ABI de C-PIC.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
source "$root/tools/ndk/common.sh"
source "$root/tools/ndk/abi.sh"
select_android_abi "${1:?Uso: build_deps.sh <abi>}"
prepare_boost_headers

mkdir -p "$build_dir" "$stage_usr/lib" "$stage_usr/include" "$stage_usr/bin"

cflags="-fPIC -Oz -ffile-prefix-map=$destdir="
cxxflags="$cflags"
ldflags="-Wl,-z,max-page-size=16384 -Wl,--build-id=sha1"

echo "=== [$abi] libiconv 1.18 ==="
fetch_archive libiconv-1.18.tar.gz 3b08f5f4f9b4eb82f151a7040bfd6fe6c6fb922efe4b1659c66ea933276965e8 \
    https://ftp.gnu.org/pub/gnu/libiconv/libiconv-1.18.tar.gz
ensure_extracted libiconv-1.18 "$ARCHIVE_PATH"
rm -rf "$build_dir/libiconv"
mkdir -p "$build_dir/libiconv"
cd "$build_dir/libiconv"
run_logged configure.log "$CPIC_SRC_CACHE/libiconv-1.18/configure" \
    --host="$triple" --prefix="$APP_PREFIX" \
    --disable-nls --enable-shared --disable-static --disable-rpath \
    CC="$cc" CXX="$cxx" AR="$ar" RANLIB="$ranlib" STRIP="$strip" \
    CFLAGS="$cflags" CXXFLAGS="$cxxflags" LDFLAGS="$ldflags"
run_logged make.log make -j"$JOBS"
run_logged install.log make DESTDIR="$destdir" install

echo "=== [$abi] bdwgc 8.2.8 ==="
fetch_archive gc-8.2.8.tar.gz 7649020621cb26325e1fb5c8742590d92fb48ce5c259b502faf7d9fb5dabb160 \
    https://github.com/bdwgc/bdwgc/releases/download/v8.2.8/gc-8.2.8.tar.gz
ensure_extracted gc-8.2.8 "$ARCHIVE_PATH"
if ! grep -q '^  extern int _end\[\];$' "$CPIC_SRC_CACHE/gc-8.2.8/include/private/gcconfig.h"; then
    patch -d "$CPIC_SRC_CACHE/gc-8.2.8" -p1 < "$root/tools/ndk/patches/gc-8.2.8-android-end.patch"
fi
rm -rf "$build_dir/gc"
mkdir -p "$build_dir/gc"
cd "$build_dir/gc"
run_logged configure.log "$CPIC_SRC_CACHE/gc-8.2.8/configure" \
    --host="$triple" --prefix="$APP_PREFIX" \
    --enable-shared --disable-static --enable-threads=posix \
    --disable-docs --with-libatomic-ops=none \
    CC="$cc" CXX="$cxx" AR="$ar" RANLIB="$ranlib" STRIP="$strip" \
    CFLAGS="$cflags" CXXFLAGS="$cxxflags" LDFLAGS="$ldflags"
run_logged make.log make -j"$JOBS"
run_logged install.log make DESTDIR="$destdir" install

echo "=== [$abi] ncurses 6.5 ==="
fetch_archive ncurses-6.5.tar.gz 136d91bc269a9a5785e5f9e980bc76ab57428f604ce3e5a5a90cebc767971cc6 \
    https://invisible-island.net/archives/ncurses/ncurses-6.5.tar.gz
ensure_extracted ncurses-6.5 "$ARCHIVE_PATH"
rm -rf "$build_dir/ncurses"
mkdir -p "$build_dir/ncurses"
cd "$build_dir/ncurses"
run_logged configure.log "$CPIC_SRC_CACHE/ncurses-6.5/configure" \
    --host="$triple" --prefix="$APP_PREFIX" \
    --enable-widec --with-shared --without-normal --without-debug \
    --without-ada --without-cxx-binding --without-manpages \
    --without-progs --without-tests --disable-static --disable-db-install \
    --without-termlib \
    --with-terminfo-dirs="$APP_PREFIX/share/terminfo:/etc/terminfo:/usr/share/terminfo" \
    --with-default-terminfo-dir="$APP_PREFIX/share/terminfo" \
    --with-fallbacks=xterm,xterm-256color,vt100,linux,ansi,screen \
    CC="$cc" CXX="$cxx" AR="$ar" RANLIB="$ranlib" STRIP="$strip" \
    CFLAGS="$cflags" CXXFLAGS="$cxxflags" LDFLAGS="$ldflags"
run_logged make.log make -j"$JOBS"
run_logged install.log make DESTDIR="$destdir" install

echo "=== [$abi] readline 8.2 ==="
fetch_archive readline-8.2.tar.gz 3feb7171f16a84ee82ca18a36d7b9be109a52c04f492a053331d7d1095007c35 \
    https://ftp.gnu.org/gnu/readline/readline-8.2.tar.gz
ensure_extracted readline-8.2 "$ARCHIVE_PATH"
rm -rf "$build_dir/readline"
mkdir -p "$build_dir/readline"
cd "$build_dir/readline"
run_logged configure.log "$CPIC_SRC_CACHE/readline-8.2/configure" \
    --host="$triple" --prefix="$APP_PREFIX" \
    --enable-shared --disable-static --with-curses \
    CC="$cc" CXX="$cxx" AR="$ar" RANLIB="$ranlib" STRIP="$strip" \
    CFLAGS="$cflags" CXXFLAGS="$cxxflags" \
    LDFLAGS="-L$stage_usr/lib $ldflags" \
    CPPFLAGS="-I$stage_usr/include -I$stage_usr/include/ncursesw" \
    bash_cv_wcwidth_broken=no bash_cv_func_sigsetjmp=present bash_cv_termcap_lib=libncursesw
# El configure cruzado no detecta la librería termcap; enlazar con ncursesw y
# quitar el RUNPATH que apunta al prefijo de Android.
python3 - "$build_dir/readline/shlib/Makefile" "$stage_usr" <<'PY'
import re
import sys
path, usr = sys.argv[1], sys.argv[2]
text = open(path).read()
text = re.sub(
    r"^SHLIB_XLDFLAGS = .*$",
    f"SHLIB_XLDFLAGS = -L{usr}/lib -Wl,-z,max-page-size=16384 -Wl,-soname,`basename $@ $(SHLIB_MINOR)`",
    text,
    flags=re.M,
)
text = re.sub(r"^SHLIB_LIBS =.*$", "SHLIB_LIBS = -lncursesw", text, flags=re.M)
open(path, "w").write(text)
PY
run_logged make.log make -j"$JOBS"
run_logged install.log make DESTDIR="$destdir" install

echo "=== [$abi] libfl (flex 2.6.4) ==="
fetch_archive flex-2.6.4.tar.gz e87aae032bf07c26f85ac0ed3250998c37621d95f8bd748b31f15b33c45ee995 \
    https://github.com/westes/flex/releases/download/v2.6.4/flex-2.6.4.tar.gz
ensure_extracted flex-2.6.4 "$ARCHIVE_PATH"
"$cc" -shared -fPIC -Oz -ffile-prefix-map="$destdir=" \
    -Wl,-soname,libfl.so -Wl,-z,max-page-size=16384 -Wl,--build-id=sha1 \
    -o "$stage_usr/lib/libfl.so" \
    "$CPIC_SRC_CACHE/flex-2.6.4/src/libmain.c" \
    "$CPIC_SRC_CACHE/flex-2.6.4/src/libyywrap.c"

echo "=== [$abi] dependencias listas en $stage_usr ==="
