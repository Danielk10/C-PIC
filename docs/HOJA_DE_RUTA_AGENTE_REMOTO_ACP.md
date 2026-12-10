# Hoja de ruta — Agente remoto ACP (SSH + sincronización + Git)

**Proyecto:** C-PIC Compiler
**Rama:** `feature/remote-agent-acp`
**Versión:** 1.4.27 (versionCode 47)
**Fecha:** diciembre de 2026
**Estado:** implementación completa; release 1.4.27 con soporte Win32-OpenSSH y sincronización aislada por comando; política y términos publicados en `todoandroid.42web.io`; pendientes validación funcional del usuario, Keystore/compra y E2E con VPS

---

## 1. Objetivo

Permitir que la app Android de C-PIC controle un agente de programación que se
ejecuta en un PC o VPS, sin abrir puertos entrantes y sin ejecutar binarios
descargados dentro del proceso Android.

La app debe:

1. Conectarse por **SSH** al host, con contraseña o clave privada.
2. Lanzar el agente mediante **ACP (Agent Client Protocol)** sobre stdio.
3. Ver y editar en vivo los archivos que el agente modifica, mediante un
   **espejo local sincronizado** por SFTP.
4. Resolver conflictos cuando el mismo archivo cambia en ambos lados.
5. Ofrecer un **cliente Git real y embebido** (JGit) para clonar, preparar,
   confirmar, subir, bajar y cambiar de rama, sin usar la API REST de GitHub.
6. Cumplir las políticas de Google Play: Foreground Service con notificación
   visible, credenciales en Android Keystore y código nativo empaquetado.
7. Mantener la guía ACP/SSH gratuita y desbloquear Conectar/Enviar con un
   **pase Pro de 15 minutos** (anuncio recompensado) o **Pro de por vida**
   (`remove_ads`), ocultando los anuncios mientras el acceso esté activo.

---

## 2. Decisiones de arquitectura

| Decisión | Elección | Motivo |
|---|---|---|
| Transporte | SSH con JSch (`com.github.mwiede:jsch` 0.2.25) | Maduro, mantenido, compatible con Android y con claves OpenSSH modernas. |
| Protocolo del agente | ACP v1, JSON-RPC 2.0, mensajes separados por `\n` | Estándar abierto usado por Zed, JetBrains, Android Studio, Xcode, OpenCode y Antigravity. |
| Sincronización | Manifiesto remoto + SHA-256 + SFTP | Detecta cambios reales, evita descargas inútiles y permite conflictos deterministas. |
| Watcher | `inotifywait` remoto con sondeo de respaldo | Latencia baja cuando existe; funciona en macOS/contenedores sin inotify. |
| Git | JGit 6.10.0, solo API 26+ | Motor Git completo en Java, sin API REST; se desactiva en API 24–25. |
| C++ | SHA-256, manifiesto, diff de líneas y validación de rutas por JNI | Menos CPU y memoria en el teléfono; incluye respaldo Java. |
| Desugaring | `desugar_jdk_libs` 2.1.5 | JSch 0.2.x usa `java.time` (API 26+) en `SftpATTRS`; el backport conserva `minSdk 24`. |
| Secretos | Android Keystore AES-256/GCM | Nunca se guardan contraseñas, passphrases ni tokens en texto plano. |
| Confianza SSH | TOFU explícito con huella SHA-256 | El usuario aprueba la huella; si cambia, la conexión se rechaza. |
| Servicio | Foreground Service `dataSync` | Play exige notificación visible para trabajo largo; evita permisos de `connectedDevice`. |
| Acceso Pro | Pase de 15 min con rewarded o compra `remove_ads` | Desbloquea ACP/SSH y la ventana Git/GitHub, y quita anuncios; el pase se respalda en Firestore y en un archivo firmado. |
| Guía | `RemoteGuideDialog` gratuita | Linux, Windows y macOS con comandos copiables, separada de la configuración. |

### 2.1. Flujo de una sesión

```text
┌──────────────────────────── Android ────────────────────────────┐
│  MainActivity (panel AGENTE)                                    │
│    ├─ chat / instrucciones     RemoteAgentRuntime               │
│    ├─ editor en vivo           EditorBridge ← MainActivity      │
│    ├─ acceso Pro               ProPassManager + BillingManager  │
│    ├─ guía ACP/SSH             RemoteGuideDialog                │
│    └─ log de compilación       cpic_build_output.txt            │
│                                                                  │
│  RemoteAgentActivity (ventana ACP/SSH)                          │
│    ├─ perfiles cifrados        RemoteProfileStore + SecureStore │
│    └─ estado / permisos        RemoteAgentRuntime               │
│                                                                  │
│  RemoteAgentService (foreground, dataSync)                      │
│    └─ RemoteAgentController                                     │
│         ├─ SshTransport ───────────────┐                        │
│         ├─ AcpClient ──────────────────┤                        │
│         ├─ RemoteSyncEngine ───────────┤                        │
│         └─ JGitEngine ─────────────────┘                        │
└───────────────────────────────┬─────────────────────────────────┘
                                │ SSH (22)
                                ▼
┌────────────────────────────── Host ─────────────────────────────┐
│  ~/proyectos/app                                                │
│    ├─ agente ACP: codex-acp | claude-agent-acp | gemini --acp   │
│    │              | agy acp | opencode acp | comando propio     │
│    ├─ inotifywait (opcional)                                    │
│    └─ git (solo si el usuario lo usa fuera de la app)           │
└─────────────────────────────────────────────────────────────────┘
```

---

## 3. Componentes implementados

### 3.1. Capa Android (`com.diamon.ptc.remote`)

