# C PIC Compiler 1.4.28 · versionCode 48

## GitHub Releases

### Español

- Se añaden x86 y x86_64 a ARMv7 y ARM64. El APK y el AAB para GitHub también incluyen RISC-V de 64 bits experimental a partir de Android API 36.
- Cada arquitectura conserva los 61 ejecutables de la versión anterior. Incluye SDCC 4.5.0, GPUTILS 1.5.2, PICsim, las 22 entradas de uCsim y el alias `s51`. Las cabeceras, bibliotecas de dispositivos y archivos de enlace se comparten entre arquitecturas.
- Los siete enlazadores de ASlink reconocen los nombres de ejecutable de Android. El parche en el código fuente conserva la selección de MCS-51 al ejecutar `libsdld.so`. La prueba de regresión enlaza un programa 8051 con 256 bytes de RAM interna y comprueba el Intel HEX.
- La suite se compila con Android NDK r30. Sus segmentos de carga están alineados a 16 KiB. Se incluyen siete bibliotecas compartidas por arquitectura y se usa la zlib de Android.
- Se actualizan la guía de compilación, la ayuda de conexión remota y las verificaciones de dependencias y arquitecturas.

### English

- Added x86 and x86_64 alongside ARMv7 and ARM64. The GitHub APK and AAB also include experimental 64-bit RISC-V support starting at Android API 36.
- Each architecture retains all 61 executables from the previous release, including SDCC 4.5.0, GPUTILS 1.5.2, PICsim, 22 uCsim entries and the `s51` alias. All architectures share device headers, libraries and linker scripts.
- All seven ASlink binaries recognize Android executable names. The source patch preserves MCS-51 selection when the linker runs as `libsdld.so`. A regression test links an 8051 program with 256 bytes of internal RAM and checks the Intel HEX output.
- The native suite uses Android NDK r30 and 16 KiB load segment alignment. Each architecture includes seven shared libraries and uses Android’s zlib.
- Updated build instructions, remote connection help and dependency checks.

## Google Play

### Español
- Añadimos compatibilidad con x86 y x86_64 además de ARM de 32 y 64 bits.
- Conservamos las herramientas de compilación, PICsim y los simuladores de uCsim.
- Mantenemos la corrección del enlace para 8051 y adaptamos los binarios a páginas de 16 KiB.

### English
- Added x86 and x86_64 support alongside 32-bit and 64-bit ARM.
- Kept the compiler tools, PICsim and the uCsim simulators.
- Preserved the 8051 linker fix and aligned native binaries for 16 KiB memory pages.
