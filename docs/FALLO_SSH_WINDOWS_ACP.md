# Fallo de SSH/ACP sobre Win32-OpenSSH en Windows

**Proyecto:** C-PIC Compiler
**Fecha:** 6 de diciembre de 2026
**Estado:** fallo identificado, corregido y verificado de extremo a extremo en el host
**Ámbito:** host Windows con Win32-OpenSSH; no requiere cambios en la app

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

---

## 3. Solución aplicada en el host

Sin modificar la app:

- `ForceCommand` apunta a un wrapper Node (`ssh-exec.cmd` → `ssh-exec.js`).
- El wrapper inspecciona **los primeros bytes de stdin**, no el orden de los
  canales ni `SSH_ORIGINAL_COMMAND`:
  - Paquete `SFTP INIT` (`00 00 00 05 01 ...`) → lanza directamente
    `sftp-server.exe` de Git for Windows.
  - Primer carácter no blanco `{` → lanza el agente ACP:
    `cd <cwd> && exec opencode acp`.
  - Cualquier otro contenido → ejecuta el comando POSIX con Git Bash.
- El `cwd` se extrae del fragmento `cd ...` de `SSH_ORIGINAL_COMMAND`; si no
  existe, se usa `~/proyectos/c_project`.
- El servidor SSH se ejecuta como usuario estándar en el puerto `2223` y el
  teléfono llega por USB con `adb reverse tcp:2223 tcp:2223`.

Fragmento relevante de `sshd_config`:

```text
ForceCommand C:\Users\<usuario>\bin\ssh-exec.cmd
Subsystem sftp "C:\Program Files\Git\usr\lib\ssh\sftp-server.exe"
```

El wrapper debe reenviar `stdin`/`stdout`/`stderr` sin mezclar texto: el canal
ACP tiene que transportar **solo JSON-RPC**.

---

## 4. Implicaciones para el desarrollo de C-PIC

- La app puede seguir asumiendo OpenSSH estándar en Linux/macOS. En Windows hay
  que documentar esta limitación o instalar el wrapper descrito.
- **No confiar en que `SSH_ORIGINAL_COMMAND` sea único por canal** en
  Win32-OpenSSH: puede conservar el valor del primer exec.
- Abrir SFTP antes o después del exec no evita el problema; la detección fiable
  es por protocolo (primeros bytes), no por orden de canales.
- Mantener los comandos del agente en formato POSIX de una sola línea:
  `cd <ruta> && exec <agente>`. Evitar depender de variables de entorno
  específicas del canal.
- El canal ACP no debe recibir banners, MOTD ni la salida de otro comando.
- Si en el futuro la app detecta el sistema remoto, puede mostrar una guía
  específica para Windows y advertir de que hace falta el wrapper.
- En Windows nativo se recomienda Git for Windows para aportar `bash`,
  `sftp-server` y las rutas POSIX (`/c/...`).

---

## 5. Diagnóstico rápido

| Comprobación | Cómo |
|---|---|
| SFTP interceptado | El canal devuelve texto de shell en vez de paquetes SFTP |
| Comando reutilizado | Un segundo `exec` devuelve la salida del primero |
| sshd escuchando | `Get-NetTCPConnection -LocalPort 2223 -State Listen` |
| Reenvío USB | `adb reverse --list` debe mostrar `tcp:2223 tcp:2223` |
| Logs del host | `%USERPROFILE%\.cpic-host\ssh-exec.log`, `acp.log`, `sshd.log` |

Secuencia de prueba que reproduce el flujo real de la app:

1. `exec`: crear el proyecto remoto y obtener el `cwd`.
2. Abrir SFTP y hacer `pwd` o subir/descargar un archivo.
3. Abrir el canal ACP, enviar `initialize` y comprobar que la respuesta es JSON
   con `agentInfo.name = OpenCode`.

---

## 6. Entorno verificado

- Windows con Win32-OpenSSH 10.4p1.
- Git for Windows (`bash.exe` y `sftp-server.exe`).
- Node.js 26 y OpenCode 2.2.5 (`opencode acp`).
- Cliente JSch 0.2.25, el mismo que usa C-PIC.
- Resultado: SFTP con subida/descarga correcta y `initialize` ACP válido.

---

## 7. Aclaraciones: usuario, USB/WiFi y administrador

| Duda | Respuesta |
|---|---|
| ¿Es por usar una cuenta estándar? | **No.** El fallo ocurre igual con administrador. Ejecutar `sshd` como usuario estándar es lo recomendable y no impide que la app funcione. |
| ¿Es por conectar por USB? | **No.** USB solo evita el firewall de Windows. Por WiFi el fallo de SFTP/ACP sería exactamente el mismo. |
| ¿Lo arregla ser administrador? | **No por sí solo.** Permite instalar OpenSSH como servicio, abrir el firewall y configurar `DefaultShell` en `HKLM`; con eso puede evitarse el wrapper, pero no cambia el comportamiento de la app. |
| ¿Es un fallo de C-PIC? | **No.** La app sigue el contrato estándar de OpenSSH, que Linux/macOS cumplen. Win32-OpenSSH no lo cumple en estos dos puntos. |

- **USB:** `adb reverse tcp:2223 tcp:2223` y host `127.0.0.1`. No requiere admin ni abrir puertos.
- **WiFi:** IP LAN del PC y regla de firewall de entrada (requiere admin). El protocolo SSH/ACP no cambia.

---

## 8. Checklist para blindar C-PIC frente a este fallo

- [x] La app mantiene el flujo estándar: `exec` para preparar el proyecto, SFTP para sincronizar y ACP para el agente.
- [x] El host Windows usa un adaptador que detecta SFTP/ACP por los primeros bytes de `stdin`, no por el orden de los canales.
- [x] La guía integrada avisa de la limitación de Windows nativo y de que el usuario SSH no necesita ser administrador.
- [x] La guía documenta USB con `adb reverse` como alternativa sin firewall.
- [x] Probado el flujo completo con JSch 0.2.25: SFTP con subida/descarga y `initialize` ACP válido.
- [ ] Añadir una prueba automatizada de regresión en CI con un host Linux y otra con el adaptador Windows.
- [ ] Si se detecta una respuesta ACP no JSON, mostrar un mensaje que enlace a esta guía en lugar de solo registrarlo.
