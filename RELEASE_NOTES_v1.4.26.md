# C PIC Compiler v1.4.26 (versionCode 46) — Git/GitHub, Agente ACP/SSH, UI y Privacidad

Fecha / Date: 6 de diciembre de 2026 / December 6, 2026

## Español

### Resumen
Esta versión consolida y pule la experiencia de **Git/GitHub**, el panel del **Agente remoto ACP/SSH**, la **guía de conexión**, la **gestión de proyectos** y la **documentación legal**. Corrige los contrastes de los diálogos de creación de repositorio y cambio de rama, evita falsos avisos de «Push completado» cuando no hay cambios reales en el código, ordena la transcripción en streaming del agente, cambia el indicador de pensamiento al terminar de pensar, traslada el aviso **TRABAJANDO...** a la parte inferior, hace real la limpieza total del log/pensamiento del agente y unifica la guía ACP/SSH sin bordes de colores.

### Cambios
- **Git/GitHub**
  - Diálogos de **Crear repositorio**, **Cambiar rama** y confirmación de clonado con tema oscuro (`DarkAlertDialogTheme`) y cajas/spinners de alto contraste (`#0D1117` con borde `#30363D`, texto claro `#ECEFF1` e indicador `▾` visible).
  - El botón de rama se llama **Cambiar rama**.
  - **Push** verifica el resultado real de JGit (`RemoteRefUpdate.Status.OK` frente a `UP_TO_DATE`) y los cambios sin confirmar del proyecto/editor: solo muestra **Push completado** cuando se suben commits reales; si no hay cambios o falta hacer commit, informa exactamente qué ocurre.
  - `.gitignore` separado para C (SDCC) y ASM (GPUTILS); licencia seleccionable sin marcar **Crear README automático**.
  - Selección automática del repositorio recién creado y **Clonar** que sustituye por completo el proyecto activo en el editor, con refresco diferido para evitar bloqueos.
- **Panel del Agente remoto (ACP/SSH)**
  - Transcripción en streaming ordenada (`AgentDialogHelper`): se eliminó `justificationMode="inter_word"` y se concatenan los fragmentos `AGENT` de forma continua sin romper tokens con saltos artificiales, agrupando eventos consecutivos en `RemoteAgentRuntime`.
  - El bloque de pensamiento conserva espacios/formato en streaming y cambia su etiqueta de **PENSANDO...** a **TERMINÓ DE PENSAR** tan pronto como el agente empieza a responder o termina su turno.
  - El indicador **TRABAJANDO...** se ubica ahora en la barra inferior sobre la caja de entrada (y no en la barra superior).
  - El botón **Limpiar** limpia de forma persistente la salida y el pensamiento en `RemoteAgentRuntime.clearTranscript()`, evitando que se restauren al cambiar de pestaña o ventana.
  - Instrucciones del agente (`AgentInstructions`): permiten compilar localmente con SDCC/GPUTILS previa autorización del usuario y restringen la creación de archivos al lenguaje activo (`.c`/`.h` en C y `.asm`/`.inc` en ASM).
- **Guía ACP/SSH (`RemoteGuideDialog`)**
  - Se eliminaron todos los bordes de colores alrededor de tarjetas y secciones.
  - Diseño uniforme, paleta coherente y orden lógico consolidado (Linux, Windows, macOS y Termux/OpenCode agrupados en el paso 1).
- **Pase Pro, Proyectos y Acerca de**
  - Al expirar el Pase Pro de 15 minutos, se desconecta la sesión y se cancela la notificación del servicio en primer plano.
  - Los proyectos nuevos nacen desde la plantilla limpia de la arquitectura activa.
  - Enlaces en **Acerca de** a **PIC K150 Programming**, **Flash SPI Tool** y **EEPROM Flasher**.
- **Privacidad, Términos e Internacionalización**
  - Política de privacidad (`https://todoandroid.42web.io/politica-privacidad-c-pic-compiler.html`) y Condiciones del Servicio (`https://todoandroid.42web.io/terminos-servicio-c-pic-compiler.html`) actualizadas al estándar completo del portafolio, con tablas de permisos y terceros, detalles de AdMob (banner, nativo, intersticial, recompensado), UMP, Firebase/Firestore, Keystore/exclusión de backup y datos completos del desarrollador/comerciante.
  - Paridad exacta verificada de las 430 claves de `strings.xml` entre base (inglés), `values-en` y `values-es`.
- **Pruebas y artefactos**
  - 19 suites unitarias ejecutadas (`139` pruebas exitosas, `0` fallos, `1` omitida de API GitHub en vivo sin token), incluyendo `AgentAndGitUiLogicTest`.
  - `versionCode`: 46 · `versionName`: 1.4.26 · Compilación de producción `.apk` y `.aab` firmadas.