| Archivo | Responsabilidad |
|---|---|
| `RemoteProfile` | Perfil: host, puerto, usuario, autenticación, ruta remota, agente y datos Git. |
| `RemoteProfileStore` | Persistencia de perfiles en `SharedPreferences` (`cpic_remote_agents`). |
| `SecureStore` | Cifrado AES-256/GCM (AES-128 de respaldo) con clave del Android Keystore; alias `cpic_remote_secrets_v2`, IV manual y recuperación de clave. |
| `HostKeyStore` | Huellas SHA-256 conocidas por host:puerto (`cpic_remote_hostkeys`). |
| `HostKeyRepositoryAdapter` | Política TOFU para JSch; rechaza claves cambiadas. |
| `SshTransport` | Conexión, comandos, SFTP, shell persistente, túneles y lectura/escritura de texto. Fija las clases `bc` de JSch para Ed25519 con BouncyCastle en Android. |
| `AcpClient` | `initialize`, `session/new`, `session/prompt`, permisos, `session/update`, `fs/*`. |
| `RemoteManifest` | Formato `ruta|bytes|mtime|sha256`, índice y diff (`A/M/D`). |
| `RemotePaths` | Validación contra `..`, rutas absolutas, unidades Windows, NUL, symlinks y normalización de rutas ACP dentro de la raíz. |
| `RemoteWorkspace` | Espejo local en `filesDir/remote/<perfil>/` y estado en `filesDir/remote-state/<perfil>/`. |
| `RemoteSyncEngine` | Manifiesto, hashing remoto, descarga/subida, conflictos, watcher y subida inicial. |
| `GitEngine` / `JGitEngine` | Contrato y motor Git real (clone, status, add, commit, push, pull, branch, conflictos). |
| `EditorBridge` | Aplica cambios remotos al `EditText` sin bucles de texto y con reemplazo por hunks. |
| `RemoteAgentController` | Orquesta SSH, ACP, sincronización y Git en un solo hilo de red (plus `localIo` para escrituras locales sin bloqueo). |
| `RemoteAgentRuntime` | Singleton de estado, transcripción, `ProjectBridge` bidireccional con `MainActivity`, log de compilación (`cpic_build_output.txt`) y enlace con el editor. |
| `RemoteAgentService` | Foreground Service, notificación, acciones Sincronizar/Desconectar. |
| `RemoteAgentActivity` | Ventana de configuración: perfiles (crear y borrar con sus secretos), credenciales cifradas, estado y conexión SSH/ACP. El chat vive en la pestaña AGENTE de `MainActivity`. |
| `RemoteGuideDialog` | Guía gratuita ACP/SSH con secciones Linux, Windows y macOS, tarjetas por agente CLI y sección de clave SSH con importación al móvil. |
| `GitHubAccountStore` | Sesión de Git y GitHub (`cpic_github_account` + token cifrado `github-standalone-token` en `SecureStore`). |
| `GitHubApiClient` | Cliente REST ligero (`api.github.com`) para verificar token, obtener usuario/correo, listar y crear repositorios. |
| `GitHubClientActivity` | Pantalla GitHub/Git independiente de SSH para operar sobre el proyecto local de C-PIC. |

#### 3.1.1. Acceso Pro y anuncios

| Archivo | Responsabilidad |
|---|---|
| `BillingManager` | Compra `remove_ads` (Pro de por vida), precio formateado por Play y restauración. |
| `ProPassManager` | Pase de 15 min: `SharedPreferences`, respaldo firmado y `pro_passes/{deviceId}` en Firestore. |
| `ProAccessDialog` | Compra de por vida y alternativa gratuita con rewarded, separadas para no mezclar el pase temporal con los beneficios Pro; muestra el estado si ya es Pro y lista **Control de versiones Git/GitHub** entre las ventajas. |
| `RewardedAdManager` | Carga y muestra el anuncio recompensado de AdMob; sigue disponible con el pase activo para extenderlo. |

Al vencer el pase temporal, la sesión SSH/ACP se cierra automáticamente en
cuanto el agente termina el turno en curso. Mientras haya un `session/prompt`
activo (`AcpClient.State.BUSY`) no se corta la conexión; la comprobación se hace
tanto desde `MainActivity` (primer plano) como desde `RemoteAgentService`
(segundo plano). La compra Pro de por vida no caduca.

### 3.2. Capa nativa C++ (`app/src/main/cpp/agent/`)

- `sha256.cpp`: SHA-256 incremental para texto y archivos.
- `manifest.cpp`: recorrido recursivo, exclusiones y comparación de manifiestos.
- `text_patch.cpp`: hunks de líneas para actualizar el editor sin recargar todo.
- `path_guard.cpp`: validación y saneado de rutas relativas.
- `agent_jni.cpp`: puente JNI con `NativeAgentBridge`.

La app ya carga `libptc.so` desde `MainActivity`; `NativeAgentBridge` usa la
implementación nativa cuando está disponible y cae a Java si no lo está.

### 3.3. Protocolo ACP

- Versión de protocolo: **1**.
- `initialize` anuncia `clientCapabilities.fs.readTextFile/writeTextFile = true`
  y `terminal = false`. El agente usa sus propias herramientas de terminal.
- `session/new` envía `cwd` absoluto y `mcpServers: []`.
- `session/prompt` envía bloques `text`.
- `session/update` se traduce a la transcripción:
  - `agent_message_chunk` → mensaje del agente.
  - `agent_thought_chunk` → pensamiento.
  - `tool_call` / `tool_call_update` → herramienta y estado.
  - `plan` → plan actualizado.
- `session/request_permission` muestra un diálogo con las opciones del agente.
- `fs/read_text_file` y `fs/write_text_file` se atienden por SFTP, restringidos
  a la carpeta del proyecto remoto.
- `session/cancel` cancela el turno en curso.

### 3.4. Sincronización

1. El host lista archivos con `find -printf '%P|%s|%T@'`.
2. Solo los archivos nuevos o con tamaño/mtime distinto se hashean con
   `sha256sum` o `shasum -a 256`.
3. El manifiesto se compara con el anterior.
4. Los cambios remotos se descargan por SFTP a un archivo temporal, se verifica
   el hash y se reemplaza el archivo local.
5. Los archivos editados en el teléfono se marcan como sucios con el hash base.
6. Antes de subir, se comprueba que la base remota siga intacta; si cambió, se
   reporta conflicto en lugar de sobrescribir.
7. Exclusiones por defecto: `.git/`, `.gradle/`, `build/`, `node_modules/`,
   `__pycache__/`, `.idea/`, `.vscode/`, `*.o`, `*.apk`, `*.aab`, `*.class`,
   `*.log`, `*.tmp`, entre otros.

El canal SFTP se sitúa explícitamente en la raíz del proyecto (`cd`) antes de
usar rutas relativas.

Además:
- Al conectar SSH, si la carpeta remota del PC está vacía, `RemoteAgentController`
  siembra automáticamente los archivos del proyecto activo en `MainActivity` hacia
  el espejo y los sube al host antes de iniciar el agente ACP.
- Las ediciones, nuevas pestañas y archivos renombrados/importados en `MainActivity`
  se escriben en el espejo mediante `saveAndMarkLocalEdit` y se suben en el
  siguiente ciclo.
- Al compilar (`sdcc`) o ensamblar (`gpasm`/`gplink`) en `MainActivity`, el log
  completo se guarda en `cpic_build_output.txt` y se envía automáticamente a la
  carpeta de trabajo remota para darle contexto al agente ACP.
- Al conectar ACP/SSH, la app crea o actualiza el archivo de instrucciones del
  agente configurado: `AGENTS.md` para Codex, OpenCode y Antigravity,
  `CLAUDE.md` para Claude Code y `GEMINI.md` para Gemini CLI. El bloque incluye
  el proyecto activo, el modo C/ASM, la arquitectura, los archivos y las reglas
  de compilación y log; las notas del usuario fuera del bloque se conservan.
- El proyecto que se siembra y sincroniza es siempre el **activo del espacio de
  trabajo seleccionado** (`pic14_c` o `pic14_asm` en PIC): al cambiar de lenguaje
  cambian la lista, la plantilla y el proyecto que viaja al host.
- Los archivos `.c`, `.h`, `.asm` y `.inc` descargados desde el PC actualizan
  las pestañas y el editor de `MainActivity` (incluso al volver desde la pantalla
  del agente).

### 3.5. Git embebido y ventana Git/GitHub

