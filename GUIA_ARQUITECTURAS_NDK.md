# Guía de Compilación Multiarquitectura (GitHub 5 ABI y Google Play 4 ABI)

C-PIC compila toda su suite nativa —**SDCC 4.6.0** (incluido el preprocesador `sdcpp`, `cc1`, los ensambladores `sdas*`, los enlazadores `sdld*`, `sdar`/`sdnm`/`sdobjcopy`/`sdranlib`, `makebin`, `packihx`, `sdcdb` y los 22 simuladores `ucsim_*` + `s51`), **GPUTILS 1.5.2**, **PICsim** y sus **7 librerías compartidas**— con **Android NDK r30** y alineación estricta de páginas de **16 KiB (`0x4000`)**, para cinco arquitecturas de Android. Gradle compila el puente JNI (`app/src/main/cpp`) y empaqueta los ejecutables de `app/src/main/jniLibs/<abi>` con el sufijo `lib<herramienta>.so`. La interfaz y la terminal usan exactamente los mismos archivos desde `nativeLibraryDir`.

| ABI | Destino de Clang | API mínima | Triples de SDCC (`--host` / `libexec`) | Distribución |
| --- | --- | --- | --- | --- |
| `armeabi-v7a` | `armv7a-linux-androideabi24` | 24 | `armv7a-linux-androideabi` | Google Play (AAB 4 ABI) y GitHub (APK/AAB 5 ABI) |
| `arm64-v8a` | `aarch64-linux-android24` | 24 | `aarch64-linux-android` | Google Play (AAB 4 ABI) y GitHub (APK/AAB 5 ABI) |
| `x86` | `i686-linux-android24` | 24 | `i686-linux-android` | Google Play (AAB 4 ABI) y GitHub (APK/AAB 5 ABI) |
| `x86_64` | `x86_64-linux-android24` | 24 | `x86_64-linux-android` | Google Play (AAB 4 ABI) y GitHub (APK/AAB 5 ABI) |
| `riscv64` | `riscv64-linux-android36` | 36 | `riscv64-linux-android` | GitHub (APK/AAB 5 ABI, experimental) |

Integridad por ABI: **61 ejecutables + 7 librerías compartidas = 68 archivos `lib*.so`**, todos con segmento `PT_LOAD` alineado a `>= 0x4000`, `Type: DYN`, intérprete `/system/bin/linker` o `/system/bin/linker64` en ejecutables, sin `RPATH`/`RUNPATH` y con cierre completo de `DT_NEEDED` (las dependencias del sistema Android como `libc.so`, `libm.so`, `libdl.so` y `libz.so` se resuelven desde el sistema operativo).

## 1. Entorno y compilación de la aplicación

En Linux x86_64 con JDK 21, los binarios de las cinco ABI ya están en el repositorio con paridad exacta. Para firmar las variantes release se usa la configuración local de Gradle (`keystore.properties` o variables `SIGNING_*`).

```bash
bash setup-sdk.sh
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-/tmp/android-sdk}"
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/30.0.14904198"
```

### A) Distribución completa de 5 ABI para GitHub (ARM32, ARM64, x86, x86_64 y RISC-V 64)

