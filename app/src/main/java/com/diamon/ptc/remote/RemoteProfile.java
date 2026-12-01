package com.diamon.ptc.remote;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.UUID;

/**
 * Perfil de conexión a un host donde vive el agente.
 *
 * <p>No guarda secretos: las contraseñas, passphrases y tokens se referencian
 * por nombre mediante {@link SecureStore}. El campo {@link #keyAlias} apunta a
 * la clave privada SSH cifrada.
 */
public final class RemoteProfile {

    public enum AuthMode {
        PASSWORD,
        PRIVATE_KEY
    }

    /** Adaptadores ACP conocidos. El comando se puede sobrescribir. */
    public enum AgentKind {
        CODEX_ACP("codex-acp"),
        CLAUDE_ACP("claude-code-acp"),
        GEMINI_ACP("gemini --experimental-acp"),
        ANTIGRAVITY_ACP("agy acp"),
        OPENCODE_ACP("opencode acp"),
        CUSTOM("");

        public final String defaultCommand;

        AgentKind(String defaultCommand) {
            this.defaultCommand = defaultCommand;
        }
    }

    public String id = UUID.randomUUID().toString();
    public String name = "";
    public String host = "";
    public int port = 22;
    public String user = "";
    public AuthMode authMode = AuthMode.PRIVATE_KEY;
    public String keyAlias = "";
    public String remotePath = "~/proyectos/app";
    public AgentKind agentKind = AgentKind.CLAUDE_ACP;
    public String agentCommand = "";
    public boolean autoSync = true;
    public int pollIntervalMs = 2000;
    public String gitRemoteUrl = "";
    public String gitUserName = "";
    public String gitUserEmail = "";

    public String effectiveAgentCommand() {
        String command = agentCommand == null ? "" : agentCommand.trim();
        if (!command.isEmpty()) {
            return command;
        }
        return agentKind == null ? "" : agentKind.defaultCommand;
    }

    public boolean isComplete() {
        return host != null && !host.trim().isEmpty()
                && user != null && !user.trim().isEmpty()
                && remotePath != null && !remotePath.trim().isEmpty()
                && !effectiveAgentCommand().isEmpty();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject object = new JSONObject();
        object.put("id", id);
        object.put("name", name);
        object.put("host", host);
        object.put("port", port);
        object.put("user", user);
        object.put("authMode", authMode.name());
        object.put("keyAlias", keyAlias);
        object.put("remotePath", remotePath);
        object.put("agentKind", agentKind.name());
        object.put("agentCommand", agentCommand);
        object.put("autoSync", autoSync);
        object.put("pollIntervalMs", pollIntervalMs);
        object.put("gitRemoteUrl", gitRemoteUrl);
        object.put("gitUserName", gitUserName);
        object.put("gitUserEmail", gitUserEmail);
        return object;
    }

    public static RemoteProfile fromJson(JSONObject object) {
        RemoteProfile profile = new RemoteProfile();
        profile.id = object.optString("id", profile.id);
        profile.name = object.optString("name", "");
        profile.host = object.optString("host", "");
        profile.port = object.optInt("port", 22);
        profile.user = object.optString("user", "");
        profile.authMode = parseAuthMode(object.optString("authMode", ""));
        profile.keyAlias = object.optString("keyAlias", "");
        profile.remotePath = object.optString("remotePath", "~/proyectos/app");
        profile.agentKind = parseAgentKind(object.optString("agentKind", ""));
        profile.agentCommand = object.optString("agentCommand", "");
        profile.autoSync = object.optBoolean("autoSync", true);
        profile.pollIntervalMs = Math.max(500, object.optInt("pollIntervalMs", 2000));
        profile.gitRemoteUrl = object.optString("gitRemoteUrl", "");
        profile.gitUserName = object.optString("gitUserName", "");
        profile.gitUserEmail = object.optString("gitUserEmail", "");
        return profile;
    }

    public String displayName() {
        if (name != null && !name.trim().isEmpty()) {
            return name;
        }
        if (user != null && host != null) {
            return user + "@" + host;
        }
        return "Nuevo host";
    }

    public String secretKeyPassword() {
        return "ssh-password:" + id;
    }

    public String secretKeyPassphrase() {
        return "ssh-passphrase:" + id;
    }

    public String secretGitToken() {
        return "git-token:" + id;
    }

    private static AuthMode parseAuthMode(String value) {
        try {
            return AuthMode.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return AuthMode.PRIVATE_KEY;
        }
    }

    private static AgentKind parseAgentKind(String value) {
        try {
            return AgentKind.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException ignored) {
            return AgentKind.CLAUDE_ACP;
        }
    }
}
