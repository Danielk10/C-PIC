# C PIC Compiler v1.4.24 (versionCode 44) — Agente remoto SSH + ACP + Git

Fecha / Date: 3 de diciembre de 2026 / December 3, 2026

## Español

### Resumen
Nueva pantalla **Agente remoto** para controlar un agente de programación que
se ejecuta en un PC o VPS por SSH, sin abrir puertos entrantes y sin ejecutar
binarios descargados dentro de Android. Incluye espejo local sincronizado en
vivo, resolución de conflictos y un cliente Git real embebido con JGit.

### Cambios
- **SSH**: contraseña o clave privada, importación de clave al almacén cifrado
  con Android Keystore y confianza TOFU de huellas SHA-256.
- **Agentes CLI por ACP v1**: Claude Code CLI (`claude-agent-acp`), Codex CLI
  (`codex-acp`), Gemini CLI (`gemini --acp`), **Antigravity CLI** (`agy acp`),
  **OpenCode** (`opencode acp`) y comando personalizado.
- **Guía ACP/SSH**: el botón Cerrar queda solo al final de la guía y se quitó
  el cierre duplicado de la cabecera. Incluye una tarjeta por agente CLI
  (Claude Code CLI, Codex CLI, Gemini CLI, OpenCode y Antigravity CLI) con los
  comandos de instalación e inicio de sesión, y una sección de clave SSH para
  generarla, copiar la clave pública, probarla e importar la clave privada en
  el móvil con passphrase opcional.
- **Editor y proyecto en vivo**: al conectar SSH se crea la carpeta elegida en
  la PC y se sube el proyecto de la app si el destino está vacío; las ediciones
  del editor y los archivos creados por el agente se sincronizan en ambos
  sentidos.
- **Ventana Git y GitHub**: pantalla propia, sin necesidad de SSH, para iniciar
  sesión con token personal, listar/crear repositorios y ejecutar `init`,
  `clone`, `commit`, `push`, `pull` y cambio de ramas con JGit sobre el proyecto
  de la app. Al crear un repositorio se clona automáticamente en el proyecto
  local, se añade el README, la licencia elegida y un `.gitignore` propio para
  C y ensamblador (sin reglas de Java ni Android).
- **Ramas claras**: la ventana de ramas muestra un selector con las ramas
  locales, un campo para el nombre y el botón **Crear rama** al lado. Al crearla
  aparece seleccionada en el selector; el botón principal solo cambia de rama.
- **Commits con identidad del usuario**: el autor y el committer se guardan con
  el nombre y correo de la cuenta de GitHub, nunca con `root`.
- **Cuenta protegida**: al conectar, el token, el correo y el usuario quedan
  bloqueados. El token se muestra siempre enmascarado con asteriscos, también
  después de cerrar sesión, y solo se reemplaza si el usuario escribe uno nuevo.
  El cierre visible queda en el botón inferior de la ventana.
- **Cerrar sesión conserva los datos**: el correo, el usuario y el token cifrado
  siguen guardados; el token enmascarado permanece visible y se reutiliza al
  reconectar sin volver a escribirlo.
- **Registro de GitHub**: botón **Limpiar** con el mismo estilo de texto que el
  log principal y copia del registro al portapapeles manteniendo pulsado el
  texto.
- **ACP/SSH sin ambigüedad**: el modo contraseña muestra solo la casilla de
  contraseña; el modo clave privada muestra solo la importación de la clave y
  la frase opcional, con una ayuda breve para cada modo. Bajo host, usuario,
  carpeta remota y comando hay ejemplos cortos; el selector vacío dice
  “Sin perfiles”.
- **Comando del agente claro**: el campo de comando solo aparece al elegir
  **Personalizado**; con Claude, Codex, Gemini, Antigravity u OpenCode se
  muestra el comando que se ejecutará automáticamente.
- **Una sola acción para conectar**: se quitó el botón Guardar; **Conectar**
  guarda el perfil y las credenciales cifradas automáticamente antes de abrir
  la sesión SSH.
- **Botones sólidos**: GitHub y ACP/SSH usan botones azules con relleno bien
  definido; las acciones destructivas (Desconectar, Cerrar sesión) usan relleno
  rojo. El botón **Desconectar** solo aparece mientras la sesión SSH está
  conectada.
- **Git con sesión iniciada**: los botones permanecen activos, pero iniciar el
  repositorio, clonar, confirmar, subir, bajar o cambiar de rama avisa y no se
  ejecuta hasta que la cuenta de GitHub esté conectada.
- **Ventana Pro ordenada**: primero el video del pase gratuito de 15 minutos y
  después la compra Pro de por vida, sin texto intermedio. Los textos ahora
  indican claramente que la compra quita los anuncios de por vida. No muestra
  contador interno y el botón Cancelar vuelve a ser de texto, como en PIC-k150.
- **Contador Pro en el menú**: el pase muestra `⭐ Pro 15 min` en el extremo
  superior derecho, sin segundos ni puntos, y el título de la app ya no cambia.
- **Corrección del pase Pro**: al vencer el contador de 15 minutos la app ya no
  se cierra; el banner adaptable se recrea de forma segura cuando cambia el
  ancho en lugar de reconfigurar un `AdView` ya cargado.
- **Sincronización**: manifiesto remoto con SHA-256, SFTP, watcher
  `inotifywait` con sondeo de respaldo y diálogo de conflictos.
- **Git embebido (JGit 6.10)**: clonar, estado, preparar, commit, push, pull,
  ramas, checkout y conflictos. Sin API REST de GitHub. Requiere Android 8
  (API 26) o superior; en Android 7 la UI de Git se deshabilita con un aviso.