### Limitaciones conocidas
- Git opera sobre el espejo local de la app; un `push` no actualiza el `.git` del host remoto donde corre el agente (el host debe ejecutar `git pull`).
- Android 15+ limita los servicios `dataSync` a 6 horas por cada 24 horas.
- OpenCode y Antigravity requieren autenticación previa única en el host (`opencode auth login` / `agy acp --login`).

### Documentación
- [`docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md)

---

## English

### Overview
This release polishes the **Git/GitHub** workflow, the **ACP/SSH remote agent** panel, the **connection guide**, **project management**, and **legal documentation**. It fixes contrast issues in the repository creation and branch switching dialogs, prevents false "Push completed" messages when there are no actual code changes, cleans up streaming agent transcript rendering, updates the reasoning header once the agent finishes thinking, moves the **WORKING...** indicator to the bottom, makes the Clear button persistently clear both transcript and thinking, and redesigns the ACP/SSH guide without colored borders.

### Changes
- **Git/GitHub**
  - **Create repository**, **Change branch**, and clone confirmation dialogs now use dark `DarkAlertDialogTheme` styling and high-contrast input boxes/spinners (`#0D1117` fill, `#30363D` border, `#ECEFF1` text, visible `▾` indicator).
  - The branch action button is labeled **Change branch**.
  - **Push** checks real JGit push status (`RemoteRefUpdate.Status.OK` vs `UP_TO_DATE`) and uncommitted editor/repo changes: **Push completed** is reported only when commits are actually pushed; otherwise it informs whether there are no changes or uncommitted edits to commit first.
  - Separate `.gitignore` presets for C (SDCC) and ASM (GPUTILS); licenses selectable without requiring **Create automatic README**.
  - Automatic selection of newly created repositories and full replacement of editor sources on **Clone**, with deferred UI refresh.
- **Remote Agent Panel (ACP/SSH)**
  - Clean streaming transcript formatting (`AgentDialogHelper`): removed `justificationMode="inter_word"`, concatenated streaming `AGENT` chunks continuously without artificial token breaks, and coalesced consecutive `AGENT`/`THOUGHT` chunks in `RemoteAgentRuntime`.
  - Thought stream preserves spaces/formatting and transitions its header from **THINKING...** to **FINISHED THINKING** as soon as the agent starts answering or finishes its turn.
  - The **WORKING...** indicator is placed at the bottom above the prompt box instead of the top bar.
  - The **Clear** button now calls `RemoteAgentRuntime.clearTranscript()` in addition to clearing UI views and `resetInlineThought()`, preventing cleared history from reappearing on tab or window switches.
  - Agent instructions (`AgentInstructions`) allow local SDCC/GPUTILS environment checks only with user permission and restrict created files to the active language (`.c`/`.h` for C, `.asm`/`.inc` for ASM).
- **ACP/SSH Guide (`RemoteGuideDialog`)**
  - Removed all colored section and card strokes.
  - Unified card styling, consistent palette, and clean ordering (Linux, Windows, macOS, and Termux/OpenCode grouped under Step 1).
- **Pro Pass, Projects, and About**
  - Expired 15-minute Pro passes cleanly disconnect the session and cancel the foreground notification.
  - New projects start from the active architecture's clean sample template.
  - Added links in **About** to **PIC K150 Programming**, **Flash SPI Tool**, and **EEPROM Flasher**.
- **Privacy, Terms, and Localization**
  - Updated Privacy Policy (`https://todoandroid.42web.io/politica-privacidad-c-pic-compiler.html`) and Terms of Service (`https://todoandroid.42web.io/terminos-servicio-c-pic-compiler.html`) with unified styling, full Android permissions and third-party tables, AdMob/UMP/Firebase/Firestore/Keystore backup exclusion disclosures, and complete developer/trader contact details.
  - Verified 100% key parity across all 430 string entries in base (`values`), `values-en`, and `values-es`.
- **Tests and Build**
  - 19 unit test suites executed (`139` passed, `0` failed, `1` skipped live GitHub API test without token), including `AgentAndGitUiLogicTest`.
  - `versionCode`: 46 · `versionName`: 1.4.26 · Signed production `.apk` and `.aab` artifacts.

### Known Limitations
- Git operates on the app's local mirror; a `push` does not update `.git` on the remote host running the agent (run `git pull` on the host).
- Android 15+ enforces a 6-hour per 24-hour quota on `dataSync` foreground services.
- OpenCode and Antigravity require one-time authentication on the host (`opencode auth login` / `agy acp --login`).

### Documentation
- [`docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md)
