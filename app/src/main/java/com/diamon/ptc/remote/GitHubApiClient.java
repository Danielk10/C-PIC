package com.diamon.ptc.remote;

import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Cliente ligero para la API REST de GitHub ({@code https://api.github.com}).
 *
 * <p>Se utiliza únicamente para verificar la sesión por token, obtener el perfil
 * y correo verificado del usuario, listar sus repositorios y crear repositorios
 * nuevos. Todas las operaciones Git reales ({@code clone}, {@code commit},
 * {@code push}, {@code pull}, {@code checkout}) las ejecuta {@link JGitEngine}.
 */
public final class GitHubApiClient {

    private static final String TAG = "GitHubApiClient";
    private static final String API_BASE = "https://api.github.com";
    private static final int TIMEOUT_MS = 15_000;
    private static final int MAX_BODY_BYTES = 2 * 1024 * 1024;
    private static final int GET_ATTEMPTS = 3;

    public static final class ApiException extends Exception {
        public final int statusCode;

        public ApiException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public ApiException(String message, Throwable cause) {
            super(message, cause);
            this.statusCode = -1;
        }
    }

    public static final class UserProfile {
        public final String login;
        public final String name;
        public final String email;

        public UserProfile(String login, String name, String email) {
            this.login = login == null ? "" : login;
            this.name = name == null ? "" : name;
            this.email = email == null ? "" : email;
        }
    }

    public static final class RepoInfo {
        public final String fullName;
        public final String cloneUrl;
        public final boolean isPrivate;
        public final String defaultBranch;

        public RepoInfo(String fullName, String cloneUrl, boolean isPrivate, String defaultBranch) {
            this.fullName = fullName == null ? "" : fullName;
            this.cloneUrl = cloneUrl == null ? "" : cloneUrl;
            this.isPrivate = isPrivate;
            this.defaultBranch = defaultBranch == null ? "main" : defaultBranch;
        }
    }

    private GitHubApiClient() {
    }

    public static UserProfile fetchUser(String token) throws ApiException {
        String cleanToken = requireToken(token);
        String body = request("GET", "/user", cleanToken, null);
        try {
            JSONObject user = new JSONObject(body);
            String login = user.optString("login", "");
            String name = user.optString("name", "");
            if ("null".equals(name)) {
                name = "";
            }
            String email = user.optString("email", "");
            if ("null".equals(email)) {
                email = "";
            }
            if (email.isEmpty()) {
                email = fetchPrimaryEmail(cleanToken);
            }
            return new UserProfile(login, name.isEmpty() ? login : name, email);
        } catch (JSONException error) {
            throw new ApiException("Respuesta inválida de GitHub", error);
        }
    }

    public static List<RepoInfo> listRepositories(String token) throws ApiException {
        String cleanToken = requireToken(token);
        String body = request("GET",
                "/user/repos?sort=updated&per_page=50&affiliation=owner,collaborator,organization_member",
                cleanToken, null);
        try {
            JSONArray array = new JSONArray(body);
            List<RepoInfo> repos = new ArrayList<>(array.length());
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                repos.add(parseRepo(item));
            }
            return repos;
        } catch (JSONException error) {
            throw new ApiException("No se pudo leer la lista de repositorios", error);
        }
    }

    public static RepoInfo createRepository(String token, String name, String description,
                                            boolean isPrivate) throws ApiException {
        return createRepository(token, name, description, isPrivate, true, null, null);
    }

    /**
     * Crea un repositorio y, si se pide, lo inicializa con README, plantilla de
     * {@code .gitignore} y licencia. GitHub genera esos archivos en el primer
     * commit cuando {@code auto_init} está activo.
     *
     * @param gitignoreTemplate plantilla de GitHub, por ejemplo {@code C};
     *                          {@code null} para omitirla.
     * @param licenseTemplate   clave de licencia de GitHub, por ejemplo
     *                          {@code mit}, {@code apache-2.0} o {@code gpl-3.0}.
     */
    public static RepoInfo createRepository(String token, String name, String description,
                                            boolean isPrivate, boolean autoInit,
                                            String gitignoreTemplate,
                                            String licenseTemplate) throws ApiException {
        String cleanToken = requireToken(token);
        if (name == null || name.trim().isEmpty()) {
            throw new ApiException(-1, "El nombre del repositorio está vacío");
        }
        try {
            JSONObject payload = new JSONObject();
            payload.put("name", name.trim());
            payload.put("private", isPrivate);
            if (description != null && !description.trim().isEmpty()) {
                payload.put("description", description.trim());
            }
            boolean withTemplates = autoInit
                    || !isBlank(gitignoreTemplate)
                    || !isBlank(licenseTemplate);
            payload.put("auto_init", withTemplates);
            if (withTemplates && !isBlank(gitignoreTemplate)) {
                payload.put("gitignore_template", gitignoreTemplate.trim());
            }
            if (withTemplates && !isBlank(licenseTemplate)) {
                payload.put("license_template", licenseTemplate.trim());
            }
            String body = request("POST", "/user/repos", cleanToken, payload.toString());
            return parseRepo(new JSONObject(body));
        } catch (JSONException error) {
            throw new ApiException("No se pudo crear el repositorio", error);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /**
     * Crea o actualiza un archivo de texto en el repositorio mediante la API
     * de contenidos. Se usa para añadir un {@code .gitignore} propio de C/ASM
     * cuando GitHub no ofrece una plantilla combinada.
     */
    public static void createFile(String token, String fullName, String path,
                                  String content, String branch, String message)
            throws ApiException {
        String cleanToken = requireToken(token);
        if (isBlank(fullName) || isBlank(path)) {
            throw new ApiException(-1, "Faltan datos del archivo");
        }
        try {
            JSONObject payload = new JSONObject();
            payload.put("message", isBlank(message) ? "Add " + path : message.trim());
            payload.put("content", Base64.encodeToString(
                    (content == null ? "" : content).getBytes(StandardCharsets.UTF_8),
                    Base64.NO_WRAP));
            if (!isBlank(branch)) {
                payload.put("branch", branch.trim());
            }
            request("PUT", "/repos/" + fullName.trim() + "/contents/" + encodePath(path),
                    cleanToken, payload.toString());
        } catch (JSONException error) {
            throw new ApiException("No se pudo preparar el archivo", error);
        }
    }

    private static String fetchPrimaryEmail(String token) {
        try {
            String body = request("GET", "/user/emails", token, null);
            JSONArray emails = new JSONArray(body);
            String fallback = "";
            for (int i = 0; i < emails.length(); i++) {
                JSONObject entry = emails.optJSONObject(i);
                if (entry == null) {
                    continue;
                }
                String email = entry.optString("email", "");
                if (email.isEmpty()) {
                    continue;
                }
                if (entry.optBoolean("primary", false)) {
                    return email;
                }
                if (fallback.isEmpty()) {
                    fallback = email;
                }
            }
            return fallback;
        } catch (Exception ignored) {
            // El token puede no incluir el scope user:email; no es fatal.
            return "";
        }
    }

    private static RepoInfo parseRepo(JSONObject item) {
        return new RepoInfo(
                item.optString("full_name", ""),
                item.optString("clone_url", ""),
                item.optBoolean("private", false),
                item.optString("default_branch", "main"));
    }

    private static String requireToken(String token) throws ApiException {
        if (token == null || token.trim().isEmpty()) {
            throw new ApiException(-1, "Falta el token de GitHub");
        }
        return token.trim();
    }

    /**
     * Reintenta solo lecturas idempotentes. Un POST/PUT no se repite para no
     * crear dos repositorios o dos commits si la respuesta se pierde.
     */
    private static String request(String method, String path, String token, String jsonBody)
            throws ApiException {
        int attempts = "GET".equals(method) ? GET_ATTEMPTS : 1;
        ApiException lastError = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                return requestOnce(method, path, token, jsonBody);
            } catch (ApiException error) {
                lastError = error;
                if (attempt >= attempts || !isRetryable(error.statusCode)) {
                    throw error;
                }
                Log.d(TAG, "Reintentando " + method + " " + path + " tras HTTP "
                        + error.statusCode);
            }
            try {
                Thread.sleep(500L * attempt);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new ApiException("Consulta a GitHub interrumpida", interrupted);
            }
        }
        throw (lastError == null
                ? new ApiException(-1, "Error desconocido de GitHub")
                : lastError);
    }

    private static boolean isRetryable(int statusCode) {
        return statusCode == -1 || statusCode == 502 || statusCode == 503 || statusCode == 504;
    }

    private static String requestOnce(String method, String path, String token, String jsonBody)
            throws ApiException {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(API_BASE + path);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            connection.setRequestProperty("User-Agent", "C-PIC-Android");

            if (jsonBody != null) {
                byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
            }

            int code = connection.getResponseCode();
            InputStream raw = code >= 200 && code < 300
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            String response = "";
            if (raw != null) {
                try (InputStream stream = raw) {
                    response = readFully(stream);
                }
            }

            if (code >= 200 && code < 300) {
                return response;
            }
            String message = extractGitHubMessage(response);
            if (message.isEmpty()) {
                message = rateLimitMessage(connection, code);
            }
            throw new ApiException(code,
                    message.isEmpty() ? "HTTP " + code : "HTTP " + code + ": " + message);
        } catch (ApiException error) {
            throw error;
        } catch (IOException error) {
            throw new ApiException("Error de red con GitHub: " + safeMessage(error), error);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String rateLimitMessage(HttpURLConnection connection, int code) {
        String remaining = connection.getHeaderField("X-RateLimit-Remaining");
        if ((code != 403 && code != 429) || !"0".equals(remaining)) {
            return "";
        }
        String reset = connection.getHeaderField("X-RateLimit-Reset");
        String detail = "";
        if (reset != null) {
            try {
                long epochSeconds = Long.parseLong(reset.trim());
                detail = " (se restablece a las "
                        + new SimpleDateFormat("HH:mm", Locale.getDefault())
                        .format(new Date(epochSeconds * 1000L)) + ")";
            } catch (NumberFormatException ignored) {
                // Cabecera no estándar: se omite la hora.
            }
        }
        return "Límite de la API de GitHub alcanzado" + detail;
    }

    /** Codifica cada segmento sin romper las barras separadoras. */
    private static String encodePath(String path) {
        String[] segments = path.trim().split("/");
        StringBuilder encoded = new StringBuilder();
        for (String segment : segments) {
            if (segment.isEmpty()) {
                continue;
            }
            if (encoded.length() > 0) {
                encoded.append('/');
            }
            try {
                encoded.append(URLEncoder.encode(segment, "UTF-8").replace("+", "%20"));
            } catch (UnsupportedEncodingException impossible) {
                encoded.append(segment);
            }
        }
        return encoded.toString();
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

    private static String extractGitHubMessage(String response) {
        if (response == null || response.isEmpty()) {
            return "";
        }
        try {
            JSONObject obj = new JSONObject(response);
            return obj.optString("message", "");
        } catch (JSONException ignored) {
            return "";
        }
    }

    private static String readFully(InputStream input) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = input.read(chunk)) != -1) {
            if (buffer.size() + read > MAX_BODY_BYTES) {
                throw new IOException("Respuesta de GitHub demasiado grande");
            }
            buffer.write(chunk, 0, read);
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }
}
