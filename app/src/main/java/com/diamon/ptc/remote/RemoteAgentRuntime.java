package com.diamon.ptc.remote;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Punto único de acceso al agente remoto dentro del proceso.
 *
 * <p>La {@link RemoteAgentActivity} configura y abre la conexión; el panel
 * AGENTE de {@code MainActivity} envía instrucciones y muestra la
 * transcripción. El {@link RemoteAgentService} mantiene el proceso en primer
 * plano y {@code MainActivity} engancha su editor y proyecto para reflejar los
 * cambios en vivo.</p>
 */
public final class RemoteAgentRuntime {

    public static final String BUILD_LOG_FILE = "cpic_build_output.txt";
    private static final int MAX_TRANSCRIPT = 2000;
    private static final int MAX_PROJECT_SYNC_BYTES = 1024 * 1024;

    private static final RemoteAgentRuntime INSTANCE = new RemoteAgentRuntime();

    public interface ProjectBridge {
        String getActiveProjectName();

        /**
         * Identificador estable del proyecto dentro de su arquitectura. No
         * cambia cuando el usuario edita el nombre visible, así que el espejo
         * Git conserva su repositorio al renombrar.
         */
        default String getActiveProjectId() {
            return getActiveProjectName();
        }

        /** Lenguaje activo del proyecto: {@code C}, {@code ASM} o vacío. */
        default String getActiveProjectLanguage() {
            return "";
        }

        /** Arquitectura o familia activa; solo se usa como contexto del agente. */
        default String getActiveProjectArchitecture() {
            return "";
        }

        /** Archivo principal abierto en el editor, si se conoce. */
        default String getActiveProjectMainFile() {
            return "";
        }

        Map<String, String> snapshotProjectFiles();

        void applyRemoteProjectSync(Map<String, String> updatedFiles, List<String> deletedFiles);
    }

    public interface Listener {
        default void onConnectionState(SshTransport.State state, String message) {
        }

        default void onAgentState(AcpClient.State state, String message) {
        }

        default void onTranscript(RemoteAgentController.TranscriptEvent event) {
        }

        default void onSyncStatus(String message) {
        }

        default void onConflicts(List<RemoteSyncEngine.Conflict> conflicts) {
        }

        default void onPermissionRequest(RemoteAgentController.PermissionRequest request) {
        }

        default void onGitStatus(GitStatus status) {
        }

        default void onError(String message, Throwable error) {
        }

        /**
         * El host Windows mostró un síntoma de incompatibilidad con
         * Win32-OpenSSH (SFTP interceptado, ACP sin JSON o shell no POSIX).
         */
        default void onWindowsHostIssue(String message) {
        }
    }

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<RemoteAgentController.TranscriptEvent> transcript =
            Collections.synchronizedList(new ArrayList<>());
    private final EditorBridge editorBridge = new EditorBridge();
    private final Handler mainHandler = createMainHandler();
    private final Set<String> knownPaths = Collections.synchronizedSet(new LinkedHashSet<>());
    private final Map<String, String> pendingProjectUpdates =
            Collections.synchronizedMap(new LinkedHashMap<>());
    private final Set<String> pendingProjectDeletes =
            Collections.synchronizedSet(new LinkedHashSet<>());
    /** El siguiente volcado debe borrar las fuentes que no lleguen en el clon. */
    private boolean pendingProjectReplace = false;

    private volatile ProjectBridge projectBridge;
    private volatile RemoteAgentController controller;
    private volatile RemoteProfile profile;
    private volatile AcpClient.State lastAgentState = AcpClient.State.STOPPED;
    private volatile String lastStatus = "Desconectado";
    private volatile String lastBuildLog = "";
    private volatile boolean openInlineAgentPanel;

    private RemoteAgentRuntime() {
    }

