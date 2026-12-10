package com.diamon.ptc.remote;

import java.util.Locale;

/**
 * Diagnóstico de compatibilidad del host SSH remoto.
 *
 * <p>Win32-OpenSSH con {@code ForceCommand} no cumple dos puntos del contrato
 * estándar de OpenSSH: intercepta el subsistema SFTP y reutiliza
 * {@code SSH_ORIGINAL_COMMAND} del primer canal exec en los canales posteriores
 * de la misma sesión. Linux, macOS y Termux sí lo cumplen.</p>
 *
 * <p>Esta clase es Java puro (sin Android) para poder probar la detección en
 * la suite JVM y para que el transporte, el cliente ACP y la UI compartan los
 * mismos criterios.</p>
 */
public final class RemoteHostDiagnostics {

    private RemoteHostDiagnostics() {
    }

    /** {@code true} si el banner SSH corresponde a Win32-OpenSSH. */
    public static boolean isWindowsServer(String serverVersion) {
        if (serverVersion == null || serverVersion.trim().isEmpty()) {
            return false;
        }
        return serverVersion.toLowerCase(Locale.US).contains("windows");
    }

    /**
     * El síntoma clásico de SFTP interceptado por {@code ForceCommand}:
     * el cliente interpreta texto de shell como la longitud de un paquete.
     */
    public static boolean looksLikeSftpInterception(String message) {
        if (message == null || message.trim().isEmpty()) {
            return false;
        }
        String lower = message.toLowerCase(Locale.US);
        return lower.contains("received message is too long")
                || lower.contains("message is too long")
                || lower.contains("bad packet length")
                || (lower.contains("sftp") && lower.contains("too long"));
    }

    /** El shell por defecto de Windows no entiende {@code mkdir -p}. */
    public static boolean looksLikeWindowsShellFailure(String message) {
        if (message == null || message.trim().isEmpty()) {
            return false;
        }
        String lower = message.toLowerCase(Locale.US);
        if (!lower.contains("mkdir") && !lower.contains("pwd -p")) {
            return false;
        }
        return lower.contains("no se reconoce")
                || lower.contains("not recognized")
                || lower.contains("no se encuentra")
                || lower.contains("not found")
                || lower.contains("cmd")
                || lower.contains("powershell");
    }

    /**
     * Una línea del canal ACP que no es un objeto JSON-RPC. Los agentes pueden
     * escribir avisos en stderr, pero stdout debe transportar solo JSON.
     */
    public static boolean looksLikeNonAcpOutput(String line) {
        if (line == null) {
            return false;
        }
        String trimmed = line.trim();
        return !trimmed.isEmpty() && !trimmed.startsWith("{");
    }

    /**
     * Clasifica un mensaje de la sesión como una incidencia típica de Windows.
     * La UI solo muestra el diálogo de ayuda cuando el host es Win32-OpenSSH.
     */
    public static boolean isWindowsCompatibilityIssue(String message) {
        if (message == null || message.trim().isEmpty()) {
            return false;
        }
        if (looksLikeSftpInterception(message) || looksLikeWindowsShellFailure(message)) {
            return true;
        }
        String lower = message.toLowerCase(Locale.US);
        return lower.contains("no es json-rpc")
                || lower.contains("no es acp")
                || lower.contains("ssh_original_command")
                || lower.contains("forcecommand")
                || lower.contains("guía acp/ssh")
                || lower.contains("acp/ssh guide")
                || lower.contains("windows nativo")
                || lower.contains("windows native");
    }

    public static String sftpInterceptionHint() {
        return " Suele ocurrir en Windows con Win32-OpenSSH y ForceCommand interceptando"
                + " SFTP. Abre la guía ACP/SSH (Windows nativo) para usar el sftp-server"
                + " de Git o el adaptador.";
    }

    public static String acpNonJsonHint() {
        return " Suele ocurrir en Windows con Win32-OpenSSH y ForceCommand: el canal"
                + " reutiliza el comando del primer exec. Abre la guía ACP/SSH"
                + " (Windows nativo) para configurar Git Bash o el adaptador.";
    }

    public static String windowsShellHint() {
        return " En Windows, Win32-OpenSSH necesita Git Bash como DefaultShell y el"
                + " sftp-server de Git (o el adaptador si usas ForceCommand). Abre la"
                + " guía ACP/SSH (Windows nativo).";
    }
}