- **JGit 6.10.0** con `SshSessionFactory` propio sobre JSch.
- Operaciones: `clone`, `status`, `stageAll`, `commit`, `push`, `pull`,
  `branches`, `currentBranch`, `checkout`, `setRemoteUrl`, `recentCommits`.
- **Ventana Git y GitHub (`GitHubClientActivity`):** accesible desde el
  menú principal (**Git/GitHub**) sin requerir conexión SSH. Es una función Pro:
  MainActivity muestra el pase de 15 minutos o la compra antes de abrirla, y la
  propia ventana vuelve a comprobar el acceso. Permite iniciar sesión con token
  personal (PAT) o correo + token, consultar/crear repositorios con
  `GitHubApiClient` y operar `init`, `clone`, `commit`, `push`, `pull` y cambio
  de ramas directamente sobre el proyecto de C-PIC en
  `filesDir/github-projects/<proyecto>/`.
- El token de GitHub se usa solo para autenticación API/HTTPS y se guarda cifrado.
- La URL de creación del token usa la descripción **C PIC Compiler** y los permisos `repo` + `user:email`.
- La guía ACP/SSH usa nombres de CLI (Claude Code CLI, Codex CLI, Gemini CLI,
  OpenCode y Antigravity CLI), muestra una tarjeta con instalación e inicio de
  sesión por agente y añade los pasos para generar la clave SSH, copiar la
  clave pública, probarla e importar la privada en el móvil.
- Al crear un repositorio se usa por defecto el nombre del proyecto activo. La
  app crea el repositorio, prepara el espejo local (`init`, o `clone` si se pidió
  README), exporta las fuentes del espacio activo (C o ASM), aplica el
  `.gitignore` de C/ASM y hace el commit y push iniciales. El `.gitignore` es
  propio de C y ensamblador (objetos, mapas, listados, hexadecimales y binarios),
  sin reglas de Java ni Android.
- La ventana Git/GitHub es una función **Pro**: MainActivity muestra el pase de
  15 minutos o la compra antes de abrirla y `GitHubClientActivity` vuelve a
  comprobar `ProPassManager` como protección defensiva. En el diálogo Pro la
  ventaja aparece como **Control de versiones Git/GitHub**.
- La ventana de ramas muestra un selector con las ramas locales, un campo de
  nombre y el botón **Crear rama** al lado; la rama nueva queda seleccionada y
  el botón principal solo cambia de rama.
- El token guardado sigue visible enmascarado tras cerrar sesión y se reutiliza
  al reconectar; un texto nuevo sin asteriscos lo reemplaza.
- Los commits usan el nombre y correo de la cuenta de GitHub como autor y
  committer, nunca `root`.
- `SecureStore` usa el alias `cpic_remote_secrets_v2`, IV manual, `setRandomizedEncryptionRequired(false)`, AES-128 de respaldo y reintento tras invalidar la clave; corrige el error “Could not encrypt the credentials”.
- La ventana **Git/GitHub** está separada de la configuración ACP/SSH; esta última solo gestiona perfiles y conexión.
- Para SSH se reutiliza la clave del perfil y la misma política de huellas.
- El clonado vacía el espejo local (con confirmación en la UI), porque JGit no
  clona sobre un directorio no vacío y la sincronización ya lo había llenado.
- En API 24–25 la UI de Git se muestra deshabilitada con un aviso; el resto de
  la función remota sigue disponible.

> **Limitación conocida:** Git opera sobre el espejo local de la app. Un `push`
> actualiza el repositorio remoto (GitHub/GitLab), pero no el `.git` del host
> donde corre el agente. Para alinear el host, el agente o el usuario deben
> hacer `git pull`. Una fase futura puede ejecutar operaciones Git también en
> el host o mover el repositorio de trabajo al espejo.

---

## 4. Adaptadores de agentes compatibles

La app ejecuta en el host:

```bash
cd '<ruta-del-proyecto>' && exec <comando-del-agente>
```

| Agente | Comando por defecto | Instalación / autenticación |
|---|---|---|
| **Claude Code CLI** | `claude-agent-acp` | `npm install -g @agentclientprotocol/claude-agent-acp`; iniciar sesión con `claude` si hace falta. |
| **Codex CLI** | `codex-acp` | `npm install -g @agentclientprotocol/codex-acp`; autenticar Codex en el host. |
| **Gemini CLI** | `gemini --acp` | `npm install -g @google/gemini-cli`; autenticar con `gemini`. |
| **Antigravity CLI** | `agy acp` | `curl -fsSL https://antigravity.google/cli/install.sh \| bash`; `agy` o `agy acp --login`. |
| **OpenCode** | `opencode acp` | Instalador oficial o `npm install -g opencode-ai`; `opencode auth login`. |
| **Personalizado** | El que escriba el usuario | Cualquier adaptador ACP v1 que hable JSON-RPC por stdin/stdout. |

Notas:

- Los adaptadores deben estar en el `PATH` del usuario SSH. Si no lo están, se
  puede escribir la ruta absoluta en el campo de comando personalizado.
- OpenCode y Antigravity requieren autenticación previa en el host; la app no
  transporta credenciales de esos proveedores.
- El agente se ejecuta **en el host**, nunca dentro del proceso Android.

### 4.1. Detalles verificados de OpenCode y Antigravity

**OpenCode** (`opencode acp`):

- Habla ACP v1 por `stdin`/`stdout` con mensajes JSON-RPC separados por líneas,
  exactamente el framing que usa `AcpClient`.
- Exige que `cwd` sea una **ruta absoluta**. Por eso la app resuelve la carpeta
  con `cd … && pwd -P` antes de crear la sesión; `~/proyecto` nunca se envía
  tal cual.
- Reutiliza las credenciales del host (`opencode auth login`). Si el proveedor
  necesita autenticación, responde con el error ACP `auth_required` (-32000);
  la app lo detecta y muestra la pista de inicio de sesión en la transcripción.
- Las opciones de permiso usan `optionId` (`once`, `always`, `reject`); la app
  responde con el `optionId` que el usuario elija, sin asumir nombres.
- Envía actualizaciones adicionales (`available_commands_update`,
  `session_info_update`, `usage_update`, `compaction_*`, sub-sesiones). Las
  desconocidas se ignoran sin romper la sesión.
- Para depurar, se puede usar el comando personalizado
  `opencode --print-logs acp`; los logs van a `stderr` y el protocolo a
  `stdout`.

**Antigravity CLI** (`agy acp`):

- `agy acp` inicia un servidor ACP por `stdin`/`stdout`; los flags están
  documentados en `agy acp --help`.
- La autenticación se hace una vez con una sesión interactiva de `agy` o con
  `agy acp --login`; después `agy acp` reutiliza las credenciales guardadas.
- El binario se instala en `~/.local/bin/agy` (Linux/macOS). Si el `PATH` no
  lo incluye en sesiones SSH no interactivas, hay que escribir la ruta
  absoluta en el comando personalizado.

Ambos adaptadores se lanzan con `exec` dentro de la carpeta del proyecto, de
modo que el proceso del agente sustituye al shell remoto y el canal SSH queda
dedicado al protocolo.

