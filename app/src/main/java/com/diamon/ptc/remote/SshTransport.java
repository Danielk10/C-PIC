package com.diamon.ptc.remote;

import android.util.Log;

import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpException;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Transporte SSH/SFTP hacia el host donde corre el agente.
 *
 * <p>La sesión se mantiene abierta mientras el {@link RemoteAgentService} está
 * en primer plano. Todas las operaciones son bloqueantes: deben ejecutarse
 * fuera del hilo principal.
 */
public final class SshTransport implements Closeable {

    private static final String TAG = "SshTransport";
    private static final int CONNECT_TIMEOUT_MS = 20000;
    private static final int CHANNEL_TIMEOUT_MS = 15000;
    private static final int MAX_COMMAND_OUTPUT = 2 * 1024 * 1024;
    private static final int MAX_TEXT_FILE_BYTES = 4 * 1024 * 1024;

    static {
        // Android 12 no ofrece Ed25519 en el proveedor JCE del sistema y JSch
        // selecciona sus implementaciones "bc" cuando detecta una JVM sin
        // Ed25519 nativo. BouncyCastle (bcprov) aporta esas clases; se fijan
        // aquí para que la elección no dependa de la versión de Java que
        // reporte ART en cada dispositivo.
        try {
            JSch.setConfig("ssh-ed25519", "com.jcraft.jsch.bc.SignatureEd25519");
            JSch.setConfig("keypairgen.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA");
            JSch.setConfig("keypairgen_fromprivate.eddsa",
                    "com.jcraft.jsch.bc.KeyPairGenEdDSA");
        } catch (RuntimeException error) {
            Log.w(TAG, "No se pudo fijar la implementación Ed25519 de JSch", error);
        }
    }

    public enum State {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        ERROR
    }

    public interface Listener {
        void onStateChanged(State state, String message);
    }

    /** Error de conexión con datos accionables para la UI. */
    public static final class SshException extends Exception {
        public final String fingerprint;
        public final boolean hostKeyUnknown;
        public final boolean hostKeyChanged;

        SshException(String message, Throwable cause, String fingerprint,
                     boolean hostKeyUnknown, boolean hostKeyChanged) {
            super(message, cause);
            this.fingerprint = fingerprint;
            this.hostKeyUnknown = hostKeyUnknown;
            this.hostKeyChanged = hostKeyChanged;
        }

        SshException(String message, Throwable cause) {
            this(message, cause, null, false, false);
        }
    }

    public static final class CommandResult {
        public final int exitCode;
        public final String stdout;
        public final String stderr;

        CommandResult(int exitCode, String stdout, String stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout;
            this.stderr = stderr;
        }

        public boolean isSuccess() {
            return exitCode == 0;
        }
    }

    public interface SftpTask<T> {
        T run(ChannelSftp sftp) throws SftpException, IOException;
    }

    private final RemoteProfile profile;
    private final SecureStore secureStore;
    private final HostKeyStore hostKeyStore;
    private final Listener listener;

    private volatile Session session;
    private final AtomicReference<String> pendingTrustFingerprint = new AtomicReference<>();
    private volatile String resolvedRemotePath;
    /**
     * Win32-OpenSSH reutiliza {@code SSH_ORIGINAL_COMMAND} del primer exec en
     * los canales posteriores de la misma sesión. En estos hosts cada comando
     * se ejecuta en una sesión SSH propia para que el servidor reciba el
     * comando correcto; Linux, macOS y Termux conservan la sesión única.
     */
    private volatile boolean windowsHost;

    public SshTransport(RemoteProfile profile,
                        SecureStore secureStore,
                        HostKeyStore hostKeyStore,
                        Listener listener) {
        this.profile = profile;
        this.secureStore = secureStore;
        this.hostKeyStore = hostKeyStore;
        this.listener = listener;
    }

    public synchronized void connect() throws SshException {
        if (isConnected()) {
            return;
        }
        notifyState(State.CONNECTING, "Conectando a " + profile.host + ":" + profile.port);
        Session newSession = null;
        try {
            SessionSetup setup = openSession();
            newSession = setup.session;
            windowsHost = RemoteHostDiagnostics.isWindowsServer(newSession.getServerVersion());
            session = newSession;
            resolvedRemotePath = null;
            ensureRemoteProject();
            notifyState(State.CONNECTED, "Conectado a " + profile.host);
        } catch (SshException error) {
            cleanupFailedSession(newSession);
            if (error.hostKeyUnknown) {
                notifyState(State.ERROR, "Host desconocido: " + error.fingerprint);
            } else if (error.hostKeyChanged) {
                notifyState(State.ERROR, "La clave del host cambió");
            } else {
                notifyState(State.ERROR, safeMessage(error));
            }
            throw error;
        } catch (Exception error) {
            cleanupFailedSession(newSession);
            String message = error.getMessage() == null
                    ? "Error desconocido"
                    : error.getMessage();
            notifyState(State.ERROR, "No se pudo conectar: " + message);
            throw new SshException("No se pudo conectar: " + message, error);
        }
    }