- **Foreground Service** `dataSync` con notificación visible y acciones
  Sincronizar/Desconectar, según las políticas de Google Play.
- Capa nativa C++ para SHA-256, manifiesto, diff de líneas y validación de
  rutas, con respaldo Java.
- **Desugaring de `java.time`** (`desugar_jdk_libs` 2.1.5) para que JSch 0.2.x
  funcione también en Android 7 (API 24–25).
- Pruebas JVM de manifiesto, rutas, exclusiones y symlinks.
- `versionCode`: 44. `versionName`: 1.4.24.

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
New **Remote agent** screen to control a coding agent running on a PC or VPS
over SSH, without opening inbound ports and without executing downloaded
binaries inside Android. Includes a live-synced local mirror, conflict
resolution, and a real embedded Git client based on JGit.

### Changes
- **SSH**: password or private key, key import into the Android Keystore
  encrypted store, and TOFU trust for SHA-256 fingerprints.
- **CLI agents over ACP v1**: Claude Code CLI (`claude-agent-acp`), Codex CLI
  (`codex-acp`), Gemini CLI (`gemini --acp`), **Antigravity CLI** (`agy acp`),
  **OpenCode** (`opencode acp`), and a custom command.
- **ACP/SSH guide**: the Close button now appears only at the end of the guide,
  and the duplicate header close was removed. It includes one card per CLI
  agent (Claude Code CLI, Codex CLI, Gemini CLI, OpenCode, and Antigravity CLI)
  with install and sign-in commands, plus an SSH key section to generate it,
  copy the public key, test it, and import the private key on the phone with an
  optional passphrase.
- **Live editor and project sync**: connecting over SSH creates the chosen PC
  folder and uploads the app project when empty; editor changes and files
  created by the agent sync both ways.
- **Git and GitHub screen**: a dedicated screen, no SSH session required, to
  sign in with a personal token, browse/create repositories, and run `init`,
  `clone`, `commit`, `push`, `pull`, and branch checkout with JGit on the app
  project. Creating a repository now clones it automatically into the local
  project and adds the README, chosen license, and a C/ASM `.gitignore` without
  Java or Android rules.
- **Clear branch handling**: the branch window shows a spinner with local
  branches, a name field, and the **Create branch** button beside it. A new
  branch is selected in the spinner after creation; the main button only
  switches branches.
- **Commits use your identity**: both author and committer are set to the
  GitHub account name and email, never `root`.
- **Protected account**: once connected, the token, email, and user fields are
  locked. The token is always shown masked with asterisks, including after
  signing out, and is only replaced when the user types a new one. The visible
  close control stays at the bottom of the screen.
- **Signing out keeps your data**: email, user, and the encrypted token remain
  saved; the masked token stays visible and is reused when reconnecting without
  typing it again.
- **GitHub log**: a **Clear** button styled like the main log's text button,
  plus long-press copy of the log to the clipboard.
- **Unambiguous ACP/SSH form**: password mode shows only the password field;
  private-key mode shows only the key import and optional passphrase, each with
  a short explanation. Host, user, remote folder, and command fields show short
  examples; the empty selector says “No profiles”.
- **Clear agent command**: the command field only appears for **Custom**;
  Claude, Codex, Gemini, Antigravity, and OpenCode show the command that will
  run automatically.
- **One action to connect**: the Save button was removed; **Connect** saves the
  profile and encrypted credentials automatically before opening the SSH
  session.
- **Solid buttons**: GitHub and ACP/SSH use filled blue buttons with clear
  edges; destructive actions (Disconnect, Sign out) use a solid red fill. The
  **Disconnect** button only appears while the SSH session is connected.
- **Git requires a session**: the buttons stay active, but initializing the
  repository, cloning, committing, pushing, pulling, and branch checkout warn
  and do not run until the GitHub account is connected with its token.
- **Clearer Pro window**: the free 15-minute video pass comes first and the
  lifetime Pro purchase second, with no text between them. The copy now states
  that the purchase removes ads for life. It shows no internal counter and the
  Cancel button is plain text again, matching PIC-k150.
- **Pro counter in the menu**: the pass shows `⭐ Pro 15 min` at the top right,
  with no seconds or dots, and the app title no longer changes.
- **Pro pass fix**: when the 15-minute counter expires the app no longer closes;
  the adaptive banner is safely recreated when its width changes instead of
  reconfiguring an already loaded `AdView`.
- **Sync**: remote manifest with SHA-256, SFTP, `inotifywait` watcher with
  polling fallback, and a conflict dialog.
- **Embedded Git (JGit 6.10)**: clone, status, stage, commit, push, pull,
  branches, checkout, and conflicts. No GitHub REST API. Requires Android 8
  (API 26) or newer; on Android 7 the Git UI is disabled with a notice.
- **Foreground Service** `dataSync` with a visible notification and
  Sync/Disconnect actions, following Google Play policies.
- Native C++ layer for SHA-256, manifest, line diff, and path validation, with
  Java fallbacks.
- JVM tests for manifest, paths, excludes, and symlinks.
- `versionCode`: 44. `versionName`: 1.4.24.

### Known limitations
- Git operates on the app's local mirror; a `push` does not update the `.git`
  on the agent host. The host must `git pull`.
- Android 15+ limits `dataSync` services to 6 hours per 24 hours.
- OpenCode and Antigravity require a one-time login on the host
  (`opencode auth login` / `agy acp --login`).

### Documentation
- [`docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md)