### 4.2. OpenCode en Termux por ACP/SSH (mismo teléfono o LAN)

**Requisito:** OpenCode ya debe estar instalado y funcionando en Termux. En el
TECNO BF7 se instaló con el binario ARM64 parcheado para glibc
(`~/.opencode/bin/opencode.real`, lanzador `$PREFIX/bin/opencode`). Comprueba
antes de configurar la app:

```bash
opencode --version
opencode doctor
```

Si `opencode --version` falla, instala o repara primero OpenCode; la app no
instala el agente ni transporta sus credenciales.

#### 1. Instalar y arrancar SSH en Termux

```bash
pkg update
pkg install openssh
passwd                      # define la contraseña del usuario de Termux
whoami                      # normalmente u0_aXXX; será el usuario SSH
sshd                        # escucha en el puerto 8022 por defecto
termux-wake-lock            # evita que Android suspenda Termux
```

Verifica desde otra sesión de Termux:

```bash
ssh -p 8022 "$(whoami)@127.0.0.1"
```

- **Mismo teléfono:** en el perfil ACP/SSH de la app usa host `127.0.0.1`,
  puerto `8022`, el usuario de `whoami` y la contraseña que definiste (o una
  clave). Desactiva la optimización de batería para Termux.
- **Otro dispositivo en la LAN:** usa la IP local del teléfono (por ejemplo
  `192.168.1.50`) y el puerto `8022`. No expongas ese puerto a Internet sin
  firewall, clave SSH y, preferiblemente, Tailscale/VPN.
- Si `sshd` se cierra al bloquear el teléfono, vuelve a abrirlo y ejecuta
  `termux-wake-lock`; Android puede matar procesos en segundo plano.

#### 2. Crear el perfil en C-PIC

En la app abre **AGENTE → ACP/SSH → Nuevo perfil** y completa:

| Campo | Valor |
|---|---|
| Host / IP | `127.0.0.1` (mismo teléfono) o IP LAN |
| Puerto | `8022` |
| Usuario | el que devuelve `whoami` en Termux |
| Autenticación | contraseña de Termux o clave privada importada |
| Carpeta remota | ruta absoluta del proyecto, por ejemplo `~/proyectos/mi_pic` |
| Agente CLI | **OpenCode** |
| Comando | `opencode acp` (o `$HOME/.opencode/bin/opencode acp` si el PATH falla) |

La app ejecutará `cd '<carpeta>' && exec opencode acp`. El comando debe hablar
ACP por `stdin`/`stdout`; no uses `opencode` sin `acp` ni añadas logs a
`stdout`. Para depurar sí puedes usar `opencode --print-logs acp`, que envía los
logs a `stderr`.

#### 3. Autenticación y primer turno

```bash
opencode auth login        # solo si OpenCode aún no tiene proveedor configurado
```

Conecta el perfil desde la app y acepta la huella SHA-256 la primera vez. Si el
agente responde `auth_required`, ejecuta el login anterior en Termux y reconecta.
El archivo `AGENTS.md` del proyecto remoto se genera o actualiza al conectar.

La **guía integrada en la app** (menú principal → **Agente remoto ACP/SSH**, o
el botón de configuración del panel AGENTE) incluye esta misma sección
**Android / Termux con OpenCode**, con el requisito de tener OpenCode
instalado, los comandos copiables de SSH y la tarjeta del perfil ACP/SSH.

### 4.3. Windows nativo: Win32-OpenSSH y sincronización

La app funciona con OpenSSH estándar en Linux/macOS. En Windows nativo,
Win32-OpenSSH 10.4p1 con `ForceCommand` presenta tres problemas que **no son
fallos de C-PIC**:

- Intercepta el subsistema SFTP y el canal recibe texto de shell en lugar de
  paquetes SFTP (`Received message is too long`).
- Reutiliza `SSH_ORIGINAL_COMMAND` del primer canal exec, por lo que el canal
  ACP vuelve a ejecutar el comando anterior y el agente no arranca.
- El mismo problema dejaba vacío el manifiesto remoto de `find`/`sha256sum`:
  la app conectaba, pero no sincronizaba los archivos en tiempo real.

**Solución en la app:** `SshTransport` detecta Win32-OpenSSH por el banner y,
solo en ese caso, abre una sesión SSH nueva por cada comando exec/shell
(preparación, sincronización, ACP y watcher). Linux/macOS/Termux conservan la
sesión única. `RemoteHostDiagnostics` clasifica SFTP interceptado, shell sin
comandos POSIX y salida ACP no JSON; la UI muestra un aviso con acceso a la guía
integrada (**Windows nativo**), que explica las dos configuraciones de host
(Git Bash + sftp-server de Git, o adaptador con `ForceCommand`) y cómo rellenar
el perfil por Wi-Fi o USB. La corrección es del transporte SSH, no del agente:
sirve para Claude Code, Codex, Gemini, Antigravity, OpenCode y comandos
personalizados, porque todos comparten la misma sesión y el mismo canal ACP
(`cd <proyecto> && exec <comando del agente>`).

No hace falta ser administrador para usar SSH como usuario estándar. El
administrador solo es necesario para instalar el servicio, abrir el firewall
(conexión por Wi-Fi) o configurar `DefaultShell` en `HKLM`. Por USB se evita el
firewall con `adb reverse tcp:2223 tcp:2223` y host `127.0.0.1`. La solución
completa del host está en `docs/FALLO_SSH_WINDOWS_ACP.md`.

---

## 5. Fases de la hoja de ruta

### F0 — Preparación del repositorio
- [x] Clonar `Danielk10/C-PIC`.
- [x] Crear la rama `feature/remote-agent-acp`.
- [x] Configurar `sparse-checkout` para no duplicar los `fake_root` de 848 MB.
- [x] Documentar el espacio libre y las dependencias nuevas.

### F1 — Transporte SSH y confianza
- [x] Conexión por contraseña y por clave privada.
- [x] Claves Ed25519 en Android 12 mediante BouncyCastle (`bcprov`) y las clases
      `bc` de JSch; RSA sigue disponible como alternativa.
- [x] Importación de clave PEM/OpenSSH al almacén cifrado.
- [x] Borrado de perfiles guardados, incluidos clave, contraseña, passphrase y
      token Git del `SecureStore`; si era el perfil conectado, se cierra la sesión.
- [x] Expansión de `~/` a `$HOME` sin romper el entrecomillado.
- [x] TOFU de huellas SHA-256 con diálogo de aprobación.
- [x] Rechazo de huellas cambiadas (posible MITM).
- [x] Comandos, SFTP, shell persistente y reenvío de puertos.
- [x] Timeouts de conexión y de canal; sin timeout de socket durante turnos largos.

### F2 — Cliente ACP
- [x] `initialize`, `session/new`, `session/prompt`, `session/cancel`.
- [x] Framing por líneas y JSON-RPC 2.0.
- [x] Permisos interactivos.
- [x] Traducción de `session/update` a la transcripción.
- [x] Pensamiento (`agent_thought_chunk`) en un bloque colapsable con la
      etiqueta estática «PENSANDO...»; los turnos anteriores dejan solo un
      resumen de una línea.