    /**
     * Abre y autentica una sesión SSH nueva. Se usa para la sesión principal y,
     * en hosts Windows, para aislar cada comando exec.
     */
    private SessionSetup openSession() throws SshException {
        JSch jsch = new JSch();
        HostKeyRepositoryAdapter repository =
                new HostKeyRepositoryAdapter(hostKeyStore, profile.port, pendingTrustFingerprint);
        jsch.setHostKeyRepository(repository);
        Session newSession = null;
        try {
            if (profile.authMode == RemoteProfile.AuthMode.PRIVATE_KEY) {
                String privateKey = secureStore.get("ssh-key:" + profile.id);
                if (privateKey == null || privateKey.trim().isEmpty()) {
                    throw new SshException("Falta la clave privada SSH para este perfil", null);
                }
                String passphrase = secureStore.get(profile.secretKeyPassphrase());
                byte[] passphraseBytes = passphrase == null || passphrase.isEmpty()
                        ? null
                        : passphrase.getBytes(StandardCharsets.UTF_8);
                jsch.addIdentity("cpic-" + profile.id,
                        privateKey.getBytes(StandardCharsets.UTF_8), null, passphraseBytes);
            }

            newSession = jsch.getSession(profile.user, profile.host, profile.port);
            newSession.setConfig("StrictHostKeyChecking", "yes");
            newSession.setConfig("PreferredAuthentications",
                    profile.authMode == RemoteProfile.AuthMode.PRIVATE_KEY
                            ? "publickey"
                            : "password,keyboard-interactive");
            newSession.setServerAliveInterval(30000);
            newSession.setServerAliveCountMax(3);
            // Sin timeout de socket: el canal ACP puede estar minutos sin
            // tráfico mientras el agente piensa o ejecuta una compilación.
            // Los comandos remotos llevan un vigilante de timeout propio.
            newSession.setTimeout(0);

            if (profile.authMode == RemoteProfile.AuthMode.PASSWORD) {
                String password = secureStore.get(profile.secretKeyPassword());
                if (password == null) {
                    throw new SshException("Falta la contraseña SSH para este perfil", null);
                }
                newSession.setPassword(password);
            }

            newSession.connect(CONNECT_TIMEOUT_MS);
            return new SessionSetup(newSession, repository);
        } catch (SecureStore.SecureStoreException error) {
            disconnectQuietly(newSession);
            throw new SshException(
                    "No se pudieron leer las credenciales SSH del almacén seguro: "
                            + safeMessage(error),
                    error);
        } catch (JSchException error) {
            disconnectQuietly(newSession);
            HostKeyStore.Decision decision = repository.lastDecision();
            if (decision != null && decision.status == HostKeyStore.STATUS_UNKNOWN) {
                throw new SshException(
                        "Host desconocido. Verifica la huella " + decision.fingerprint
                                + " antes de confiar.",
                        error, decision.fingerprint, true, false);
            }
            if (decision != null && decision.status == HostKeyStore.STATUS_CHANGED) {
                throw new SshException(
                        "¡La clave del host cambió! Posible ataque de intermediario. Huella actual: "
                                + decision.fingerprint,
                        error, decision.fingerprint, false, true);
            }
            String message = error.getMessage() == null ? "Error SSH" : error.getMessage();
            throw new SshException(message, error);
        }
    }

    private Session openAuxiliarySession() throws SshException {
        return openSession().session;
    }

    /**
     * Cierra una sesión que no llegó a quedar operativa. Sin esto, un fallo en
     * {@code ensureRemoteProject()} dejaba el socket SSH abierto y el siguiente
     * intento se encontraba con dos sesiones vivas.
     */
    private void cleanupFailedSession(Session failed) {
        session = null;
        resolvedRemotePath = null;
        windowsHost = false;
        disconnectQuietly(failed);
    }

