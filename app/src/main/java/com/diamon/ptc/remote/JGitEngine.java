package com.diamon.ptc.remote;

import android.os.Build;
import android.util.Log;

import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;

import org.eclipse.jgit.api.CheckoutCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeResult;
import org.eclipse.jgit.api.PullResult;
import org.eclipse.jgit.api.PushCommand;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.CheckoutConflictException;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.api.errors.JGitInternalException;
import org.eclipse.jgit.api.errors.NoHeadException;
import org.eclipse.jgit.errors.TransportException;
import org.eclipse.jgit.lib.BranchTrackingStatus;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.PushResult;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.eclipse.jgit.transport.RemoteSession;
import org.eclipse.jgit.transport.SshSessionFactory;
import org.eclipse.jgit.transport.Transport;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.api.TransportCommand;
import org.eclipse.jgit.api.TransportConfigCallback;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Implementación de {@link GitEngine} con JGit.
 *
 * <p>JGit toca el repositorio real del disco: {@code .git/index}, objetos,
 * ramas y merged. La API REST de GitHub no participa en estas operaciones; solo
 * se usa el token para autenticar el transporte HTTPS. Para remotos SSH se
 * reutiliza la misma clave privada del perfil mediante una sesión JSch.
 *
 * <p>JGit 6 usa {@code java.nio.file}, disponible desde Android 8 (API 26); por
 * eso {@link #isSupported()} lo comprueba antes de habilitar la UI de Git.
 */
public final class JGitEngine implements GitEngine {
    private static final String TAG = "JGitEngine";
    private static final String DEFAULT_REMOTE = "origin";

    private final RemoteProfile profile;
    private final SecureStore secureStore;
    private final HostKeyStore hostKeyStore;
    private final java.util.concurrent.atomic.AtomicReference<String> pendingTrust =
            new java.util.concurrent.atomic.AtomicReference<>();
    private volatile SshSessionFactory sshSessionFactory;

    public JGitEngine(RemoteProfile profile, SecureStore secureStore,
                      HostKeyStore hostKeyStore) {
        this.profile = profile;
        this.secureStore = secureStore;
        this.hostKeyStore = hostKeyStore;
    }

    /** Permite confiar en la huella mostrada al usuario para el próximo intento. */
    public void trustFingerprint(String fingerprint) {
        pendingTrust.set(fingerprint);
    }

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O;
    }

    @Override
    public boolean isRepository(File directory) {
        if (directory == null || !directory.isDirectory()) {
            return false;
        }
        File gitDir = new File(directory, ".git");
        return gitDir.isDirectory() || gitDir.isFile();
    }

    @Override
    public void init(File directory) throws GitException {
        init(directory, null);
    }

    /** Inicializa el repositorio con la rama inicial que usará GitHub. */
    public void init(File directory, String initialBranch) throws GitException {
        requireSupport();
        try (Git git = Git.init()
                .setDirectory(directory)
                .setInitialBranch(initialBranch == null || initialBranch.trim().isEmpty()
                        ? "main" : initialBranch.trim())
                .call()) {
            Log.i(TAG, "Repositorio inicializado en " + git.getRepository().getDirectory());
        } catch (GitAPIException error) {
            throw new GitException("No se pudo inicializar el repositorio", error);
        } catch (RuntimeException error) {
            throw new GitException("No se pudo inicializar el repositorio: "
                    + safeMessage(error), error);
        }
    }

    @Override
    public Result cloneRepository(String url, File directory, String token) throws GitException {
        requireSupport();
        if (url == null || url.trim().isEmpty()) {
            throw new GitException("Falta la URL del repositorio", null);
        }
        try {
            org.eclipse.jgit.api.CloneCommand command = Git.cloneRepository()
                    .setURI(url.trim())
                    .setDirectory(directory)
                    .setCloneAllBranches(true)
                    .setCredentialsProvider(credentialsFor(url, token));
            configureSsh(command, url);
            command.call().close();
            return new Result(true, "Repositorio clonado en " + directory.getName(), null);
        } catch (GitAPIException | JGitInternalException error) {
            throw new GitException("No se pudo clonar: " + safeMessage(error), error);
        } catch (RuntimeException error) {
            throw new GitException("No se pudo clonar: " + safeMessage(error), error);
        }
    }

    @Override
    public GitStatus status(File directory) throws GitException {
        requireSupport();
        if (!isRepository(directory)) {
            return GitStatus.empty();
        }
        try (Git git = Git.open(directory)) {
            Repository repository = git.getRepository();
            Status status = git.status().call();

            List<String> staged = new ArrayList<>(status.getAdded());
            staged.addAll(status.getChanged());
            staged.addAll(status.getRemoved());
            List<String> modified = new ArrayList<>(status.getModified());
            List<String> untracked = new ArrayList<>(status.getUntracked());
            List<String> missing = new ArrayList<>(status.getMissing());
            List<String> conflicting = new ArrayList<>(status.getConflicting());

            String branch = repository.getBranch();
            int ahead = 0;
            int behind = 0;
            BranchTrackingStatus tracking = BranchTrackingStatus.of(repository, branch);
            if (tracking != null) {
                ahead = tracking.getAheadCount();
                behind = tracking.getBehindCount();
            }
            return new GitStatus(branch, ahead, behind, staged, modified, untracked, missing,
                    conflicting);
        } catch (IOException | GitAPIException error) {
            throw new GitException("No se pudo leer el estado de Git: "
                    + safeMessage(error), error);
        } catch (RuntimeException error) {
            throw new GitException("No se pudo leer el estado de Git: "
                    + safeMessage(error), error);
        }
    }

    @Override
    public Result stageAll(File directory) throws GitException {
        requireSupport();
        try (Git git = Git.open(directory)) {
            git.add().addFilepattern(".").call();
            // setUpdate(true) registra también los archivos borrados.
            git.add().addFilepattern(".").setUpdate(true).call();
            return new Result(true, "Cambios preparados", null);
        } catch (IOException | GitAPIException error) {
            throw new GitException("No se pudo preparar los cambios: "
                    + safeMessage(error), error);
        } catch (RuntimeException error) {
            throw new GitException("No se pudo preparar los cambios: "
                    + safeMessage(error), error);
        }
    }

    @Override
    public Result commit(File directory, String message, String authorName, String authorEmail)
            throws GitException {
        requireSupport();
        if (message == null || message.trim().isEmpty()) {
            return new Result(false, "El mensaje de commit está vacío", null);
        }
        try (Git git = Git.open(directory)) {
            if (git.status().call().isClean()) {
                return new Result(false, "No hay cambios para confirmar", null);
            }
            String cleanName = authorName == null || authorName.trim().isEmpty()
                    ? "C-PIC"
                    : authorName.trim();
            String cleanEmail = authorEmail == null || authorEmail.trim().isEmpty()
                    ? "cpic@localhost"
                    : authorEmail.trim();
            PersonIdent identity = new PersonIdent(cleanName, cleanEmail);
            git.commit()
                    .setMessage(message.trim())
                    .setAuthor(identity)
                    .setCommitter(identity)
                    .call();
            return new Result(true, "Commit creado", null);
        } catch (IOException | GitAPIException error) {
            throw new GitException("No se pudo crear el commit: "
                    + safeMessage(error), error);
        } catch (RuntimeException error) {
            throw new GitException("No se pudo crear el commit: "
                    + safeMessage(error), error);
        }
    }

    @Override
    public Result pull(File directory) throws GitException {
        requireSupport();
        try (Git git = Git.open(directory)) {
            String url = remoteUrl(git);
            org.eclipse.jgit.api.PullCommand command = git.pull()
                    .setRemote(DEFAULT_REMOTE)
                    .setCredentialsProvider(credentialsFor(url, null));
            configureSsh(command, url);
            PullResult result = command.call();
            MergeResult merge = result.getMergeResult();
            String detail = merge != null ? merge.getMergeStatus().toString() : "rebase";
            if (result.isSuccessful()) {
                return new Result(true, "Pull completado: " + detail, null);
            }
            List<String> conflicts = merge != null && merge.getConflicts() != null
                    ? new ArrayList<>(merge.getConflicts().keySet())
                    : new ArrayList<>(git.status().call().getConflicting());
            return new Result(false, "Pull con conflictos: " + detail, conflicts);
        } catch (CheckoutConflictException error) {
            throw new GitException("El pull choca con cambios locales", error,
                    error.getConflictingPaths());
        } catch (IOException | GitAPIException error) {
            throw new GitException("No se pudo hacer pull: " + safeMessage(error), error);
        } catch (RuntimeException error) {
            throw new GitException("No se pudo hacer pull: " + safeMessage(error), error);
        }
    }

    @Override
    public Result push(File directory) throws GitException {
        requireSupport();
        return pushInternal(directory);
    }

    Result pushInternal(File directory) throws GitException {
        try (Git git = Git.open(directory)) {
            String url = remoteUrl(git);
            PushCommand command = git.push()
                    .setRemote(DEFAULT_REMOTE)
                    .setCredentialsProvider(credentialsFor(url, null));
            String branch = git.getRepository().getBranch();
            if (branch != null && !branch.isEmpty()) {
                command.setRefSpecs(new RefSpec("refs/heads/" + branch + ":refs/heads/" + branch));
            }

            List<String> rejected = new ArrayList<>();
            boolean pushedAny = false;
            boolean upToDate = false;
            configureSsh(command, url);
            Iterable<PushResult> results = command.call();
            for (PushResult result : results) {
                for (RemoteRefUpdate update : result.getRemoteUpdates()) {
                    RemoteRefUpdate.Status status = update.getStatus();
                    if (status == RemoteRefUpdate.Status.OK) {
                        pushedAny = true;
                    } else if (status == RemoteRefUpdate.Status.UP_TO_DATE) {
                        upToDate = true;
                    } else {
                        rejected.add(update.getRemoteName() + " → " + status);
                    }
                }
            }
            if (!rejected.isEmpty()) {
                return new Result(false, "Push rechazado: " + rejected, null, false);
            }
            if (pushedAny) {
                return new Result(true, "Push completado", null, true);
            }
            return new Result(true, upToDate
                    ? "No hay cambios nuevos para subir"
                    : "Nada que subir", null, false);
        } catch (IOException | GitAPIException error) {
            throw new GitException("No se pudo hacer push: " + safeMessage(error), error);
        } catch (RuntimeException error) {
            throw new GitException("No se pudo hacer push: " + safeMessage(error), error);
        }
    }

    @Override
    public List<String> branches(File directory) throws GitException {
        requireSupport();
        List<String> names = new ArrayList<>();
        try (Git git = Git.open(directory)) {
            for (Ref ref : git.branchList().call()) {
                names.add(Repository.shortenRefName(ref.getName()));
            }
            return names;
        } catch (IOException | GitAPIException error) {
            throw new GitException("No se pudieron listar las ramas", error);
        }
    }

    @Override
    public String currentBranch(File directory) throws GitException {
        requireSupport();
        try (Git git = Git.open(directory)) {
            return git.getRepository().getBranch();
        } catch (IOException error) {
            throw new GitException("No se pudo leer la rama actual", error);
        }
    }

    @Override
    public Result checkout(File directory, String branch, boolean create) throws GitException {
        requireSupport();
        if (branch == null || branch.trim().isEmpty()) {
            return new Result(false, "Nombre de rama vacío", null);
        }
        try (Git git = Git.open(directory)) {
            CheckoutCommand command = git.checkout().setName(branch.trim());
            if (create) {
                command.setCreateBranch(true);
            }
            command.call();
            return new Result(true, "Rama activa: " + branch.trim(), null);
        } catch (CheckoutConflictException error) {
            throw new GitException("Hay cambios locales que impiden cambiar de rama", error,
                    error.getConflictingPaths());
        } catch (IOException | GitAPIException error) {
            throw new GitException("No se pudo cambiar de rama: "
                    + safeMessage(error), error);
        } catch (RuntimeException error) {
            throw new GitException("No se pudo cambiar de rama: "
                    + safeMessage(error), error);
        }
    }

    @Override
    public void setRemoteUrl(File directory, String remoteName, String url) throws GitException {
        requireSupport();
        if (url == null || url.trim().isEmpty()) {
            throw new GitException("Falta la URL del remoto", null);
        }
        String name = (remoteName == null || remoteName.trim().isEmpty())
                ? DEFAULT_REMOTE
                : remoteName.trim();
        try (Git git = Git.open(directory)) {
            org.eclipse.jgit.lib.StoredConfig config = git.getRepository().getConfig();
            config.setString("remote", name, "url", url.trim());
            config.setString("remote", name, "fetch", "+refs/heads/*:refs/remotes/" + name + "/*");
            config.save();
        } catch (IOException error) {
            throw new GitException("No se pudo guardar el remoto Git: "
                    + safeMessage(error), error);
        } catch (RuntimeException error) {
            throw new GitException("No se pudo guardar el remoto Git: "
                    + safeMessage(error), error);
        }
    }

    @Override
    public List<String> recentCommits(File directory, int limit) throws GitException {
        requireSupport();
        List<String> commits = new ArrayList<>();
        try (Git git = Git.open(directory)) {
            for (RevCommit commit : git.log().setMaxCount(Math.max(1, limit)).call()) {
                commits.add(commit.getName().substring(0, 8) + " " + commit.getShortMessage());
            }
            return commits;
        } catch (NoHeadException error) {
            return commits;
        } catch (IOException | GitAPIException error) {
            throw new GitException("No se pudo leer el historial", error);
        }
    }

    // ------------------------------------------------------------------
    // Credenciales y SSH
    // ------------------------------------------------------------------

    private CredentialsProvider credentialsFor(String url, String explicitToken) {
        String token = explicitToken;
        if (token == null || token.isEmpty()) {
            try {
                if (profile != null) {
                    token = secureStore.get(profile.secretGitToken());
                }
                if ((token == null || token.isEmpty()) && secureStore != null) {
                    token = secureStore.get(GitHubAccountStore.SECRET_KEY_TOKEN);
                }
            } catch (SecureStore.SecureStoreException error) {
                Log.w(TAG, "No se pudo leer el token de Git", error);
            }
        }
        if (token == null || token.isEmpty() || isSshUrl(url)) {
            return null;
        }
        return new UsernamePasswordCredentialsProvider("x-access-token", token);
    }

    /**
     * Asocia la fábrica SSH al comando concreto mediante el callback de
     * transporte de JGit. Así no se toca la fábrica global del proceso y dos
     * operaciones Git (la ventana de GitHub y una sesión remota, por ejemplo)
     * no compiten por la misma configuración estática.
     */
    private void configureSsh(TransportCommand<?, ?> command, String url) {
        if (!isSshUrl(url)) {
            return;
        }
        final SshSessionFactory factory = sshSessionFactory();
        TransportConfigCallback callback = (Transport transport) -> {
            if (transport instanceof org.eclipse.jgit.transport.SshTransport) {
                ((org.eclipse.jgit.transport.SshTransport) transport)
                        .setSshSessionFactory(factory);
            }
        };
        command.setTransportConfigCallback(callback);
    }

    private synchronized SshSessionFactory sshSessionFactory() {
        SshSessionFactory factory = sshSessionFactory;
        if (factory == null) {
            factory = createSshSessionFactory();
            sshSessionFactory = factory;
        }
        return factory;
    }

    private SshSessionFactory createSshSessionFactory() {
        final JSch jsch = new JSch();
        try {
            if (profile != null) {
                String privateKey = secureStore.get("ssh-key:" + profile.id);
                String passphrase = secureStore.get(profile.secretKeyPassphrase());
                if (privateKey != null && !privateKey.trim().isEmpty()) {
                    jsch.addIdentity("cpic-git-" + profile.id,
                            privateKey.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                            null,
                            passphrase == null || passphrase.isEmpty()
                                    ? null
                                    : passphrase.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            }
        } catch (Exception error) {
            Log.w(TAG, "No se pudo cargar la clave SSH para Git", error);
        }
        return new JschSessionFactory(jsch);
    }

    private static boolean isSshUrl(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.toLowerCase(java.util.Locale.US);
        return lower.startsWith("ssh://")
                || lower.matches("^[a-z0-9._-]+@[^/:]+:.+");
    }

    private String remoteUrl(Git git) {
        try {
            return git.getRepository().getConfig().getString("remote", DEFAULT_REMOTE, "url");
        } catch (Exception error) {
            return null;
        }
    }

    private static void requireSupport() throws GitException {
        if (!isSupported()) {
            throw new GitException(
                    "Git en la app requiere Android 8 o superior (API 26)", null);
        }
    }

    private static String safeMessage(Throwable error) {
        if (error == null) {
            return "error desconocido";
        }
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName()
                : message;
    }

    /** Fábrica SSH de JGit apoyada en JSch (la misma librería del transporte). */
    private final class JschSessionFactory extends SshSessionFactory {
        private final JSch jsch;

        JschSessionFactory(JSch jsch) {
            this.jsch = jsch;
        }

        @Override
        public RemoteSession getSession(URIish uri,
                                        CredentialsProvider credentialsProvider,
                                        FS fs,
                                        int timeoutSeconds) throws TransportException {
            HostKeyRepositoryAdapter repository = null;
            try {
                String host = uri.getHost();
                int port = uri.getPort() > 0 ? uri.getPort() : 22;
                repository = new HostKeyRepositoryAdapter(hostKeyStore, port, pendingTrust);

                String user = uri.getUser();
                if ((user == null || user.isEmpty()) && profile != null) {
                    user = profile.user;
                }
                if (user == null || user.isEmpty()) {
                    user = "git";
                }
                int timeoutMs = timeoutSeconds > 0 ? timeoutSeconds * 1000 : 30_000;
                Session session = jsch.getSession(user, host, port);
                session.setHostKeyRepository(repository);
                session.setConfig("StrictHostKeyChecking", "yes");
                session.setServerAliveInterval(30000);
                session.setTimeout(timeoutSeconds > 0 ? timeoutMs : 0);
                if (profile != null && profile.authMode == RemoteProfile.AuthMode.PASSWORD) {
                    session.setConfig("PreferredAuthentications",
                            "password,keyboard-interactive");
                    String password = secureStore.get(profile.secretKeyPassword());
                    if (password != null) {
                        session.setPassword(password);
                    }
                } else {
                    session.setConfig("PreferredAuthentications", "publickey");
                }
                session.connect(timeoutMs);
                return new JschRemoteSession(session);
            } catch (JSchException error) {
                HostKeyStore.Decision decision = repository == null
                        ? null
                        : repository.lastDecision();
                if (decision != null && decision.status == HostKeyStore.STATUS_UNKNOWN) {
                    throw new TransportException(uri,
                            "Host desconocido: " + decision.fingerprint, error);
                }
                if (decision != null && decision.status == HostKeyStore.STATUS_CHANGED) {
                    throw new TransportException(uri,
                            "La clave del host cambió. Huella actual: " + decision.fingerprint,
                            error);
                }
                throw new TransportException(uri, "SSH: " + safeMessage(error), error);
            } catch (SecureStore.SecureStoreException error) {
                throw new TransportException(uri,
                        "No se pudo leer la contraseña SSH para Git", error);
            } catch (RuntimeException error) {
                throw new TransportException(uri,
                        "Fallo inesperado al preparar la sesión SSH de Git", error);
            }
        }

        @Override
        public String getType() {
            return "jsch";
        }
    }

    /** Proceso respaldado por un canal exec de JSch para git-upload-pack. */
    private static final class JschRemoteSession implements RemoteSession {
        private final Session session;

        JschRemoteSession(Session session) {
            this.session = session;
        }

        @Override
        public Process exec(String command, int timeoutSeconds) throws IOException {
            ChannelExec channel = null;
            try {
                channel = (ChannelExec) session.openChannel("exec");
                channel.setCommand(command);
                channel.setInputStream(null);
                int timeoutMs = timeoutSeconds > 0 ? timeoutSeconds * 1000 : 30_000;
                channel.connect(timeoutMs);
                return new JschProcess(channel, timeoutSeconds);
            } catch (JSchException | RuntimeException error) {
                if (channel != null) {
                    try {
                        channel.disconnect();
                    } catch (RuntimeException ignored) {
                        // El canal nunca llegó a abrirse.
                    }
                }
                throw new IOException("No se pudo ejecutar " + command, error);
            }
        }

        @Override
        public void disconnect() {
            try {
                session.disconnect();
            } catch (RuntimeException error) {
                Log.w(TAG, "Error cerrando la sesión SSH de Git", error);
            }
        }
    }

    private static final class JschProcess extends Process {
        private final ChannelExec channel;
        private final InputStream stdout;
        private final InputStream stderr;
        private final OutputStream stdin;
        private final long deadline;

        JschProcess(ChannelExec channel, int timeoutSeconds) throws IOException {
            this.channel = channel;
            this.stdout = channel.getInputStream();
            this.stderr = channel.getErrStream();
            this.stdin = channel.getOutputStream();
            long windowMs = (timeoutSeconds > 0 ? timeoutSeconds : 600) * 1000L;
            this.deadline = System.currentTimeMillis() + Math.max(30_000L, windowMs);
        }

        @Override
        public OutputStream getOutputStream() {
            return stdin;
        }

        @Override
        public InputStream getInputStream() {
            return stdout;
        }

        @Override
        public InputStream getErrorStream() {
            return stderr;
        }

        @Override
        public int waitFor() {
            while (!channel.isClosed()) {
                if (System.currentTimeMillis() > deadline) {
                    Log.w(TAG, "git remoto sin terminar; se cierra el canal");
                    destroy();
                    return -1;
                }
                try {
                    Thread.sleep(20);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    destroy();
                    return -1;
                }
            }
            return channel.getExitStatus();
        }

        @Override
        public int exitValue() {
            if (!channel.isClosed()) {
                throw new IllegalThreadStateException("git aún está ejecutándose");
            }
            return channel.getExitStatus();
        }

        @Override
        public void destroy() {
            try {
                channel.disconnect();
            } catch (RuntimeException error) {
                Log.w(TAG, "Error cerrando el canal de Git", error);
            }
        }
    }
}