- [x] Pestañas TERMINAL/AGENTE en el panel inferior para cambiar entre el log de
      compilación y el chat mientras el agente trabaja; el estado «TRABAJANDO...»
      se muestra dentro del panel, sin punto en la pestaña.
- [x] `fs/read_text_file` y `fs/write_text_file` por SFTP.
- [x] Adaptadores Claude Code, Codex, Gemini, Antigravity y OpenCode.
- [x] Comando personalizado.
- [x] Reinicio automático del agente (máximo 3 intentos con retroceso).
- [x] Detección de `auth_required` (-32000) con pista de login por adaptador
      (`opencode auth login`, `agy acp --login`, etc.).
- [ ] Botón dedicado para reconectar el agente ACP sin cerrar SSH.
- [ ] Botón de login interactivo que abra el flujo del agente en una shell.
- [ ] Manejo de prompts con imágenes o recursos embebidos.

### F3 — Sincronización bidireccional
- [x] Manifiesto remoto con tamaño, mtime y SHA-256.
- [x] Descarga por SFTP con archivo temporal y verificación de hash.
- [x] Subida de archivos sucios con hash base.
- [x] Detección de conflictos en ambos sentidos.
- [x] Resolución “conservar remoto” / “conservar local”.
- [x] Watcher `inotifywait` con sondeo de respaldo.
- [x] Subida inicial completa del proyecto y siembra automática app → PC cuando la
      carpeta remota está vacía.
- [x] Envío automático del log de compilación/ensamblado (`cpic_build_output.txt`)
      a la carpeta de trabajo del agente.
- [x] Pausa de sincronización para operaciones exclusivas (clonado Git).
- [x] Bloqueo de rutas peligrosas y symlinks que escapan del espejo.

### F4 — Editor en vivo
- [x] Enlace del archivo activo por ruta relativa o nombre base.
- [x] Aplicación de hunks sin recargar todo el texto.
- [x] Supresión de ecos al aplicar cambios remotos.
- [x] Escritura al espejo y marcado de ediciones locales (`saveAndMarkLocalEdit`)
      para subir al PC.
- [x] Sincronización de pestañas nuevas y cambios PC → app en `MainActivity`.
- [x] Las pestañas nuevas se reconstruyen en el siguiente ciclo del hilo
      principal, sin recrear la actividad ni cerrar la app; el archivo activo se
      recarga solo si no está enlazado en vivo.
- [x] Reenlace al cambiar de pestaña o al volver a la actividad (`onResume`).
- [x] Indicador visual de “archivo remoto enlazado” en la barra del editor.

### F5 — Git embebido y cliente GitHub
- [x] JGit 6.10.0 + JSch; API REST de GitHub solo para autenticar, leer perfil y
      listar/crear repositorios.
- [x] Clone, status, add, commit, push, pull, branch, checkout y `setRemoteUrl`.
- [x] Ventana Git y GitHub (`GitHubClientActivity`) sin requerir SSH,
      con inicio de sesión por token o correo + token.
- [x] Menú **Git/GitHub** y ventana independiente; la configuración ACP/SSH ya
      no mezcla Git, GitHub ni chat.
- [x] URL de token con descripción **C PIC Compiler** y permisos `repo` + `user:email`.
- [x] `SecureStore` v2 con IV manual, AES-128 de respaldo y reintento tras
      invalidación; corrige “Could not encrypt the credentials”.
- [x] Detección de conflictos de merge y de checkout.
- [x] Token HTTPS cifrado en `SecureStore`.
- [x] SSH Git con la misma clave y política de huellas.
- [x] Confirmación antes de reemplazar el espejo al clonar.
- [x] **Nuevo repositorio** crea el repositorio, clona el espejo local, escribe
      el `.gitignore` independiente de C (SDCC) o ASM (GPUTILS) —o ninguno—,
      sube las fuentes del espacio activo y hace el commit y push iniciales.
      README y licencia (MIT, Apache 2.0, GPL 3.0) son opcionales e
      independientes entre sí. Se eliminó **Iniciar Git** por redundante;
      **Clonar** sigue disponible para repositorios existentes y reemplaza por
      completo las fuentes del editor.
- [x] El repositorio recién creado queda seleccionado en el spinner; **Push**
      avisa en el registro si todavía no hay commits. Los desplegables usan
      fondo oscuro y texto legible, y el botón de rama se llama **Cambiar rama**.
- [x] El espejo Git usa la arquitectura, el espacio C/ASM y el identificador
      estable del proyecto, de modo que renombrarlo no crea otra carpeta ni
      pierde el repositorio y dos espacios no comparten espejo.
- [x] Proyectos persistentes por arquitectura en
      `filesDir/workspace/<espacio>/`: en PIC, `pic14_c` y `pic14_asm` tienen
      listas, plantillas y proyectos activos independientes; lista, apertura,
      creación y borrado desde el botón **Gestión de proyectos**; proyecto base editable y
      borrable como cualquier otro; metadatos con nombre visible, modo y archivo
      activo; fuentes `.c`, `.h`, `.asm` e `.inc` separadas por lenguaje;
      migración única de los proyectos antiguos.
- [x] Plantillas con nombres técnicos en minúsculas y sin numeración:
      `asm_project` y `c_project`; al crear un proyecto se copia la plantilla y
      el archivo principal toma el nombre del proyecto.
- [x] Campo de nombre con el estilo original y botón **Gestión de proyectos** de
      altura compacta (24 dp) alineado con la caja de texto.
- [x] Selector de lenguaje con `app:selectionRequired="true"`: tocar dos veces
      ASM o C no deja el grupo sin selección y el espacio de trabajo no cambia.
- [x] Ventana Git/GitHub protegida como función Pro (pase de 15 min o compra),
      con comprobación defensiva al abrir la actividad y texto **Control de
      versiones Git/GitHub** en el diálogo Pro.
- [x] Instrucciones del agente al conectar ACP/SSH: `AGENTS.md` (Codex,
      OpenCode, Antigravity), `CLAUDE.md` (Claude Code) o `GEMINI.md` (Gemini
      CLI) con el proyecto activo, modo C/ASM, arquitectura, archivos, reglas de
      compilación/log y conservación de las notas del usuario.
- [x] Ventana de ramas con selector de ramas locales, campo de nombre y botón
      **Crear rama** al lado; la rama creada aparece seleccionada y el botón
      principal solo cambia de rama.
- [x] Commits con el nombre y correo de la cuenta como autor y committer, sin
      `root` como verificador.
- [x] Ventana Git/GitHub revisada: etiquetas claras, botones Material visibles
      y token/correo/usuario bloqueados al conectar. El token se muestra con
      asteriscos también tras cerrar sesión y solo se reemplaza al escribir uno
      nuevo. El cierre visible queda en el botón inferior, sin flecha redundante
      en la barra.