    private static void disconnectQuietly(Session target) {
        if (target == null) {
            return;
        }
        try {
            if (target.isConnected()) {
                target.disconnect();
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Error cerrando la sesión SSH", error);
        }
    }

    private static final class SessionSetup {
        final Session session;
        final HostKeyRepositoryAdapter repository;

        SessionSetup(Session session, HostKeyRepositoryAdapter repository) {
            this.session = session;
            this.repository = repository;
        }
    }

    /** Confía en la huella mostrada al usuario y permite reintentar el connect. */
    public void trustFingerprint(String fingerprint) {
        pendingTrustFingerprint.set(fingerprint);
    }

    public boolean isConnected() {
        Session current = session;
        return current != null && current.isConnected();
    }

    /** {@code true} si el banner del servidor es Win32-OpenSSH. */
    public boolean isWindowsHost() {
        return windowsHost;
    }

    public String remoteProjectPath() {
        return resolvedRemotePath != null ? resolvedRemotePath : profile.remotePath;
    }

    public CommandResult runCommand(String command) throws SshException {
        return runCommand(command, CHANNEL_TIMEOUT_MS);
    }

    public CommandResult runCommand(String command, int timeoutMs) throws SshException {
        if (windowsHost) {
            // Win32-OpenSSH reutiliza SSH_ORIGINAL_COMMAND en los canales
            // posteriores de la misma sesión. Un comando por sesión garantiza
            // que find/sha256sum reciban el comando correcto y que la
            // sincronización no vea un proyecto vacío.
            Session auxiliary = openAuxiliarySession();
            try {
                return runCommandOnSession(auxiliary, command, timeoutMs);
            } finally {
                disconnectQuietly(auxiliary);
            }
        }
        return runCommandOnSession(requireSession(), command, timeoutMs);
    }

    private CommandResult runCommandOnSession(Session current, String command, int timeoutMs)
            throws SshException {
        ChannelExec channel = null;
        try {
            channel = (ChannelExec) current.openChannel("exec");
            channel.setCommand(command);
            channel.setInputStream(null);
            ByteArrayOutputStream errorBuffer = new ByteArrayOutputStream();
            channel.setErrStream(errorBuffer, false);

            InputStream stdout = channel.getInputStream();
            channel.connect(timeoutMs);
            Thread watchdog = watchChannel(channel, timeoutMs, "comando remoto");
            try {
                String output = readFully(stdout);
                int exitCode = waitForExit(channel, timeoutMs);
                String error = new String(errorBuffer.toByteArray(), StandardCharsets.UTF_8);
                return new CommandResult(exitCode, output, error);
            } finally {
                watchdog.interrupt();
            }
        } catch (JSchException | IOException error) {
            throw new SshException("Fallo al ejecutar el comando remoto: " + safeMessage(error), error);
        } catch (RuntimeException error) {
            throw new SshException("Fallo inesperado al ejecutar el comando remoto", error);
        } finally {
            if (channel != null) {
                try {
                    channel.disconnect();
                } catch (RuntimeException error) {
                    Log.w(TAG, "Error cerrando el canal de comando", error);
                }
            }
        }
    }

    public <T> T withSftp(SftpTask<T> task) throws SshException {
        Session current = requireSession();
        ChannelSftp channel = null;
        try {
            channel = (ChannelSftp) current.openChannel("sftp");
            channel.connect(CHANNEL_TIMEOUT_MS);
            channel.setFilenameEncoding("UTF-8");
            return task.run(channel);
        } catch (JSchException | SftpException | IOException error) {
            String detail = safeMessage(error);
            String hint = RemoteHostDiagnostics.looksLikeSftpInterception(detail)
                    ? RemoteHostDiagnostics.sftpInterceptionHint()
                    : "";
            throw new SshException("Fallo en la operación SFTP: " + detail + hint, error);
        } catch (RuntimeException error) {
            throw new SshException("Fallo inesperado en la operación SFTP", error);
        } finally {
            if (channel != null) {
                try {
                    channel.disconnect();
                } catch (RuntimeException error) {
                    Log.w(TAG, "Error cerrando el canal SFTP", error);
                }
            }
        }
    }

    /**
     * Abre un canal de shell persistente. Lo usa {@link AcpClient} para hablar
     * JSON-RPC por stdin/stdout con el adaptador ACP.
     */
    public ShellChannel openShell(String command) throws SshException {
        if (windowsHost) {
            // El canal ACP y el watcher también necesitan su propio
            // SSH_ORIGINAL_COMMAND: el wrapper de Windows obtiene de ahí el cwd
            // del proyecto.
            Session auxiliary = openAuxiliarySession();
            ChannelExec channel = null;
            try {
                channel = (ChannelExec) auxiliary.openChannel("exec");
                channel.setCommand(command);
                channel.setPty(false);
                channel.setInputStream(null);
                return new ShellChannel(channel, auxiliary);
            } catch (JSchException | RuntimeException error) {
                disconnectChannel(channel);
                disconnectQuietly(auxiliary);
                throw new SshException("No se pudo abrir el canal del agente", error);
            }
        }
        Session current = requireSession();
        try {
            ChannelExec channel = (ChannelExec) current.openChannel("exec");
            channel.setCommand(command);
            channel.setPty(false);
            channel.setInputStream(null);
            return new ShellChannel(channel, null);
        } catch (JSchException | RuntimeException error) {
            throw new SshException("No se pudo abrir el canal del agente", error);
        }
    }

    private static void disconnectChannel(com.jcraft.jsch.Channel channel) {
        if (channel == null) {
            return;
        }
        try {
            channel.disconnect();
        } catch (RuntimeException error) {
            Log.w(TAG, "Error cerrando el canal SSH", error);
        }
    }

    /** Reenvío de puerto local hacia el host (por ejemplo un servidor ACP TCP). */
    public int forwardLocalPort(int localPort, String remoteHost, int remotePort) throws SshException {
        Session current = requireSession();
        try {
            return current.setPortForwardingL(localPort, remoteHost, remotePort);
        } catch (JSchException error) {
            throw new SshException("No se pudo crear el túnel SSH", error);
        }
    }

    public synchronized void disconnect() {
        Session current = session;
        session = null;
        resolvedRemotePath = null;
        windowsHost = false;
        if (current != null) {
            try {
                current.disconnect();
            } catch (Exception error) {
                Log.w(TAG, "Error al cerrar la sesión", error);
            }
        }
        notifyState(State.DISCONNECTED, "Desconectado");
    }

    @Override
    public void close() {
        disconnect();
    }

    public String ensureRemoteProject() throws SshException {
        String path = profile.remotePath == null ? "" : profile.remotePath.trim();
        if (path.isEmpty()) {
            throw new SshException("La ruta remota del proyecto está vacía", null);
        }
        // ~ no se expande dentro de comillas simples: se compone con $HOME y
        // se cita solo el resto de la ruta.
        String expression;
        if ("~".equals(path)) {
            expression = "\"$HOME\"";
        } else if (path.startsWith("~/")) {
            expression = "\"$HOME\"/" + quote(path.substring(2));
        } else {
            expression = quote(path);
        }
        String command = "mkdir -p " + expression + " && cd " + expression + " && pwd -P";
        CommandResult result = runCommand(command);
        if (!result.isSuccess()) {
            String detail = result.stderr == null ? "" : result.stderr.trim();
            if (detail.isEmpty() && result.stdout != null) {
                detail = result.stdout.trim();
            }
            String hint = windowsHost
                    || RemoteHostDiagnostics.looksLikeWindowsShellFailure(detail)
                    ? RemoteHostDiagnostics.windowsShellHint()
                    : "";
            throw new SshException("No se pudo preparar la carpeta remota: " + detail + hint, null);
        }
        resolvedRemotePath = result.stdout.trim().isEmpty() ? path : result.stdout.trim();
        return resolvedRemotePath;
    }

    /**
     * Lee un archivo de texto del proyecto remoto para atender
     * {@code fs/read_text_file} del protocolo ACP. Solo se permite dentro de la
     * carpeta del proyecto; el agente ya tiene su propio shell para el resto.
     */
    public String readProjectTextFile(String path) throws SshException {
        final String absolute = projectAbsolutePath(path);
        return withSftp(sftp -> {
            try (InputStream input = sftp.get(absolute)) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[16 * 1024];
                int read;
                while ((read = input.read(chunk)) != -1) {
                    if (buffer.size() + read > MAX_TEXT_FILE_BYTES) {
                        throw new IOException("El archivo remoto supera el límite de texto");
                    }
                    buffer.write(chunk, 0, read);
                }
                return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            }
        });
    }

