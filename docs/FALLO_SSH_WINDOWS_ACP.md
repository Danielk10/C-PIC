# Fallo de SSH/ACP y sincronización sobre Win32-OpenSSH en Windows

**Proyecto:** C-PIC Compiler
**Fecha:** 10 de diciembre de 2026
**Estado:** fallo identificado y corregido en la app; el host Windows necesita
una configuración única (Git Bash + sftp-server de Git o adaptador)
**Ámbito:** host Windows con Win32-OpenSSH; Linux, macOS y Termux no se ven
afectados

---

## 1. Síntomas

Con un servidor Win32-OpenSSH en Windows y un `ForceCommand` configurado:

1. **SFTP fallaba** al abrir el canal después de un `exec`:

   ```text
   Fallo en la operación SFTP: 4: Received message is too long: 795029328
   ```

   El número era la ruta POSIX del proyecto (`/c/Users/...`) interpretada como
   longitud de un paquete SFTP.

2. Tras corregir SFTP, **el agente no quedaba listo**. El canal ACP recibía
   texto plano (la salida del comando anterior, por ejemplo
   `/c/Users/<usuario>/proyectos/c_project`) en lugar de JSON-RPC, o el
   `initialize` nunca llegaba a `opencode acp`.

3. **La sincronización no funcionaba en tiempo real**. La app conectaba y el
   agente arrancaba, pero los archivos creados o modificados en el PC no
   aparecían en Android y los cambios hechos en Android no llegaban al PC.
   En Linux el mismo perfil sincronizaba correctamente.

---

## 2. Causa raíz

No es un fallo de C-PIC. Es comportamiento de **Win32-OpenSSH 10.4p1** cuando se
combina `ForceCommand` con canales exec/SFTP:

- `ForceCommand` **intercepta también el subsistema SFTP**. En lugar de lanzar
  `sftp-server`, ejecuta el comando forzado; el canal recibe la salida del shell
  y el cliente interpreta esos bytes como protocolo SFTP.
- `SSH_ORIGINAL_COMMAND` **se reutiliza del primer canal exec** en los canales
  posteriores de la misma sesión. El segundo `exec` vuelve a ejecutar el comando
  del primero. Por eso el canal del agente recibía la salida de `pwd` y no
  arrancaba `opencode acp`.

En un OpenSSH estándar de Linux/macOS cada canal exec es independiente y el
subsistema SFTP no pasa por `ForceCommand`. La app asume ese comportamiento
estándar, que es el correcto.

### 2.1. Por qué fallaba la sincronización

El motor de sincronización (`RemoteSyncEngine`) obtiene el manifiesto remoto con
un comando `exec` que ejecuta `find` y `sha256sum` dentro de la carpeta del
proyecto. En Win32-OpenSSH ese segundo `exec` **no ejecutaba el comando nuevo**:
el servidor repetía el primero (`mkdir ... && pwd -P`). El resultado se
interpretaba como un manifiesto vacío o inválido:

- La app creía que el host no tenía archivos y no descargaba los cambios del PC.
- Los cambios locales se comparaban contra un manifiesto vacío y tampoco se
  subían de forma fiable.
- El watcher remoto (`inotifywait`) y el sondeo de Windows sufrían el mismo
  problema porque también abren canales exec.

En Linux/macOS cada canal recibe su propio `SSH_ORIGINAL_COMMAND` y el
manifiesto es correcto; por eso allí la sincronización sí funcionaba.

---

## 3. Solución aplicada en la app

La app detecta Win32-OpenSSH por el banner SSH
(`SSH-2.0-OpenSSH_for_Windows_...`) y, **solo en ese caso**, abre una sesión SSH
nueva para cada comando `exec`/shell:

| Operación | Linux/macOS/Termux | Windows (Win32-OpenSSH) |
|---|---|---|
| Preparar carpeta remota | Sesión principal | Sesión propia |
| Comandos de sincronización (`find`, `sha256sum`, `cat`, `rm`) | Sesión principal | Sesión propia por comando |
| Canal ACP (`opencode acp`, etc.) | Sesión principal | Sesión propia con su ciclo de vida |
| Watcher / sondeo | Sesión principal | Sesión propia por consulta |

Así el servidor recibe el `SSH_ORIGINAL_COMMAND` correcto en cada canal y el
manifiesto remoto vuelve a reflejar la carpeta real. Linux, macOS y Termux
conservan la sesión única y no cambian su comportamiento.

Además:

- `RemoteHostDiagnostics` clasifica SFTP interceptado, shell Windows sin
  comandos POSIX y salida ACP que no es JSON-RPC.
- Si el host es Windows y aparece uno de esos síntomas, la app muestra un aviso
  con el botón **Ver guía**, que abre la sección **Windows nativo** de la guía
  ACP/SSH integrada.