- [x] Al cerrar sesión de GitHub se conservan el correo, el usuario y el token
      cifrado; el token sigue visible enmascarado, los campos quedan editables y
      se puede reconectar sin volver a escribirlo. Los botones Git permanecen
      activos y avisan si falta la sesión.
- [x] Registro de GitHub con botón **Limpiar** y copia al portapapeles al
      mantener pulsado el texto.
- [x] Guía ACP/SSH con un solo cierre visible al final; se quitó el “Cerrar”
      duplicado de la cabecera superior.
- [x] Guía ACP/SSH con tarjetas por agente CLI (Claude Code CLI, Codex CLI,
      Gemini CLI, OpenCode y Antigravity CLI), comandos de instalación e inicio
      de sesión y sección de clave SSH para generar, copiar, probar e importar
      la clave privada en el móvil.
- [x] Ventana ACP/SSH sin ambigüedad: con contraseña solo aparece la casilla de
      contraseña; con clave privada solo aparecen la importación de la clave y
      la frase opcional, con una ayuda breve para cada modo.
- [x] El campo de comando del agente solo aparece al elegir **Personalizado**;
      con Claude, Codex, Gemini, Antigravity u OpenCode se muestra el comando
      que se ejecutará automáticamente.
- [x] Se quitó el botón Guardar: **Conectar** guarda el perfil y las
      credenciales cifradas automáticamente antes de abrir la sesión SSH.
- [x] Ejemplos cortos bajo host, usuario, carpeta remota y comando del agente;
      el selector vacío muestra “Sin perfiles” y el botón queda como
      “Nuevo perfil”, sin repetir “Nuevo”.
- [x] Botones de GitHub y ACP/SSH con relleno azul bien definido; las acciones
      destructivas (Desconectar, Cerrar sesión) usan relleno rojo.
- [x] El botón Desconectar de ACP/SSH solo aparece cuando la sesión SSH está
      conectada, igual que Cerrar sesión en GitHub.
- [x] Git local solo se ejecuta con la sesión de GitHub iniciada y el token
      guardado; sin credenciales la operación avisa y no se ejecuta.
- [ ] Resolución de conflictos Git en la UI (marcar resueltos y continuar).
- [ ] `fetch` y `pull` con estrategia configurable (merge/rebase).

### F6 — Endurecimiento y Play
- [x] Foreground Service `dataSync` con notificación y acciones.
- [x] Permisos `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` y
      `POST_NOTIFICATIONS`.
- [x] Secretos en Android Keystore.
- [x] Sin ejecución de binarios descargados en Android.
- [x] Pruebas JVM de manifiesto, rutas, exclusiones, symlinks, perfiles ACP y
      sincronización de proyecto (`ProjectBridge`).
- [x] Compilación Java contra `android.jar` + JGit/JSch reales.
- [x] `testDebugUnitTest`, `assembleDebug` y `assembleRelease` verdes en local
      (134 pruebas, 1 omitida sin `GITHUB_TOKEN`, 0 fallos).
- [x] Pruebas JVM del pase Pro y del sobre AES/GCM de `SecureStore`.
- [x] Pase Pro de 15 min con rewarded de AdMob y respaldo firmado local + Firestore (`pro_passes/{deviceId}`).
- [x] Pro de por vida con Play Billing (`remove_ads`), precio formateado y restauración.
- [x] Anuncios ocultos con pase/compra; el rewarded sigue disponible para extender el pase.
- [x] Conectar/Enviar requieren Pro; el botón Enviar permanece siempre visible con su icono y avisa si no hay conexión.
- [x] Botón Pro fijo en la barra superior (estilo PIC-k150) y contador en el
      menú superior derecho (`⭐ Pro 15 min`), sin segundos y sin puntos; el
      título de la app no cambia.
- [x] Corregido el cierre inesperado al vencer el pase Pro: el banner adaptable
      se recrea cuando cambia el ancho en lugar de llamar `setAdSize()` dos
      veces sobre el mismo `AdView`.
- [x] Al vencer el pase Pro se desconecta el agente remoto solo cuando termina la
      tarea en curso; la notificación muestra únicamente “Agente remoto”, sin el
      prefijo “C-PIC ·”.
- [x] Ventana Pro alineada con PIC-k150: primero el video del pase gratuito de
      15 min y después la compra Pro de por vida, ambos seguidos y sin texto
      intermedio. El texto de compra indica que quita los anuncios de por vida.
      No muestra contador interno y el botón Cancelar vuelve a ser de texto,
      como en PIC-k150.
- [x] Cadenas de recursos en inglés y español sincronizadas, incluidas las de
      proyectos y repositorios.
- [x] `assembleRelease` verde, incluido `lintVitalRelease`, y APK firmado con
      certificado de producción (`firma_c_pic_compiler.jks`) + `google-services.json` real.
- [x] Release 1.4.24 (versionCode 44) instalada y abierta en TECNO BF7 (Android 12,
      arm64-v8a); verificados barra Pro, contador en el menú superior derecho y
      botón Enviar.
- [x] Release 1.4.25 (versionCode 45) instalada y verificada en **dispositivo
      real** TECNO BF7 (Android 12, arm64-v8a): proyecto ASM por defecto
      `asm_project`, botón **Gestión de proyectos** a la altura de la caja,
      doble toque en ASM/C sin desmarcar, diálogo Pro con **Control de versiones
      Git/GitHub** y proyectos independientes por arquitectura y lenguaje.
- [ ] Validar en dispositivo el Keystore, el pase completo, el rewarded y la compra.
- [ ] Pipeline CI automatizado.
- [ ] Pruebas en dispositivo: API 24, 26, 34, 35 y 37.
- [ ] Prueba E2E contra un VPS real con cada adaptador.
- [ ] Revisión de tamaño de APK y reglas de ProGuard/R8.
- [ ] Internacionalización de los mensajes de estado dinámicos.
- [ ] Revisión de política de Play para `dataSync`, datos remotos y anuncios.

### F7 — Futuro
- [ ] Sesiones ACP persistentes y reanudables (`session/load`).
- [ ] Varias sesiones o agentes en paralelo.
- [ ] Git sobre el repositorio del host o espejo bidireccional real.
- [ ] Terminal ACP (`terminal/create`) si el agente lo requiere.
- [ ] Adjuntar imágenes y recursos a los prompts.
- [ ] Selector de modelo/agent/modo si el agente lo anuncia.
- [ ] Métricas de uso y coste cuando el agente las envíe.

---

## 6. Criterios de aceptación

### 6.1. Conexión
- Un perfil con clave y otro con contraseña conectan a un host limpio.
- La primera conexión muestra la huella y no conecta hasta aceptarla.
- Si la huella cambia, la conexión falla con un mensaje explícito.
- `~/proyectos/app` se expande correctamente y `pwd -P` devuelve una ruta absoluta.
- Desconectar cierra SSH, ACP, SFTP y el watcher sin dejar hilos vivos.

### 6.2. Agente
- `initialize` y `session/new` responden en menos de 30 s.
- Un prompt de texto produce al menos un `agent_message_chunk` y termina con
  `stopReason`.
