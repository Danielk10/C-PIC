package com.diamon.ptc.remote;

import android.util.Log;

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
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Cliente del Agent Client Protocol (ACP) sobre stdio de una sesión SSH.
 *
 * <p>ACP es JSON-RPC 2.0 con mensajes separados por saltos de línea. La app
 * actúa como cliente: lanza el adaptador del agente en el host remoto y este
 * pide permisos, lee/escribe archivos y emite {@code session/update} mientras
 * trabaja.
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

    private volatile State state = State.STOPPED;
    private volatile SshTransport.ShellChannel channel;
    private volatile Writer writer;
    private volatile String sessionId;
    private volatile String lastRpcError;
    private volatile Thread readerThread;
    private volatile Thread errorThread;
    private volatile boolean stopping;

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
        if (state == State.READY || state == State.BUSY) {
            return;
        }
        stopping = false;
        setState(State.STARTING, "Iniciando " + agentCommand);

        String command = "cd " + SshTransport.quote(workingDirectory)
                + " && exec " + agentCommand;
        channel = transport.openShell(command);
        channel.connect();

        try {
            InputStream input = channel.input();
            writer = new BufferedWriter(new OutputStreamWriter(channel.output(), StandardCharsets.UTF_8));
            startReaders(input, channel.errorInput());
        } catch (IOException error) {
            closeQuietly();
            setState(State.FAILED, "No se pudo abrir el canal ACP");
            throw new SshTransport.SshException("No se pudo abrir el canal ACP", error);
        }

        JSONObject clientInfo = new JSONObject();
        try {
            clientInfo.put("name", "C-PIC");
            clientInfo.put("version", "1.4.24");
        } catch (JSONException ignored) {
        }

        JSONObject capabilities = new JSONObject();
        try {
            JSONObject fs = new JSONObject();
            fs.put("readTextFile", true);
            fs.put("writeTextFile", true);
            capabilities.put("fs", fs);
            capabilities.put("terminal", false);
        } catch (JSONException ignored) {
        }

        JSONObject params = new JSONObject();
        try {
            params.put("protocolVersion", PROTOCOL_VERSION);
            params.put("clientCapabilities", capabilities);
            params.put("clientInfo", clientInfo);
        } catch (JSONException ignored) {
        }

        JSONObject result = request("initialize", params, DEFAULT_TIMEOUT_MS);
        if (result == null) {
            setState(State.FAILED, "El agente no respondió al initialize");
            closeQuietly();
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
        } catch (JSONException ignored) {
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
            setState(State.FAILED, message.toString());
            closeQuietly();
            return;
        }

        sessionId = session.optString("sessionId", "");
        if (sessionId.isEmpty()) {
            setState(State.FAILED, "Respuesta ACP sin sessionId");
            closeQuietly();
            return;
        }

        setState(State.READY, "Agente listo");
        if (listener != null) {
            listener.onSessionReady(sessionId);
        }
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
            if (listener != null) {
                listener.onStateChanged(state, "El agente no está listo");
            }
            return;
        }

        setState(State.BUSY, "Trabajando…");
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
            String stopReason = result == null ? "error" : result.optString("stopReason", "end_turn");
            setState(State.READY, "Listo");
            if (listener != null) {
                listener.onPromptFinished(stopReason);
            }
        });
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
        closeQuietly();
        setState(State.STOPPED, "Agente detenido");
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
            while ((line = reader.readLine()) != null && !stopping) {
                if (line.isEmpty()) {
                    continue;
                }
                try {
                    dispatch(new JSONObject(line));
                } catch (JSONException error) {
                    Log.w(TAG, "Mensaje ACP no es JSON: " + abbreviate(line));
                }
            }
        } catch (IOException error) {
            if (!stopping) {
                Log.w(TAG, "Canal ACP cerrado", error);
            }
        } finally {
            int exit = channel == null ? -1 : channel.exitStatus();
            failPending(new IOException("El canal ACP se cerró"));
            if (!stopping) {
                setState(State.FAILED, "El agente terminó inesperadamente");
                if (listener != null) {
                    listener.onClosed(exit, "El agente terminó inesperadamente");
                }
            }
        }
    }

    private void errorLoop(InputStream input) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null && !stopping) {
                Log.d(TAG, "agent stderr: " + line);
                if (listener != null) {
                    listener.onAgentStderr(line);
                }
            }
        } catch (IOException ignored) {
            // El canal se cerró junto con el agente.
        }
    }

    private void dispatch(JSONObject message) {
        String method = message.optString("method", null);
        if (method != null && !method.isEmpty()) {
            if (message.has("id")) {
                handleAgentRequest(message.optLong("id"), method, message.optJSONObject("params"));
            } else {
                handleNotification(method, message.optJSONObject("params"));
            }
            return;
        }

        long id = message.optLong("id", Long.MIN_VALUE);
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
            if (update != null && listener != null) {
                listener.onUpdate(update);
            }
            return;
        }
        Log.d(TAG, "Notificación ACP no manejada: " + method);
    }

    private void handleAgentRequest(long id, String method, JSONObject params) {
        if ("session/request_permission".equals(method)) {
            if (listener == null) {
                respondCancelled(id);
                return;
            }
            listener.onPermissionRequest(params == null ? new JSONObject() : params,
                    new PermissionResponder() {
                        private boolean answered;

                        @Override
                        public void select(String optionId) {
                            if (answered) {
                                return;
                            }
                            answered = true;
                            respondPermission(id, optionId);
                        }

                        @Override
                        public void cancel() {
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
    private void handleReadTextFile(long id, JSONObject params) {
        String path = params == null ? "" : params.optString("path", "");
        try {
            String content = transport.readProjectTextFile(path);
            respondResult(id, new JSONObject().put("content", content));
        } catch (Exception error) {
            respondError(id, -32603, "No se pudo leer " + path + ": " + error.getMessage());
        }
    }

    /** Sirve {@code fs/write_text_file}: escritura remota por SFTP. */
    private void handleWriteTextFile(long id, JSONObject params) {
        String path = params == null ? "" : params.optString("path", "");
        String content = params == null ? "" : params.optString("content", "");
        try {
            transport.writeProjectTextFile(path, content);
            respondResult(id, new JSONObject());
        } catch (Exception error) {
            respondError(id, -32603, "No se pudo escribir " + path + ": " + error.getMessage());
        }
    }

    private void respondResult(long id, JSONObject result) {
        try {
            send(new JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", id)
                    .put("result", result));
        } catch (JSONException error) {
            Log.e(TAG, "No se pudo responder el resultado", error);
        }
    }

    private void respondPermission(long id, String optionId) {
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

    private void respondCancelled(long id) {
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

    private void respondError(long id, int code, String message) {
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
            send(message);
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException error) {
            pending.remove(id);
            Log.w(TAG, "Timeout esperando " + method);
            return null;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            pending.remove(id);
            return null;
        } catch (ExecutionException error) {
            pending.remove(id);
            Throwable cause = error.getCause() == null ? error : error.getCause();
            Log.w(TAG, method + " falló: " + cause.getMessage());
            if (listener != null) {
                listener.onStateChanged(state, cause.getMessage());
            }
            return null;
        } catch (JSONException error) {
            pending.remove(id);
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

    private synchronized void send(JSONObject message) {
        Writer current = writer;
        if (current == null) {
            return;
        }
        try {
            current.write(message.toString());
            current.write("\n");
            current.flush();
        } catch (IOException error) {
            Log.e(TAG, "No se pudo escribir en el canal ACP", error);
        }
    }

    private void failPending(Throwable error) {
        for (Map.Entry<Long, CompletableFuture<JSONObject>> entry : pending.entrySet()) {
            entry.getValue().completeExceptionally(error);
        }
        pending.clear();
    }

    private void setState(State newState, String message) {
        state = newState;
        if (listener != null) {
            listener.onStateChanged(newState, message);
        }
    }

    private void closeQuietly() {
        writer = null;
        SshTransport.ShellChannel current = channel;
        channel = null;
        if (current != null) {
            try {
                current.close();
            } catch (Exception ignored) {
            }
        }
        sessionId = null;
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

    private static String abbreviate(String value) {
        return value.length() <= 200 ? value : value.substring(0, 200) + "…";
    }
}
