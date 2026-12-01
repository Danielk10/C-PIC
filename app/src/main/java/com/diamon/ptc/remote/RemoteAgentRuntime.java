package com.diamon.ptc.remote;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Punto único de acceso al agente remoto dentro del proceso.
 *
 * <p>La {@link RemoteAgentActivity} pide conexión, prompts y operaciones Git; el
 * {@link RemoteAgentService} mantiene el proceso en primer plano; y
 * {@code MainActivity} engancha su editor para reflejar los cambios en vivo.
 */
public final class RemoteAgentRuntime {

    private static final int MAX_TRANSCRIPT = 2000;

    private static final RemoteAgentRuntime INSTANCE = new RemoteAgentRuntime();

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
    }

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<RemoteAgentController.TranscriptEvent> transcript =
            Collections.synchronizedList(new ArrayList<>());
    private final EditorBridge editorBridge = new EditorBridge();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Set<String> knownPaths = Collections.synchronizedSet(new LinkedHashSet<>());

    private volatile RemoteAgentController controller;
    private volatile RemoteProfile profile;
    private volatile String lastStatus = "Desconectado";

    private RemoteAgentRuntime() {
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
        transcript.clear();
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
        pushStatus("Desconectado");
    }

    public void notifyServiceStopped() {
        controller = null;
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
    // Editor
    // ------------------------------------------------------------------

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

    /** Marca el archivo como editado por el usuario para subirlo en el próximo ciclo. */
    public void onLocalEditorChange(String localFileName) {
        if (editorBridge.isApplying()) {
            return;
        }
        String path = findRemotePath(localFileName);
        RemoteAgentController current = controller;
        if (path != null && current != null) {
            current.markLocalEdit(path);
        }
    }

    public String findRemotePath(String localFileName) {
        if (localFileName == null) {
            return null;
        }
        String wanted = RemotePaths.baseName(localFileName);
        synchronized (knownPaths) {
            for (String path : knownPaths) {
                if (RemotePaths.baseName(path).equals(wanted)) {
                    return path;
                }
            }
        }
        return null;
    }

    private void applyToEditor(String path) {
        RemoteAgentController current = controller;
        if (current == null || current.workspace() == null) {
            return;
        }
        if (!editorBridge.isAttached() || !path.equals(editorBridge.openPath())) {
            return;
        }
        String content = current.workspace().readText(path);
        editorBridge.applyRemote(path, content, new EditorBridge.Callback() {
            @Override
            public void onRemoteApplied(String changedPath, int hunkCount) {
                mainHandler.post(() -> dispatch(listener ->
                        listener.onSyncStatus("Editor actualizado: " + changedPath)));
            }

            @Override
            public void onRemoteReloaded(String changedPath) {
                mainHandler.post(() -> dispatch(listener ->
                        listener.onSyncStatus("Editor recargado: " + changedPath)));
            }
        });
    }

    // ------------------------------------------------------------------
    // Eventos del controlador
    // ------------------------------------------------------------------

    RemoteAgentController.Listener createControllerListener() {
        return new RemoteAgentController.Listener() {
            @Override
            public void onConnectionState(SshTransport.State state, String message) {
                mainHandler.post(() -> {
                    pushStatus(message);
                    dispatch(listener -> listener.onConnectionState(state, message));
                });
            }

            @Override
            public void onAgentState(AcpClient.State state, String message) {
                mainHandler.post(() -> dispatch(listener -> listener.onAgentState(state, message)));
            }

            @Override
            public void onTranscript(RemoteAgentController.TranscriptEvent event) {
                mainHandler.post(() -> {
                    appendTranscript(event);
                    dispatch(listener -> listener.onTranscript(event));
                });
            }

            @Override
            public void onSyncStatus(String message) {
                mainHandler.post(() -> {
                    pushStatus(message);
                    dispatch(listener -> listener.onSyncStatus(message));
                });
            }

            @Override
            public void onRemoteFilesChanged(List<String> paths) {
                mainHandler.post(() -> {
                    knownPaths.addAll(paths);
                    for (String path : paths) {
                        applyToEditor(path);
                    }
                });
            }

            @Override
            public void onConflicts(List<RemoteSyncEngine.Conflict> conflicts) {
                mainHandler.post(() -> dispatch(listener -> listener.onConflicts(conflicts)));
            }

            @Override
            public void onPermissionRequest(RemoteAgentController.PermissionRequest request) {
                mainHandler.post(() -> {
                    if (listeners.isEmpty()) {
                        request.cancel();
                        return;
                    }
                    dispatch(listener -> listener.onPermissionRequest(request));
                });
            }

            @Override
            public void onGitStatus(GitStatus status) {
                mainHandler.post(() -> dispatch(listener -> listener.onGitStatus(status)));
            }

            @Override
            public void onError(String message, Throwable error) {
                mainHandler.post(() -> {
                    pushStatus(message);
                    dispatch(listener -> listener.onError(message, error));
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
        transcript.add(event);
        if (transcript.size() > MAX_TRANSCRIPT) {
            transcript.remove(0);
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
