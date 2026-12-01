# C PIC Compiler v1.4.24 (versionCode 44) — Agente remoto SSH + ACP + Git

Fecha / Date: 1 de diciembre de 2026 / December 1, 2026

## Español

### Resumen
Nueva pantalla **Agente remoto** para controlar un agente de programación que
se ejecuta en un PC o VPS por SSH, sin abrir puertos entrantes y sin ejecutar
binarios descargados dentro de Android. Incluye espejo local sincronizado en
vivo, resolución de conflictos y un cliente Git real embebido con JGit.

### Cambios
- **SSH**: contraseña o clave privada, importación de clave al almacén cifrado
  con Android Keystore y confianza TOFU de huellas SHA-256.
- **ACP v1**: Claude Code ACP (`claude-agent-acp`), Codex ACP (`codex-acp`), Gemini CLI (`gemini --acp`), **Antigravity CLI**
  (`agy acp`), **OpenCode** (`opencode acp`) y comando personalizado.
- **Editor y proyecto en vivo**: al conectar SSH se crea la carpeta elegida en
  la PC y se sube el proyecto de la app si el destino está vacío; las ediciones
  del editor y los archivos creados por el agente se sincronizan en ambos
  sentidos.
- **Cliente GitHub independiente**: nueva pantalla **GitHub (Git)** sin
  necesidad de SSH para iniciar sesión con token personal o correo + token,
  listar/crear repositorios y ejecutar `init`, `clone`, `commit`, `push`, `pull`
  y cambio de ramas con JGit sobre el proyecto de la app.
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
- **ACP v1**: Claude Code ACP (`claude-agent-acp`), Codex ACP (`codex-acp`), Gemini CLI (`gemini --acp`), **Antigravity CLI**
  (`agy acp`), **OpenCode** (`opencode acp`), and a custom command.
- **Live editor and project sync**: connecting over SSH creates the chosen PC
  folder and uploads the app project when empty; editor changes and files
  created by the agent sync both ways.
- **Standalone GitHub client**: new **GitHub (Git)** screen independent of SSH
  to sign in with a personal token or email + token, browse/create repositories,
  and run `init`, `clone`, `commit`, `push`, `pull`, and branch checkout with
  JGit on the app project.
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
