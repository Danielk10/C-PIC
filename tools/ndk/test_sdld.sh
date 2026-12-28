#!/usr/bin/env bash
# Prueba de regresión con una instalación local de SDCC 4.5.0 ya parcheada.
set -euo pipefail
prefix="${1:?Uso: test_sdld.sh <prefijo de instalación SDCC para el host>}"
prefix="$(cd "$prefix" && pwd)"
share="$(cd "$(dirname "$0")/../../app/src/main/assets/data/data/com.diamon.ptc/files/usr/share" && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
mkdir bin
for tool in sdcc sdcpp sdas8051 sdld sdld6808 sdldf8 sdldgb sdldpdk sdldstm8 sdldz80; do
    test -x "$prefix/bin/$tool"
    ln -s "$prefix/bin/$tool" "bin/lib$tool.so"
done
export PATH="$tmp/bin:$prefix/bin:$PATH" SDCC_HOME="$tmp" SDLD_DIAG=1
ln -s "$share" share
for suffix in '' 6808 f8 gb pdk stm8 z80; do
    "bin/libsdld$suffix.so" -h >diag 2>&1 || true
    grep -qx 'is sdld: 1' diag
    grep -qx "sdld target: ${suffix:-8051}" diag
done
printf '#include <8052.h>\nvoid main(void) { P1 = 42; while (1); }\n' > iram.c
"$tmp/bin/libsdcc.so" -V -mmcs51 --iram-size 256 --out-fmt-ihx iram.c -o iram.ihx >link.log 2>&1 || {
    cat link.log >&2
    exit 1
}
grep -q 'libsdld.so' link.log
grep -qx 'sdld target: 8051' link.log
grep -q '0x0100' iram.lk
grep -Eq '^:[[:xdigit:]]{6}00[[:xdigit:]]+' iram.ihx
grep -qx ':00000001FF' iram.ihx
echo 'ASlink OK: 7 nombres Android y enlace 8051 con 256 bytes de IRAM.'
