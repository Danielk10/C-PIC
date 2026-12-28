#!/usr/bin/env bash
# Utilidades compartidas por los scripts de compilación nativa de C-PIC.
# Patrón alineado con Flash-EEPROM-Tool: NDK r30, 16 KiB, salida en /tmp.

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
export LC_ALL=C
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_SDK_ROOT:-/tmp/android-sdk}/ndk/30.0.14904198}"
export NATIVE_BUILD_DIR="${NATIVE_BUILD_DIR:-/tmp/cpic-native}"
export CPIC_SRC_CACHE="${CPIC_SRC_CACHE:-/tmp/cpic-src}"
export APP_PREFIX="/data/data/com.diamon.ptc/files/usr"
export JOBS="${JOBS:-$(nproc)}"
export NDK_TOOLS="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
export DEPS_INCLUDE="$NATIVE_BUILD_DIR/deps/include"

run_logged() {
    local log="$1"
    shift
    "$@" >"$log" 2>&1 || {
        echo "ERROR: falló: $* (log: $log)" >&2
        tail -n 80 "$log" >&2
        exit 1
    }
}

# Ruta del archivo en la caché (la descarga y verifica SHA-256 si falta).
# Deja el resultado en ARCHIVE_PATH.
fetch_archive() {
    local file="$1" sha="$2" url="$3"
    local p=""
    local cand
    for cand in "$CPIC_SRC_CACHE/$file" "$CPIC_SRC_CACHE/dl/$file"; do
        if [[ -f "$cand" ]]; then
            p="$cand"
            break
        fi
    done
    if [[ -z "$p" ]]; then
        mkdir -p "$CPIC_SRC_CACHE/dl"
        p="$CPIC_SRC_CACHE/dl/$file"
        curl --retry 3 -fsSL "$url" -o "$p.part"
        echo "$sha  $p.part" | sha256sum -c - >&2
        mv "$p.part" "$p"
    else
        echo "$sha  $p" | sha256sum -c - >&2
    fi
    ARCHIVE_PATH="$p"
}

# Extrae el tarball si aún no existe el directorio de nivel superior.
ensure_extracted() {
    local dir="$1" archive="$2"
    if [[ ! -d "$CPIC_SRC_CACHE/$dir" ]]; then
        tar -xf "$archive" -C "$CPIC_SRC_CACHE"
    fi
}

prepare_boost_headers() {
    if [[ -d "$DEPS_INCLUDE/boost" ]]; then
        return
    fi
    local src="${CPIC_BOOST_INCLUDE:-/usr/include/boost}"
    if [[ ! -f "$src/graph/adjacency_list.hpp" ]]; then
        echo "ERROR: faltan cabeceras de Boost en $src (instala libboost-dev o define CPIC_BOOST_INCLUDE)." >&2
        exit 1
    fi
    mkdir -p "$DEPS_INCLUDE"
    cp -a "$src" "$DEPS_INCLUDE/boost"
}
