package com.diamon.ptc.remote;

import android.util.Log;

import com.diamon.ptc.BuildConfig;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Cliente del Agent Client Protocol (ACP) sobre stdio de una sesión SSH.
 *
 * <p>ACP es JSON-RPC 2.0 con mensajes separados por saltos de línea. La app
 * actúa como cliente: lanza el adaptador del agente en el host remoto y este
 * pide permisos, lee/escribe archivos y emite {@code session/update} mientras
 * trabaja.
 *
 * <p>El cliente es de un solo uso: cuando el canal se cierra o se llama a
 * {@link #stop()} no se reutiliza. Así se evita mezclar lecturas del agente
 * anterior con una sesión nueva y se garantiza que los hilos y el ejecutor
 * terminan siempre.
 *
 * <p>Referencia: especificación pública de ACP (Zed Industries), versión 1.
 */
public final class AcpClient {
    private static final String TAG = "AcpClient";

    public static final int PROTOCOL_VERSION = 1;
    private static final long DEFAULT_TIMEOUT_MS = 30_000;
    private static final long PROMPT_TIMEOUT_MS = 10 * 60_000;

    public enum State {
        STOPPED,
        STARTING,
        READY,
        BUSY,
        FAILED
    }

    public interface Listener {
        void onStateChanged(State state, String message);

        void onSessionReady(String sessionId);

        void onUpdate(JSONObject update);

        void onPermissionRequest(JSONObject params, PermissionResponder responder);

        void onPromptFinished(String stopReason);

        void onAgentStderr(String line);

        /**
         * El canal ACP devolvió una línea que no es JSON-RPC. No se cancela la
         * conexión: algunos agentes escriben un aviso y continúan. El aviso se
         * usa para diagnosticar el caso de Win32-OpenSSH con ForceCommand.
         */
        default void onProtocolMismatch(String line) {
        }

        void onClosed(int exitCode, String reason);
    }

    public interface PermissionResponder {
        void select(String optionId);

        void cancel();
    }

    private final SshTransport transport;
    private final String workingDirectory;
    private final String agentCommand;
    private final Listener listener;

    private final AtomicLong nextRequestId = new AtomicLong(0);
    private final Map<Long, CompletableFuture<JSONObject>> pending = new ConcurrentHashMap<>();
    private final ExecutorService dispatcher = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "acp-dispatch");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean failureNotified = new AtomicBoolean(false);

    private volatile State state = State.STOPPED;
    private volatile SshTransport.ShellChannel channel;
    private volatile Writer writer;
    private volatile String sessionId;
    private volatile String lastRpcError;
    private volatile String protocolNoise;
    private volatile boolean protocolNoiseReported;
    private volatile Thread readerThread;
    private volatile Thread errorThread;
    private volatile boolean stopping;
    private volatile boolean closed;

    public AcpClient(SshTransport transport,
                     String workingDirectory,
                     String agentCommand,
                     Listener listener) {
        this.transport = transport;
        this.workingDirectory = workingDirectory;
        this.agentCommand = agentCommand;
        this.listener = listener;
    }

    public State getState() {
        return state;
    }

    public String getSessionId() {
        return sessionId;
    }

    public synchronized void start() throws SshTransport.SshException {
        if (state == State.READY || state == State.BUSY || state == State.STARTING) {
            return;
        }
        if (closed) {
            throw new SshTransport.SshException("El cliente ACP ya está cerrado", null);
        }
        stopping = false;
        failureNotified.set(false);
        lastRpcError = null;
        protocolNoise = null;
        protocolNoiseReported = false;
        setState(State.STARTING, "Iniciando " + agentCommand);

        SshTransport.ShellChannel newChannel = null;
        try {
            String command = "cd " + SshTransport.quote(workingDirectory)
                    + " && exec " + agentCommand;
            newChannel = transport.openShell(command);
            channel = newChannel;
            newChannel.connect();

            InputStream input = newChannel.input();
            writer = new BufferedWriter(
                    new OutputStreamWriter(newChannel.output(), StandardCharsets.UTF_8));
            startReaders(input, newChannel.errorInput());
        } catch (SshTransport.SshException | IOException | RuntimeException error) {
            closeChannel(newChannel);
            channel = null;
            writer = null;
            closed = true;
            shutdownDispatcher();
            setState(State.FAILED, "No se pudo abrir el canal ACP");
            throw new SshTransport.SshException(
                    "No se pudo abrir el canal ACP: " + safeMessage(error), error);
        }

        JSONObject clientInfo = new JSONObject();
        JSONObject capabilities = new JSONObject();
        JSONObject params = new JSONObject();
        try {
            clientInfo.put("name", "C-PIC");
            clientInfo.put("version", BuildConfig.VERSION_NAME);

            JSONObject fs = new JSONObject();
            fs.put("readTextFile", true);
            fs.put("writeTextFile", true);
            capabilities.put("fs", fs);
            capabilities.put("terminal", false);

            params.put("protocolVersion", PROTOCOL_VERSION);
            params.put("clientCapabilities", capabilities);
            params.put("clientInfo", clientInfo);
        } catch (JSONException error) {
            failStart("No se pudo preparar el initialize ACP");
            throw new SshTransport.SshException("No se pudo preparar el initialize ACP", error);
        }

        JSONObject result = request("initialize", params, DEFAULT_TIMEOUT_MS);
        if (result == null) {
            String detail = lastRpcError;
            StringBuilder message = new StringBuilder(detail == null || detail.isEmpty()
                    ? "El agente no respondió al initialize"
                    : "El agente no respondió al initialize: " + detail);
            String noise = protocolNoise;
            if (noise != null) {
                message.append(". Texto recibido que no es JSON-RPC: \"")
                        .append(noise)
                        .append("\".")
                        .append(RemoteHostDiagnostics.acpNonJsonHint());
            }
            failStart(message.toString());
            return;
        }
        JSONArray authMethods = result.optJSONArray("authMethods");
        if (authMethods != null && authMethods.length() > 0) {
            Log.d(TAG, "El agente ofrece " + authMethods.length() + " métodos de autenticación");
        }

        JSONObject sessionParams = new JSONObject();
        try {
            sessionParams.put("cwd", workingDirectory);
            sessionParams.put("mcpServers", new JSONArray());
        } catch (JSONException error) {
            failStart("No se pudo preparar la sesión ACP");
            return;
        }

        JSONObject session = request("session/new", sessionParams, DEFAULT_TIMEOUT_MS);
        if (session == null) {
            String detail = lastRpcError;
            StringBuilder message = new StringBuilder("El agente no creó la sesión ACP");
            if (detail != null && !detail.isEmpty()) {
                message.append(": ").append(detail);
            }
            boolean authProblem = detail != null && detail.startsWith("Autenticación requerida");
            if (authProblem || (authMethods != null && authMethods.length() > 0)) {
                message.append(". ").append(authHint(agentCommand));
            }
            failStart(message.toString());
            return;
        }

        sessionId = session.optString("sessionId", "");
        if (sessionId.isEmpty()) {
            failStart("Respuesta ACP sin sessionId");
            return;
        }

        setState(State.READY, "Agente listo");
        safeSessionReady(sessionId);
    }

    public void prompt(String text) {
        if (text == null) {
            return;
        }
        final String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        if (!isReady()) {
            safeStateChanged(state, "El agente no está listo");
            return;
        }

        setState(State.BUSY, "Trabajando…");
        try {
            dispatcher.execute(() -> {
                JSONObject params = new JSONObject();
                try {
                    params.put("sessionId", sessionId);
                    JSONArray prompt = new JSONArray();
                    JSONObject block = new JSONObject();
                    block.put("type", "text");
                    block.put("text", trimmed);
                    prompt.put(block);
                    params.put("prompt", prompt);
                } catch (JSONException error) {
                    setState(State.READY, "No se pudo preparar el prompt");
                    return;
                }

                JSONObject result = request("session/prompt", params, PROMPT_TIMEOUT_MS);
                if (stopping || state == State.FAILED) {
                    return;
                }
                String stopReason = result == null
                        ? (lastRpcError == null ? "error" : lastRpcError)
                        : result.optString("stopReason", "end_turn");
                setState(State.READY, "Listo");
                safePromptFinished(stopReason);
            });
        } catch (RejectedExecutionException error) {
            setState(State.FAILED, "El cliente ACP está cerrado");
        }
    }

    public void cancel() {
        String currentSession = sessionId;
        if (currentSession == null) {
            return;
        }
        JSONObject params = new JSONObject();
        try {
            params.put("sessionId", currentSession);
        } catch (JSONException ignored) {
        }
        notify("session/cancel", params);
    }

    public boolean isReady() {
        return state == State.READY && sessionId != null;
    }

    /** {@code true} mientras el agente tenga una sesión viva, aunque esté ocupado. */
    public boolean isActive() {
        return (state == State.READY || state == State.BUSY) && sessionId != null;
    }

    public void stop() {
        stopping = true;
        failureNotified.set(true);
        closed = true;
        closeQuietly();
        shutdownDispatcher();
        setState(State.STOPPED, "Agente detenido");
        failPending(new IOException("Cliente ACP detenido"));
    }

    // ------------------------------------------------------------------
    // Transporte JSON-RPC
    // ------------------------------------------------------------------

    private void startReaders(InputStream stdout, InputStream stderr) {
        readerThread = new Thread(() -> readLoop(stdout), "acp-stdout");
        readerThread.setDaemon(true);
        readerThread.start();

        if (stderr != null) {
            errorThread = new Thread(() -> errorLoop(stderr), "acp-stderr");
            errorThread.setDaemon(true);
            errorThread.start();
        }
    }

    private void readLoop(InputStream input) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while (!stopping && (line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    continue;
                }
                try {
                    dispatch(new JSONObject(line));
                } catch (JSONException error) {
                    String sample = abbreviate(line);
                    if (protocolNoise == null) {
                        protocolNoise = sample;
                    }
                    if (!protocolNoiseReported) {
                        protocolNoiseReported = true;
                        safeProtocolMismatch(sample);
                    }
                    Log.w(TAG, "Mensaje ACP no es JSON: " + sample);
                } catch (RuntimeException error) {
                    // Un mensaje con una forma inesperada no debe matar al lector
                    // ni dejar la sesión sin respuestas.
                    Log.w(TAG, "Mensaje ACP inválido: " + abbreviate(line), error);
                }
            }
        } catch (IOException error) {
            if (!stopping) {
                Log.w(TAG, "Canal ACP cerrado", error);
            }
        } catch (RuntimeException error) {
            if (!stopping) {
                Log.e(TAG, "Fallo inesperado leyendo el canal ACP", error);
            }
        } finally {
            SshTransport.ShellChannel current = channel;
            int exit = -1;
            if (current != null) {
                try {
                    exit = current.exitStatus();
                } catch (RuntimeException ignored) {
                }
            }
            failPending(new IOException("El canal ACP se cerró"));
            closed = true;
            shutdownDispatcher();
            if (!stopping) {
                stopping = true;
                closeQuietly();
                StringBuilder reason = new StringBuilder("El agente terminó inesperadamente");
                String noise = protocolNoise;
                if (noise != null) {
                    reason.append(". Texto recibido que no es JSON-RPC: \"")
                            .append(noise)
                            .append("\".")
                            .append(RemoteHostDiagnostics.acpNonJsonHint());
                }
                setState(State.FAILED, reason.toString());
                if (failureNotified.compareAndSet(false, true)) {
                    safeClosed(exit, reason.toString());
                }
            }
        }
    }

    private void errorLoop(InputStream input) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while (!stopping && (line = reader.readLine()) != null) {
                Log.d(TAG, "agent stderr: " + line);
                safeAgentStderr(line);
            }
        } catch (IOException ignored) {
            // El canal se cerró junto con el agente.
        } catch (RuntimeException error) {
            if (!stopping) {
                Log.w(TAG, "Fallo leyendo stderr del agente", error);
            }
        }
    }

    private void dispatch(JSONObject message) {
        String method = message.optString("method", "");
        Object rawId = message.opt("id");
        boolean hasId = rawId != null && rawId != JSONObject.NULL;

        if (!method.isEmpty()) {
            if (hasId) {
                handleAgentRequest(rawId, method, message.optJSONObject("params"));
            } else {
                handleNotification(method, message.optJSONObject("params"));
            }
            return;
        }

        if (!hasId) {
            return;
        }
        long id;
        Object raw = message.opt("id");
        if (raw instanceof Number) {
            id = ((Number) raw).longValue();
        } else {
            try {
                id = Long.parseLong(String.valueOf(raw));
            } catch (NumberFormatException error) {
                Log.w(TAG, "Respuesta ACP con id no numérico: " + raw);
                return;
            }
        }
        CompletableFuture<JSONObject> future = pending.remove(id);
        if (future == null) {
            return;
        }
        JSONObject error = message.optJSONObject("error");
        if (error != null) {
            String rpcMessage = error.optString("message", "Error ACP");
            int code = error.optInt("code", 0);
            // -32000 es el código estándar de ACP para "auth_required".
            lastRpcError = (code == -32000 ? "Autenticación requerida: " : "") + rpcMessage;
            future.completeExceptionally(new IOException(lastRpcError));
        } else {
            JSONObject result = message.optJSONObject("result");
            future.complete(result == null ? new JSONObject() : result);
        }
    }

    private void handleNotification(String method, JSONObject params) {
        if ("session/update".equals(method) && params != null) {
            JSONObject update = params.optJSONObject("update");
            if (update != null) {
                safeUpdate(update);
            }
            return;
        }
        Log.d(TAG, "Notificación ACP no manejada: " + method);
    }

    private void handleAgentRequest(Object id, String method, JSONObject params) {
        if ("session/request_permission".equals(method)) {
            if (listener == null) {
                respondCancelled(id);
                return;
            }
            safePermissionRequest(params == null ? new JSONObject() : params,
                    new PermissionResponder() {
                        private boolean answered;

                        @Override
                        public synchronized void select(String optionId) {
                            if (answered) {
                                return;
                            }
                            answered = true;
                            respondPermission(id, optionId);
                        }

                        @Override
                        public synchronized void cancel() {
                            if (answered) {
                                return;
                            }
                            answered = true;
                            respondCancelled(id);
                        }
                    });
            return;
        }

        if ("fs/read_text_file".equals(method)) {
            handleReadTextFile(id, params);
            return;
        }
        if ("fs/write_text_file".equals(method)) {
            handleWriteTextFile(id, params);
            return;
        }

        respondError(id, -32601, "Método no soportado: " + method);
    }

    /**
     * Sirve {@code fs/read_text_file}: el agente pide un archivo del proyecto
     * remoto y la app lo lee por SFTP. La ruta se valida contra la raíz del
     * proyecto en {@link SshTransport#readProjectTextFile(String)}.
     */
    private void handleReadTextFile(Object id, JSONObject params) {
        String path = params == null ? "" : params.optString("path", "");
        try {
            String content = transport.readProjectTextFile(path);
            respondResult(id, new JSONObject().put("content", content));
        } catch (Exception error) {
            respondError(id, -32603, "No se pudo leer " + path + ": " + safeMessage(error));
        }
    }

    /** Sirve {@code fs/write_text_file}: escritura remota por SFTP. */
    private void handleWriteTextFile(Object id, JSONObject params) {
        String path = params == null ? "" : params.optString("path", "");
        String content = params == null ? "" : params.optString("content", "");
        try {
            transport.writeProjectTextFile(path, content);
            respondResult(id, new JSONObject());
        } catch (Exception error) {
            respondError(id, -32603, "No se pudo escribir " + path + ": " + safeMessage(error));
        }
    }

    private void respondResult(Object id, JSONObject result) {
        try {
            send(new JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", id)
                    .put("result", result));
        } catch (JSONException error) {
            Log.e(TAG, "No se pudo responder el resultado", error);
        }
    }

    private void respondPermission(Object id, String optionId) {
        try {
            JSONObject outcome = new JSONObject();
            outcome.put("outcome", "selected");
            outcome.put("optionId", optionId);
            JSONObject result = new JSONObject();
            result.put("outcome", outcome);
            send(new JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", id)
                    .put("result", result));
        } catch (JSONException error) {
            Log.e(TAG, "No se pudo responder el permiso", error);
        }
    }

    private void respondCancelled(Object id) {
        try {
            JSONObject outcome = new JSONObject();
            outcome.put("outcome", "cancelled");
            JSONObject result = new JSONObject();
            result.put("outcome", outcome);
            send(new JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", id)
                    .put("result", result));
        } catch (JSONException error) {
            Log.e(TAG, "No se pudo cancelar el permiso", error);
        }
    }

    private void respondError(Object id, int code, String message) {
        try {
            send(new JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", id)
                    .put("error", new JSONObject().put("code", code).put("message", message)));
        } catch (JSONException error) {
            Log.e(TAG, "No se pudo responder el error", error);
        }
    }

    private JSONObject request(String method, JSONObject params, long timeoutMs) {
        lastRpcError = null;
        if (writer == null || channel == null) {
            lastRpcError = "Canal ACP no disponible";
            return null;
        }
        long id = nextRequestId.incrementAndGet();
        CompletableFuture<JSONObject> future = new CompletableFuture<>();
        pending.put(id, future);
        try {
            JSONObject message = new JSONObject();
            message.put("jsonrpc", "2.0");
            message.put("id", id);
            message.put("method", method);
            if (params != null) {
                message.put("params", params);
            }
            if (!send(message)) {
                pending.remove(id);
                return null;
            }
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException error) {
            pending.remove(id);
            lastRpcError = "Tiempo de espera agotado en " + method;
            Log.w(TAG, "Timeout esperando " + method);
            return null;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            pending.remove(id);
            lastRpcError = "Operación interrumpida";
            return null;
        } catch (ExecutionException error) {
            pending.remove(id);
            Throwable cause = error.getCause() == null ? error : error.getCause();
            lastRpcError = safeMessage(cause);
            Log.w(TAG, method + " falló: " + safeMessage(cause));
            if (listener != null) {
                safeStateChanged(state, safeMessage(cause));
            }
            return null;
        } catch (JSONException error) {
            pending.remove(id);
            lastRpcError = "No se pudo serializar " + method;
            Log.e(TAG, "No se pudo serializar " + method, error);
            return null;
        }
    }

    private void notify(String method, JSONObject params) {
        try {
            JSONObject message = new JSONObject();
            message.put("jsonrpc", "2.0");
            message.put("method", method);
            if (params != null) {
                message.put("params", params);
            }
            send(message);
        } catch (JSONException error) {
            Log.e(TAG, "No se pudo enviar " + method, error);
        }
    }

    /**
     * Envía un mensaje. Si el canal ya no escribe, cierra la sesión y falla las
     * peticiones pendientes para que nadie espere el timeout completo.
     */
    private synchronized boolean send(JSONObject message) {
        Writer current = writer;
        if (current == null) {
            return false;
        }
        try {
            current.write(message.toString());
            current.write("\n");
            current.flush();
            return true;
        } catch (IOException error) {
            Log.e(TAG, "No se pudo escribir en el canal ACP", error);
            handleTransportFailure("Se perdió la conexión con el agente", error);
            return false;
        }
    }

    private void handleTransportFailure(String reason, Throwable error) {
        if (stopping) {
            return;
        }
        State previous = state;
        stopping = true;
        closed = true;
        closeQuietly();
        failPending(new IOException(reason, error));
        setState(State.FAILED, reason);
        // Durante start() el controlador recibe la excepción y decide el
        // reintento; no se duplica el aviso de cierre.
        if (previous != State.STARTING && failureNotified.compareAndSet(false, true)) {
            safeClosed(-1, reason);
        }
    }

    private void failPending(Throwable error) {
        for (Map.Entry<Long, CompletableFuture<JSONObject>> entry : pending.entrySet()) {
            entry.getValue().completeExceptionally(error);
        }
        pending.clear();
    }

    private void failStart(String message) {
        stopping = true;
        closed = true;
        failPending(new IOException(message));
        closeQuietly();
        shutdownDispatcher();
        setState(State.FAILED, message);
    }

    /** El cliente es de un solo uso: al cerrarse no debe quedar ningún hilo. */
    private void shutdownDispatcher() {
        dispatcher.shutdownNow();
    }

    private void setState(State newState, String message) {
        state = newState;
        safeStateChanged(newState, message);
    }

    private void closeQuietly() {
        writer = null;
        SshTransport.ShellChannel current = channel;
        channel = null;
        sessionId = null;
        closeChannel(current);
    }

    private static void closeChannel(SshTransport.ShellChannel current) {
        if (current == null) {
            return;
        }
        try {
            current.close();
        } catch (RuntimeException error) {
            Log.w(TAG, "Error cerrando el canal ACP", error);
        }
    }

    // ------------------------------------------------------------------
    // Notificaciones seguras al listener
    // ------------------------------------------------------------------

    private void safeStateChanged(State newState, String message) {
        if (listener == null) {
            return;
        }
        try {
            listener.onStateChanged(newState, message);
        } catch (RuntimeException error) {
            Log.w(TAG, "Listener ACP falló en onStateChanged", error);
        }
    }

    private void safeSessionReady(String id) {
        if (listener == null) {
            return;
        }
        try {
            listener.onSessionReady(id);
        } catch (RuntimeException error) {
            Log.w(TAG, "Listener ACP falló en onSessionReady", error);
        }
    }

    private void safeUpdate(JSONObject update) {
        if (listener == null) {
            return;
        }
        try {
            listener.onUpdate(update);
        } catch (RuntimeException error) {
            Log.w(TAG, "Listener ACP falló en onUpdate", error);
        }
    }

    private void safePermissionRequest(JSONObject params, PermissionResponder responder) {
        if (listener == null) {
            responder.cancel();
            return;
        }
        try {
            listener.onPermissionRequest(params, responder);
        } catch (RuntimeException error) {
            Log.w(TAG, "Listener ACP falló en onPermissionRequest", error);
            responder.cancel();
        }
    }

    private void safePromptFinished(String stopReason) {
        if (listener == null) {
            return;
        }
        try {
            listener.onPromptFinished(stopReason);
        } catch (RuntimeException error) {
            Log.w(TAG, "Listener ACP falló en onPromptFinished", error);
        }
    }

    private void safeAgentStderr(String line) {
        if (listener == null) {
            return;
        }
        try {
            listener.onAgentStderr(line);
        } catch (RuntimeException error) {
            Log.w(TAG, "Listener ACP falló en onAgentStderr", error);
        }
    }

    private void safeProtocolMismatch(String line) {
        if (listener == null) {
            return;
        }
        try {
            listener.onProtocolMismatch(line);
        } catch (RuntimeException error) {
            Log.w(TAG, "Listener ACP falló en onProtocolMismatch", error);
        }
    }

    private void safeClosed(int exitCode, String reason) {
        if (listener == null) {
            return;
        }
        try {
            listener.onClosed(exitCode, reason);
        } catch (RuntimeException error) {
            Log.w(TAG, "Listener ACP falló en onClosed", error);
        }
    }

    /**
     * Pista de inicio de sesión según el adaptador. OpenCode y Antigravity
     * reutilizan credenciales guardadas en el host, así que la app no
     * transporta contraseñas de proveedores: solo indica el comando correcto.
     */
    private static String authHint(String command) {
        String lower = command == null ? "" : command.toLowerCase(java.util.Locale.US);
        if (lower.contains("opencode")) {
            return "Ejecuta `opencode auth login` en el host y vuelve a conectar.";
        }
        if (lower.contains("agy")) {
            return "Ejecuta `agy acp --login` en el host y vuelve a conectar.";
        }
        if (lower.contains("gemini")) {
            return "Ejecuta `gemini` en el host y completa el inicio de sesión.";
        }
        if (lower.contains("claude")) {
            return "Inicia sesión con `claude` en el host y vuelve a conectar.";
        }
        if (lower.contains("codex")) {
            return "Inicia sesión con `codex` en el host y vuelve a conectar.";
        }
        return "Inicia sesión del agente en el host y vuelve a conectar.";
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

    private static String abbreviate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 200 ? value : value.substring(0, 200) + "…";
    }
}
