#!/usr/bin/env bash
# Empaqueta los binarios nativos de una ABI en jniLibs/<abi> como lib*.so.
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
source "$root/tools/ndk/common.sh"
source "$root/tools/ndk/abi.sh"
select_android_abi "${1:?Uso: package_jni.sh <abi>}"

TOOLS=(
    cc1 gpasm gpdasm gplib gplink gpstrip gpvc gpvo makebin packihx picsim
    s51 sdar sdas390 sdas6500 sdas6808 sdas8051 sdasf8 sdasgb sdaspdk13
    sdaspdk14 sdaspdk15 sdasrab sdasstm8 sdastlcs90 sdasz80 sdcc sdcdb
    sdcpp sdld sdld6808 sdldf8 sdldgb sdldpdk sdldstm8 sdldz80 sdnm
    sdobjcopy sdranlib ucsim_51 ucsim_avr ucsim_f8 ucsim_i8048 ucsim_i8051
    ucsim_i8085 ucsim_m6800 ucsim_m6809 ucsim_m68hc08 ucsim_m68hc11
    ucsim_m68hc12 ucsim_mos6502 ucsim_oisc ucsim_p1516 ucsim_pblaze ucsim_pdk
    ucsim_rxk ucsim_st7 ucsim_stm8 ucsim_tlcs ucsim_xa ucsim_z80
)

install_elf() {
    local src="$1" dst="$2"
    install -m 0755 "$src" "$dst"
    "$strip" --strip-unneeded "$dst"
    patchelf --remove-rpath "$dst"
}

# Validar la ABI completa antes de reemplazar la versión instalada.
out="$jni"
mkdir -p "$(dirname "$out")"
tmp="$(mktemp -d "$(dirname "$out")/.package-XXXXXX")"
trap 'rm -rf "$tmp"' EXIT
jni="$tmp/$abi"
mkdir "$jni"

for tool in "${TOOLS[@]}"; do
    if [[ "$tool" == cc1 ]]; then
        src="$stage_usr/libexec/sdcc/$triple/12.1.0/cc1"
        [[ -f "$src" ]] || {
            echo "ERROR: no existe $src; revisa el --host de SDCC y libexec/sdcc:" >&2
            find "$stage_usr/libexec/sdcc" -maxdepth 4 -type f >&2 || true
            exit 1
        }
    else
        src="$stage_usr/bin/$tool"
    fi
    [[ -f "$src" ]] || { echo "ERROR: falta $src" >&2; exit 1; }
    install_elf "$src" "$jni/lib$tool.so"
done

# r30-beta1 distribuye tres ABI con LOAD a 4 KiB. Volver a enlazar los
# objetos PIC del NDK conserva la ABI C++ con segmentos aptos para 16 KiB.
libdir="$NDK_TOOLS/../sysroot/usr/lib/$sysroot_lib"
libcxx="$libdir/libc++_shared.so"
case "$abi" in
    armeabi-v7a|x86|riscv64)
        "$cc" -shared -Wl,-soname,libc++_shared.so,-z,defs,-z,max-page-size=16384,--build-id=sha1 \
            -Wl,--whole-archive "$libdir/libc++_static.a" "$libdir/libc++abi.a" \
            -Wl,--no-whole-archive -lm -ldl -o "$tmp/libc++_shared.so"
        exports() {
            "$NDK_TOOLS/llvm-nm" -D --defined-only -j "$1" | sort
        }
        exports "$libcxx" > "$tmp/ndk.exports"
        exports "$tmp/libc++_shared.so" > "$tmp/relinked.exports"
        diff -u "$tmp/ndk.exports" "$tmp/relinked.exports"
        libcxx="$tmp/libc++_shared.so"
        ;;
esac
install_elf "$libcxx" "$jni/libc++_shared.so"
install_elf "$stage_usr/lib/libfl.so" "$jni/libfl.so"
install_elf "$stage_usr/lib/libgc.so" "$jni/libgc.so"
install_elf "$stage_usr/lib/libiconv.so" "$jni/libiconv.so"
install_elf "$stage_usr/lib/libncursesw.so.6.5" "$jni/libncursesw.so"
install_elf "$stage_usr/lib/libpanelw.so.6.5" "$jni/libpanelw.so"
install_elf "$stage_usr/lib/libreadline.so.8.2" "$jni/libreadline.so"

python3 "$root/tools/ndk/check_elf.py" "$jni"
if [[ -e "$out" ]]; then mv "$out" "$tmp/previous"; fi
if ! mv "$jni" "$out"; then
    if [[ -d "$tmp/previous" ]]; then mv "$tmp/previous" "$out"; fi
    exit 1
fi
echo "=== [$abi] jniLibs listo en $out ==="
