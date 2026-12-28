# C PIC Compiler 1.4.29 · versionCode 49

## GitHub Releases

### Español

- Se actualiza el compilador a **SDCC 4.6.0** en las cinco ABI (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` y `riscv64` experimental desde Android API 36), manteniendo alineación de segmentos ELF a 16 KiB con NDK r30. **GPUTILS 1.5.2** se conserva por ser la última versión estable oficial.
- Se integran los nuevos objetivos de SDCC 4.6.0 en el registro de puertos y selectores de la app: **`f8l`** (Fairchild F8L) y **`r4k`**, **`r5k`** y **`r6k`** (Rabbit 4000/5000/6000). Además, **`ez80_z80`** se actualiza al nuevo nombre **`ez80`**. La app pasa de 24 a **28 arquitecturas** en 12 familias, sin eliminar soporte de ninguna familia activa.
- Se actualizan los `assets` compartidos de `share/sdcc/` (`include`, `lib` y `non-free`) con las cabeceras y bibliotecas de dispositivos compiladas con SDCC 4.6.0 (incluidas `stdcountof.h`, `asm/rab`, `rab/r4k.h`, `rab/r5k.h`, `rab/r6k.h`, `ez80`, `f8l`, `pic14` y `pic16`). El extractor ahora guarda la versión de recursos (`usr/.assets_version`) para reemplazar automáticamente los recursos de SDCC 4.5.0 al actualizar la app.
- Se conserva el parche reproducible de ASlink/MCS-51 (`tools/ndk/patches/sdcc-4.6.0-sdld-android.patch`) para los siete enlazadores `libsdld*.so`. Se validaron los 61 ejecutables y 7 bibliotecas compartidas por ABI, el enlace 8051 con `--iram-size 256` y la compilación de prueba para `pic14`, `pic16`, `ez80`, `f8`, `f8l`, `r2k`, `r4k`, `r5k` y `r6k`.
- Se añade el parche de compatibilidad de zlib (`tools/ndk/patches/sdcc-4.6.0-android-zlib.patch`) para Android API 24–27 (`inflateInit`/`inflate`/`inflateEnd` en lugar de `uncompress2`), manteniendo soporte de API 24 hasta API 37.

### English

- Upgraded the compiler to **SDCC 4.6.0** across all five ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`, and experimental `riscv64` starting at Android API 36), keeping 16 KiB ELF segment alignment with NDK r30. **GPUTILS 1.5.2** remains unchanged as the latest official stable release.
- Integrated SDCC 4.6.0’s new targets into the port registry and UI selectors: **`f8l`** (Fairchild F8L) and **`r4k`**, **`r5k`**, and **`r6k`** (Rabbit 4000/5000/6000). Renamed **`ez80_z80`** to **`ez80`**. Total support grows from 24 to **28 architectures** across 12 families, with no active family removed.
- Updated shared `share/sdcc/` assets (`include`, `lib`, and `non-free`) with freshly built SDCC 4.6.0 headers and device libraries (including `stdcountof.h`, `asm/rab`, `rab/r4k.h`, `rab/r5k.h`, `rab/r6k.h`, `ez80`, `f8l`, `pic14`, and `pic16`). The asset extractor now tracks the toolchain asset version (`usr/.assets_version`) so upgrading users automatically replace stale SDCC 4.5.0 files.
- Preserved the reproducible ASlink/MCS-51 patch (`tools/ndk/patches/sdcc-4.6.0-sdld-android.patch`) across all seven `libsdld*.so` linkers. Validated all 61 executables and 7 shared libraries per ABI, 8051 linking with `--iram-size 256`, and test builds for `pic14`, `pic16`, `ez80`, `f8`, `f8l`, `r2k`, `r4k`, `r5k`, and `r6k`.
- Added an Android API 24–27 zlib patch (`tools/ndk/patches/sdcc-4.6.0-android-zlib.patch`, replacing `uncompress2` with `inflateInit`/`inflate`/`inflateEnd`), preserving API 24 through API 37 support.

## Google Play

### Español
- Actualizamos el compilador y las bibliotecas de dispositivos a SDCC 4.6.0.
- Añadimos soporte para Rabbit 4000/5000/6000 (r4k, r5k, r6k) y Fairchild F8L (f8l), y actualizamos eZ80 al nuevo nombre ez80 (28 arquitecturas en total).
- Mantenemos GPUTILS 1.5.2, el parche de enlace para 8051/MCS-51 y la alineación de 16 KiB.

### English
- Updated the compiler and device libraries to SDCC 4.6.0.
- Added support for Rabbit 4000/5000/6000 (r4k, r5k, r6k) and Fairchild F8L (f8l), and renamed eZ80 to ez80 (28 architectures total).
- Kept GPUTILS 1.5.2, the 8051/MCS-51 linker fix, and 16 KiB memory page alignment.
