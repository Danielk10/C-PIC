# Hoja de ruta — Agente remoto ACP (SSH + sincronización + Git)

**Proyecto:** C-PIC Compiler
**Rama:** `feature/remote-agent-acp`
**Versión objetivo:** 1.4.24 (versionCode 44)
**Fecha:** diciembre de 2026
**Estado:** implementación base completada; validación en dispositivo pendiente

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

### 2.1. Flujo de una sesión

```text
┌──────────────────────────── Android ────────────────────────────┐
│  MainActivity (panel AGENTE)                                    │
│    ├─ chat / instrucciones     RemoteAgentRuntime               │
│    ├─ editor en vivo           EditorBridge ← MainActivity      │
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
| `SecureStore` | Cifrado AES-256/GCM con clave del Android Keystore (`cpic_remote_secrets`). |
| `HostKeyStore` | Huellas SHA-256 conocidas por host:puerto (`cpic_remote_hostkeys`). |
| `HostKeyRepositoryAdapter` | Política TOFU para JSch; rechaza claves cambiadas. |
| `SshTransport` | Conexión, comandos, SFTP, shell persistente, túneles y lectura/escritura de texto. |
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
| `RemoteAgentActivity` | Ventana de configuración: perfiles, credenciales cifradas, estado y conexión SSH/ACP. El chat vive en la pestaña AGENTE de `MainActivity`. |
| `GitHubAccountStore` | Sesión del cliente GitHub independiente (`cpic_github_account` + token cifrado `github-standalone-token` en `SecureStore`). |
| `GitHubApiClient` | Cliente REST ligero (`api.github.com`) para verificar token, obtener usuario/correo, listar y crear repositorios. |
| `GitHubClientActivity` | Pantalla GitHub/Git independiente de SSH para operar sobre el proyecto local de C-PIC. |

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
- Los archivos `.c`, `.h`, `.asm` y `.inc` descargados desde el PC actualizan
  las pestañas y el editor de `MainActivity` (incluso al volver desde la pantalla
  del agente).

### 3.5. Git embebido y cliente GitHub independiente

- **JGit 6.10.0** con `SshSessionFactory` propio sobre JSch.
- Operaciones: `clone`, `status`, `stageAll`, `commit`, `push`, `pull`,
  `branches`, `currentBranch`, `checkout`, `setRemoteUrl`, `recentCommits`.
- **Cliente GitHub independiente (`GitHubClientActivity`):** accesible desde el
  menú principal (**Git/GitHub**) sin requerir conexión SSH. Permite iniciar
  sesión con token personal (PAT) o correo + token, consultar/crear repositorios
  con `GitHubApiClient` y operar `init`, `clone`, `commit`, `push`, `pull` y
  cambio de ramas directamente sobre el proyecto de C-PIC en
  `filesDir/github-projects/<proyecto>/`.
- El token de GitHub se usa solo para autenticación API/HTTPS y se guarda cifrado.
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
| **Claude Code ACP** | `claude-agent-acp` | `npm install -g @agentclientprotocol/claude-agent-acp`; iniciar sesión con `claude` si hace falta. |
| **Codex ACP** | `codex-acp` | `npm install -g @agentclientprotocol/codex-acp`; autenticar Codex en el host. |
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

---

## 5. Fases de la hoja de ruta

### F0 — Preparación del repositorio
- [x] Clonar `Danielk10/C-PIC`.
- [x] Crear la rama `feature/remote-agent-acp`.
- [x] Configurar `sparse-checkout` para no duplicar los `fake_root` de 848 MB.
- [x] Documentar el espacio libre y las dependencias nuevas.

### F1 — Transporte SSH y confianza
- [x] Conexión por contraseña y por clave privada.
- [x] Importación de clave PEM/OpenSSH al almacén cifrado.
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
- [x] `fs/read_text_file` y `fs/write_text_file` por SFTP.
- [x] Adaptadores Claude Code, Codex, Gemini, Antigravity y OpenCode.
- [x] Comando personalizado.
- [x] Reinicio automático del agente (máximo 3 intentos con retroceso).
- [x] Detección de `auth_required` (-32000) con pista de login por adaptador
      (`opencode auth login`, `agy acp --login`, etc.).
- [x] Botón dedicado para conectar/reiniciar el agente ACP sin cerrar SSH.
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
- [x] Reenlace al cambiar de pestaña o al volver a la actividad (`onResume`).
- [ ] Indicador visual de “archivo remoto enlazado” en la barra del editor.

### F5 — Git embebido y cliente GitHub
- [x] JGit 6.10.0 + JSch; API REST de GitHub solo para autenticar, leer perfil y
      listar/crear repositorios.
- [x] Clone, status, add, commit, push, pull, branch, checkout y `setRemoteUrl`.
- [x] Cliente GitHub independiente (`GitHubClientActivity`) sin requerir SSH,
      con inicio de sesión por token o correo + token.
- [x] Detección de conflictos de merge y de checkout.
- [x] Token HTTPS cifrado en `SecureStore`.
- [x] SSH Git con la misma clave y política de huellas.
- [x] Confirmación antes de reemplazar el espejo al clonar.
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
- [x] `testDebugUnitTest` y `assembleDebug` verdes en local.
- [x] `assembleRelease` verde, incluido `lintVitalRelease`, y APK firmado con
      certificado de producción (`firma_c_pic_compiler.jks`) + `google-services.json` real.
- [ ] Pipeline CI automatizado.
- [ ] Pruebas en dispositivo: API 24, 26, 34, 35 y 37.
- [ ] Prueba E2E contra un VPS real con cada adaptador.
- [ ] Revisión de tamaño de APK y reglas de ProGuard/R8.
- [ ] Internacionalización de los mensajes de estado dinámicos.
- [ ] Revisión de política de Play para `dataSync` y datos remotos.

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
- **31 pruebas del módulo remoto** y **107 pruebas de la app**, todas en verde.
- `./gradlew :app:testDebugUnitTest :app:assembleDebug` termina en verde y
  genera `app-debug.apk` con las dos ABIs y la capa nativa C++.
- `./gradlew :app:assembleRelease` termina en verde, incluido
  `lintVitalRelease`; el APK release firmado con `firma_c_pic_compiler.jks`
  (verificado con `apksigner`) ronda los 75 MB (assets del compilador incluidos).
- Verificado en el APK que D8 reescribió `SftpATTRS` de JSch a `j$/time`, por lo
  que SFTP no falla en API 24–25.

### 7.2. Prueba manual E2E

1. En el host: crear `~/proyectos/app`, autenticar el agente e instalar
   `inotifywait` (opcional).
2. En la app: crear perfil, importar clave, aceptar la huella.
3. Conectar y comprobar la transcripción “Sesión ACP lista”.
4. Pedir al agente: “crea `hola.c` con un blink para PIC16F628A”.
5. Comprobar que el archivo aparece en el editor y que el contenido coincide.
6. Editar una línea en el teléfono y esperar la subida.
7. Provocar un conflicto editando el mismo archivo en ambos lados.
8. Clonar un repositorio de prueba, hacer commit y push.
9. Desconectar y verificar que no quedan procesos SSH ni notificaciones.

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

---

## 9. Riesgos y limitaciones

| Riesgo | Impacto | Plan |
|---|---|---|
| JGit requiere API 26+ | Git no disponible en Android 7 | UI deshabilitada con aviso; resto de la función sigue. |
| Tamaño de JGit | APK más grande (~3.5 MB + dependencias) | Medir en F6; R8 y exclusión de metadatos. |
| Desugaring de `java.time` | Añade ~1–2 MB de DEX | Necesario para JSch en API 24-25; R8 reduce en release. |
| Git local vs `.git` remoto | Push no actualiza el host | Documentado; fase F7 para operar en el host. |
| `dataSync` 6 h en Android 15+ | Sesiones muy largas se cortan | Detener/reconectar; aviso al usuario. |
| `inotifywait` ausente | Latencia de hasta 2 s | Sondeo configurable (`pollIntervalMs`). |
| Diferencias entre agentes ACP | Mensajes o permisos no estándar | Adaptadores probados y comando personalizado. |
| Autenticación de agentes | OpenCode/Antigravity necesitan login previo | Documentar `opencode auth login` y `agy acp --login`. |
| Mensajes de estado en español | Inconsistencia con `values/` en inglés | Fase F6 de i18n. |

---

## 10. Archivos clave

```text
app/src/main/java/com/diamon/ptc/remote/
├── AcpClient.java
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
├── RemoteManifest.java
├── RemotePaths.java
├── RemoteProfile.java
├── RemoteProfileStore.java
├── RemoteSyncEngine.java
├── RemoteWorkspace.java
├── SecureStore.java
└── SshTransport.java

app/src/main/cpp/agent/
├── agent_jni.cpp
├── jni_util.cpp
├── manifest.cpp
├── path_guard.cpp
├── sha256.cpp
└── text_patch.cpp

app/src/test/java/com/diamon/ptc/remote/
├── RemoteAgentRuntimeSyncTest.java
├── RemoteManifestTest.java
├── RemotePathsTest.java
└── RemoteProfileTest.java
```

---

## 11. Próximos pasos inmediatos

1. Probar en un dispositivo real (API 24, 26, 34, 35 y 37) con un VPS y los
   cinco adaptadores.
2. Medir el impacto real de JGit/JSch en el tamaño del APK y evaluar R8
   (`minifyEnabled true`) para release.
3. Internacionalizar los estados dinámicos que aún están en español.
4. Añadir resolución de conflictos Git en la UI.
5. Evaluar Git sobre el host para alinear el `.git` remoto.
6. Configurar CI para `testDebugUnitTest`, `assembleDebug` y `assembleRelease`.