`-PincludeRiscv=true` es el valor por defecto de Gradle:

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:lintDebug :app:lintVitalRelease
./gradlew :app:assembleDebug :app:assembleRelease :app:bundleRelease
python3 tools/ndk/check_elf.py /tmp/c-pic-compiler/outputs/apk/debug/app-debug.apk
python3 tools/ndk/check_elf.py /tmp/c-pic-compiler/outputs/apk/release/app-release.apk
python3 tools/ndk/check_elf.py /tmp/c-pic-compiler/outputs/bundle/release/app-release.aab
```

### B) Distribución de 4 ABI para Google Play (ARM32, ARM64, x86 y x86_64)

Usa `-PincludeRiscv=false` para generar el AAB de producción de Google Play:

```bash
./gradlew -PincludeRiscv=false :app:bundleRelease
python3 tools/ndk/check_elf.py --without-riscv /tmp/c-pic-compiler/outputs/bundle/release/app-release.aab
```

> Guarda los paquetes de 5 ABI para GitHub antes de generar el AAB de 4 ABI, porque Gradle reutiliza la misma ruta de salida.

## 2. Recompilar la suite nativa completa

Se necesitan Bash, Git, curl, tar, Make, patch, Perl, Python 3.9+, `patchelf`, `binutils`, cabeceras de Boost (`libboost-dev`), y el SDK/NDK instalados por `setup-sdk.sh`. La primera compilación descarga las fuentes a `${CPIC_SRC_CACHE:-/tmp/cpic-src}` y verifica sus sumas SHA-256; los objetos, staging y `jniLibs` se generan en `${NATIVE_BUILD_DIR:-/tmp/cpic-native}`.

```bash
bash build_all_engines_android.sh                 # 4 ABI de Google Play
bash build_all_engines_android.sh --with-riscv64  # 5 ABI (añade riscv64 experimental)
# O ABI concretas:
bash build_all_engines_android.sh arm64-v8a x86_64
# O por pasos para una ABI:
bash tools/ndk/build_abi.sh arm64-v8a
```

Variables útiles:

- `ANDROID_NDK_HOME` (por defecto `/tmp/android-sdk/ndk/30.0.14904198`).
- `NATIVE_BUILD_DIR` (por defecto `/tmp/cpic-native`): contiene `<abi>/stage`, `<abi>/build` y `<abi>/jni` para RISC-V.
- `CPIC_SRC_CACHE` (por defecto `/tmp/cpic-src`): fuentes extraídas y descargas en `dl/`.
- `CPIC_BOOST_INCLUDE` (por defecto `/usr/include/boost`): cabeceras de Boost copiadas a `NATIVE_BUILD_DIR/deps/include/boost`.
- `JOBS` (por defecto `nproc`), `JNI_OUTPUT` para redirigir la salida de una ABI.

El empaquetado valida cada ABI en un directorio temporal. Solo sustituye los binarios de destino después de superar la comprobación. `JNI_OUTPUT` permite usar otro directorio para las cinco ABI.

### Recetas y parches reproducibles

- [tools/ndk/abi.sh](tools/ndk/abi.sh) define por ABI el compilador NDK, bits, máquina ELF, triple `--host`, API mínima (24 y 36 para `riscv64`) y rutas de staging.
- [tools/ndk/common.sh](tools/ndk/common.sh) descarga y valida SHA-256, extrae tarballs y prepara las cabeceras de Boost.
- [tools/ndk/build_deps.sh](tools/ndk/build_deps.sh) compila con `-fPIC -Oz -ffile-prefix-map=$STAGE=` y `-Wl,-z,max-page-size=16384`:
  - `libiconv 1.18` (compartida, sin NLS/rpath).
  - `bdwgc 8.2.8` (compartida, hilos POSIX, sin docs; parche [gc-8.2.8-android-end.patch](tools/ndk/patches/gc-8.2.8-android-end.patch) declara `_end` para RISC-V/Android).
  - `ncurses 6.5` widec (`libncursesw.so.6`, `libpanelw.so.6`, fallbacks `xterm,xterm-256color,vt100,linux,ansi,screen`, directorio de terminfo `$APP_PREFIX/share/terminfo`).
  - `readline 8.2` (enlazada contra `ncursesw`; se corrige el `SHLIB_LIBS`/RUNPATH que deja `configure` cruzado).
  - `libfl.so` a partir de las fuentes de `flex 2.6.4` (`libmain.c` + `libyywrap.c`), con SONAME `libfl.so`.
- [tools/ndk/build_gputils.sh](tools/ndk/build_gputils.sh) compila **GPUTILS 1.5.2** con `ac_cv_header_langinfo_h=no` (Android API 24 no tiene `nl_langinfo`).
- [tools/ndk/build_sdcc.sh](tools/ndk/build_sdcc.sh) compila **SDCC 4.6.0** con `--enable-libgc --without-isl --disable-device-lib --without-ccache` (sin GMP/MPFR/MPC/ISL; `-lz` se resuelve contra la `libz.so` del sistema Android) y macros para sustituir las funciones `*_unlocked` ausentes en Bionic. Aplica [sdcc-4.6.0-sdld-android.patch](tools/ndk/patches/sdcc-4.6.0-sdld-android.patch) para que ASlink reconozca `libsdld*.so` y [sdcc-4.6.0-android-zlib.patch](tools/ndk/patches/sdcc-4.6.0-android-zlib.patch) para sustituir `uncompress2()` (ausente en Android API < 28) por `inflateInit`/`inflate`/`inflateEnd`. Tras el `install` principal, compila e instala ucsim de forma independiente (`--disable-in-sdcc --disable-feapp --disable-serio`) para obtener los 22 simuladores y `s51`.
- [tools/ndk/build_picsim.sh](tools/ndk/build_picsim.sh) compila el commit fijado `3ee791875e15097a2d219c6afe08a8eadc17b673` de PICsim (`libpicsim.a` + ejecutable PIE enlazado con `-lm`).
- [tools/ndk/package_jni.sh](tools/ndk/package_jni.sh) copia los 61 ejecutables como `lib<herramienta>.so`, empaqueta `libc++_shared.so` (desde el NDK, con el ajuste de alineación descrito abajo), `libfl`, `libgc`, `libiconv`, `libncursesw` (`.so.6.5`), `libpanelw` (`.so.6.5`) y `libreadline` (`.so.8.2`), aplica `llvm-strip --strip-unneeded` y `patchelf --remove-rpath`, y ejecuta `check_elf.py`.
- [tools/ndk/check_elf.py](tools/ndk/check_elf.py) valida en un directorio `jniLibs/<abi>`, APK o AAB: conjunto exacto de 68 archivos, clase/máquina ELF, `Type: DYN`, intérprete, alineación mínima de `PT_LOAD` `>= 16384`, ausencia de `RPATH`/`RUNPATH`, `SONAME` de las 7 librerías, cierre de `DT_NEEDED`, presencia de la ruta embebida `/lib/sdcc/<triple>/12.1.0` en `libsdcpp.so`/`libcc1.so`, y paridad de nombres entre todas las ABI del paquete (`--without-riscv` valida el paquete de 4 ABI).

### Versiones, revisiones y SHA-256 verificados

| Fuente | Versión / revisión | SHA-256 |
| --- | --- | --- |
| SDCC | 4.6.0 | `5fd6a93e5997ce01756868fe35e441095cfb637894a80c262514a634094973b6` |
| GPUTILS | 1.5.2 | `8fb8820b31d7c1f7c776141ccb3c4f06f40af915da6374128d752d1eee3addf2` |
| PICsim | `3ee791875e15097a2d219c6afe08a8eadc17b673` | `3e7af19dda49dea32967c0c0de5086f565c3c7fb46b7389e96eb927659ded682` |
| flex (solo `libfl.so`) | 2.6.4 | `e87aae032bf07c26f85ac0ed3250998c37621d95f8bd748b31f15b33c45ee995` |
| bdwgc | 8.2.8 | `7649020621cb26325e1fb5c8742590d92fb48ce5c259b502faf7d9fb5dabb160` |
| libiconv | 1.18 | `3b08f5f4f9b4eb82f151a7040bfd6fe6c6fb922efe4b1659c66ea933276965e8` |
| ncurses | 6.5 | `136d91bc269a9a5785e5f9e980bc76ab57428f604ce3e5a5a90cebc767971cc6` |
| readline | 8.2 | `3feb7171f16a84ee82ca18a36d7b9be109a52c04f492a053331d7d1095007c35` |

Las cabeceras y las bibliotecas de los microcontroladores se distribuyen en `app/src/main/assets/data/data/com.diamon.ptc/files/usr/share/` y se extraen en tiempo de ejecución. Son comunes a las cinco ABI de Android. La compilación cruzada usa `--disable-device-lib` porque estos recursos ya están precompilados.

En 337 archivos `.lib` de PIC14 se normalizaron 652 rutas de cabeceras de GPUTILS en los metadatos de depuración. El prefijo estable `/builds/c-pic-compiler/app/src/main/assets` conserva la longitud de las cadenas y las posiciones originales de los símbolos. Es una referencia de origen y no se requiere ese directorio en el dispositivo. Se verificó que los ejemplos de PIC16F628A y PIC18F4550 producen archivos HEX idénticos, byte por byte, antes y después de este cambio.

## 3. Compatibilidad en tiempo de ejecución

- `SdccExecutor.getTargetTriple()` asigna la ABI real del dispositivo (mediante `Build.SUPPORTED_ABIS` y `Process.is64Bit()`) al mismo valor literal de `--host` usado al compilar: `armv7a-linux-androideabi`, `aarch64-linux-android`, `i686-linux-android`, `x86_64-linux-android` y `riscv64-linux-android`. Las rutas embebidas por `sdcpp`/`cc1` (por ejemplo `/data/data/com.diamon.ptc/files/usr/lib/sdcc/<triple>/12.1.0/...`) dependen de esa coincidencia exacta.
- Los binarios no llevan `RUNPATH`; al ejecutarse, el enlazador dinámico resuelve las librerías privadas mediante los enlaces simbólicos que crea la app en `files/usr/lib/` apuntando a `nativeLibraryDir` (`libncursesw.so.6`, `libpanelw.so.6`, `libreadline.so.8`, `libiconv.so`, `libgc.so`, `libfl.so`, `libc++_shared.so`). `libz.so` y el resto de bibliotecas del sistema se resuelven desde el namespace de Bionic.
- Las 7 librerías compartidas se empaquetan con `lib<nombre>.so` en `jniLibs`; los `DT_NEEDED` versionados (`libncursesw.so.6`, `libreadline.so.8`, `libpanelw.so.6`) se resuelven mediante esos enlaces simbólicos.

## 4. Validación adicional con Android y QEMU

La validación de ELF, 16 KiB, NEEDED y paridad de ABI se realiza con `tools/ndk/check_elf.py` sin necesidad de dispositivo. Opcionalmente, con `qemu-user` y una raíz Bionic oficial de Android (`system/bin/linker`, `system/lib`, `system/bin/linker64`, `system/lib64`), pueden ejecutarse pruebas de humo de `sdcc`, `gpasm`, `picsim` y `ucsim_51` bajo `ANDROID_ABIS` equivalentes; `riscv64` requiere una raíz Android RISC-V compatible y `qemu-riscv64`.

## 5. Comprobaciones de la versión 1.4.29

Cada ABI tiene los mismos 61 ejecutables que las dos distribuciones ARM de la versión 1.4.27. Las 22 entradas `ucsim_*` incluyen los nombres `ucsim_51` y `ucsim_i8051` para el mismo motor. También se mantiene el alias `s51`. Los simuladores enlazan con `libpanelw.so.6` y `libncursesw.so.6`. La lista completa está en [el inventario](NOMBRES_BINARIOS_VS_ANTIGUOS.md).

El NDK r30 beta 1 incluye tres variantes de `libc++_shared.so` con páginas de 4 KiB. En ARMv7, x86 y RISC-V, `package_jni.sh` vuelve a enlazar `libc++_static.a` y `libc++abi.a` como biblioteca compartida con el mismo SONAME y páginas de 16 KiB. Se compara la lista de símbolos públicos con la del NDK antes de empaquetar. ARM64 y x86_64 utilizan directamente la biblioteca del NDK.

### Regresión de ASlink para MCS-51

El nombre `libsdld.so` debe seleccionar el objetivo 8051. El parche de `sdld_init()` busca la cadena `sdld` dentro del nombre del programa y selecciona el objetivo a partir del sufijo. El enlace con `--iram-size 256` deja la opción `-I 0x0100` en el archivo de control. La prueba comprueba que el enlazador la interpreta como tamaño de RAM y genera Intel HEX con datos y registro de fin.

```bash
python3 tools/ndk/check_elf.py app/src/main/jniLibs
# Usar una instalación de SDCC 4.6.0 para Linux compilada con el mismo parche.
bash tools/ndk/test_sdld.sh /ruta/al/prefijo/de/sdcc
```

Para preparar esa instalación en Linux, usa las fuentes parcheadas por la receta Android en otro directorio de compilación. El script de prueba utiliza las bibliotecas de dispositivos que ya están en los recursos de la app.

```bash
repo="$PWD"
host="$(mktemp -d)"
mkdir "$host/build"
cd "$host/build"
"${CPIC_SRC_CACHE:-/tmp/cpic-src}/sdcc-4.6.0/configure" --prefix="$host/usr" --without-isl --disable-device-lib --disable-ucsim
make -j"$(nproc)"
make install
cd "$repo"
bash tools/ndk/test_sdld.sh "$host/usr"
```

### Pruebas realizadas en Linux

Se comparó el inventario de ejecutables con el de ARM de la versión 1.4.27. Las cinco ABI conservaron los 61 nombres y superaron la inspección de sus 340 archivos ELF. Los puentes JNI se compilaron con CMake para cada ABI. El parche se probó también con SDCC 4.6.0 y GPUTILS 1.5.2 de Linux, con los ejecutables renombrados como en Android. Se generaron archivos Intel HEX para un 8051, un PIC16F628A, un PIC18F4550, `ez80`, `f8`, `f8l`, `r2k`, `r4k`, `r5k` y `r6k` usando las bibliotecas de la aplicación. Estas pruebas de compilación cruzada deben complementarse con pruebas en dispositivos Android.

Para repetir las pruebas PIC, agrega GPUTILS al `PATH` y copia o enlaza los directorios `lib` y `non-free/lib` de los recursos en `$host/usr/share/sdcc`. Ejecuta desde la raíz del repositorio.

```bash
export PATH="$host/usr/bin:$PATH"
share="$PWD/app/src/main/assets/data/data/com.diamon.ptc/files/usr/share"
export GPUTILS_HEADER_PATH="$share/gputils/header" GPUTILS_LKR_PATH="$share/gputils/lkr"
cd "$(mktemp -d)"
for target in pic14/16f628a pic16/18f4550; do
    arch="${target%/*}"
    chip="${target#*/}"
    printf '#include <%s/pic%s.h>\nvoid main(void){TRISB=0;PORTB=42;while(1); }\n' "$arch" "$chip" > "$chip.c"
    sdcc -m"$arch" -p"$chip" --use-non-free -I"$share/sdcc/include" -I"$share/sdcc/non-free/include" \
        -L"$share/sdcc/lib/$arch" -L"$share/sdcc/non-free/lib/$arch" "$chip.c" || exit 1
    test -s "$chip.hex" && grep -q '^:00000001FF' "$chip.hex" || exit 1
done
```

### Paquetes de distribución

Con el SDK configurado, `app/google-services.json` local y la firma de producción, ejecuta `bash tools/build_distributions.sh`. Las salidas de GitHub tienen cinco ABI. Solo el AAB de cuatro ABI se utiliza en Google Play. El validador distingue la suite de 68 archivos del puente `libptc.so` y del soporte adicional de AndroidX y Crashlytics.

CMake compila el contador de [AndroidX DataStore](app/src/main/cpp/third_party/datastore/README.md) para RISC-V. Para esta ABI también se incluyen las cuatro bibliotecas de [Crashlytics NDK 21.1.1](app/src/main/cpp/third_party/crashlytics-ndk/README.md) en `app/src/main/jniSupport/riscv64`, con la misma receta que Flash EEPROM Tool. Las demás ABI reciben estas bibliotecas de las dependencias de Gradle.
