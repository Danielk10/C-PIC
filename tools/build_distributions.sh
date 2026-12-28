#!/usr/bin/env bash
# Construye y verifica las variantes firmadas sin subir archivos a ningún servicio.
set -euo pipefail
cd "$(dirname "$0")/.."
build=/tmp/c-pic-compiler
sdk="${ANDROID_SDK_ROOT:-$(sed -n 's/^sdk.dir=//p' local.properties)}"
apksigner="$sdk/build-tools/37.0.0/apksigner"
[[ -s keystore.properties || -f "${SIGNING_STORE_FILE:-}" ]] || {
    echo "Falta la configuración de firma de producción." >&2
    exit 1
}
mkdir -p "$build"
stage="$(mktemp -d "$build/stage.XXXXXX")"
trap 'rm -rf "$stage"' EXIT
./gradlew -PincludeRiscv=true :app:testDebugUnitTest :app:testReleaseUnitTest \
    :app:lintDebug :app:lintVitalRelease :app:assembleRelease :app:bundleRelease
cp "$build/outputs/apk/release/app-release.apk" "$stage/github-5abi.apk"
cp "$build/outputs/bundle/release/app-release.aab" "$stage/github-5abi.aab"
python3 tools/ndk/check_elf.py "$stage/github-5abi.apk"
python3 tools/ndk/check_elf.py "$stage/github-5abi.aab"
"$apksigner" verify --print-certs "$stage/github-5abi.apk" > "$stage/certs"
if grep -qi 'CN=Android Debug' "$stage/certs"; then
    echo 'El APK lleva la firma de depuración.' >&2
    exit 1
fi
cert="$(awk '/certificate SHA-256 digest:/{print toupper($NF);exit}' "$stage/certs")"
[[ ${#cert} == 64 ]]
./gradlew -PincludeRiscv=false :app:bundleRelease
cp "$build/outputs/bundle/release/app-release.aab" "$stage/play-4abi.aab"
python3 tools/ndk/check_elf.py --without-riscv "$stage/play-4abi.aab"
for aab in "$stage/"*.aab; do
    jarsigner -verify "$aab"
    signer="$(keytool -J-Duser.language=en -printcert -jarfile "$aab" | awk '/SHA256:/{gsub(/:/,"",$2); print toupper($2); exit}')"
    [[ "$signer" == "$cert" ]] || { echo "Firma distinta en $aab" >&2; exit 1; }
done
mkdir -p "$build/distributions"
(cd "$stage" && sha256sum *.apk *.aab > SHA256SUMS)
cp "$stage/"{*.apk,*.aab,SHA256SUMS} "$build/distributions/"
echo "Distribuciones verificadas en $build/distributions"
