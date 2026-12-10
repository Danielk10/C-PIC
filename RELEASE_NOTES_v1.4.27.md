# C PIC Compiler v1.4.27 (versionCode 47) — Windows nativo: SSH/ACP y sincronización

Fecha / Date: 10 de diciembre de 2026 / December 10, 2026

## Español

### Resumen
Esta versión corrige el fallo de SSH/ACP y de sincronización en **Windows nativo
con Win32-OpenSSH**, sin cambiar el comportamiento en Linux, macOS ni Termux.
La app detecta el servidor Windows y aísla cada comando remoto en su propia
sesión SSH para que el servidor reciba siempre el `SSH_ORIGINAL_COMMAND`
correcto. La guía ACP/SSH integrada explica qué debe hacer el usuario en el PC y
cómo conectarse por Wi-Fi o USB.

### Cambios
- **Windows nativo (Win32-OpenSSH)**
  - `SshTransport` detecta el banner `OpenSSH_for_Windows` y abre una sesión SSH
    nueva por cada comando exec/shell: preparación de carpeta, sincronización,
    canal ACP y watcher/sondeo.
  - Se evita la reutilización de `SSH_ORIGINAL_COMMAND` que dejaba vacío el
    manifiesto remoto de `find`/`sha256sum` y rompía la sincronización en tiempo
    real.
  - Linux, macOS y Termux conservan la sesión SSH única y el flujo estándar.
- **Diagnóstico accionable**
  - Nueva clase `RemoteHostDiagnostics`: SFTP interceptado, salida ACP que no es
    JSON-RPC y shell Windows sin comandos POSIX.
  - Aviso único por conexión con el botón **Ver guía**, que abre la sección
    **Windows nativo** de la guía ACP/SSH integrada.
  - Mensajes de error de SFTP y de carpeta remota con pistas hacia la guía.
- **Guía ACP/SSH integrada**
  - Nueva tarjeta Windows y diálogo **Windows nativo: SSH, SFTP y sincronización**.
  - Qué debe hacer el usuario una sola vez: Git Bash como `DefaultShell` y el
    `sftp-server` de Git, o el adaptador si `ForceCommand` es obligatorio.
  - Cómo conectarse: host, puerto, usuario, carpeta remota, contraseña o clave
    pública, Wi-Fi y USB con `adb reverse`.
  - Sincronización por sondeo cada 2 s en Windows (sin `inotifywait`).
- **Pruebas**
  - Nueva suite `RemoteHostDiagnosticsTest` (banner Windows, SFTP interceptado,
    shell Windows, salida ACP no JSON y clasificación de incidencias).
  - Paridad de las claves de `strings.xml` en inglés y español.

### Limitaciones conocidas
- Windows no tiene `inotifywait`: la sincronización usa sondeo cada 2 s.
- La app no puede editar `sshd_config` ni el registro de Windows: esa
  configuración inicial requiere administrador en el PC.
- Git opera sobre el espejo local; un `push` no actualiza el `.git` del host.
- Android 15+ limita los servicios `dataSync` a 6 horas por cada 24 horas.

### Documentación
- [`docs/FALLO_SSH_WINDOWS_ACP.md`](docs/FALLO_SSH_WINDOWS_ACP.md)
- [`docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md)

---

## English

### Overview
This release fixes **SSH/ACP and real-time sync failures on native Windows with
Win32-OpenSSH**, without changing Linux, macOS or Termux behavior. The app
detects the Windows server and isolates every remote command in its own SSH
session so the server always receives the correct `SSH_ORIGINAL_COMMAND`. The
integrated ACP/SSH guide explains what the user must do on the PC and how to
connect over Wi-Fi or USB.

### Changes
- **Native Windows (Win32-OpenSSH)**
  - `SshTransport` detects the `OpenSSH_for_Windows` banner and opens a new SSH
    session for every exec/shell command: project folder setup, sync, ACP
    channel and watcher/polling.
  - Avoids the reused `SSH_ORIGINAL_COMMAND` that left the `find`/`sha256sum`
    remote manifest empty and broke real-time sync.
  - Linux, macOS and Termux keep the single SSH session and the standard flow.
- **Actionable diagnostics**
  - New `RemoteHostDiagnostics`: intercepted SFTP, non-JSON ACP output and a
    Windows shell without POSIX commands.
  - One notice per connection with a **View guide** button that opens the
    **Windows native** section of the integrated ACP/SSH guide.
  - SFTP and remote-folder errors include hints pointing to that guide.
- **Integrated ACP/SSH guide**
  - New Windows card and **Windows native: SSH, SFTP and sync** dialog.
  - One-time host setup: Git Bash as `DefaultShell` and the Git `sftp-server`,
    or the adapter when `ForceCommand` is mandatory.
  - How to connect: host, port, user, remote folder, password or public key,
    Wi-Fi and USB with `adb reverse`.
  - 2-second polling sync on Windows (no `inotifywait`).
- **Tests**
  - New `RemoteHostDiagnosticsTest` suite (Windows banner, intercepted SFTP,
    Windows shell, non-JSON ACP output and issue classification).
  - English/Spanish `strings.xml` key parity.

### Known Limitations
- Windows has no `inotifywait`: sync uses 2-second polling.
- The app cannot edit `sshd_config` or the Windows registry: that initial setup
  requires administrator rights on the PC.
- Git operates on the local mirror; a `push` does not update the host `.git`.
- Android 15+ enforces a 6-hour per 24-hour quota on `dataSync` foreground
  services.

### Documentation
- [`docs/FALLO_SSH_WINDOWS_ACP.md`](docs/FALLO_SSH_WINDOWS_ACP.md)
- [`docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md`](docs/HOJA_DE_RUTA_AGENTE_REMOTO_ACP.md)
