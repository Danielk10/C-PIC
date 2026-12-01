package com.diamon.ptc.remote;

import android.content.Context;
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

    private final Context context;
    private final RemoteProfile profile;
    private final SecureStore secureStore;
    private final HostKeyStore hostKeyStore;
    private final Listener listener;

    private volatile Session session;
    private final AtomicReference<String> pendingTrustFingerprint = new AtomicReference<>();
    private volatile HostKeyRepositoryAdapter hostKeyRepository;
    private volatile String resolvedRemotePath;

    public SshTransport(Context context,
                        RemoteProfile profile,
                        SecureStore secureStore,
                        HostKeyStore hostKeyStore,
                        Listener listener) {
        this.context = context.getApplicationContext();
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
        try {
            JSch jsch = new JSch();
            HostKeyRepositoryAdapter repository =
                    new HostKeyRepositoryAdapter(hostKeyStore, profile.port, pendingTrustFingerprint);
            hostKeyRepository = repository;
            jsch.setHostKeyRepository(repository);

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

            Session newSession = jsch.getSession(profile.user, profile.host, profile.port);
            newSession.setConfig("StrictHostKeyChecking", "yes");
            newSession.setConfig("PreferredAuthentications",
                    profile.authMode == RemoteProfile.AuthMode.PRIVATE_KEY
                            ? "publickey"
                            : "password,keyboard-interactive");
            newSession.setServerAliveInterval(30000);
            newSession.setServerAliveCountMax(3);
            // Sin timeout de socket: el canal ACP puede estar minutos sin
            // tráfico mientras el agente piensa o ejecuta una compilación.
            newSession.setTimeout(0);

            if (profile.authMode == RemoteProfile.AuthMode.PASSWORD) {
                String password = secureStore.get(profile.secretKeyPassword());
                if (password == null) {
                    throw new SshException("Falta la contraseña SSH para este perfil", null);
                }
                newSession.setPassword(password);
            }

            newSession.connect(CONNECT_TIMEOUT_MS);
            session = newSession;
            resolvedRemotePath = null;
            ensureRemoteProject();
            notifyState(State.CONNECTED, "Conectado a " + profile.host);
        } catch (SshException error) {
            notifyState(State.ERROR, error.getMessage());
            throw error;
        } catch (JSchException error) {
            String message = error.getMessage() == null ? "Error SSH" : error.getMessage();
            HostKeyRepositoryAdapter repository = hostKeyRepository;
            HostKeyStore.Decision decision = repository == null ? null : repository.lastDecision();
            if (decision != null && decision.status == HostKeyStore.STATUS_UNKNOWN) {
                notifyState(State.ERROR, "Host desconocido: " + decision.fingerprint);
                throw new SshException(
                        "Host desconocido. Verifica la huella " + decision.fingerprint
                                + " antes de confiar.",
                        error, decision.fingerprint, true, false);
            }
            if (decision != null && decision.status == HostKeyStore.STATUS_CHANGED) {
                notifyState(State.ERROR, "La clave del host cambió");
                throw new SshException(
                        "¡La clave del host cambió! Posible ataque de intermediario. Huella actual: "
                                + decision.fingerprint,
                        error, decision.fingerprint, false, true);
            }
            notifyState(State.ERROR, message);
            throw new SshException(message, error);
        } catch (Exception error) {
            notifyState(State.ERROR, "No se pudo conectar: " + error.getMessage());
            throw new SshException("No se pudo conectar: " + error.getMessage(), error);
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

    public String remoteProjectPath() {
        return resolvedRemotePath != null ? resolvedRemotePath : profile.remotePath;
    }

    public CommandResult runCommand(String command) throws SshException {
        return runCommand(command, CHANNEL_TIMEOUT_MS);
    }

    public CommandResult runCommand(String command, int timeoutMs) throws SshException {
        Session current = requireSession();
        ChannelExec channel = null;
        try {
            channel = (ChannelExec) current.openChannel("exec");
            channel.setCommand(command);
            channel.setInputStream(null);
            ByteArrayOutputStream errorBuffer = new ByteArrayOutputStream();
            channel.setErrStream(errorBuffer, false);

            InputStream stdout = channel.getInputStream();
            channel.connect(timeoutMs);
            String output = readFully(stdout);
            int exitCode = waitForExit(channel, timeoutMs);
            String error = new String(errorBuffer.toByteArray(), StandardCharsets.UTF_8);
            return new CommandResult(exitCode, output, error);
        } catch (JSchException | IOException error) {
            throw new SshException("Fallo al ejecutar el comando remoto", error);
        } finally {
            if (channel != null) {
                channel.disconnect();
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
            throw new SshException("Fallo en la operación SFTP", error);
        } finally {
            if (channel != null) {
                channel.disconnect();
            }
        }
    }

    /**
     * Abre un canal de shell persistente. Lo usa {@link AcpClient} para hablar
     * JSON-RPC por stdin/stdout con el adaptador ACP.
     */
    public ShellChannel openShell(String command) throws SshException {
        Session current = requireSession();
        try {
            ChannelExec channel = (ChannelExec) current.openChannel("exec");
            channel.setCommand(command);
            channel.setPty(false);
            channel.setInputStream(null);
            return new ShellChannel(channel);
        } catch (JSchException error) {
            throw new SshException("No se pudo abrir el canal del agente", error);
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

    public void disconnect() {
        Session current = session;
        session = null;
        resolvedRemotePath = null;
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
            throw new SshException("No se pudo preparar la carpeta remota: " + result.stderr, null);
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

    private void notifyState(State state, String message) {
        if (listener != null) {
            listener.onStateChanged(state, message);
        }
    }

    /** Canal de shell con streams expuestos para el protocolo ACP. */
    public static final class ShellChannel implements Closeable {
        private final ChannelExec channel;

        ShellChannel(ChannelExec channel) {
            this.channel = channel;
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
                throw new SshException("No se pudo iniciar el agente remoto", error);
            }
        }

        public boolean isConnected() {
            return channel.isConnected();
        }

        public int exitStatus() {
            return channel.getExitStatus();
        }

        @Override
        public void close() {
            channel.disconnect();
        }
    }
}