- Una solicitud de permiso muestra las opciones y responde con el `optionId`
  correcto.
- Cancelar un turno deja el agente en estado reutilizable.
- OpenCode y Antigravity funcionan con su comando por defecto tras autenticar
  en el host.

### 6.3. Sincronización
- Un archivo creado por el agente aparece en el editor en menos de 5 s con
  `inotifywait`, o en el siguiente sondeo sin él.
- Un archivo editado en el teléfono se sube una sola vez y el remoto conserva
  el contenido.
- Si ambos lados cambian el mismo archivo, no se pierde ninguna versión y la UI
  pide decidir.
- Los archivos excluidos (`.git`, `build`, `*.o`) no se sincronizan.
- Una ruta `../../etc/passwd` o un symlink fuera del espejo se rechaza.

### 6.4. Git
- Clonar un repositorio HTTPS y uno SSH funciona en API 26+.
- `status` refleja añadidos, modificados, borrados y conflictos.
- `commit` + `push` publica el cambio en el remoto.
- `pull` con conflicto informa los archivos y no pierde cambios locales.
- En API 24–25 la UI explica que Git requiere Android 8+.

### 6.5. Play y privacidad
- La notificación del servicio es visible y persistente.
- El servicio se detiene al desconectar y no queda en segundo plano.
- No se ejecuta ningún binario descargado dentro de Android.
- Las credenciales no aparecen en logs, backups ni capturas de pantalla.
- El pase Pro se restaura desde `pro_passes/{deviceId}` y un respaldo firmado;
  no se comparte entre dispositivos.
- La compra de por vida usa `remove_ads`; el precio se muestra formateado por
  Play y hay un respaldo de `$5.00` para desarrollo.
- El anuncio recompensado solo se muestra con consentimiento UMP y sigue
  disponible con el pase activo para extenderlo.
- La política de privacidad y los términos de servicio de C-PIC se publican en
  `https://todoandroid.42web.io/politica-privacidad-c-pic-compiler.html` y
  `https://todoandroid.42web.io/terminos-servicio-c-pic-compiler.html`.

### 6.6. Proyectos y acceso Pro
- En PIC, las listas C y ASM son independientes: crear, renombrar o borrar en
  una no afecta a la otra.
- Tocar dos veces ASM o C mantiene el modo seleccionado.
- **Gestión de proyectos** conserva la altura compacta y el campo de nombre su
  estilo original.
- **Git/GitHub** solo se abre con pase activo o compra; la propia ventana vuelve
  a comprobar el acceso.
- El diálogo Pro lista **Control de versiones Git/GitHub**.

---

## 7. Verificación

### 7.1. Pruebas automáticas

```bash
cd ~/C-PIC
./setup-sdk.sh
GRADLE_USER_HOME=/tmp/.gradle ./gradlew :app:testDebugUnitTest
GRADLE_USER_HOME=/tmp/.gradle ./gradlew :app:assembleDebug
GRADLE_USER_HOME=/tmp/.gradle ./gradlew :app:assembleRelease
```

Cobertura actual:

- `RemoteManifestTest`: formato, parseo, índice, diff, orden y cambios de solo
  mtime (10 pruebas).
- `RemotePathsTest`: traversal, rutas absolutas, unidades Windows, NUL, longitud,
  saneado, `resolveWithin`, symlinks, exclusiones y rutas ACP dentro de la raíz
  (16 pruebas).
- `RemoteProfileTest`: comandos ACP oficiales por defecto, override personalizado
  y validación de perfil (3 pruebas).
- `RemoteAgentRuntimeSyncTest`: filtro de fuentes sincronizables, exclusión de
  `cpic_build_output.txt` y exportación/importación con `ProjectBridge` (2 pruebas).
- `SecureStoreTest`: sobre AES/GCM, IV manual de 12 bytes y rechazo de
  ciphertext manipulado (3 pruebas).
- `ProPassManagerTest`: duración de 15 min, vencimiento y redondeo de minutos
  (4 pruebas).
- `ProjectStoreTest`: espacios C/ASM independientes, creación, renombrado,
  borrado, migración y persistencia (9 pruebas).
- `AgentInstructionsTest`: archivo correcto por agente, contenido C/ASM y fusión
  que conserva las notas del usuario (6 pruebas).
- `EditorAndUiLogicTest`: gating Pro de GitHub, `selectionRequired` del selector
  de lenguaje y paridad de cadenas (25 pruebas).
- `GitHubApiLiveTest`: usuario y repositorios reales con `GITHUB_TOKEN`; se
  omite si la variable no está definida (1 prueba).
- **41 pruebas del módulo remoto** (1 omitida sin token), **4 del pase Pro** y
  **134 pruebas de la app** en total; 0 fallos y 1 omitida.
- `./gradlew :app:testDebugUnitTest :app:assembleDebug` termina en verde y
  genera `app-debug.apk` (94 MB) con las dos ABIs y la capa nativa C++.
- `./gradlew :app:assembleRelease` terminó en verde con los cambios actuales,
  incluido `lintVitalRelease`; el APK release firmado con
  `firma_c_pic_compiler.jks` (verificado con `apksigner`) ronda los 77 MB.
- Verificado en el APK que D8 reescribió `SftpATTRS` de JSch a `j$/time`, por lo
  que SFTP no falla en API 24–25.

### 7.2. Prueba manual E2E

1. En el host: crear `~/proyectos/app`, autenticar el agente e instalar
   `inotifywait` (opcional).
2. En la app: crear un proyecto ASM y otro C, comprobar que las listas, las
   plantillas y los proyectos activos son independientes y que tocar dos veces
   ASM/C no desmarca el modo.
3. Abrir **Pro** en la barra superior, ver el rewarded para activar el pase de
   15 min (o comprar Pro de por vida) y comprobar que desaparecen los anuncios,
   que se habilitan Conectar/Enviar y que **Git/GitHub** solo abre con Pro; la
   lista debe mostrar **Control de versiones Git/GitHub**.
4. Crear perfil, importar clave y aceptar la huella.
5. Conectar y comprobar la transcripción “Sesión ACP lista”, que se sincroniza
   el proyecto activo y que aparece `AGENTS.md`, `CLAUDE.md` o `GEMINI.md`
   según el agente.
6. Pedir al agente: “crea `hola.c` con un blink para PIC16F628A”.
7. Comprobar que el archivo aparece en el editor y que el contenido coincide.
8. Editar una línea en el teléfono y esperar la subida.
9. Provocar un conflicto editando el mismo archivo en ambos lados.
10. En **Git/GitHub**, crear un repositorio y verificar que toma el nombre del
    proyecto activo, sube solo las fuentes del espacio C/ASM actual y hace el
    commit y push iniciales; después probar commit, push, pull y ramas.
11. Desconectar y verificar que no quedan procesos SSH ni notificaciones; el
    contador del pase debe seguir mostrando solo minutos y el rewarded debe
    seguir disponible para extenderlo.

---

## 8. Seguridad y cumplimiento

### 8.1. Modelo de amenazas

