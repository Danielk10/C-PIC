package com.diamon.ptc.remote;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Orquesta una sesión completa: SSH, agente ACP, sincronización y Git.
 *
 * <p>Vive mientras el {@link RemoteAgentService} está en primer plano. Todas las
 * operaciones de red se serializan en un único hilo para no competir por el
 * canal SSH.
 */
public final class RemoteAgentController {
    private static final String TAG = "RemoteAgentController";

    public enum TranscriptKind {
        USER,
        AGENT,
        THOUGHT,
        TOOL,
        SYSTEM
    }

    public static final class TranscriptEvent {
        public final TranscriptKind kind;
        public final String text;
        public final long timestamp;

        TranscriptEvent(TranscriptKind kind, String text) {
            this.kind = kind;
            this.text = text;
            this.timestamp = System.currentTimeMillis();
        }
    }

    public static final class PermissionRequest {
        public final String title;
        public final List<String> optionLabels;
        private final List<String> optionIds;
        private final AcpClient.PermissionResponder responder;

        PermissionRequest(String title, List<String> optionLabels, List<String> optionIds,
                          AcpClient.PermissionResponder responder) {
            this.title = title;
            this.optionLabels = optionLabels;
            this.optionIds = optionIds;
            this.responder = responder;
        }

        public void select(int index) {
            if (index >= 0 && index < optionIds.size()) {
                responder.select(optionIds.get(index));
            }
        }

        public void cancel() {
            responder.cancel();
        }
    }

    public interface Listener {
        void onConnectionState(SshTransport.State state, String message);

        void onAgentState(AcpClient.State state, String message);

        void onTranscript(TranscriptEvent event);

        void onSyncStatus(String message);

        void onRemoteFilesChanged(List<String> paths);

        void onConflicts(List<RemoteSyncEngine.Conflict> conflicts);

        void onPermissionRequest(PermissionRequest request);

        void onGitStatus(GitStatus status);

        void onError(String message, Throwable error);

        /**
         * El host es Win32-OpenSSH y apareció un síntoma típico de
         * {@code ForceCommand} (SFTP interceptado, ACP sin JSON o shell no
         * POSIX). La UI puede ofrecer la guía integrada de Windows.
         */
        default void onWindowsHostIssue(String message) {
        }
    }

