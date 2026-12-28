# Nombres Nuevos vs Antiguos (Binarios Ejecutables y Librerías)
**Paquete**: `com.diamon.ptc` (C PIC Compiler)

De acuerdo a las políticas de seguridad de Google Play Store, todos los ejecutables nativos y bibliotecas dinámicas compartidas empaquetadas en un APK/AAB deben residir en la carpeta `jniLibs/<arch>/` y cumplir estrictamente con el patrón de nomenclatura `lib<nombre>.so`.

La app se compila con Android NDK r30 para cuatro ABI universales de Google Play (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`; API 24) y una quinta ABI experimental para GitHub (`riscv64`; API 36, controlada por `-PincludeRiscv=true` por defecto). Cada ABI tiene su propia carpeta:

| ABI | Carpeta | Triple de SDCC (`--host` / `usr/lib/sdcc/<triple>/`) | Nº de archivos en `jniLibs` |
|---|---|---|---|
| `armeabi-v7a` (32 bits) | `app/src/main/jniLibs/armeabi-v7a/` | `armv7a-linux-androideabi` | 68 |
| `arm64-v8a` (64 bits) | `app/src/main/jniLibs/arm64-v8a/` | `aarch64-linux-android` | 68 |
| `x86` (32 bits) | `app/src/main/jniLibs/x86/` | `i686-linux-android` | 68 |
| `x86_64` (64 bits) | `app/src/main/jniLibs/x86_64/` | `x86_64-linux-android` | 68 |
| `riscv64` (64 bits, experimental) | `app/src/main/jniLibs/riscv64/` | `riscv64-linux-android` | 68 |

**Los nombres `lib<nombre>.so` son idénticos en todas las carpetas**: el mismo binario y la misma librería existen con el mismo nombre en cada ABI. `SdccExecutor.getTargetTriple()` resuelve el triple de `libexec` en tiempo de ejecución combinando `Build.SUPPORTED_ABIS` con `Process.is64Bit()`, y debe coincidir exactamente con el `--host` usado al compilar cada ABI. El triple está **verificado dentro de los propios binarios**: `strings libcc1.so` y `libsdcpp.so` contienen `/data/data/com.diamon.ptc/files/usr/lib/sdcc/<triple>/12.1.0/...` (y `libcc1.so` además `/usr/libexec/sdcc/<triple>/12.1.0/cc1`).

A continuación se detalla la correspondencia entre los nombres originales de las suites **GPUTILS**, **SDCC**, **UCSIM** y **PICsim**, su nombre de empaquetado en `jniLibs/<abi>/`, y la ruta reconstruida en tiempo de ejecución mediante enlaces simbólicos en `files/usr/`.

---

## 1. Mapeo de Binarios Ejecutables (61 Binarios por ABI)

| Binario Original | Nombre en `jniLibs/<abi>` | Ruta Reconstruida en App (`usr/bin/` o `usr/libexec/`) | Propósito / Suite |
|---|---|---|---|
| `cc1` | `libcc1.so` | `usr/libexec/sdcc/<triple>/12.1.0/cc1`, `usr/libexec/sdcc/<triple>/4.6.0/cc1`, `usr/bin/cc1` | Compilador C interno SDCC |
| `gpasm` | `libgpasm.so` | `usr/bin/gpasm` | Ensamblador PIC GNU |
| `gpdasm` | `libgpdasm.so` | `usr/bin/gpdasm` | Desensamblador PIC GNU |
| `gplib` | `libgplib.so` | `usr/bin/gplib` | Gestor de librerías GNU PIC |
| `gplink` | `libgplink.so` | `usr/bin/gplink` | Enlazador GNU PIC |
| `gpstrip` | `libgpstrip.so` | `usr/bin/gpstrip` | Depurador de símbolos GNU PIC |
| `gpvc` | `libgpvc.so` | `usr/bin/gpvc` | Visualizador de binarios GNU PIC |
| `gpvo` | `libgpvo.so` | `usr/bin/gpvo` | Visor de objetos GNU PIC |
| `makebin` | `libmakebin.so` | `usr/bin/makebin` | Conversor HEX a BIN SDCC |
| `packihx` | `libpackihx.so` | `usr/bin/packihx` | Empaquetador Intel HEX |
| `picsim` | `libpicsim.so` | `usr/bin/picsim` | Simulador PIC (PIC16F628A/PIC16F84A/PIC18...) |
| `s51` | `libs51.so` | `usr/bin/s51` | Simulador 8051 |
| `sdar` | `libsdar.so` | `usr/bin/sdar` | Archiver SDCC |
| `sdas390` | `libsdas390.so` | `usr/bin/sdas390` | Ensamblador DS390 |
| `sdas6500` | `libsdas6500.so` | `usr/bin/sdas6500` | Ensamblador 6502 |
| `sdas6808` | `libsdas6808.so` | `usr/bin/sdas6808` | Ensamblador 6808 |
| `sdas8051` | `libsdas8051.so` | `usr/bin/sdas8051` | Ensamblador 8051 |
| `sdasf8` | `libsdasf8.so` | `usr/bin/sdasf8` | Ensamblador Fairchild F8 |
| `sdasgb` | `libsdasgb.so` | `usr/bin/sdasgb` | Ensamblador GameBoy Z80 |
| `sdaspdk13` | `libsdaspdk13.so` | `usr/bin/sdaspdk13` | Ensamblador Padauk PDK13 |
| `sdaspdk14` | `libsdaspdk14.so` | `usr/bin/sdaspdk14` | Ensamblador Padauk PDK14 |
| `sdaspdk15` | `libsdaspdk15.so` | `usr/bin/sdaspdk15` | Ensamblador Padauk PDK15 |
| `sdasrab` | `libsdasrab.so` | `usr/bin/sdasrab` | Ensamblador Rabbit 2000 |
| `sdasstm8` | `libsdasstm8.so` | `usr/bin/sdasstm8` | Ensamblador STM8 |
| `sdastlcs90` | `libsdastlcs90.so` | `usr/bin/sdastlcs90` | Ensamblador Toshiba TLCS90 |
| `sdasz80` | `libsdasz80.so` | `usr/bin/sdasz80` | Ensamblador Z80 |
| `sdcc` | `libsdcc.so` | `usr/bin/sdcc` | Driver principal del compilador SDCC |
| `sdcdb` | `libsdcdb.so` | `usr/bin/sdcdb` | Depurador SDCC |
| `sdcpp` | `libsdcpp.so` | `usr/bin/sdcpp`, `usr/bin/sdcc-sdcpp` | Preprocesador C SDCC |
| `sdld` | `libsdld.so` | `usr/bin/sdld` | Enlazador SDCC |
| `sdld6808` | `libsdld6808.so` | `usr/bin/sdld6808` | Enlazador 6808 |
| `sdldf8` | `libsdldf8.so` | `usr/bin/sdldf8` | Enlazador F8 |
| `sdldgb` | `libsdldgb.so` | `usr/bin/sdldgb` | Enlazador GameBoy |
| `sdldpdk` | `libsdldpdk.so` | `usr/bin/sdldpdk` | Enlazador Padauk |
| `sdldstm8` | `libsdldstm8.so` | `usr/bin/sdldstm8` | Enlazador STM8 |
| `sdldz80` | `libsdldz80.so` | `usr/bin/sdldz80` | Enlazador Z80 |
| `sdnm` | `libsdnm.so` | `usr/bin/sdnm` | Utilidad de símbolos SDCC |
| `sdobjcopy` | `libsdobjcopy.so` | `usr/bin/sdobjcopy` | Conversor de objetos SDCC |
| `sdranlib` | `libsdranlib.so` | `usr/bin/sdranlib` | Generador de índices de librerías |
| `ucsim_51` | `libucsim_51.so` | `usr/bin/ucsim_51` | Simulador MCS51 |
| `ucsim_avr` | `libucsim_avr.so` | `usr/bin/ucsim_avr` | Simulador Atmel AVR |
| `ucsim_f8` | `libucsim_f8.so` | `usr/bin/ucsim_f8` | Simulador F8 |
| `ucsim_i8048` | `libucsim_i8048.so` | `usr/bin/ucsim_i8048` | Simulador Intel 8048 |
| `ucsim_i8051` | `libucsim_i8051.so` | `usr/bin/ucsim_i8051` | Simulador Intel 8051 |
| `ucsim_i8085` | `libucsim_i8085.so` | `usr/bin/ucsim_i8085` | Simulador Intel 8085 |
| `ucsim_m6800` | `libucsim_m6800.so` | `usr/bin/ucsim_m6800` | Simulador Motorola 6800 |
| `ucsim_m6809` | `libucsim_m6809.so` | `usr/bin/ucsim_m6809` | Simulador Motorola 6809 |
| `ucsim_m68hc08` | `libucsim_m68hc08.so` | `usr/bin/ucsim_m68hc08` | Simulador Motorola 68HC08 |
| `ucsim_m68hc11` | `libucsim_m68hc11.so` | `usr/bin/ucsim_m68hc11` | Simulador Motorola 68HC11 |
| `ucsim_m68hc12` | `libucsim_m68hc12.so` | `usr/bin/ucsim_m68hc12` | Simulador Motorola 68HC12 |
| `ucsim_mos6502` | `libucsim_mos6502.so` | `usr/bin/ucsim_mos6502` | Simulador MOS 6502 |
| `ucsim_oisc` | `libucsim_oisc.so` | `usr/bin/ucsim_oisc` | Simulador OISC |
| `ucsim_p1516` | `libucsim_p1516.so` | `usr/bin/ucsim_p1516` | Simulador P1516 |
| `ucsim_pblaze` | `libucsim_pblaze.so` | `usr/bin/ucsim_pblaze` | Simulador PicoBlaze |
| `ucsim_pdk` | `libucsim_pdk.so` | `usr/bin/ucsim_pdk` | Simulador Padauk |
| `ucsim_rxk` | `libucsim_rxk.so` | `usr/bin/ucsim_rxk` | Simulador RXK |
| `ucsim_st7` | `libucsim_st7.so` | `usr/bin/ucsim_st7` | Simulador STMicroelectronics ST7 |
| `ucsim_stm8` | `libucsim_stm8.so` | `usr/bin/ucsim_stm8` | Simulador STM8 |
| `ucsim_tlcs` | `libucsim_tlcs.so` | `usr/bin/ucsim_tlcs` | Simulador Toshiba TLCS |
| `ucsim_xa` | `libucsim_xa.so` | `usr/bin/ucsim_xa` | Simulador Philips XA |
| `ucsim_z80` | `libucsim_z80.so` | `usr/bin/ucsim_z80` | Simulador Zilog Z80 |

---

## 2. Mapeo de Librerías Compartidas (7 por ABI)

Todas se compilan desde código fuente (salvo el runtime C++ suministrado por el NDK) con el NDK r30, alineación de 16 KiB y sin `RPATH`/`RUNPATH`. `SdccExecutor`/`GpUtilsExecutor` crean los enlaces simbólicos versionados en `files/usr/lib/` apuntando a `nativeLibraryDir`.

| Librería Original / SONAME | Nombre en `jniLibs/<abi>` | Ruta / Enlace en App (`usr/lib/`) | Origen |
|---|---|---|---|
| `libc++_shared.so` | `libc++_shared.so` | `usr/lib/libc++_shared.so` | NDK r30, reenlazada en ARMv7, x86 y RISC-V con páginas de 16 KiB |
| `libfl.so` | `libfl.so` | `usr/lib/libfl.so` | Fuentes de flex 2.6.4 (`libmain.c` + `libyywrap.c`) |
| `libgc.so` | `libgc.so` | `usr/lib/libgc.so` | bdwgc 8.2.8 |
| `libiconv.so` | `libiconv.so` | `usr/lib/libiconv.so` | libiconv 1.18 |
| `libncursesw.so.6` | `libncursesw.so` | `usr/lib/libncursesw.so.6`, `usr/lib/libncursesw.so` | ncurses 6.5 (archivo instalado `libncursesw.so.6.5`) |
| `libpanelw.so.6` | `libpanelw.so` | `usr/lib/libpanelw.so.6`, `usr/lib/libpanelw.so` | ncurses 6.5 (archivo instalado `libpanelw.so.6.5`) |
| `libreadline.so.8` | `libreadline.so` | `usr/lib/libreadline.so.8`, `usr/lib/libreadline.so` | readline 8.2 enlazada contra `ncursesw` |

`libz.so` y las bibliotecas base de Android (`libc.so`, `libm.so`, `libdl.so`) **no se empaquetan**: se resuelven desde el sistema operativo a través del namespace de Bionic. Tampoco se empaquetan `libgmp`, `libisl`, `libzstd` ni `libandroid-support`, porque la compilación NDK usa `--without-isl` y enlaza directamente con `libz.so` del sistema.

---

## 3. Assets independientes de la ABI

1. **Binarios y Librerías (`.so`):** Ubicados exclusivamente en `app/src/main/jniLibs/<abi>/`, cumpliendo con Google Play.
2. **Archivos de Assets:** Contienen únicamente los recursos esenciales independientes de la ABI: cabeceras de GPUTILS, archivos `.lkr`, cabeceras C de SDCC y las librerías de dispositivo `.lib`/`.o` (para los microcontroladores destino). Una sola copia se comparte entre las cinco ABI.
3. **Compilación cruzada:** `tools/ndk/build_sdcc.sh` usa `--disable-device-lib` porque esas librerías de destino ya están precompiladas y verificadas en `app/src/main/assets/data/data/com.diamon.ptc/files/usr/share/sdcc/{lib,non-free/lib}` (SDCC 4.6.0).
4. **Limpieza de Assets:** Se excluyeron manuales (`doc/`, `man/`), código fuente de compilación (`src/`) y artefactos de build para optimizar el peso del APK y la velocidad de inicio.

---

## 4. Parche obligatorio de ASlink (`libsdld*.so`)

En el código fuente original de SDCC 4.6.0, `sdld_init()` (`sdas/linksrc/sdld.c`) compara el nombre del ejecutable con `strncmp(progname, "sdld", 4)`, pero en Android el binario se llama `libsdld.so` (y `libsdld6808.so`, etc.). Sin el ajuste, `sdld` no inicializa la arquitectura objetivo y el enlace MCS-51 falla (`Undefined Global 'l_IRAM'`, `?ASlink-Error-<cannot open> : "0x0100.rel"`).

El parche reproducible es [`tools/ndk/patches/sdcc-4.6.0-sdld-android.patch`](tools/ndk/patches/sdcc-4.6.0-sdld-android.patch), aplicado automáticamente por `tools/ndk/build_sdcc.sh` a la fuente antes de compilar todas las ABI:

- Busca `"sdld"` con `strstr(progname, "sdld")` en lugar de exigir el prefijo al inicio.
- Analiza únicamente el sufijo posterior a `"sdld"` para detectar sub-arquitecturas (`6808`, `f8`, `gb`, `pdk`, `stm8`, `z80`).
- Si no hay sufijo o no coincide ninguno, asigna `TARGET_ID_8051` (MCS-51), igual que el enlazador `sdld` estándar.

Al ser un parche de código fuente, los 7 enlazadores de las 5 ABI se generan ya corregidos y no se requiere parcheo binario posterior. `tools/ndk/check_elf.py` valida además que cada ABI contenga exactamente los 68 archivos esperados y que las rutas embebidas de `sdcpp`/`cc1` correspondan al triple configurado.

---

## 5. Reproducción

La suite completa se regenera sin material de staging manual mediante:

```bash
bash build_all_engines_android.sh                 # 4 ABI de Google Play
bash build_all_engines_android.sh --with-riscv64  # 5 ABI (incluye riscv64)
python3 tools/ndk/check_elf.py app/src/main/jniLibs/arm64-v8a
```

Los detalles de versiones, SHA-256, variables por ABI y validación están en [`GUIA_ARQUITECTURAS_NDK.md`](GUIA_ARQUITECTURAS_NDK.md).
