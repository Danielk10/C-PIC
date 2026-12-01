# C PIC Compiler - Compilador Multi-Arquitectura C/ASM en Android (SDCC & GPUTILS)

![License](https://img.shields.io/badge/license-GPL--3.0-blue.svg)
![Platform](https://img.shields.io/badge/platform-Android-green.svg)
![Version](https://img.shields.io/badge/version-1.4.14-blue.svg)
![API Level](https://img.shields.io/badge/API-24%20to%2037-brightgreen.svg)
![Android](https://img.shields.io/badge/Android-17%20(API%2037)-blue.svg)
![Architecture](https://img.shields.io/badge/arch-ARM64%20%2B%20ARMv7-orange.svg)
![Gradle](https://img.shields.io/badge/Gradle-9.6.0-02303A.svg)
![AGP](https://img.shields.io/badge/AGP-9.4.1-34A853.svg)
![NDK](https://img.shields.io/badge/NDK-30.0.14904198-informational.svg)
![SDCC](https://img.shields.io/badge/SDCC-4.5.0-red.svg)
![GPUTILS](https://img.shields.io/badge/GPUTILS-1.5.2-purple.svg)
[![Buy Me A Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-ffdd00?style=flat-square&logo=buy-me-a-coffee&logoColor=black)](https://buymeacoffee.com/danielpdiai)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-F16061?style=flat-square&logo=ko-fi&logoColor=white)](https://ko-fi.com/danieleliasdiamonvazquez)

## Captura de Pantalla

![C-PIC Compiler App](screenshot_app.jpg)

## Descripción

**C PIC Compiler** es una suite de desarrollo móvil nativa profesional de alto rendimiento diseñada para escribir, editar, compilar, depurar y simular código en **lenguaje C** y **ensamblador (ASM)** directamente desde dispositivos Android para **24 arquitecturas de microcontroladores**.

Impulsada por **SDCC 4.5.0** (Small Device C Compiler), **GPUTILS 1.5.2** (GNU PIC Utilities) y los simuladores **ucSim + PICsim**, esta herramienta permite a ingenieros de sistemas embebidos, estudiantes y makers generar archivos binarios (`.hex`, `.ihx`, `.bin`, `.map`, `.lst`, `.o`, `.rel`) de manera 100% autónoma y sin conexión a internet.

---

## ✨ Características Principales

- ✅ **Compilación 100% Offline**: Compilación y ensamblado autónomo local en el propio dispositivo Android.
- ✅ **Soporte Multi-Puerto SDCC (24 Arquitecturas Soportadas)**:
  - **PIC (Microchip)**: PIC14 (PIC10/12/16) y PIC16 (PIC18) con modo dual **C (SDCC)** y **ASM nativo (GPUTILS `gpasm`/`gplink`)**.
  - **MCS-51 (Intel 8051)**: Incluye 81 cabeceras de microcontroladores (`8052`, `AT89C51`, `STC`, etc.).
  - **DS390 / DS400 (Dallas Semiconductor)**: Microcontroladores de 24 bits.
  - **Familia Z80**: Z80, Z180, Z80N (ZX Spectrum Next), eZ80 (modo Z80), R800 (MSX).
  - **Rabbit**: R2K (Rabbit 2000), R2KA (Rabbit 2000A), R3KA (Rabbit 3000A).
  - **SM83 (Sharp LR35902 / Game Boy)**: Arquitectura de consola portátil con registros de hardware integrados.
  - **TLCS-90 (Toshiba)**: Microcontroladores Toshiba TLCS-90.
  - **STM8 (STMicroelectronics)**: Microcontroladores ST de 8 bits.
  - **HC08 / S08 (Freescale/NXP)**: Familias MC68HC08 y HCS08 con cabeceras de registro `.h`.
  - **PDK (Padauk)**: PDK13 (13 bits), PDK14 (14 bits), PDK15 (15 bits).
  - **MOS 6502 / 65C02**: Microprocesadores clásicos de 8 bits y WDC 65C02.
  - **Fairchild F8**: Microcontrolador F8.
- ✅ **Simulación PIC real con PICsim**: PIC16F628A, PIC16F84A, PIC16F648A, PIC16F877A y varios PIC18; el resto de familias usa ucSim.
- ✅ **Terminal Nativa de Registros y Streaming**:
  - Salida de comandos en tiempo real estilo terminal sin enlaces rotos ni bloqueos.
  - Auto-desplazamiento inteligente (`LogScrollView`) que respeta la navegación del usuario.
  - Botón de limpieza en la cabecera de la terminal y soporte para copiar registros con pulsación prolongada.
- ✅ **Editor de Código Multi-Pestaña y Plantillas Dinámicas**:
  - Resaltado de sintaxis en tiempo real para C y ASM.
  - Carga automática de plantillas funcionales validadas para cada arquitectura al cambiar de familia.
  - Soporte de múltiples pestañas y proyectos independientes.
- ✅ **Alineación ELF a 16 KB (`max-page-size=16384`)**:
  - Los 73 binarios/librerías de `arm64-v8a` y los 61 ejecutables de `armeabi-v7a` están alineados a 16 KB; las 11 librerías de 32 bits conservan páginas de 4 KB (el tamaño de página nativo de ARMv7). Así se mantiene compatibilidad con **Android 15, Android 16 y Android 17**.
- ✅ **Cumplimiento Estricto de Google Play**:
  - Ejecutables y librerías empaquetados bajo el estándar `lib<nombre>.so` en `jniLibs/arm64-v8a/` y `jniLibs/armeabi-v7a/`, y reconstruidos transparentemente en tiempo de ejecución.
- ✅ **Agente Remoto por SSH + ACP**:
  - Controla un agente (Claude Code, Codex, Gemini, Antigravity, OpenCode o uno propio) que corre en tu PC o VPS.
  - Espejo local sincronizado en vivo por SFTP, con resolución de conflictos y watcher `inotifywait`.
  - Cliente Git real y embebido (JGit): clonar, estado, commit, push, pull, ramas y conflictos sin usar la API REST de GitHub.
  - Credenciales en Android Keystore, huellas SSH con TOFU y Foreground Service con notificación visible.
- ✅ **Internacionalización**: Interfaz localizada en español e inglés. Los mensajes dinámicos del agente remoto se migrarán a recursos en la fase F6 (ver hoja de ruta).

---

## 🤖 C-PIC IA (en diseño — no disponible todavía)

**C-PIC IA** será el **agente de inteligencia artificial integrado dentro de C-PIC**, no una aplicación aparte. Estará enfocado en **C y ASM para microcontroladores** compilados con **SDCC 4.5.0** y **GPUTILS 1.5.2**.

- Usará los **recursos existentes de la app**: editor, proyectos, plantillas, `PortRegistry`, `PortConfig`, headers SDCC/GPUTILS, `SdccExecutor`/`GpUtilsExecutor`, exportación SAF, tema e idiomas.
- Podrá **leer, editar con diff, compilar y verificar** el proyecto del usuario; no recompila C-PIC ni el APK.
- El usuario podrá elegir la **dificultad**: **Rápido, Equilibrado, Avanzado o Máximo**, usando modelo + `thinking` + `reasoning_effort` de DeepSeek; el consumo se descuenta de la cuota.
- El botón **IA** estará en la barra de la terminal, junto a los botones de minimizar/restaurar. C-PIC IA será una **pestaña de esa misma ventana** con su propia terminal; la salida de compilación, emulador y herramientas aparecerá en el Log y en la pestaña de C-PIC IA a la vez.
- Las conversaciones se podrán **guardar, seleccionar y borrar** desde la consola del agente (como una terminal nativa). El núcleo del agente (bucle, consola y sesiones) estará escrito en **C++ NDK**.
- Al pulsar el botón IA: **Términos de Uso** (con consentimiento de datos a la IA) → si acepta → **los 3 planes** (Básico, Medio y Full) → compra con Play Billing → **se habilita el uso**.
- Los tokens son **mensuales y se reparten en 4 semanas**; el sobrante del mes **se acumula al mes siguiente si renueva**, y si cancela, caduca al expirar la suscripción.
- Tendrá **tres planes** (Básico, Medio y Full) mediante **Google Play Billing**, con cuota de tokens.
- La clave de DeepSeek **no estará en la app**: vivirá en Secret Manager y se usará mediante un proxy server-side (Cloud Functions/Cloud Run).
- **Requerirá consentimiento explícito y revocable** antes de enviar mensajes o archivos a la API de IA. Sin consentimiento, el editor y el compilador seguirán funcionando offline.
- La guía completa de arquitectura, consentimiento, seguridad, planes y hoja de ruta está en **[GUIA_CPIC_IA.md](GUIA_CPIC_IA.md)**.

---

## 🔗 Agente Remoto (SSH + ACP)

La app puede controlar un agente de programación que se ejecuta en un PC o VPS
sin abrir puertos entrantes:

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


## 🎯 Matriz de Puertos y Compatibilidad (SDCC 4.5.0)

| Familia de Puerto | Variantes / Sub-arquitecturas | Flag SDCC | Selector de Dispositivos | Modo ASM (GPUTILS) |
|---|---|:---:|:---:|:---:|
| **PIC (Microchip)** | PIC14 (PIC10/12/16), PIC16 (PIC18) | `-mpic14`, `-mpic16` | ✅ Sí (`.inc` GPUTILS) |  **Sí** (`gpasm`/`gplink`) |
| **MCS-51 (8051)** | 8051, 8052, AT89C51, etc. | `-mmcs51` | ✅ Sí (81 headers `.h`) | ❌ Solo C |
| **DS390 (Dallas)** | DS390 (80C390), DS400 | `-mds390`, `-mds400` | ✅ Sí (`.h`) | ❌ Solo C |
| **Z80 Family** | Z80, Z180, Z80N, eZ80 (Z80 mode), R800 | `-mz80`, `-mz180`, etc. | ❌ Directo | ❌ Solo C |
| **Rabbit** | Rabbit 2000, Rabbit 2000A, Rabbit 3000A | `-mr2k`, `-mr2ka`, `-mr3ka` | ✅ Sí (`.h`) | ❌ Solo C |
| **SM83 (Game Boy)** | Sharp LR35902 | `-msm83` | ❌ Directo | ❌ Solo C |
| **TLCS-90 (Toshiba)**| TLCS-90 | `-mtlcs90` | ❌ Directo | ❌ Solo C |
| **STM8 (ST)** | STM8S, STM8L, STM8AF, STM8AL | `-mstm8` | ❌ Directo | ❌ Solo C |
| **HC08/S08 (NXP)** | HC08, S08 | `-mhc08`, `-ms08` | ✅ Sí (`.h`) | ❌ Solo C |
| **PDK (Padauk)** | PDK13, PDK14, PDK15 | `-mpdk13`, `-mpdk14`, `-mpdk15` | ❌ Directo | ❌ Solo C |
| **MOS 6502** | MOS 6502, WDC 65C02 | `-mmos6502`, `-mmos65c02` | ❌ Directo | ❌ Solo C |
| **F8 (Fairchild)** | Fairchild F8 | `-mf8` | ❌ Directo | ❌ Solo C |

---

## 📱 Especificaciones Técnicas

| Componente | Versión / Valor |
|---|---|
| **Versión Actual** | `1.4.24` (Código de versión `44`) |
| **Android Compile SDK** | `android-37` (Android 17) |
| **Android Target SDK** | `37` (Android 17) |
| **Android Min SDK** | `24` (Android 7.0 Nougat) |
| **Android Build Tools** | `37.0.0` |
| **Gradle** | `9.6.0` |
| **Android Gradle Plugin (AGP)** | `9.4.1` |
| **Android NDK** | `30.0.14904198` (`rc1`) |
| **CMake** | `4.1.2` |
| **SDCC (Small Device C Compiler)** | `4.5.0` (24 puertos activos) |
| **GPUTILS (GNU PIC Utilities)** | `1.5.2` |
| **Arquitectura de Ejecución** | ARM64 (`arm64-v8a`) y ARM 32 bits (`armeabi-v7a`) |
| **Alineación ELF** | 16 KB (`max-page-size=16384`) |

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
# Compilar APK de depuración (Debug)
./gradlew assembleDebug

# Compilar APK firmado de producción (Release)
./gradlew assembleRelease

# Compilar Android App Bundle (.aab) firmado para Google Play Store
./gradlew bundleRelease
```

**Rutas de salida:**
- **APK Debug:** `/tmp/c-pic-compiler/outputs/apk/debug/app-debug.apk`
- **APK Release:** `/tmp/c-pic-compiler/outputs/apk/release/app-release.apk`
- **AAB Release:** `/tmp/c-pic-compiler/outputs/bundle/release/app-release.aab`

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
│       │   │       └── sdcc/                      # Includes C y librerías de las 24 arquitecturas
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
│       │   ├── jniLibs/arm64-v8a/                 # 73 binarios nativos ARM64 (lib*.so)
│       │   ├── jniLibs/armeabi-v7a/               # 72 binarios nativos ARMv7 (lib*.so)
│       │   └── res/                               # Layouts, recursos gráficos y cadenas localizadas
│       │       ├── layout/activity_main.xml       # Layout principal con spinners de arquitectura y terminal
│       │       ├── values/strings.xml             # Cadenas en Español
│       │       └── values-en/strings.xml          # Cadenas en Inglés
│       └── test/java/com/diamon/ptc/              # Suite de 20 pruebas unitarias automatizadas
│           ├── PortRegistryTest.java              # Validación de familias y arquitecturas
│           ├── ProjectSourceProcessingTest.java   # Procesamiento de fuentes, headers y exportación
│           ├── IntelHexParserTest.java            # Validación de análisis de registros HEX
│           └── LocalSdccMultiPortCompilationTest.java # Compilación real multi-puerto
├── patch_sdld_android.py                          # Parche ASlink (init_target) para libsdld*.so de 32 bits
├── fake_root_32_bit/                              # Staging de binarios ARMv7 (referencia, no se empaqueta)
├── fake_root_64_bit/                              # Staging de binarios ARM64 (referencia, no se empaqueta)
├── libs_32/                                       # Librerías compartidas ARMv7 de origen
├── libs_64/                                       # Librerías compartidas ARM64 de origen
├── setup-sdk.sh                                   # Script instalador del SDK 37 y NDK 30
├── build_picsim_custom.sh                         # Compila PICsim con NDK (ANDROID_ABI=arm64-v8a|armeabi-v7a)
├── build_sdcc_custom.sh                           # Compila SDCC y lo instala en el staging $HOME/fake_root
├── build_gputils_custom.sh                        # Compila GPUTILS y lo instala en el staging $HOME/fake_root
├── build_picsim_termux.sh                         # Compila PICsim nativo en Termux
├── upload_play_store.py                           # Script de subida automática a Google Play
├── GUIA_CPIC_IA.md                     # Guía de C-PIC IA, el agente integrado
├── RELEASE_NOTES_v1.4.14.md                       # Notas del lanzamiento v1.4.14 (Vigente)
├── NOMBRES_BINARIOS_VS_ANTIGUOS.md                # Correspondencia de binarios lib*.so vs originales
├── REPORTE_LIMPIEZA_ASSETS.md                     # Auditoría de limpieza y ahorro en assets
├── REPORTE_ANALISIS_DEPENDENCIAS.md               # Análisis de dependencias DT_NEEDED y 16KB
├── REPORTE_DEPENDENCIAS_ORIGINALES.md             # Inventario de dependencias nativas upstream
└── README.md                                      # Este documento
```

---

## 📚 Documentación Técnica Adicional

1. **[RELEASE_NOTES_v1.4.14.md](RELEASE_NOTES_v1.4.14.md)**: Notas completas del lanzamiento actual v1.4.14 (Build 34).
2. **[GEMINI.md](GEMINI.md)**: Arquitectura del proyecto, variables de entorno y firma.
3. **[GUIA_PUBLICACION_PLAY_STORE.md](GUIA_PUBLICACION_PLAY_STORE.md)**: Procedimiento para el despliegue a Google Play Console.
4. **[NOMBRES_BINARIOS_VS_ANTIGUOS.md](NOMBRES_BINARIOS_VS_ANTIGUOS.md)**: Mapeo de los 61 ejecutables y 12/11 librerías nativas (ARM64/ARMv7), el parche de ASlink y el estado de las rutas de staging.
5. **[REPORTE_LIMPIEZA_ASSETS.md](REPORTE_LIMPIEZA_ASSETS.md)**: Detalle del ahorro de espacio de más de 150 MB al depurar fuentes y binarios redundantes.
6. **[REPORTE_ANALISIS_DEPENDENCIAS.md](REPORTE_ANALISIS_DEPENDENCIAS.md)**: Análisis de dependencias `DT_NEEDED` y alineación estricta de páginas a 16 KB.
7. **[build_picsim_custom.sh](build_picsim_custom.sh)**: Compila e integra PICsim (emulador PIC) para arm64-v8a o armeabi-v7a con el NDK (`ANDROID_ABI=...`).
8. **[build_picsim_termux.sh](build_picsim_termux.sh)**: Compila PICsim de forma nativa en Termux (clang) y lo integra en `jniLibs`.
9. **[GUIA_CPIC_IA.md](GUIA_CPIC_IA.md)**: **C-PIC IA**, el agente integrado de C-PIC (en diseño): C/ASM, consentimiento, planes, cuotas, Firebase y DeepSeek.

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