    private static Handler createMainHandler() {
        try {
            Looper looper = Looper.getMainLooper();
            return looper == null ? null : new Handler(looper);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private void postToMain(Runnable task) {
        if (mainHandler != null) {
            mainHandler.post(task);
        } else {
            task.run();
        }
    }

    public static RemoteAgentRuntime get() {
        return INSTANCE;
    }

    public EditorBridge editor() {
        return editorBridge;
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public List<RemoteAgentController.TranscriptEvent> transcript() {
        synchronized (transcript) {
            return new ArrayList<>(transcript);
        }
    }

    /** Limpia por completo el historial de conversación y pensamiento del agente. */
    public void clearTranscript() {
        synchronized (transcript) {
            transcript.clear();
        }
    }

    public RemoteProfile profile() {
        return profile;
    }

    public String lastStatus() {
        return lastStatus;
    }

    public boolean isConnected() {
        RemoteAgentController current = controller;
        return current != null && current.isConnected();
    }

    public AcpClient.State lastAgentState() {
        return lastAgentState;
    }

    /**
     * {@code true} mientras el agente está resolviendo un turno. Se usa para no
     * cortar la conexión al expirar el pase Pro en mitad de una tarea.
     */
    public boolean isAgentBusy() {
        return lastAgentState == AcpClient.State.BUSY;
    }

    public boolean isApplyingRemoteEdit() {
        return editorBridge.isApplying();
    }

    public RemoteAgentController controller() {
        return controller;
    }

    // ------------------------------------------------------------------
    // Ciclo de vida
    // ------------------------------------------------------------------

    public void connect(Context context, RemoteProfile target) {
        this.profile = target;
        lastAgentState = AcpClient.State.STOPPED;
        clearTranscript();
        knownPaths.clear();
        pushStatus("Conectando…");

        RemoteAgentController current = controller;
        if (current != null) {
            current.shutdown();
            controller = null;
        }

        RemoteAgentService.start(context, target.id);
    }

    public void disconnect(Context context) {
        RemoteAgentController current = controller;
        if (current != null) {
            current.disconnect();
        }
        lastAgentState = AcpClient.State.STOPPED;
        RemoteAgentService.stop(context);
        pushStatus("Desconectado");
    }

    /** El servicio llama aquí cuando crea el controlador. */
    public void bindController(RemoteAgentController newController) {
        this.controller = newController;
        this.profile = newController.profile();
        newController.connect();
    }

    public void unbindController() {
        controller = null;
        lastAgentState = AcpClient.State.STOPPED;
        pushStatus("Desconectado");
    }

    public void notifyServiceStopped() {
        controller = null;
        lastAgentState = AcpClient.State.STOPPED;
        editorBridge.detach();
        pushStatus("Servicio detenido");
    }

    // ------------------------------------------------------------------
    // Operaciones
    // ------------------------------------------------------------------

    public void prompt(String text) {
        RemoteAgentController current = controller;
        if (current != null) {
            current.prompt(text);
        }
    }

    public void cancelPrompt() {
        RemoteAgentController current = controller;
        if (current != null) {
            current.cancelPrompt();
        }
    }

    public void reconnectAgent() {
        RemoteAgentController current = controller;
        if (current != null) {
            current.reconnectAgent();
        }
    }

    public void syncNow() {
        RemoteAgentController current = controller;
        if (current != null) {
            current.syncNow();
        }
    }

    public void uploadProject() {
        RemoteAgentController current = controller;
        if (current != null) {
            current.uploadProject();
        }
    }

    public void acceptRemote(String path) {
        RemoteAgentController current = controller;
        if (current != null) {
            current.acceptRemote(path);
        }
    }

    public void keepLocal(String path) {
        RemoteAgentController current = controller;
        if (current != null) {
            current.keepLocal(path);
        }
    }

    public void trustHostFingerprint(String fingerprint) {
        RemoteAgentController current = controller;
        if (current != null) {
            current.trustHostFingerprint(fingerprint);
        }
    }

    public void gitStatus() {
        RemoteAgentController current = controller;
        if (current != null) {
            current.gitStatus();
        }
    }

    public void gitInit() {
        RemoteAgentController current = controller;
        if (current != null) {
            current.gitInit();
        }
    }

    public void gitClone(String url, String token) {
        RemoteAgentController current = controller;
        if (current != null) {
            current.gitClone(url, token);
        }
    }

    public void gitCommit(String message, String authorName, String authorEmail) {
        RemoteAgentController current = controller;
        if (current != null) {
            current.gitCommit(message, authorName, authorEmail);
        }
    }

    public void gitPush() {
        RemoteAgentController current = controller;
        if (current != null) {
            current.gitPush();
        }
    }

    public void gitPull() {
        RemoteAgentController current = controller;
        if (current != null) {
            current.gitPull();
        }
    }

    public void gitCheckout(String branch, boolean create) {
        RemoteAgentController current = controller;
        if (current != null) {
            current.gitCheckout(branch, create);
        }
    }

    // ------------------------------------------------------------------
    // Editor y proyecto de la app
    // ------------------------------------------------------------------

    public void bindProjectBridge(ProjectBridge bridge) {
        this.projectBridge = bridge;
        flushPendingProjectSync();
    }

    public void unbindProjectBridge(ProjectBridge bridge) {
        if (this.projectBridge == bridge) {
            this.projectBridge = null;
        }
    }

    public void flushPendingProjectSync() {
        ProjectBridge bridge = projectBridge;
        if (bridge == null) {
            return;
        }
        final Map<String, String> updates;
        final List<String> deletes;
        final boolean replace;
        synchronized (pendingProjectUpdates) {
            if (pendingProjectUpdates.isEmpty() && pendingProjectDeletes.isEmpty()
                    && !pendingProjectReplace) {
                return;
            }
            updates = new LinkedHashMap<>(pendingProjectUpdates);
            pendingProjectUpdates.clear();
            deletes = new ArrayList<>(pendingProjectDeletes);
            pendingProjectDeletes.clear();
            replace = pendingProjectReplace;
            pendingProjectReplace = false;
        }
        postToMain(() -> {
            ProjectBridge current = projectBridge;
            if (current == null) {
                synchronized (pendingProjectUpdates) {
                    pendingProjectUpdates.putAll(updates);
                    pendingProjectDeletes.addAll(deletes);
                    pendingProjectReplace |= replace;
                }
                return;
            }
            if (replace) {
                // El clon se encoló sin puente activo: hasta ahora no se pudo
                // comparar con el proyecto anterior. Se borra todo lo que no
                // venga en el clon para no arrastrar fuentes ni includes.
                Map<String, String> previous = current.snapshotProjectFiles();
                if (previous != null) {
                    for (String fileName : previous.keySet()) {
                        if (!updates.containsKey(fileName) && !deletes.contains(fileName)) {
                            deletes.add(fileName);
                        }
                    }
                }
            }
            current.applyRemoteProjectSync(updates, deletes);
        });
    }

    public String activeAppProjectName() {
        ProjectBridge bridge = projectBridge;
        if (bridge == null) {
            return "";
        }
        String name = bridge.getActiveProjectName();
        return name == null ? "" : name.trim();
    }

    public String activeAppProjectId() {
        ProjectBridge bridge = projectBridge;
        if (bridge == null) {
            return "";
        }
        String id = bridge.getActiveProjectId();
        return id == null ? "" : id.trim();
    }

    public String activeAppProjectLanguage() {
        ProjectBridge bridge = projectBridge;
        if (bridge == null) {
            return "";
        }
        String language = bridge.getActiveProjectLanguage();
        return language == null ? "" : language.trim();
    }

    public String activeAppProjectArchitecture() {
        ProjectBridge bridge = projectBridge;
        if (bridge == null) {
            return "";
        }
        String architecture = bridge.getActiveProjectArchitecture();
        return architecture == null ? "" : architecture.trim();
    }

    public String activeAppProjectMainFile() {
        ProjectBridge bridge = projectBridge;
        if (bridge == null) {
            return "";
        }
        String mainFile = bridge.getActiveProjectMainFile();
        return mainFile == null ? "" : mainFile.trim();
    }

    public Map<String, String> snapshotAppProjectFiles() {
        ProjectBridge bridge = projectBridge;
        if (bridge == null) {
            return Collections.emptyMap();
        }
        Map<String, String> snapshot = bridge.snapshotProjectFiles();
        return snapshot == null ? Collections.emptyMap() : new LinkedHashMap<>(snapshot);
    }

    /** Copia los archivos activos de la app al espejo local para subirlos al host. */
    public int syncAppProjectToWorkspace(RemoteWorkspace workspace) {
        if (workspace == null) {
            return 0;
        }
        Map<String, String> files = snapshotAppProjectFiles();
        int count = 0;
        for (Map.Entry<String, String> entry : files.entrySet()) {
            String safePath = RemotePaths.sanitize(entry.getKey());
            if (safePath.isEmpty()) {
                continue;
            }
            String content = entry.getValue() == null ? "" : entry.getValue();
            if (workspace.writeText(safePath, content)) {
                knownPaths.add(safePath);
                workspace.markDirty(safePath, "");
                count++;
            }
        }
        String buildLog = lastBuildLog;
        if (buildLog != null && !buildLog.isEmpty()) {
            if (workspace.writeText(BUILD_LOG_FILE, buildLog)) {
                knownPaths.add(BUILD_LOG_FILE);
                workspace.markDirty(BUILD_LOG_FILE, "");
            }
        }
        return count;
    }

    /**
     * Guarda el log de compilación o ensamblado en el directorio de trabajo del
     * proyecto remoto para que el agente ACP tenga contexto inmediato.
     */
    public void publishBuildLog(String content) {
        String text = content == null ? "" : content;
        lastBuildLog = text;
        if (text.isEmpty()) {
            return;
        }
        RemoteAgentController current = controller;
        if (current != null && current.isConnected()) {
            knownPaths.add(BUILD_LOG_FILE);
            current.saveAndMarkLocalEdit(BUILD_LOG_FILE, text);
            RemoteAgentController.TranscriptEvent event = new RemoteAgentController.TranscriptEvent(
                    RemoteAgentController.TranscriptKind.SYSTEM,
                    "Log de compilación enviado al proyecto remoto: " + BUILD_LOG_FILE);
            postToMain(() -> {
                appendTranscript(event);
                dispatch(listener -> listener.onTranscript(event));
            });
        }
    }

    public String lastBuildLog() {
        return lastBuildLog;
    }

    public void requestInlineAgentPanel() {
        openInlineAgentPanel = true;
    }

    public boolean consumeOpenInlineAgentPanel() {
        boolean pending = openInlineAgentPanel;
        openInlineAgentPanel = false;
        return pending;
    }

    /** Exporta el proyecto activo de la app hacia un directorio Git local. */
    public int exportAppProjectToDirectory(File directory) {
        if (directory == null) {
            return 0;
        }
        if (!directory.exists() && !directory.mkdirs()) {
            return 0;
        }
        Map<String, String> files = snapshotAppProjectFiles();
        int count = 0;
        for (Map.Entry<String, String> entry : files.entrySet()) {
            String safePath = RemotePaths.sanitize(entry.getKey());
            if (safePath.isEmpty()) {
                continue;
            }
            try {
                File target = RemotePaths.resolveWithin(directory, safePath);
                File parent = target.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    continue;
                }
                String content = entry.getValue() == null ? "" : entry.getValue();
                try (FileOutputStream output = new FileOutputStream(target)) {
                    output.write(content.getBytes(StandardCharsets.UTF_8));
                }
                count++;
            } catch (IOException ignored) {
            }
        }
        return count;
    }

    /** Importa archivos fuente desde un directorio Git local hacia el proyecto de la app. */
    public int importDirectoryToAppProject(File directory) {
        Map<String, String> imported = collectSourceFilesFromDirectory(directory);
        if (!imported.isEmpty()) {
            queueOrApplyProjectSync(imported, Collections.emptyList());
            markLocalEdits(imported);
        }
        return imported.size();
    }

    /**
     * Reemplaza el proyecto activo con el contenido de un directorio Git.
     *
     * <p>Además de importar las fuentes del clon, elimina del editor las que
     * pertenecían al proyecto anterior. Así un clon no arrastra archivos ni
     * includes de otro proyecto.</p>
     */
    public int replaceAppProjectFromDirectory(File directory) {
        Map<String, String> imported = collectSourceFilesFromDirectory(directory);
        Map<String, String> previous = snapshotAppProjectFiles();
        List<String> deleted = new ArrayList<>();
        for (String fileName : previous.keySet()) {
            if (!imported.containsKey(fileName)) {
                deleted.add(fileName);
            }
        }
        queueOrApplyProjectSync(imported, deleted, true);
        markLocalEdits(imported);
        return imported.size();
    }

    private Map<String, String> collectSourceFilesFromDirectory(File directory) {
        Map<String, String> imported = new LinkedHashMap<>();
        if (directory == null || !directory.isDirectory()) {
            return imported;
        }
        RemotePaths.walkTree(directory, "", RemotePaths.defaultExcludes(), (file, relative) -> {
            if (!isSyncableSourceFile(relative) || file.length() > MAX_PROJECT_SYNC_BYTES) {
                return;
            }
            String content = readSmallTextFile(file);
            if (content != null) {
                imported.put(RemotePaths.baseName(relative), content);
            }
        });
        return imported;
    }

    private void markLocalEdits(Map<String, String> imported) {
        RemoteAgentController current = controller;
        if (current == null || !current.isConnected()) {
            return;
        }
        for (Map.Entry<String, String> entry : imported.entrySet()) {
            current.saveAndMarkLocalEdit(entry.getKey(), entry.getValue());
        }
    }

    /**
     * Engancha el editor al archivo remoto cuyo nombre base coincide con el
     * archivo activo. Devuelve la ruta remota o {@code null}.
     */
    public String bindEditor(EditText editor, String localFileName) {
        String path = findRemotePath(localFileName);
        if (path == null && isConnected()) {
            refreshKnownPaths();
            path = findRemotePath(localFileName);
        }
        if (path != null) {
            editorBridge.attach(editor, path);
        } else {
            editorBridge.detach();
        }
        return path;
    }

    public void unbindEditor() {
        editorBridge.detach();
    }

    /** Guarda el contenido editado en el espejo local y lo marca para subirlo al host. */
    public void onLocalEditorChange(String localFileName, String content) {
        if (editorBridge.isApplying() || localFileName == null) {
            return;
        }
        RemoteAgentController current = controller;
        if (current == null || !current.isConnected()) {
            return;
        }
        String path = findRemotePath(localFileName);
        if (path == null) {
            path = RemotePaths.sanitize(localFileName);
            if (path.isEmpty()) {
                return;
            }
            knownPaths.add(path);
        }
        current.saveAndMarkLocalEdit(path, content == null ? "" : content);
    }

    public String findRemotePath(String localFileName) {
        if (localFileName == null) {
            return null;
        }
        String wanted = RemotePaths.baseName(localFileName);
        synchronized (knownPaths) {
            if (knownPaths.contains(localFileName)) {
                return localFileName;
            }
            for (String path : knownPaths) {
                if (RemotePaths.baseName(path).equals(wanted)) {
                    return path;
                }
            }
        }
        return null;
    }

    private void queueOrApplyProjectSync(Map<String, String> updated, List<String> deleted) {
        queueOrApplyProjectSync(updated, deleted, false);
    }

    private void queueOrApplyProjectSync(Map<String, String> updated,
                                         List<String> deleted,
                                         boolean replace) {
        ProjectBridge bridge = projectBridge;
        if (bridge == null) {
            synchronized (pendingProjectUpdates) {
                pendingProjectUpdates.putAll(updated);
                pendingProjectDeletes.addAll(deleted);
                pendingProjectReplace |= replace;
            }
            return;
        }
        postToMain(() -> {
            ProjectBridge current = projectBridge;
            if (current != null) {
                current.applyRemoteProjectSync(updated, deleted);
            } else {
                // La actividad se destruyó entre el post y su ejecución: el
                // cambio queda pendiente para cuando se vuelva a enlazar.
                synchronized (pendingProjectUpdates) {
                    pendingProjectUpdates.putAll(updated);
                    pendingProjectDeletes.addAll(deleted);
                    pendingProjectReplace |= replace;
                }
            }
        });
    }

    public static boolean isSyncableSourceFile(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        String lower = path.toLowerCase(Locale.US);
        return lower.endsWith(".c")
                || lower.endsWith(".h")
                || lower.endsWith(".asm")
                || lower.endsWith(".inc");
    }

    private static String readSmallTextFile(File file) {
        try {
            byte[] data = new byte[(int) file.length()];
            try (FileInputStream input = new FileInputStream(file)) {
                int offset = 0;
                while (offset < data.length) {
                    int read = input.read(data, offset, data.length - offset);
                    if (read < 0) {
                        break;
                    }
                    offset += read;
                }
            }
            return new String(data, StandardCharsets.UTF_8);
        } catch (IOException error) {
            return null;
        }
    }

    private void applyToEditor(String path) {
        RemoteAgentController current = controller;
        if (current == null || current.workspace() == null) {
            return;
        }
        if (!editorBridge.isAttached() || !path.equals(editorBridge.openPath())) {
            return;
        }
        try {
            String content = current.workspace().readText(path);
            editorBridge.applyRemote(path, content, new EditorBridge.Callback() {
                @Override
                public void onRemoteApplied(String changedPath, int hunkCount) {
                    postToMain(() -> dispatch(listener ->
                            listener.onSyncStatus("Editor actualizado: " + changedPath)));
                }

                @Override
                public void onRemoteReloaded(String changedPath) {
                    postToMain(() -> dispatch(listener ->
                            listener.onSyncStatus("Editor recargado: " + changedPath)));
                }
            });
        } catch (RuntimeException error) {
            // El archivo pudo cambiar entre el aviso del watcher y la lectura.
            postToMain(() -> pushStatus("No se pudo actualizar el editor: " + path));
        }
    }

    // ------------------------------------------------------------------
    // Eventos del controlador
    // ------------------------------------------------------------------

    RemoteAgentController.Listener createControllerListener() {
        return new RemoteAgentController.Listener() {
            @Override
            public void onConnectionState(SshTransport.State state, String message) {
                if (state == SshTransport.State.DISCONNECTED || state == SshTransport.State.ERROR) {
                    lastAgentState = AcpClient.State.STOPPED;
                }
                postToMain(() -> {
                    pushStatus(message);
                    dispatch(listener -> listener.onConnectionState(state, message));
                });
            }

            @Override
            public void onAgentState(AcpClient.State state, String message) {
                lastAgentState = state == null ? AcpClient.State.STOPPED : state;
                postToMain(() -> dispatch(listener -> listener.onAgentState(state, message)));
            }

            @Override
            public void onTranscript(RemoteAgentController.TranscriptEvent event) {
                postToMain(() -> {
                    appendTranscript(event);
                    dispatch(listener -> listener.onTranscript(event));
                });
            }

            @Override
            public void onSyncStatus(String message) {
                postToMain(() -> {
                    pushStatus(message);
                    dispatch(listener -> listener.onSyncStatus(message));
                });
            }

            @Override
            public void onRemoteFilesChanged(List<String> paths) {
                RemoteAgentController active = controller;
                Map<String, String> projectUpdates = new LinkedHashMap<>();
                List<String> projectDeletes = new ArrayList<>();
                if (active != null && active.workspace() != null) {
                    RemoteWorkspace ws = active.workspace();
                    for (String path : paths) {
                        knownPaths.add(path);
                        if (!isSyncableSourceFile(path)) {
                            continue;
                        }
                        try {
                            File local = ws.resolve(path);
                            if (local.isFile() && local.length() <= MAX_PROJECT_SYNC_BYTES) {
                                String text = ws.readText(path);
                                if (text != null) {
                                    projectUpdates.put(RemotePaths.baseName(path), text);
                                }
                            } else if (!local.exists()) {
                                projectDeletes.add(RemotePaths.baseName(path));
                            }
                        } catch (IOException | RuntimeException ignored) {
                            // Un archivo que desaparece o cambia mientras se lee
                            // no debe tumbar el hilo de sincronización.
                        }
                    }
                }
                if (!projectUpdates.isEmpty() || !projectDeletes.isEmpty()) {
                    queueOrApplyProjectSync(projectUpdates, projectDeletes);
                }
                postToMain(() -> {
                    knownPaths.addAll(paths);
                    for (String path : paths) {
                        applyToEditor(path);
                    }
                });
            }

            @Override
            public void onConflicts(List<RemoteSyncEngine.Conflict> conflicts) {
                postToMain(() -> dispatch(listener -> listener.onConflicts(conflicts)));
            }

            @Override
            public void onPermissionRequest(RemoteAgentController.PermissionRequest request) {
                postToMain(() -> {
                    if (listeners.isEmpty()) {
                        request.cancel();
                        return;
                    }
                    dispatch(listener -> listener.onPermissionRequest(request));
                });
            }

            @Override
            public void onGitStatus(GitStatus status) {
                postToMain(() -> dispatch(listener -> listener.onGitStatus(status)));
            }

            @Override
            public void onError(String message, Throwable error) {
                postToMain(() -> {
                    pushStatus(message);
                    dispatch(listener -> listener.onError(message, error));
                });
            }

            @Override
            public void onWindowsHostIssue(String message) {
                postToMain(() -> {
                    pushStatus(message);
                    dispatch(listener -> listener.onWindowsHostIssue(message));
                });
            }
        };
    }

    void refreshKnownPaths() {
        RemoteAgentController current = controller;
        if (current == null || current.syncEngine() == null) {
            return;
        }
        knownPaths.clear();
        knownPaths.addAll(current.syncEngine().manifestIndex().keySet());
    }

    private void appendTranscript(RemoteAgentController.TranscriptEvent event) {
        if (event == null || event.text == null || event.text.isEmpty()) {
            return;
        }
        synchronized (transcript) {
            if (!transcript.isEmpty()
                    && (event.kind == RemoteAgentController.TranscriptKind.AGENT
                    || event.kind == RemoteAgentController.TranscriptKind.THOUGHT)) {
                int lastIndex = transcript.size() - 1;
                RemoteAgentController.TranscriptEvent previous = transcript.get(lastIndex);
                if (previous.kind == event.kind
                        && previous.text != null
                        && previous.text.length() + event.text.length() <= 16_384) {
                    transcript.set(lastIndex, new RemoteAgentController.TranscriptEvent(
                            event.kind, previous.text + event.text));
                    return;
                }
            }
            transcript.add(event);
            if (transcript.size() > MAX_TRANSCRIPT) {
                transcript.remove(0);
            }
        }
    }

    private void pushStatus(String status) {
        lastStatus = status;
    }

    private void dispatch(EventConsumer consumer) {
        for (Listener listener : listeners) {
            try {
                consumer.accept(listener);
            } catch (Exception ignored) {
                // Un listener roto no debe cortar el resto.
            }
        }
    }

    private interface EventConsumer {
        void accept(Listener listener);
    }

    /** Avisa a la UI de que la sesión cambió (usado por el servicio). */
    public void updateStatus(String status) {
        pushStatus(status);
    }
}
