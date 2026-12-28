#!/usr/bin/env bash
# Orquestador reproducible de la suite nativa de C-PIC (SDCC 4.5.0, gputils
# 1.5.2, PICsim, ucsim, librerías de soporte) con NDK r30 y alineación 16 KiB.
# Por defecto compila las 4 ABI de Google Play; --with-riscv64 añade RISC-V
# experimental (API 36) igual que -PincludeRiscv=true en Gradle.
set -euo pipefail
cd "$(dirname "$0")"
source tools/ndk/common.sh

abis=()
explicit=0
with_riscv=0
for arg in "$@"; do
    case "$arg" in
        --with-riscv64|--all) with_riscv=1 ;;
        --without-riscv64|--play) with_riscv=0 ;;
        armeabi-v7a|arm64-v8a|x86|x86_64|riscv64)
            abis+=("$arg")
            explicit=1
            ;;
        *) echo "Uso: $0 [--with-riscv64|--without-riscv64] [abi...]" >&2; exit 1 ;;
    esac
done

if [[ $explicit -eq 0 ]]; then
    abis=(armeabi-v7a arm64-v8a x86 x86_64)
fi
if [[ $with_riscv -eq 1 ]]; then
    has_riscv=0
    for abi in "${abis[@]}"; do
        [[ "$abi" == riscv64 ]] && has_riscv=1
    done
    [[ $has_riscv -eq 0 ]] && abis+=(riscv64)
fi

# Evita duplicados conservando el orden.
declare -A seen=()
ordered=()
for abi in "${abis[@]}"; do
    if [[ -z "${seen[$abi]:-}" ]]; then
        seen[$abi]=1
        ordered+=("$abi")
    fi
done

echo "=== ABI a compilar: ${ordered[*]} ==="
for abi in "${ordered[@]}"; do
    bash tools/ndk/build_abi.sh "$abi"
done

for abi in "${ordered[@]}"; do
    python3 tools/ndk/check_elf.py "${JNI_OUTPUT:-app/src/main/jniLibs}/$abi"
done
echo "=== Suite nativa completa para: ${ordered[*]} ==="
