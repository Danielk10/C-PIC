# C PIC Compiler - Compilador Multi-Arquitectura C/ASM en Android (SDCC & GPUTILS)

![License](https://img.shields.io/badge/license-GPL--3.0-blue.svg)
![Platform](https://img.shields.io/badge/platform-Android-green.svg)
![Version](https://img.shields.io/badge/version-1.4.29-blue.svg)
![API Level](https://img.shields.io/badge/API-24%20to%2037-brightgreen.svg)
![Android](https://img.shields.io/badge/Android-17%20(API%2037)-blue.svg)
![Architecture](https://img.shields.io/badge/arch-ARM64%2C%20ARMv7%2C%20x86%2C%20x86__64%20%2B%20RISC--V%2064-orange.svg)
![Gradle](https://img.shields.io/badge/Gradle-9.9.1-02303A.svg)
![AGP](https://img.shields.io/badge/AGP-9.5.1-34A853.svg)
![NDK](https://img.shields.io/badge/NDK-30.0.14904198-informational.svg)
![SDCC](https://img.shields.io/badge/SDCC-4.6.0-red.svg)
![GPUTILS](https://img.shields.io/badge/GPUTILS-1.5.2-purple.svg)
[![Buy Me A Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-ffdd00?style=flat-square&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/danielpdiai)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-F16061?style=flat-square&logo=ko-fi&logoColor=white)](https://ko-fi.com/danieleliasdiamonvazquez)

## Captura de Pantalla

![C-PIC Compiler App](screenshot_app.jpg)

## Descripción

**C PIC Compiler** es una suite de desarrollo móvil nativa profesional de alto rendimiento diseñada para escribir, editar, compilar, depurar y simular código en **lenguaje C** y **ensamblador (ASM)** directamente desde dispositivos Android para **28 arquitecturas de microcontroladores**.

Impulsada por **SDCC 4.6.0** (Small Device C Compiler), **GPUTILS 1.5.2** (GNU PIC Utilities) y los simuladores **ucSim + PICsim**, esta herramienta permite a ingenieros de sistemas embebidos, estudiantes y makers generar archivos binarios (`.hex`, `.ihx`, `.bin`, `.map`, `.lst`, `.o`, `.rel`) de manera 100% autónoma y sin conexión a internet.

---

## ✨ Características Principales

- ✅ **Compilación 100% Offline**: Compilación y ensamblado autónomo local en el propio dispositivo Android.
- ✅ **Soporte Multi-Puerto SDCC (28 Arquitecturas Soportadas)**:
  - **PIC (Microchip)**: PIC14 (PIC10/12/16) y PIC16 (PIC18) con modo dual **C (SDCC)** y **ASM nativo (GPUTILS `gpasm`/`gplink`)**.
  - **MCS-51 (Intel 8051)**: Incluye 81 cabeceras de microcontroladores (`8052`, `AT89C51`, `STC`, etc.).
  - **DS390 / DS400 (Dallas Semiconductor)**: Microcontroladores de 24 bits.
  - **Familia Z80**: Z80, Z180, Z80N (ZX Spectrum Next), eZ80 (modo Z80), R800 (MSX).
  - **Rabbit**: R2K (Rabbit 2000), R2KA (Rabbit 2000A), R3KA (Rabbit 3000A), R4K (Rabbit 4000), R5K (Rabbit 5000), R6K (Rabbit 6000).
  - **SM83 (Sharp LR35902 / Game Boy)**: Arquitectura de consola portátil con registros de hardware integrados.
  - **TLCS-90 (Toshiba)**: Microcontroladores Toshiba TLCS-90.
  - **STM8 (STMicroelectronics)**: Microcontroladores ST de 8 bits.
  - **HC08 / S08 (Freescale/NXP)**: Familias MC68HC08 y HCS08 con cabeceras de registro `.h`.
  - **PDK (Padauk)**: PDK13 (13 bits), PDK14 (14 bits), PDK15 (15 bits).
  - **MOS 6502 / 65C02**: Microprocesadores clásicos de 8 bits y WDC 65C02.
  - **Fairchild F8 / F8L**: Microcontroladores F8 y F8L.
- ✅ **Simulación PIC real con PICsim**: PIC16F628A, PIC16F84A, PIC16F648A, PIC16F877A y varios PIC18; el resto de familias usa ucSim.
- ✅ **Terminal Nativa de Registros y Streaming**:
  - Salida de comandos en tiempo real estilo terminal sin enlaces rotos ni bloqueos.
  - Auto-desplazamiento inteligente (`LogScrollView`) que respeta la navegación del usuario.
  - Botón de limpieza en la cabecera de la terminal y soporte para copiar registros con pulsación prolongada.
- ✅ **Editor de Código Multi-Pestaña y Plantillas Dinámicas**:
  - Resaltado de sintaxis en tiempo real para C y ASM.
  - Carga automática de plantillas funcionales validadas para cada arquitectura al cambiar de familia.
  - Soporte de múltiples pestañas y proyectos independientes.
- ✅ **Compilación Nativa Android NDK r30 y Alineación ELF a 16 KB (`max-page-size=16384`)**:
  - La suite completa (61 herramientas + 7 librerías compartidas = 68 archivos por ABI) se compila desde código fuente con el Android NDK r30 para `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64` (API 24) y `riscv64` experimental (API 36). Todos los segmentos `LOAD` están alineados estrictamente a 16 KiB y carecen de `RPATH`/`RUNPATH`.
- ✅ **Distribuciones**:
  - Ejecutables y librerías empaquetados bajo el estándar `lib<nombre>.so` en `jniLibs/<abi>/` y reconstruidos transparentemente en tiempo de ejecución. La distribución de Google Play usa las 4 ABI universales (`-PincludeRiscv=false` desactiva RISC-V, ver [GUIA_ARQUITECTURAS_NDK.md](GUIA_ARQUITECTURAS_NDK.md)); la distribución de GitHub incluye las 5 ABI por defecto (`-PincludeRiscv=true`).
- ✅ **Agente Remoto por SSH + ACP**:
  - Controla un agente (Claude Code, Codex, Gemini, Antigravity, OpenCode o uno propio) que corre en tu PC o VPS.
  - Espejo local sincronizado en vivo por SFTP, con resolución de conflictos y watcher `inotifywait`.
  - Cliente Git real y embebido (JGit): clonar, estado, commit, push, pull, ramas y conflictos sin usar la API REST de GitHub.
  - Credenciales en Android Keystore, huellas SSH con TOFU y Foreground Service con notificación visible.
- ✅ **Internacionalización**: Interfaz localizada en español e inglés. Los mensajes dinámicos del agente remoto se migrarán a recursos en la fase F6 (ver hoja de ruta).

### Novedades de la versión 1.4.29 (Build 49)

- Actualiza el compilador y las bibliotecas de dispositivos a **SDCC 4.6.0** en las 5 ABI (ARMv7, ARM64, x86, x86_64 y RISC-V 64 experimental) con alineación de 16 KiB, manteniendo **GPUTILS 1.5.2** (última versión estable oficial).
- Añade soporte para las nuevas arquitecturas **`f8l`**, **`r4k`**, **`r5k`** y **`r6k`**, y actualiza el identificador **`ez80`** (renombrado desde `ez80_z80` en SDCC 4.6.0), alcanzando **28 arquitecturas** en 12 familias.
- Mantiene el parche de ASlink (`libsdld*.so`) para MCS-51/8051 y los 61 ejecutables + 7 bibliotecas compartidas por ABI.

[Notas de GitHub y Google Play en español e inglés](RELEASE_NOTES_v1.4.29.md)

---

## 🔗 Agente Remoto (SSH + ACP)

La app puede controlar un agente de programación que se ejecuta en un PC o VPS mediante una conexión SSH saliente desde el teléfono.

- **SSH** con contraseña o clave privada (importada y cifrada con Android
  Keystore). La primera conexión muestra la huella SHA-256 para aprobarla.
- **ACP (Agent Client Protocol)** sobre stdio. Adaptadores incluidos para
  Claude Code ACP (`claude-agent-acp`), Codex ACP (`codex-acp`), Gemini CLI
  (`gemini --acp`), **Antigravity CLI** (`agy acp`) y **OpenCode**
  (`opencode acp`), además de un comando personalizado.
- **Sincronización en vivo** del proyecto por SFTP, con detección de conflictos
  y `inotifywait` cuando el host lo tiene disponible.
- **Git embebido con JGit**: clonar, ver estado, preparar, commit, push, pull,
  ramas y conflictos. Requiere Android 8 (API 26) o superior.
- **Foreground Service** `dataSync` con notificación visible, tal como exige
  Google Play. El agente se ejecuta en el host; la app no ejecuta binarios
  descargados.

La arquitectura completa, las fases y los criterios de aceptación están en
[`docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md).

---


## 🎯 Matriz de Puertos y Compatibilidad (SDCC 4.6.0)

| Familia de Puerto | Variantes / Sub-arquitecturas | Flag SDCC | Selector de Dispositivos | Modo ASM (GPUTILS) |
|---|---|:---:|:---:|:---:|
| **PIC (Microchip)** | PIC14 (PIC10/12/16), PIC16 (PIC18) | `-mpic14`, `-mpic16` | ✅ Sí (`.inc` GPUTILS) |  **Sí** (`gpasm`/`gplink`) |
| **MCS-51 (8051)** | 8051, 8052, AT89C51, etc. | `-mmcs51` | ✅ Sí (81 headers `.h`) | ❌ Solo C |
| **DS390 (Dallas)** | DS390 (80C390), DS400 | `-mds390`, `-mds400` | ✅ Sí (`.h`) | ❌ Solo C |
| **Z80 Family** | Z80, Z180, Z80N, eZ80 (Z80 mode), R800 | `-mz80`, `-mz180`, `-mez80`, etc. | ❌ Directo | ❌ Solo C |
| **Rabbit** | Rabbit 2000, 2000A, 3000A, 4000, 5000, 6000 | `-mr2k`, `-mr2ka`, `-mr3ka`, `-mr4k`, `-mr5k`, `-mr6k` | ✅ Sí (`.h`) | ❌ Solo C |
| **SM83 (Game Boy)** | Sharp LR35902 | `-msm83` | ❌ Directo | ❌ Solo C |
| **TLCS-90 (Toshiba)**| TLCS-90 | `-mtlcs90` | ❌ Directo | ❌ Solo C |
| **STM8 (ST)** | STM8S, STM8L, STM8AF, STM8AL | `-mstm8` | ❌ Directo | ❌ Solo C |
| **HC08/S08 (NXP)** | HC08, S08 | `-mhc08`, `-ms08` | ✅ Sí (`.h`) | ❌ Solo C |
| **PDK (Padauk)** | PDK13, PDK14, PDK15 | `-mpdk13`, `-mpdk14`, `-mpdk15` | ❌ Directo | ❌ Solo C |
| **MOS 6502** | MOS 6502, WDC 65C02 | `-mmos6502`, `-mmos65c02` | ❌ Directo | ❌ Solo C |
| **F8 (Fairchild)** | Fairchild F8, F8L | `-mf8`, `-mf8l` | ❌ Directo | ❌ Solo C |

---

## 📱 Especificaciones Técnicas

| Componente | Versión / Valor |
|---|---|
| **Versión Actual** | `1.4.29` (Código de versión `49`) |
| **Android Compile SDK** | `android-37` (Android 17) |
| **Android Target SDK** | `37` (Android 17) |
| **Android Min SDK** | `24` (Android 7.0 Nougat) |
| **Android Build Tools** | `37.0.0` |
| **Gradle** | `9.9.1` |
| **Android Gradle Plugin (AGP)** | `9.5.1` |
| **Android NDK** | `30.0.14904198` (`30.0.14904198-beta1`) |
| **CMake** | `4.1.2` |
| **SDCC (Small Device C Compiler)** | `4.6.0` (28 puertos activos) |
| **GPUTILS (GNU PIC Utilities)** | `1.5.2` |
| **Arquitecturas de Ejecución** | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` (API 24) y `riscv64` experimental (API 36) |
| **Alineación ELF** | 16 KB (`max-page-size=16384`) en todas las ABI y archivos |
| **Librerías compartidas por ABI** | 7 (`libc++_shared`, `libfl`, `libgc`, `libiconv`, `libncursesw`, `libpanelw`, `libreadline`) |

---

## 🚀 Entorno de Compilación

### 1. Clonar el Repositorio
```bash
git clone https://github.com/Danielk10/C-PIC.git
cd C-PIC
```

### 2. Configurar el Entorno del SDK y NDK
El script [`setup-sdk.sh`](setup-sdk.sh) instala de manera desatendida las plataformas, build-tools, CMake y NDK requeridos en `/tmp/android-sdk`:

```bash
bash setup-sdk.sh
```

### 3. Comandos de Compilación

Los artefactos se generan en el directorio temporal `/tmp/c-pic-compiler`:

```bash
# Generar, separar y verificar las dos distribuciones firmadas
bash tools/build_distributions.sh
```

Para recompilar la suite nativa completa desde código fuente (SDCC 4.6.0, GPUTILS 1.5.2, PICsim, ucsim y librerías de soporte) con NDK r30:

```bash
bash build_all_engines_android.sh               # 4 ABI de Google Play
bash build_all_engines_android.sh --with-riscv64 # 5 ABI (incluye riscv64 experimental)
```

Las recetas detalladas —parches de código fuente, sumas SHA-256, variables por ABI y almacenamiento en `/tmp`— están en [GUIA_ARQUITECTURAS_NDK.md](GUIA_ARQUITECTURAS_NDK.md).

**Paquetes verificados por el script**

- GitHub con cinco ABI en `/tmp/c-pic-compiler/distributions/github-5abi.apk` y `github-5abi.aab`.
- Google Play con cuatro ABI en `/tmp/c-pic-compiler/distributions/play-4abi.aab`.
- Sumas de control de los tres archivos en `SHA256SUMS`.

---

## 📂 Estructura del Repositorio

```
C-PIC/
├── app/
│   ├── build.gradle                               # Configuración del módulo de aplicación
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml                # Manifiesto de la aplicación Android
│       │   ├── assets/data/data/com.diamon.ptc/   # Headers, scripts LKR y librerías precompiladas
│       │   │   └── files/usr/share/
│       │   │       ├── gputils/                   # Headers (.inc) y scripts (.lkr) de PIC
│       │   │       └── sdcc/                      # Includes C y librerías de las 28 arquitecturas
│       │   ├── cpp/                               # Soporte nativo C/C++ (CMake/NDK)
│       │   ├── java/com/diamon/ptc/               # Código fuente Java
│       │   │   ├── MainActivity.java              # Controlador principal de UI, terminal y editor
│       │   │   ├── PortConfig.java                # Modelo inmutable de configuración de puertos
│       │   │   ├── PortRegistry.java              # Registro estático de las 12 familias SDCC y templates
│       │   │   ├── SdccExecutor.java              # Ejecutor de SDCC y gestión de symlinks libexec
│       │   │   ├── GpUtilsExecutor.java           # Ejecutor de herramientas GPUTILS (gpasm/gplink)
│       │   │   ├── AssetExtractor.java            # Extractor eficiente de recursos
│       │   │   ├── IntelHexParser.java            # Analizador de formatos HEX
│       │   │   ├── FileManager.java               # Gestión de exportación y SAF
│       │   │   ├── BillingManager.java            # Gestión de compras in-app y facturación
│       │   │   ├── views/LogScrollView.java       # ScrollView con soporte de auto-desplazamiento inteligente
│       │   │   └── policy/PolicyActivity.java     # Pantalla de política de privacidad
│       │   ├── jniLibs/arm64-v8a/                 # 68 binarios nativos ARM64 (lib*.so)
│       │   ├── jniLibs/armeabi-v7a/               # 68 binarios nativos ARMv7 (lib*.so)
│       │   ├── jniLibs/x86/                       # 68 binarios nativos x86 (lib*.so)
│       │   ├── jniLibs/x86_64/                    # 68 binarios nativos x86_64 (lib*.so)
│       │   ├── jniLibs/riscv64/                   # 68 binarios nativos RISC-V 64 experimentales (API 36)
│       │   └── res/                               # Layouts, recursos gráficos y cadenas localizadas
│       │       ├── layout/activity_main.xml       # Layout principal con spinners de arquitectura y terminal
│       │       ├── values/strings.xml             # Cadenas base en inglés
│       │       └── values-es/strings.xml          # Cadenas en español
│       └── test/java/com/diamon/ptc/              # Pruebas unitarias y de integración
│           ├── PortRegistryTest.java              # Validación de familias y arquitecturas
│           ├── ProjectSourceProcessingTest.java   # Procesamiento de fuentes, headers y exportación
│           ├── IntelHexParserTest.java            # Validación de análisis de registros HEX
│           └── LocalSdccMultiPortCompilationTest.java # Compilación real multi-puerto
├── tools/ndk/                                     # Recetas reproducibles NDK r30 (5 ABI, 16 KiB)
│   ├── abi.sh                                     # Variables de compilador/triple por ABI
│   ├── common.sh                                  # Descarga con SHA-256 y utilidades de staging
│   ├── build_deps.sh                              # libiconv, bdwgc, ncurses, readline y libfl
│   ├── build_gputils.sh                           # GPUTILS 1.5.2
│   ├── build_sdcc.sh                              # SDCC 4.6.0, sdcpp/cc1, sdas/sdld, ucsim
│   ├── build_picsim.sh                            # PICsim (commit fijado)
│   ├── package_jni.sh                             # Empaquetado lib<herramienta>.so y librerías
│   ├── check_elf.py                               # Validación ELF, 16 KiB, NEEDED y paridad ABI
│   └── patches/                                   # Parches reproducibles (ASlink y bdwgc)
├── build_all_engines_android.sh                   # Orquestador de la suite nativa completa
├── setup-sdk.sh                                   # Script instalador del SDK 37 y NDK 30
├── GUIA_ARQUITECTURAS_NDK.md                      # Guía de compilación 4/5 ABI y validación
├── upload_play_store.py                           # Script de subida automática a Google Play
├── docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md           # Hoja de ruta del agente remoto ACP/SSH
├── AGENTS.md                                     # Instrucciones para los agentes
├── RELEASE_NOTES_v1.4.29.md                       # Notas del lanzamiento v1.4.29
├── NOMBRES_BINARIOS_VS_ANTIGUOS.md                # Correspondencia de binarios lib*.so vs originales
└── README.md                                      # Este documento
```

---

## 📚 Documentación Técnica Adicional

1. **[RELEASE_NOTES_v1.4.29.md](RELEASE_NOTES_v1.4.29.md)**: Notas completas del lanzamiento 1.4.29 (Build 49).
2. **[GEMINI.md](GEMINI.md)**: Arquitectura del proyecto, variables de entorno y firma.
3. **[GUIA_PUBLICACION_PLAY_STORE.md](GUIA_PUBLICACION_PLAY_STORE.md)**: Procedimiento para el despliegue a Google Play Console.
4. **[GUIA_ARQUITECTURAS_NDK.md](GUIA_ARQUITECTURAS_NDK.md)**: Compilación reproducible con NDK r30 de las 4 ABI de Google Play y la 5.ª ABI experimental `riscv64` (API 36), validación ELF y parches de código fuente.
5. **[NOMBRES_BINARIOS_VS_ANTIGUOS.md](NOMBRES_BINARIOS_VS_ANTIGUOS.md)**: Mapeo de los 61 ejecutables y 7 librerías compartidas por ABI, triples de `libexec` y parche de ASlink.
6. **[docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md)**: hoja de ruta del agente remoto ACP/SSH, sincronización app-PC y cliente Git/GitHub independiente.

---

## 📄 Licencia

Este proyecto está distribuido bajo la **Licencia Pública General de GNU v3.0 (GPL-3.0)**. Consulta el archivo [`LICENSE`](LICENSE) para conocer todos los términos y condiciones.

---

## 👤 Autor

- **Desarrollador**: Daniel Diamon ([@Danielk10](https://github.com/Danielk10))
- **Repositorio Oficial**: [https://github.com/Danielk10/C-PIC](https://github.com/Danielk10/C-PIC)
- **Lanzamientos Oficiales**: [GitHub Releases](https://github.com/Danielk10/C-PIC/releases)

---

## ☕ Apoyo y Donaciones

Si este proyecto te ha sido de utilidad y deseas apoyar el desarrollo continuo:

[![Buy Me A Coffee](https://img.buymeacoffee.com/button-api/?text=Cómprame%20un%20café&emoji=☕&slug=danielpdiai&button_colour=FFDD00&font_colour=000000&font_family=Cookie&outline_colour=000000&coffee_colour=ffffff)](https://buymeacoffee.com/danielpdiai)
[![Support me on Ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/danieleliasdiamonvazquez)
