#!/usr/bin/env bash
# Compila y empaqueta toda la suite nativa de C-PIC para una ABI.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
source "$root/tools/ndk/common.sh"
abi="${1:?Uso: build_abi.sh <armeabi-v7a|arm64-v8a|x86|x86_64|riscv64>}"

source "$root/tools/ndk/abi.sh"
select_android_abi "$abi"
prepare_boost_headers

echo "=== [$abi] limpiando staging y build anteriores ==="
rm -rf "$destdir" "$build_dir"
mkdir -p "$build_dir" "$stage_usr"

bash "$root/tools/ndk/build_deps.sh" "$abi"
bash "$root/tools/ndk/build_gputils.sh" "$abi"
bash "$root/tools/ndk/build_sdcc.sh" "$abi"
bash "$root/tools/ndk/build_picsim.sh" "$abi"
bash "$root/tools/ndk/package_jni.sh" "$abi"

echo "=== [$abi] completado ==="