    private final Context context;
    private final RemoteProfile profile;
    private final SecureStore secureStore;
    private final HostKeyStore hostKeyStore;
    private final Listener listener;
    private final ExecutorService network = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "remote-agent-network");
        thread.setDaemon(true);
        return thread;
    });
    private final ExecutorService localIo = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "remote-agent-local-io");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean connecting = new AtomicBoolean(false);
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean shutdown = new AtomicBoolean(false);

    private volatile SshTransport transport;
    private volatile AcpClient acp;
    private volatile RemoteWorkspace workspace;
    private volatile RemoteSyncEngine sync;
    private volatile JGitEngine git;
    private volatile int agentRestarts;
    private volatile String pendingHostFingerprint;
    private volatile String pendingGitFingerprint;
    /** Host Win32-OpenSSH detectado por el banner de la sesión principal. */
    private volatile boolean windowsHost;
    private final AtomicBoolean windowsIssueNotified = new AtomicBoolean(false);

    public RemoteAgentController(Context context,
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

    public RemoteProfile profile() {
        return profile;
    }

    public boolean isConnected() {
        return connected.get() && transport != null && transport.isConnected();
    }

    public RemoteWorkspace workspace() {
        return workspace;
    }

    public RemoteSyncEngine syncEngine() {
        return sync;
    }

    public JGitEngine gitEngine() {
        return git;
    }

    /**
     * Encola trabajo de red. Si el controlador ya se cerró (por ejemplo, el
     * servicio se destruyó mientras la UI pulsaba un botón), no se propaga una
     * {@link RejectedExecutionException} al hilo principal.
     */
    private boolean executeNetwork(Runnable task) {
        if (shutdown.get()) {
            return false;
        }
        try {
            network.execute(task);
            return true;
        } catch (RejectedExecutionException error) {
            Log.d(TAG, "Trabajo de red ignorado: el controlador ya está cerrado");
            return false;
        }
    }

    private boolean executeLocalIo(Runnable task) {
        if (shutdown.get()) {
            return false;
        }
        try {
            localIo.execute(task);
            return true;
        } catch (RejectedExecutionException error) {
            Log.d(TAG, "Trabajo local ignorado: el controlador ya está cerrado");
            return false;
        }
    }

    // ------------------------------------------------------------------
    // Conexión
    // ------------------------------------------------------------------

    public void connect() {
        if (shutdown.get()) {
            notifyError("La sesión ya está cerrada", null);
            return;
        }
        if (!connecting.compareAndSet(false, true)) {
            return;
        }
        windowsHost = false;
        windowsIssueNotified.set(false);
        boolean queued = executeNetwork(() -> {
            try {
                emitTranscript(TranscriptKind.SYSTEM, "Conectando a " + profile.host + "…");
                transport = new SshTransport(profile, secureStore, hostKeyStore,
                        (state, message) -> notifyConnection(state, message));
                if (pendingHostFingerprint != null) {
                    transport.trustFingerprint(pendingHostFingerprint);
                }
                transport.connect();
                windowsHost = transport.isWindowsHost();
                agentRestarts = 0;
                if (shutdown.get()) {
                    // El servicio se cerró mientras el handshake SSH estaba en
                    // vuelo: no se debe dejar la sesión viva sin primer plano.
                    cleanupSession();
                    return;
                }

                workspace = new RemoteWorkspace(context, profile.id);
                sync = new RemoteSyncEngine(profile, transport, workspace, new RemoteSyncEngine.Listener() {
                    @Override
                    public void onSyncStatus(String message) {
                        notifySyncStatus(message);
                    }

                    @Override
                    public void onRemoteChanges(List<String> changedPaths) {
                        notifyRemoteFiles(changedPaths);
                    }

                    @Override
                    public void onConflicts(List<RemoteSyncEngine.Conflict> conflicts) {
                        notifyConflicts(conflicts);
                    }

                    @Override
                    public void onSyncError(String message, Throwable error) {
                        SshTransport current = transport;
                        if (current != null && !current.isConnected()) {
                            handleConnectionLost("SSH desconectado");
                            return;
                        }
                        notifyError(message, error);
                    }
                });

                git = new JGitEngine(profile, secureStore, hostKeyStore);
                if (pendingGitFingerprint != null) {
                    git.trustFingerprint(pendingGitFingerprint);
                }

                connected.set(true);
                emitTranscript(TranscriptKind.SYSTEM,
                        "Conectado. Proyecto: " + transport.remoteProjectPath());
                RemoteSyncEngine.SyncReport initial = sync.syncNow();
                if (!initial.success) {
                    notifyError("No se pudo sincronizar el proyecto: " + initial.message, null);
                }
                if (shutdown.get()) {
                    cleanupSession();
                    return;
                }
                SshTransport currentTransport = transport;
                if (currentTransport == null || !currentTransport.isConnected()) {
                    handleConnectionLost("SSH desconectado durante la sincronización inicial");
                    return;
                }

                boolean seededProject = false;
                if (initial.success && initial.scannedFiles == 0) {
                    int seeded = RemoteAgentRuntime.get().syncAppProjectToWorkspace(workspace);
                    if (seeded > 0) {
                        seededProject = true;
                    }
                }
                // El agente debe encontrar las instrucciones del proyecto al
                // arrancar. Se crean después de la sincronización inicial para
                // no perderlas al descargar el contenido remoto.
                createAgentInstructions();
                if (seededProject) {
                    RemoteSyncEngine.SyncReport uploaded = sync.uploadProject();
                    emitTranscript(TranscriptKind.SYSTEM,
                            "Proyecto de la app creado en el host ("
                                    + uploaded.uploaded.size() + " archivos)");
                } else if (initial.success) {
                    sync.syncNow();
                }
                if (shutdown.get()) {
                    cleanupSession();
                    return;
                }
                sync.start();
                startAgent();
            } catch (SshTransport.SshException error) {
                SshTransport current = transport;
                if (current != null && current.isWindowsHost()) {
                    windowsHost = true;
                }
                cleanupSession();
                notifyError(safeMessage(error), error);
            } catch (Exception error) {
                cleanupSession();
                notifyError("No se pudo conectar: " + safeMessage(error), error);
            } finally {
                connecting.set(false);
            }
        });
        if (!queued) {
            connecting.set(false);
            notifyError("La sesión ya está cerrada", null);
        }
    }

    /**
     * Limpia una conexión a medias: el socket, el sincronizador y el agente no
     * deben quedar vivos si la secuencia de conexión falla.
     */
    private void cleanupSession() {
        connected.set(false);
        RemoteSyncEngine currentSync = sync;
        sync = null;
        if (currentSync != null) {
            currentSync.stop();
        }
        AcpClient currentAcp = acp;
        acp = null;
        if (currentAcp != null) {
            currentAcp.stop();
        }
        SshTransport currentTransport = transport;
        transport = null;
        if (currentTransport != null) {
            currentTransport.disconnect();
        }
    }

    public void disconnect() {
        if (shutdown.get()) {
            return;
        }
        executeNetwork(() -> {
            cleanupSession();
            emitTranscript(TranscriptKind.SYSTEM, "Sesión cerrada");
        });
    }

    /**
     * La sesión SSH se perdió: detiene agente y sincronización para que no se
     * acumulen reintentos ni ciclos de error. El usuario puede reconectar.
     */
    private void handleConnectionLost(String reason) {
        if (!connected.getAndSet(false)) {
            return;
        }
        String message = reason == null || reason.trim().isEmpty()
                ? "SSH desconectado"
                : reason;
        emitTranscript(TranscriptKind.SYSTEM, "Conexión perdida: " + message);
        cleanupSession();
        notifyConnection(SshTransport.State.ERROR, message);
        notifyAgent(AcpClient.State.FAILED, "Agente detenido: " + message);
    }

    /** Confía en la huella y reintenta la conexión. */
    public void trustHostFingerprint(String fingerprint) {
        pendingHostFingerprint = fingerprint;
        pendingGitFingerprint = fingerprint;
        SshTransport current = transport;
        if (current != null) {
            current.trustFingerprint(fingerprint);
        }
        JGitEngine engine = git;
        if (engine != null) {
            engine.trustFingerprint(fingerprint);
        }
        if (!isConnected()) {
            connect();
        }
    }

    public void trustGitFingerprint(String fingerprint) {
        pendingGitFingerprint = fingerprint;
        JGitEngine engine = git;
        if (engine != null) {
            engine.trustFingerprint(fingerprint);
        }
    }

    // ------------------------------------------------------------------
    // Agente ACP
    // ------------------------------------------------------------------

    /**
     * Escribe el archivo de instrucciones del agente CLI en el espejo local y
     * lo marca para subirlo. El bloque generado se actualiza sin borrar las
     * notas que el usuario haya añadido alrededor.
     */
    private void createAgentInstructions() {
        if (workspace == null || sync == null) {
            return;
        }
        RemoteAgentRuntime runtime = RemoteAgentRuntime.get();
        String fileName = AgentInstructions.fileNameFor(profile);
        Map<String, String> appFiles = runtime.snapshotAppProjectFiles();
        java.util.Collection<String> files = appFiles.isEmpty()
                ? sync.manifestIndex().keySet()
                : appFiles.keySet();
        String generated = AgentInstructions.build(
                runtime.activeAppProjectName(),
                runtime.activeAppProjectLanguage(),
                runtime.activeAppProjectArchitecture(),
                runtime.activeAppProjectMainFile(),
                files);
        String merged = AgentInstructions.merge(workspace.readText(fileName), generated);
        if (workspace.writeText(fileName, merged)) {
            sync.markLocalEdit(fileName);
            emitTranscript(TranscriptKind.SYSTEM,
                    "Instrucciones del agente preparadas: " + fileName);
        } else {
            emitTranscript(TranscriptKind.SYSTEM,
                    "No se pudo preparar el archivo de instrucciones " + fileName);
        }
    }

    private void startAgent() {
        SshTransport currentTransport = transport;
        if (!connected.get() || currentTransport == null || !currentTransport.isConnected()) {
            notifyError("SSH desconectado: no se puede iniciar el agente", null);
            return;
        }
        String command = profile.effectiveAgentCommand();
        if (command.isEmpty()) {
            notifyError("No hay comando de agente configurado", null);
            return;
        }
        AcpClient previous = acp;
        if (previous != null) {
            previous.stop();
            acp = null;
        }
        AcpClient client = new AcpClient(currentTransport, currentTransport.remoteProjectPath(),
                command,
                new AcpClient.Listener() {
                    @Override
                    public void onStateChanged(AcpClient.State state, String message) {
                        if (state == AcpClient.State.FAILED) {
                            maybeNotifyWindowsIssue(message);
                        }
                        notifyAgent(state, message);
                    }

                    @Override
                    public void onSessionReady(String sessionId) {
                        agentRestarts = 0;
                        emitTranscript(TranscriptKind.SYSTEM, "Sesión ACP lista");
                    }

                    @Override
                    public void onUpdate(JSONObject update) {
                        handleAgentUpdate(update);
                    }

                    @Override
                    public void onPermissionRequest(JSONObject params, AcpClient.PermissionResponder responder) {
                        handlePermissionRequest(params, responder);
                    }

                    @Override
                    public void onPromptFinished(String stopReason) {
                        emitTranscript(TranscriptKind.SYSTEM, "Turno terminado: " + stopReason);
                        if (sync != null) {
                            sync.requestSync();
                        }
                    }

                    @Override
                    public void onAgentStderr(String line) {
                        Log.d(TAG, "agente: " + line);
                    }

                    @Override
                    public void onProtocolMismatch(String line) {
                        emitTranscript(TranscriptKind.SYSTEM,
                                "El canal ACP devolvió texto que no es JSON-RPC: " + line);
                        maybeNotifyWindowsIssue(RemoteHostDiagnostics.acpNonJsonHint());
                    }

                    @Override
                    public void onClosed(int exitCode, String reason) {
                        if (!connected.get()) {
                            return;
                        }
                        SshTransport active = transport;
                        if (active == null || !active.isConnected()) {
                            handleConnectionLost("SSH desconectado");
                            return;
                        }
                        maybeNotifyWindowsIssue(reason);
                        notifyAgent(AcpClient.State.FAILED, reason);
                        scheduleAgentRestart();
                    }
                });
        acp = client;
        try {
            client.start();
            if (!client.isActive()) {
                notifyError("El agente no quedó listo; se reintentará", null);
                scheduleAgentRestart();
            }
        } catch (Exception error) {
            client.stop();
            if (acp == client) {
                acp = null;
            }
            notifyError("No se pudo iniciar el agente: " + safeMessage(error), error);
            scheduleAgentRestart();
        }
    }

    private void scheduleAgentRestart() {
        if (!connected.get() || shutdown.get() || agentRestarts >= 3) {
            return;
        }
        SshTransport currentTransport = transport;
        if (currentTransport == null || !currentTransport.isConnected()) {
            return;
        }
        agentRestarts++;
        long delay = 2000L * agentRestarts;
        emitTranscript(TranscriptKind.SYSTEM, "Reintentando el agente en " + (delay / 1000) + " s");
        executeNetwork(() -> {
            try {
                Thread.sleep(delay);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
            if (connected.get() && !shutdown.get()) {
                SshTransport active = transport;
                if (active != null && active.isConnected()) {
                    startAgent();
                }
            }
        });
    }

    private void handleAgentUpdate(JSONObject update) {
        String kind = update.optString("sessionUpdate", "");
        switch (kind) {
            case "agent_message_chunk":
                emitTranscript(TranscriptKind.AGENT, textOf(update.optJSONObject("content")));
                break;
            case "agent_thought_chunk":
                emitTranscript(TranscriptKind.THOUGHT, textOf(update.optJSONObject("content")));
                break;
            case "tool_call": {
                String title = update.optString("title", update.optString("toolCallId", "herramienta"));
                emitTranscript(TranscriptKind.TOOL, "▶ " + title);
                break;
            }
            case "tool_call_update": {
                String status = update.optString("status", "");
                if (!status.isEmpty()) {
                    emitTranscript(TranscriptKind.TOOL, "• " + status);
                }
                break;
            }
            case "plan":
                emitTranscript(TranscriptKind.TOOL, "Plan actualizado");
                break;
            default:
                Log.d(TAG, "update ACP: " + kind);
                break;
        }
        if (sync != null && (kind.startsWith("tool_call") || kind.equals("agent_message_chunk"))) {
            sync.requestSync();
        }
    }

    private void handlePermissionRequest(JSONObject params, AcpClient.PermissionResponder responder) {
        JSONObject toolCall = params.optJSONObject("toolCall");
        String title = toolCall == null
                ? "El agente solicita permiso"
                : toolCall.optString("title", "El agente solicita permiso");
        org.json.JSONArray options = params.optJSONArray("options");
        List<String> labels = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        if (options != null) {
            for (int i = 0; i < options.length(); i++) {
                JSONObject option = options.optJSONObject(i);
                if (option == null) {
                    continue;
                }
                ids.add(option.optString("optionId", ""));
                labels.add(option.optString("name", option.optString("kind", "Permitir")));
            }
        }
        if (listener != null) {
            listener.onPermissionRequest(new PermissionRequest(title, labels, ids, responder));
        } else {
            responder.cancel();
        }
    }

    private static String textOf(JSONObject content) {
        if (content == null) {
            return "";
        }
        return content.optString("text", "");
    }

    public void prompt(String text) {
        if (!connected.get()) {
            notifyError("Conecta SSH antes de enviar instrucciones", null);
            return;
        }
        AcpClient current = acp;
        if (current == null || !current.isActive()) {
            notifyError("El agente no está listo", null);
            return;
        }
        emitTranscript(TranscriptKind.USER, text);
        current.prompt(text);
    }

    public void cancelPrompt() {
        AcpClient current = acp;
        if (current != null) {
            current.cancel();
        }
    }

    public void reconnectAgent() {
        if (!isConnected()) {
            notifyError("Conecta SSH primero antes de iniciar el agente", null);
            return;
        }
        executeNetwork(() -> {
            AcpClient current = acp;
            acp = null;
            if (current != null) {
                current.stop();
            }
            agentRestarts = 0;
            windowsIssueNotified.set(false);
            startAgent();
        });
    }

    // ------------------------------------------------------------------
    // Sincronización
    // ------------------------------------------------------------------

    public void syncNow() {
        RemoteSyncEngine engine = sync;
        if (engine == null) {
            return;
        }
        executeNetwork(engine::syncNow);
    }

    public void markLocalEdit(String path) {
        RemoteSyncEngine engine = sync;
        if (engine != null && path != null) {
            engine.markLocalEdit(path);
        }
    }

    public void saveAndMarkLocalEdit(String path, String content) {
        if (path == null) {
            return;
        }
        executeLocalIo(() -> {
            RemoteWorkspace ws = workspace;
            RemoteSyncEngine engine = sync;
            if (ws == null || engine == null || !connected.get()) {
                return;
            }
            if (ws.writeText(path, content == null ? "" : content)) {
                engine.markLocalEdit(path);
                engine.requestSync();
            }
        });
    }

    public void acceptRemote(String path) {
        executeNetwork(() -> {
            RemoteSyncEngine engine = sync;
            if (engine == null) {
                notifyError("La sincronización no está activa", null);
                return;
            }
            try {
                engine.acceptRemote(path);
            } catch (Exception error) {
                notifyError("No se pudo aceptar la versión remota: " + safeMessage(error), error);
            }
        });
    }

    public void keepLocal(String path) {
        executeNetwork(() -> {
            RemoteSyncEngine engine = sync;
            if (engine == null) {
                notifyError("La sincronización no está activa", null);
                return;
            }
            try {
                engine.keepLocal(path);
            } catch (Exception error) {
                notifyError("No se pudo conservar la versión local: " + safeMessage(error), error);
            }
        });
    }

    public void uploadProject() {
        executeNetwork(() -> {
            try {
                RemoteSyncEngine engine = sync;
                RemoteWorkspace ws = workspace;
                if (engine == null || ws == null) {
                    return;
                }
                RemoteAgentRuntime.get().syncAppProjectToWorkspace(ws);
                RemoteSyncEngine.SyncReport report = engine.uploadProject();
                emitTranscript(TranscriptKind.SYSTEM, report.message);
            } catch (Exception error) {
                notifyError("No se pudo subir el proyecto: " + safeMessage(error), error);
            }
        });
    }

    // ------------------------------------------------------------------
    // Git
    // ------------------------------------------------------------------

    public void gitStatus() {
        executeNetwork(() -> {
            try {
                JGitEngine engine = requireGit();
                notifyGitStatus(engine.status(workspace.root()));
            } catch (Exception error) {
                notifyError("Git: " + safeMessage(error), error);
            }
        });
    }

    public void gitInit() {
        executeNetwork(() -> {
            try {
                JGitEngine engine = requireGit();
                engine.init(workspace.root());
                notifyGitStatus(engine.status(workspace.root()));
                emitTranscript(TranscriptKind.SYSTEM, "Repositorio Git inicializado");
            } catch (Exception error) {
                notifyError("Git: " + safeMessage(error), error);
            }
        });
    }

    public void gitClone(String url, String token) {
        executeNetwork(() -> {
            RemoteSyncEngine currentSync = sync;
            if (currentSync != null) {
                currentSync.pause();
            }
            try {
                JGitEngine engine = requireGit();
                if (token != null && !token.trim().isEmpty()) {
                    secureStore.put(profile.secretGitToken(), token.trim());
                }
                File root = workspace.root();
                // El espejo suele estar lleno por la sincronización previa;
                // JGit no clona sobre un directorio no vacío. La UI confirma
                // antes de llamar aquí, así que se puede vaciar.
                workspace.clear();
                GitEngine.Result result = engine.cloneRepository(url, root, token);
                emitTranscript(TranscriptKind.SYSTEM, result.message);
                notifyGitStatus(engine.status(root));
            } catch (Exception error) {
                notifyError("Git: " + safeMessage(error), error);
            } finally {
                if (currentSync != null) {
                    currentSync.resume();
                }
            }
        });
    }

    public void gitCommit(String message, String authorName, String authorEmail) {
        executeNetwork(() -> {
            try {
                JGitEngine engine = requireGit();
                GitEngine.Result staged = engine.stageAll(workspace.root());
                if (!staged.success) {
                    emitTranscript(TranscriptKind.SYSTEM, staged.message);
                    return;
                }
                GitEngine.Result commit = engine.commit(workspace.root(), message, authorName, authorEmail);
                emitTranscript(TranscriptKind.SYSTEM, commit.message);
                notifyGitStatus(engine.status(workspace.root()));
            } catch (Exception error) {
                notifyError("Git: " + safeMessage(error), error);
            }
        });
    }

    public void gitPush() {
        executeNetwork(() -> {
            try {
                JGitEngine engine = requireGit();
                GitEngine.Result result = engine.push(workspace.root());
                emitTranscript(TranscriptKind.SYSTEM, result.message);
                notifyGitStatus(engine.status(workspace.root()));
            } catch (Exception error) {
                notifyError("Git: " + safeMessage(error), error);
            }
        });
    }

    public void gitPull() {
        executeNetwork(() -> {
            try {
                JGitEngine engine = requireGit();
                GitEngine.Result result = engine.pull(workspace.root());
                emitTranscript(TranscriptKind.SYSTEM, result.message);
                if (result.conflicts != null && !result.conflicts.isEmpty()) {
                    emitTranscript(TranscriptKind.SYSTEM,
                            "Conflictos: " + android.text.TextUtils.join(", ", result.conflicts));
                }
                notifyGitStatus(engine.status(workspace.root()));
                if (sync != null) {
                    sync.requestSync();
                }
            } catch (Exception error) {
                notifyError("Git: " + safeMessage(error), error);
            }
        });
    }

    public void gitCheckout(String branch, boolean create) {
        executeNetwork(() -> {
            try {
                JGitEngine engine = requireGit();
                GitEngine.Result result = engine.checkout(workspace.root(), branch, create);
                emitTranscript(TranscriptKind.SYSTEM, result.message);
                notifyGitStatus(engine.status(workspace.root()));
            } catch (Exception error) {
                notifyError("Git: " + safeMessage(error), error);
            }
        });
    }

    private JGitEngine requireGit() throws GitEngine.GitException {
        JGitEngine engine = git;
        RemoteWorkspace ws = workspace;
        if (engine == null || ws == null || !isConnected()) {
            throw new GitEngine.GitException("La sesión no está conectada", null);
        }
        if (!JGitEngine.isSupported()) {
            throw new GitEngine.GitException("Git requiere Android 8 o superior", null);
        }
        return engine;
    }

    // ------------------------------------------------------------------
    // Eventos
    // ------------------------------------------------------------------

    /**
     * La UI puede destruirse mientras el hilo de red sigue emitiendo eventos.
     * Un listener que lanza una excepción no debe tumbar ese hilo ni la sesión.
     */
    private void dispatch(Runnable action) {
        if (listener == null) {
            return;
        }
        try {
            action.run();
        } catch (RuntimeException error) {
            Log.w(TAG, "El listener de la UI falló al recibir un evento", error);
        }
    }

    private void notifyConnection(SshTransport.State state, String message) {
        if (state == SshTransport.State.ERROR) {
            connected.set(false);
        }
        dispatch(() -> listener.onConnectionState(state, message));
    }

    private void notifyAgent(AcpClient.State state, String message) {
        dispatch(() -> listener.onAgentState(state, message));
    }

    private void notifySyncStatus(String message) {
        dispatch(() -> listener.onSyncStatus(message));
    }

    private void notifyRemoteFiles(List<String> paths) {
        dispatch(() -> listener.onRemoteFilesChanged(paths));
    }

    private void notifyConflicts(List<RemoteSyncEngine.Conflict> conflicts) {
        dispatch(() -> listener.onConflicts(conflicts));
    }

    private void notifyGitStatus(GitStatus status) {
        dispatch(() -> listener.onGitStatus(status));
    }

    private void notifyError(String message, Throwable error) {
        String text = message == null || message.trim().isEmpty()
                ? "Error inesperado"
                : message;
        Log.w(TAG, text, error);
        maybeNotifyWindowsIssue(text);
        dispatch(() -> listener.onError(text, error));
    }

    /**
     * Avisa una sola vez por conexión si el host es Win32-OpenSSH y el mensaje
     * corresponde a un síntoma de ForceCommand. Linux/macOS/Termux no se ven
     * afectados porque {@link #windowsHost} solo se activa con ese banner.
     */
    private void maybeNotifyWindowsIssue(String message) {
        if (!windowsHost || !RemoteHostDiagnostics.isWindowsCompatibilityIssue(message)) {
            return;
        }
        if (!windowsIssueNotified.compareAndSet(false, true)) {
            return;
        }
        String detail = message == null ? "" : message.trim();
        emitTranscript(TranscriptKind.SYSTEM,
                "Host Windows: se detectó una incompatibilidad de Win32-OpenSSH."
                        + " Abre la guía ACP/SSH, sección Windows nativo.");
        dispatch(() -> listener.onWindowsHostIssue(detail));
    }

    private void emitTranscript(TranscriptKind kind, String text) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        String clean = text.trim();
        dispatch(() -> listener.onTranscript(new TranscriptEvent(kind, clean)));
    }

    private static String safeMessage(Throwable error) {
        if (error == null) {
            return "error desconocido";
        }
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = error.getClass().getSimpleName();
        }
        return message;
    }

    /**
     * Detiene la sesión y los ejecutores. Es idempotente: llamarlo dos veces
     * (servicio destruido y actividad cerrada, por ejemplo) no lanza nada.
     */
    public void shutdown() {
        if (!shutdown.compareAndSet(false, true)) {
            return;
        }
        try {
            network.execute(() -> {
                connected.set(false);
                cleanupSession();
                emitTranscript(TranscriptKind.SYSTEM, "Sesión cerrada");
            });
        } catch (RejectedExecutionException error) {
            connected.set(false);
            cleanupSession();
        }
        network.shutdown();
        localIo.shutdown();
    }

    public List<String> excludes() {
        return Collections.unmodifiableList(RemotePaths.defaultExcludes());
    }
}
