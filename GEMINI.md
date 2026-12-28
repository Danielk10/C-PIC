# Instrucciones de Compilación y Configuración de C-PIC

Este documento describe la arquitectura, configuración del entorno, herramientas de compilación, firma y proceso de despliegue para el proyecto **C-PIC** (`com.diamon.ptc`).

---

## 1. Instalación del Entorno y SDK de Android

El entorno de compilación se configura de forma desatendida mediante el script [`setup-sdk.sh`](setup-sdk.sh):

```bash
bash setup-sdk.sh
```

### Componentes y Rutas:
- **Directorio del SDK:** `/tmp/android-sdk`
- **Versión de la App:** `1.4.29` (versionCode `49`)
- **Min SDK:** `24` (Android 7.0 Nougat)
- **Target SDK:** `37` (Android 17)
- **Compile SDK:** `37`
- **Build Tools:** `37.0.0`
- **Platforms:** `android-24`, `android-37.0`
- **CMake:** `4.1.2`
- **NDK:** `30.0.14904198` (`30.0.14904198-beta1`)
- **Gradle:** `9.9.1` (Gradle Wrapper configurado con `GRADLE_USER_HOME=/tmp/.gradle`)
- **Android Gradle Plugin (AGP):** `9.5.1`

La compilación nativa multiplataforma se documenta en [`GUIA_ARQUITECTURAS_NDK.md`](GUIA_ARQUITECTURAS_NDK.md).

---

## 2. Configuración de Firma y Seguridad

La firma para compilaciones de producción (Release) se configura a través del archivo `keystore.properties` ubicado en la raíz del proyecto:

```properties
storeFile=/ruta/a/tu/keystore.jks
storePassword=********
keyAlias=tu_alias
keyPassword=********
```

> 🔒 **Seguridad**: El archivo `keystore.properties`, los certificados `*.jks`, `local.properties`, `google-services.json` y credenciales `pc-api-*.json` están estrictamente ignorados en [`.gitignore`](.gitignore) para evitar su exposición en repositorios remotos.

---

## 3. Compilación

Para compilar el proyecto manteniendo el espacio de trabajo limpio, los artefactos de compilación se generan en el directorio temporal `/tmp/c-pic-compiler`.

### Comandos de Compilación:

- **Compilar APK en modo Debug:**
  ```bash
  ./gradlew assembleDebug
  ```
  Salida: `/tmp/c-pic-compiler/outputs/apk/debug/app-debug.apk`

- **Compilar APK firmado en modo Release:**
  ```bash
  ./gradlew assembleRelease
  ```
  Salida: `/tmp/c-pic-compiler/outputs/apk/release/app-release.apk`

- **Compilar Android App Bundle (.aab) firmado para Google Play (4 ABI):**
  ```bash
  ./gradlew -PincludeRiscv=false bundleRelease
  ```
  Salida: `/tmp/c-pic-compiler/outputs/bundle/release/app-release.aab`

- **Compilar paquetes de 5 ABI para GitHub (RISC-V incluido, valor por defecto):**
  ```bash
  ./gradlew assembleDebug assembleRelease bundleRelease
  ```
  Validación: `python3 tools/ndk/check_elf.py <apk|aab|jniLibs/<abi>>` (usar `--without-riscv` para el AAB de 4 ABI).

---

## 4. Publicación en Google Play Store

El repositorio incluye el script automatizado [`upload_play_store.py`](upload_play_store.py) y su guía completa [`GUIA_PUBLICACION_PLAY_STORE.md`](GUIA_PUBLICACION_PLAY_STORE.md) para realizar despliegues directos a la consola de Google Play.

---

## 5. Idioma por Defecto en Recursos de la App

- **Idioma Base Obligatorio**: El directorio principal de recursos [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml) debe contener **estrictamente el idioma inglés** como idioma por defecto para cualquier usuario a nivel global cuyo idioma no coincida con una variante específica.
- **Localización al Español**: La traducción completa al español debe residir obligatoriamente en [`app/src/main/res/values-es/strings.xml`](app/src/main/res/values-es/strings.xml).
- **Paridad Lingüística**: Se debe mantener paridad exacta del 100% de claves entre los recursos base (inglés) y las variantes regionales.

---

## 6. Notas de versión

Conserva en `main` **una sola nota de versión**, la más reciente. Usa el nombre `RELEASE_NOTES_v<versionName>.md` con la versión de `app/build.gradle`. En el mismo archivo incluye una sección detallada para GitHub Releases y otra breve para Google Play, ambas en español e inglés.

Al cambiar de versión, sustituye la nota anterior y actualiza los enlaces del README y las guías. El historial se conserva en Git y en los lanzamientos publicados.

La [nota vigente](RELEASE_NOTES_v1.4.29.md) describe los cambios técnicos, las correcciones y las pruebas en la sección de GitHub. En la de Google Play, utiliza viñetas breves orientadas al usuario. Presenta ambos idiomas al responsable de la publicación.

---

## 7. Compilación Nativa NDK r30, Binarios y Rutas Críticas del Enlazador (`libsdld.so`)