| Amenaza | Mitigación |
|---|---|
| Robo del teléfono | Secretos cifrados con Keystore; no se exportan en backups. |
| MITM en SSH | Huella TOFU + rechazo de cambios. |
| Inyección de comandos | `SshTransport.quote()` en todos los valores interpolados. |
| Escape del espejo | `RemotePaths.resolveWithin`, canonicalización y rechazo de symlinks. |
| Rutas ACP maliciosas | `fs/*` limitado a la raíz del proyecto remoto. |
| Agente comprometido | El agente ya tiene shell en el host; la app no eleva privilegios. |
| Servicio abusivo | Foreground Service visible y detención explícita. |

### 8.2. Google Play

- **Foreground Service:** tipo `dataSync`, canal de notificación `remote_agent`,
  notificación con acciones. Android 15+ limita `dataSync` a 6 horas por 24 h;
  la app debe reconectar o detener el servicio al agotarse.
- **Permisos:** `INTERNET`, `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`. No se piden permisos de
  almacenamiento externo para el espejo (vive en `filesDir`).
- **Código:** JGit, JSch y SLF4J van empaquetados en el APK; no hay descarga ni
  ejecución de código ejecutable.
- **Datos:** el usuario configura el host y el agente; la app no envía datos a
  servidores propios. El token de Git se guarda cifrado y solo se usa para el
  remoto configurado.
- **Pro:** `remove_ads` es una compra única; el pase de 15 min se obtiene con un
  anuncio recompensado. El acceso Pro no solicita permisos adicionales.
- **Anuncios:** se respeta el consentimiento UMP. Con Pro se ocultan banner,
  nativo e intersticial; el rewarded sigue disponible para extender el pase.
- **Firestore:** `pro_passes/{deviceId}` solo guarda `deviceId`, `expireTime`,
  `active`, `app` y `updatedAt`. Las reglas permiten `get` y `create/update` del
  propio documento y bloquean `list`/`delete`.

---

## 9. Riesgos y limitaciones

| Riesgo | Impacto | Plan |
|---|---|---|
| Win32-OpenSSH con `ForceCommand` | SFTP interceptado, comando del primer canal reutilizado y manifiesto de sync vacío; el agente no inicia o no sincroniza | Detección por banner y una sesión SSH por comando en Windows; guía y adaptador en `docs/FALLO_SSH_WINDOWS_ACP.md`; alternativa Linux/WSL2. |
| JGit requiere API 26+ | Git no disponible en Android 7 | UI deshabilitada con aviso; resto de la función sigue. |
| Tamaño de JGit | APK más grande (~3.5 MB + dependencias) | Medir en F6; R8 y exclusión de metadatos. |
| Desugaring de `java.time` | Añade ~1–2 MB de DEX | Necesario para JSch en API 24-25; R8 reduce en release. |
| Git local vs `.git` remoto | Push no actualiza el host | Documentado; fase F7 para operar en el host. |
| `dataSync` 6 h en Android 15+ | Sesiones muy largas se cortan | Detener/reconectar; aviso al usuario. |
| `inotifywait` ausente | Latencia de hasta 2 s | Sondeo configurable (`pollIntervalMs`). |
| Diferencias entre agentes ACP | Mensajes o permisos no estándar | Adaptadores probados y comando personalizado. |
| Autenticación de agentes | OpenCode/Antigravity necesitan login previo | Documentar `opencode auth login` y `agy acp --login`. |
| Mensajes dinámicos de estado | Algunos siguen en español | Internacionalizarlos en F6; las cadenas de recursos ya están en inglés/español. |
| Sin dispositivo/emulador | Keystore, pase, rewarded y compra no validados en hardware | Probar en dispositivo o emulador con KVM. |
| Firestore sin facturación | La base `(default)` no se puede crear; se usa la base nombrada `default` | Mantener `firebase.json`/reglas y probar la restauración del pase. |
| Precio de Play pendiente | El diálogo usa `$5.00` como respaldo; Play devolvió USD 2,99 en la prueba | Configurar el precio de `remove_ads` en Play Console. |
| Rewarded sin inventario | El pase no se puede activar en ese momento | Mensaje claro y reintento; la compra de por vida sigue disponible. |

---

## 10. Archivos clave

```text
app/src/main/java/com/diamon/ptc/remote/
├── AcpClient.java
├── AgentInstructions.java
├── EditorBridge.java
├── GitEngine.java
├── GitHubAccountStore.java
├── GitHubApiClient.java
├── GitHubClientActivity.java
├── GitStatus.java
├── HostKeyRepositoryAdapter.java
├── HostKeyStore.java
├── JGitEngine.java
├── NativeAgentBridge.java
├── RemoteAgentActivity.java
├── RemoteAgentController.java
├── RemoteAgentRuntime.java
├── RemoteAgentService.java
├── RemoteGuideDialog.java
├── RemoteManifest.java
├── RemotePaths.java
├── RemoteProfile.java
├── RemoteProfileStore.java
├── RemoteSyncEngine.java
├── RemoteWorkspace.java
├── SecureStore.java
└── SshTransport.java

app/src/main/java/com/diamon/ptc/
├── BillingManager.java
├── ProjectStore.java
├── ads/
│   └── RewardedAdManager.java
└── pro/
    ├── ProAccessDialog.java
    └── ProPassManager.java

app/src/main/cpp/agent/
├── agent_jni.cpp
├── jni_util.cpp
├── manifest.cpp
├── path_guard.cpp
├── sha256.cpp
└── text_patch.cpp

app/src/test/java/com/diamon/ptc/remote/
├── AgentInstructionsTest.java
├── GitHubApiLiveTest.java
├── RemoteAgentRuntimeSyncTest.java
├── RemoteManifestTest.java
├── RemotePathsTest.java
├── RemoteProfileTest.java
└── SecureStoreTest.java

app/src/test/java/com/diamon/ptc/
└── ProjectStoreTest.java

app/src/test/java/com/diamon/ptc/pro/
└── ProPassManagerTest.java

firebase.json
.firebaserc
firestore.rules
```

---

## 11. Próximos pasos inmediatos

1. Validar en el dispositivo real el Keystore del token de GitHub y del perfil
   SSH, el pase con rewarded, la compra de por vida y la restauración; repetir
   en API 24, 26, 34, 35 y 37.
2. Configurar el precio de `remove_ads` en Play Console y probar compra y
   restauración; el diálogo usa `$5.00` como respaldo.
3. Probar el flujo E2E con un VPS y los cinco adaptadores ACP, incluida la
   generación de `AGENTS.md`, `CLAUDE.md` y `GEMINI.md` y el envío del log.
4. Revalidar `assembleRelease`, `lintVitalRelease`, R8 y el tamaño del APK tras
   Firestore/Pro.
5. Añadir resolución de conflictos Git en la UI.
6. Configurar CI para `testDebugUnitTest`, `assembleDebug` y `assembleRelease`.
7. Internacionalizar los estados dinámicos que aún están en español.
8. Evaluar Git sobre el host para alinear el `.git` remoto.
