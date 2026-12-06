# C PIC Compiler v1.4.26 (versionCode 46) — Git/GitHub, agente y privacidad

Fecha / Date: 6 de diciembre de 2026 / December 6, 2026

## Español

### Resumen
Esta versión pule la ventana Git/GitHub, el panel del agente remoto y la
creación de proyectos. El clonado ahora reemplaza por completo el proyecto
abierto, el repositorio recién creado queda seleccionado y el push informa en
el log cuando todavía no hay commits. La política de privacidad se traslada a
la web propia de C PIC Compiler y los términos se actualizan con Git/GitHub,
el agente ACP/SSH y el Pase Pro.

### Cambios
- **Git/GitHub**
  - El botón de rama se llama **Cambiar rama**.
  - Los desplegables de repositorio, licencia, `.gitignore` y rama usan un
    fondo oscuro con texto legible.
  - El `.gitignore` se elige por separado para C (SDCC) y ASM (GPUTILS), sin
    la opción combinada.
  - La licencia se puede seleccionar sin marcar **Crear README automático**.
  - **Push** avisa en el log si no hay commits en lugar de fallar en silencio.
  - Al crear un repositorio, queda seleccionado en el spinner.
  - **Clonar** reemplaza el proyecto del editor: elimina las fuentes e
    includes que no pertenecen al clon.
  - El refresco del editor se difiere hasta volver de la ventana Git/GitHub
    para evitar cuelgues.
- **Agente remoto**
  - La pestaña de log recupera su nombre original (**TERMINAL DE SALIDA**) y
    la pestaña del agente ya no muestra un punto de actividad.
  - El bloque de razonamiento usa la etiqueta estática **PENSANDO...**.
  - El panel y la ventana del agente muestran **TRABAJANDO...** mientras el
    agente ejecuta un turno.
  - La transcripción usa texto justificado, más interlineado y un párrafo de
    separación entre respuestas.
  - Las instrucciones permiten compilar o ensamblar en local con SDCC/GPUTILS
    para verificar el entorno, pero siempre pidiendo permiso al usuario.
  - El agente debe crear únicamente archivos del lenguaje activo: `.c`/`.h`
    en C y `.asm`/`.inc` en ASM.
- **Pase Pro**
  - Al expirar se desconecta la sesión y se elimina la notificación del
    sistema, sin dejar avisos persistentes.
- **Proyectos**
  - Un proyecto nuevo se crea desde el código de ejemplo limpio de la
    arquitectura activa, sin heredar archivos ni includes del proyecto
    anterior.
- **Acerca de**
  - Enlaces a **PIC K150 Programming**, **Flash SPI Tool** y **EEPROM Flasher**.
- **Privacidad y términos**
  - Nueva política de privacidad en
    `https://todoandroid.42web.io/politica-privacidad-c-pic-compiler.html`.
  - Términos actualizados con Git/GitHub, el agente remoto ACP/SSH, el Pase Pro
    y los servicios de terceros.
- **Documentación**
  - Guía de OpenCode en Termux por ACP/SSH integrada en la propia guía de la
    app y en `docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`.
- `versionCode`: 46. `versionName`: 1.4.26.

### Limitaciones conocidas
- Git opera sobre el espejo local de la app; un `push` no actualiza el `.git`
  del host donde corre el agente. El host debe hacer `git pull`.
- Android 15+ limita los servicios `dataSync` a 6 horas por 24 horas.
- OpenCode y Antigravity requieren autenticarse una vez en el host
  (`opencode auth login` / `agy acp --login`).

### Documentación
- [`docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md)

---

## English

### Overview
This release polishes the Git/GitHub window, the remote agent panel, and
project creation. Cloning now fully replaces the open project, a newly created
repository stays selected, and push reports in the log when there are no
commits yet. The privacy policy moves to C PIC Compiler's own website and the
terms are updated with Git/GitHub, the ACP/SSH agent, and the Pro Pass.

### Changes
- **Git/GitHub**
  - The branch button is now **Change branch**.
  - Repository, license, `.gitignore`, and branch dropdowns use a dark
    background with readable text.
  - `.gitignore` is chosen separately for C (SDCC) and ASM (GPUTILS), without
    the combined option.
  - A license can be selected without checking **Create automatic README**.
  - **Push** reports in the log when there are no commits instead of failing
    silently.
  - A newly created repository stays selected in the spinner.
  - **Clone** replaces the editor project and removes sources and headers that
    do not belong to the clone.
  - The editor refresh is deferred until returning from the Git/GitHub window
    to avoid freezes.
- **Remote agent**
  - The log tab recovers its original name (**OUTPUT TERMINAL**) and the agent
    tab no longer shows an activity dot.
  - The reasoning block uses the static **THINKING...** label.
  - The panel and agent window show **WORKING...** while the agent runs a turn.
  - The transcript uses justified text, more line spacing, and a paragraph
    break between responses.
  - Instructions allow local SDCC/GPUTILS builds to verify the environment, but
    always asking the user for permission first.
  - The agent must create only files for the active language: `.c`/`.h` in C
    and `.asm`/`.inc` in ASM.
- **Pro Pass**
  - When it expires, the session disconnects and the system notification is
    removed, leaving no persistent alert.
- **Projects**
  - A new project is created from the clean sample code of the active
    architecture, without inheriting files or headers from the previous
    project.
- **About**
  - Links to **PIC K150 Programming**, **Flash SPI Tool**, and **EEPROM
    Flasher**.
- **Privacy and terms**
  - New privacy policy at
    `https://todoandroid.42web.io/politica-privacidad-c-pic-compiler.html`.
  - Terms updated with Git/GitHub, the ACP/SSH remote agent, the Pro Pass, and
    third-party services.
- **Documentation**
  - OpenCode on Termux over ACP/SSH guide built into the app guide and in
    `docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`.
- `versionCode`: 46. `versionName`: 1.4.26.

### Known limitations
- Git works on the app's local mirror; a `push` does not update the `.git`
  repository on the host running the agent. The host must run `git pull`.
- Android 15+ limits `dataSync` services to 6 hours per 24 hours.
- OpenCode and Antigravity require signing in once on the host
  (`opencode auth login` / `agy acp --login`).

### Documentation
- [`docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md)