Toda la suite nativa (SDCC 4.6.0, GPUTILS 1.5.2, PICsim, ucsim y las 7 librerías compartidas) se compila desde código fuente con el Android NDK r30 mediante [`build_all_engines_android.sh`](build_all_engines_android.sh) y las recetas de [`tools/ndk/`](tools/ndk/). La guía completa de ABI, parches y validación está en [`GUIA_ARQUITECTURAS_NDK.md`](GUIA_ARQUITECTURAS_NDK.md).

Al actualizar versiones de SDCC, GPUTILS, PICsim o dependencias, **es imprescindible cumplir con las siguientes directrices arquitectónicas**:

1. **Restricción de Ejecutables en Android**: Todos los binarios ejecutables ELF deben ubicarse en `app/src/main/jniLibs/<abi>/` (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` y, opcionalmente, `riscv64`) bajo el prefijo `lib` y sufijo `.so` (`libsdcc.so`, `libsdld.so`, `libgpasm.so`, etc.). Nunca deben colocarse ejecutables en `assets/` para ejecutarse en `files/usr/bin/` debido a restricciones de SELinux (`W^X` / `app_data_file`) en Android 10+ (API 29+). Cada ABI tiene exactamente 61 ejecutables + 7 librerías compartidas = 68 archivos `lib*.so`.
2. **Invocación de Binarios Compañeros**: `libsdcc.so` inspecciona su propio nombre de ejecutable. Al llamarse `libsdcc.so`, deduce que sus herramientas asociadas usan el prefijo `lib` y sufijo `.so` (ejecutando `/data/app/.../lib/<abi>/libsdld.so`).
3. **Requisito Crítico en `libsdld*.so` (ASlink)**:
   - En el código fuente nativo de ASlink (`sdas/linksrc/sdld.c`), `sdld_init()` comprueba `strncmp(basename(argv[0]), "sdld", 4) == 0`, lo que falla con el prefijo `lib` de Android.
   - **Ajuste Obligatorio**: el parche reproducible [`tools/ndk/patches/sdcc-4.6.0-sdld-android.patch`](tools/ndk/patches/sdcc-4.6.0-sdld-android.patch) detecta `"sdld"` con `strstr`, analiza el sufijo de sub-arquitectura (`gb`, `z80`, `stm8`, etc.) y usa por defecto `TARGET_ID_8051` (MCS-51) si no hay sufijo. Sin este ajuste falla el enlace MCS-51 (`Undefined Global 'l_IRAM'` y `?ASlink-Error-<cannot open> : "0x0100.rel"`).
4. **Triple de `libexec` según ABI**: `SdccExecutor.getTargetTriple()` debe coincidir exactamente con el `--host` usado al compilar cada ABI: `armv7a-linux-androideabi`, `aarch64-linux-android`, `i686-linux-android`, `x86_64-linux-android` o `riscv64-linux-android`. Se selecciona con `Build.SUPPORTED_ABIS` + `Process.is64Bit()` (no basta con `is64Bit()`, porque x86/x86_64 y arm64/riscv64 comparten tamaño de puntero). Las rutas embebidas por `sdcpp`/`cc1` (por ejemplo `/data/data/com.diamon.ptc/files/usr/lib/sdcc/<triple>/12.1.0/...`) dependen de esa coincidencia.
5. **Librerías compartidas y enlaces**: Cada ABI empaqueta 7 librerías: `libc++_shared.so` (del NDK, reenlazada en ARMv7, x86 y RISC-V para 16 KiB), `libfl.so`, `libgc.so`, `libiconv.so`, `libncursesw.so`, `libpanelw.so` y `libreadline.so`. `libz.so` y las bibliotecas base de Android se resuelven desde el sistema; no se empaquetan `libz`, `libgmp`, `libisl`, `libzstd` ni `libandroid-support`. Todos los ELF se enlazan con `-Wl,-z,max-page-size=16384`, se recortan con `llvm-strip --strip-unneeded` y se les elimina cualquier `RPATH`/`RUNPATH` con `patchelf`; `tools/ndk/check_elf.py` lo verifica.
6. **Mantenimiento de Enlaces en `SdccExecutor.java` y `GpUtilsExecutor.java`**:
   - Se deben mantener los enlaces simbólicos explícitos para `sdcpp`, `cc1`, `sdld`, `sdld8051`, `sdld-8051` y ensambladores `as*` tanto en `usr/bin/` como en las rutas de búsqueda de `usr/libexec/sdcc/<triple>/{12.1.0,4.6.0,generic}`.
   - En `usr/lib/` se enlazan las versiones SONAME de las librerías compartidas (`libncursesw.so.6`, `libpanelw.so.6`, `libreadline.so.8`) y los nombres base (`libiconv.so`, `libgc.so`, `libfl.so`, `libc++_shared.so`) hacia `nativeLibraryDir`.
   - La eliminación de enlaces simbólicos previos debe realizarse de forma atómica mediante `Files.deleteIfExists` para evitar excepciones `EEXIST` tras actualizaciones de la aplicación.