    /** Escribe un archivo de texto dentro del proyecto remoto (fs/write_text_file). */
    public void writeProjectTextFile(String path, String content) throws SshException {
        final String absolute = projectAbsolutePath(path);
        final byte[] data = (content == null ? "" : content).getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_TEXT_FILE_BYTES) {
            throw new SshException("El archivo remoto supera el límite de texto", null);
        }
        withSftp(sftp -> {
            String parent = RemotePaths.parentOf(absolute);
            ensureAbsoluteDirectory(sftp, parent);
            try (InputStream input = new java.io.ByteArrayInputStream(data)) {
                sftp.put(input, absolute);
            }
            return null;
        });
    }

    private String projectAbsolutePath(String path) throws SshException {
        try {
            return RemotePaths.normalizeAbsoluteWithin(remoteProjectPath(), path);
        } catch (IllegalArgumentException error) {
            throw new SshException("La ruta escapa del proyecto remoto: " + path, error);
        }
    }

    private static void ensureAbsoluteDirectory(ChannelSftp sftp, String directory)
            throws SftpException {
        if (directory == null || directory.isEmpty() || "/".equals(directory)) {
            return;
        }
        String[] segments = directory.split("/");
        StringBuilder current = new StringBuilder();
        for (String segment : segments) {
            if (segment.isEmpty()) {
                continue;
            }
            current.append('/').append(segment);
            try {
                sftp.stat(current.toString());
            } catch (SftpException missing) {
                sftp.mkdir(current.toString());
            }
        }
    }

    public static String quote(String value) {
        if (value == null) {
            return "''";
        }
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private Session requireSession() throws SshException {
        Session current = session;
        if (current == null || !current.isConnected()) {
            throw new SshException("La sesión SSH no está conectada", null);
        }
        return current;
    }

    private static String readFully(InputStream input) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[16 * 1024];
        int read;
        while ((read = input.read(chunk)) != -1) {
            if (buffer.size() + read > MAX_COMMAND_OUTPUT) {
                throw new IOException("La salida del comando remoto es demasiado grande");
            }
            buffer.write(chunk, 0, read);
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }

    private static int waitForExit(ChannelExec channel, int timeoutMs) throws JSchException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (!channel.isClosed()) {
            if (System.currentTimeMillis() > deadline) {
                channel.disconnect();
                return -1;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return -1;
            }
        }
        return channel.getExitStatus();
    }

    /**
     * JSch no expone un timeout de lectura por canal en esta versión. Este
     * vigilante cierra el canal si el comando remoto deja de responder, para
     * que el hilo de red no quede bloqueado para siempre.
     */
    private static Thread watchChannel(com.jcraft.jsch.Channel channel, int timeoutMs,
                                       String description) {
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(Math.max(1, timeoutMs));
            } catch (InterruptedException interrupted) {
                return;
            }
            if (!channel.isClosed() && channel.isConnected()) {
                Log.w(TAG, description + " excedió " + timeoutMs + " ms; se cierra el canal");
                try {
                    channel.disconnect();
                } catch (RuntimeException error) {
                    Log.w(TAG, "Error cerrando el canal vencido", error);
                }
            }
        }, "ssh-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        return watchdog;
    }

    private void notifyState(State state, String message) {
        if (listener == null) {
            return;
        }
        try {
            listener.onStateChanged(state, message);
        } catch (RuntimeException error) {
            Log.w(TAG, "Listener SSH falló al notificar el estado", error);
        }
    }

    private static String safeMessage(Throwable error) {
        if (error == null) {
            return "Error desconocido";
        }
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName()
                : message;
    }

    /** Canal de shell con streams expuestos para el protocolo ACP. */
    public static final class ShellChannel implements Closeable {
        private final ChannelExec channel;
        /** Sesión propia en hosts Windows; {@code null} en Linux/macOS/Termux. */
        private final Session ownerSession;

        ShellChannel(ChannelExec channel, Session ownerSession) {
            this.channel = channel;
            this.ownerSession = ownerSession;
        }

        public InputStream input() throws IOException {
            try {
                return channel.getInputStream();
            } catch (Exception error) {
                throw new IOException(error);
            }
        }

        public OutputStream output() throws IOException {
            try {
                return channel.getOutputStream();
            } catch (Exception error) {
                throw new IOException(error);
            }
        }

        public InputStream errorInput() throws IOException {
            try {
                return channel.getErrStream();
            } catch (Exception error) {
                throw new IOException(error);
            }
        }

        public void connect() throws SshException {
            try {
                channel.connect(CHANNEL_TIMEOUT_MS);
            } catch (JSchException error) {
                close();
                throw new SshException("No se pudo iniciar el agente remoto", error);
            }
        }

        public boolean isConnected() {
            return channel.isConnected()
                    && (ownerSession == null || ownerSession.isConnected());
        }

        public int exitStatus() {
            try {
                return channel.getExitStatus();
            } catch (RuntimeException error) {
                return -1;
            }
        }

        @Override
        public void close() {
            disconnectChannel(channel);
            disconnectQuietly(ownerSession);
        }
    }
}