- Los errores de SFTP y de preparación de la carpeta remota incluyen una pista
  accionable hacia esa misma guía.

### 3.1. Qué debe hacer el usuario en Windows (una sola vez)

La app no puede editar `sshd_config` ni el registro porque requiere
administrador. Hay dos opciones de host:

#### Opción 1 (recomendada): Git for Windows sin `ForceCommand`

1. Instalar **OpenSSH Server** y **Git for Windows**.
2. En PowerShell como administrador, editar
   `C:\ProgramData\ssh\sshd_config` y sustituir la línea `Subsystem sftp` por
   el `sftp-server.exe` de Git:
   ```text
   Subsystem sftp "C:\Program Files\Git\usr\lib\ssh\sftp-server.exe"
   ```
3. Definir Git Bash como shell por defecto:
   ```powershell
   New-ItemProperty -Path "HKLM:\SOFTWARE\OpenSSH" -Name DefaultShell `
     -Value "C:\Program Files\Git\bin\bash.exe" -PropertyType String -Force
   ```
4. Reiniciar el servicio y reconectar el perfil:
   ```powershell
   Restart-Service sshd
   ```

Con esta opción la app usa rutas POSIX (`/c/Users/...`) y los mismos comandos
que en Linux.

#### Opción 2: mantener `ForceCommand` con el adaptador

Si `ForceCommand` es obligatorio, debe apuntar a un wrapper que detecte el tipo
de canal por los primeros bytes de `stdin`, no por el orden ni por
`SSH_ORIGINAL_COMMAND`:

- Paquete `SFTP INIT` (`00 00 00 05 01 ...`) → lanzar
  `sftp-server.exe` de Git.
- Primer carácter no blanco `{` → lanzar el agente ACP seleccionado:
  `cd <cwd> && exec <comando-ACP>`. El comando depende del agente elegido en
  el perfil: `claude-agent-acp`, `codex-acp`, `gemini --acp`, `agy acp`,
  `opencode acp` o un comando personalizado.
- Cualquier otro contenido → ejecutar el comando POSIX con Git Bash.

El `cwd` se extrae del fragmento `cd ...` de `SSH_ORIGINAL_COMMAND`; si no
existe, se usa `~/proyectos/c_project`. Fragmento relevante de `sshd_config`:

```text
ForceCommand C:\Users\<usuario>\bin\ssh-exec.cmd
Subsystem sftp "C:\Program Files\Git\usr\lib\ssh\sftp-server.exe"
```

El wrapper debe reenviar `stdin`/`stdout`/`stderr` sin mezclar texto: el canal
ACP tiene que transportar **solo JSON-RPC**. `opencode acp` es solo un ejemplo:
la misma configuración sirve para **todos los agentes ACP que soporta la app**
(Claude Code, Codex, Gemini, Antigravity, OpenCode y comando personalizado),
porque la corrección está en el transporte SSH y no en el agente.

### 3.2. Cómo conectarse desde la app

1. En el PC, obtener usuario e IP:
   ```powershell
   whoami
   ipconfig
   ```
2. En la app, crear un perfil ACP/SSH:
   - **Host:** IP LAN del PC (Wi-Fi) o `127.0.0.1` (USB).
   - **Puerto:** `22`, o `2223` si se usa `adb reverse`.
   - **Usuario:** el usuario de Windows.
   - **Carpeta remota:** por ejemplo `~/proyectos/mi_pic`.
   - **Agente:** Claude Code, Codex, Gemini, Antigravity, OpenCode o comando
     personalizado. La app usa el comando ACP correspondiente.
   - **Autenticación:** contraseña o clave privada importada.
3. Pulsar **Conectar** y aceptar la huella SHA-256 la primera vez.

Con clave pública, el archivo es
`C:\Users\<usuario>\.ssh\authorized_keys` para una cuenta estándar o
`C:\ProgramData\ssh\administrators_authorized_keys` para una cuenta de
administrador. **El usuario SSH no necesita ser administrador**; el
administrador solo hace falta para configurar el servicio.

- **USB:** `adb reverse tcp:2223 tcp:2223`, host `127.0.0.1`, puerto `2223`.
  No requiere administrador ni abrir el firewall.
- **Wi-Fi:** IP LAN y regla de entrada para OpenSSH Server (requiere
  administrador). Fuera de casa, Tailscale/ZeroTier o un VPS.

---

## 4. Sincronización en Windows

Windows no tiene `inotifywait`. La app usa el **sondeo** cada 2 s
(`pollIntervalMs` del perfil), mientras que Linux y macOS usan el watcher. Con
las sesiones aisladas, el comando `find`/`sha256sum` recibe su propio
`SSH_ORIGINAL_COMMAND` y el manifiesto remoto deja de estar vacío. Los cambios
del agente se descargan en el siguiente sondeo y los locales se suben igual que
en Linux.

---

## 5. Implicaciones para el desarrollo de C-PIC

- La app mantiene el flujo estándar en Linux/macOS/Termux: una sola sesión SSH.
- En Windows detecta el banner y aísla cada comando en su propia sesión. Esta
  corrección es del transporte SSH y se aplica a **todos los agentes** (Claude
  Code, Codex, Gemini, Antigravity, OpenCode y comando personalizado); el
  agente solo cambia el comando ACP que se ejecuta en el host.
- **No confiar en que `SSH_ORIGINAL_COMMAND` sea único por canal** en
  Win32-OpenSSH: puede conservar el valor del primer exec.
- Abrir SFTP antes o después del exec no evita el problema; la detección fiable
  es por protocolo (primeros bytes), no por orden de canales.
- Mantener los comandos del agente en formato POSIX de una sola línea:
  `cd <ruta> && exec <agente>`. Evitar depender de variables de entorno
  específicas del canal.
- El canal ACP no debe recibir banners, MOTD ni la salida de otro comando.
- En Windows nativo se recomienda Git for Windows para aportar `bash`,
  `sftp-server` y las rutas POSIX (`/c/...`).

---

## 6. Diagnóstico rápido

| Comprobación | Cómo |
|---|---|
| SFTP interceptado | El canal devuelve texto de shell en vez de paquetes SFTP |
| Comando reutilizado | Un segundo `exec` devuelve la salida del primero |
| Sincronización vacía | El manifiesto remoto no lista archivos aunque existan en el PC |
| sshd escuchando | `Get-NetTCPConnection -LocalPort 2223 -State Listen` |
| Reenvío USB | `adb reverse --list` debe mostrar `tcp:2223 tcp:2223` |
| Logs del host | `%USERPROFILE%\.cpic-host\ssh-exec.log`, `acp.log`, `sshd.log` |

Secuencia de prueba que reproduce el flujo real de la app:

1. `exec`: crear el proyecto remoto y obtener el `cwd`.
2. Abrir SFTP y hacer `pwd` o subir/descargar un archivo.
3. Abrir el canal ACP, enviar `initialize` y comprobar que la respuesta es JSON
   con `agentInfo.name = OpenCode`.
4. Crear un archivo en el PC y comprobar que aparece en Android tras el
   siguiente sondeo; editarlo en Android y comprobar que llega al PC.

---

## 7. Entorno verificado

- Windows con Win32-OpenSSH 10.4p1.
- Git for Windows (`bash.exe` y `sftp-server.exe`).
- Node.js 26 y OpenCode 2.2.5 (`opencode acp`).
- Cliente JSch 0.2.25, el mismo que usa C-PIC.
- Resultado: SFTP con subida/descarga correcta, `initialize` ACP válido y
  sincronización por sondeo con manifiesto remoto correcto.

---

## 8. Aclaraciones: usuario, USB/WiFi y administrador

| Duda | Respuesta |
|---|---|
| ¿Es por usar una cuenta estándar? | **No.** El fallo ocurre igual con administrador. Ejecutar `sshd` como usuario estándar es lo recomendable y no impide que la app funcione. |
| ¿Es por conectar por USB? | **No.** USB solo evita el firewall de Windows. Por WiFi el fallo de SFTP/ACP sería exactamente el mismo. |
| ¿Lo arregla ser administrador? | **No por sí solo.** Permite instalar OpenSSH como servicio, abrir el firewall y configurar `DefaultShell` en `HKLM`; con eso puede evitarse el wrapper, pero no cambia el comportamiento de la app. |
| ¿Es un fallo de C-PIC? | **No.** La app sigue el contrato estándar de OpenSSH, que Linux/macOS cumplen. Win32-OpenSSH no lo cumple en estos dos puntos; la app ya lo detecta y lo compensa. |

- **USB:** `adb reverse tcp:2223 tcp:2223` y host `127.0.0.1`. No requiere admin ni abrir puertos.
- **WiFi:** IP LAN del PC y regla de firewall de entrada (requiere admin). El protocolo SSH/ACP no cambia.

---

## 9. Checklist de regresión

- [x] La app mantiene el flujo estándar en Linux/macOS/Termux: una sola sesión.
- [x] En Windows detecta el banner y abre una sesión por comando exec/shell.
- [x] La sincronización remota vuelve a recibir el manifiesto de `find`/`sha256sum`.
- [x] La guía integrada explica las dos opciones de host y cómo conectarse.
- [x] El aviso de Windows abre la guía con un botón accionable.
- [x] La guía documenta USB con `adb reverse` como alternativa sin firewall.
- [x] Pruebas JVM de detección (`RemoteHostDiagnosticsTest`).
- [ ] Prueba E2E automatizada con un host Windows real en CI.
