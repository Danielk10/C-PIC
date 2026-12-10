package com.diamon.ptc.remote;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Pruebas de detección de Win32-OpenSSH, SFTP interceptado y salida ACP no
 * JSON. Son la base de regresión del soporte de Windows sin depender de un
 * host real.
 */
public class RemoteHostDiagnosticsTest {

    @Test
    public void detectaElBannerDeWin32OpenSsh() {
        assertTrue(RemoteHostDiagnostics.isWindowsServer(
                "SSH-2.0-OpenSSH_for_Windows_10.4p1"));
        assertTrue(RemoteHostDiagnostics.isWindowsServer(
                "SSH-2.0-OpenSSH_9.5 (Windows)"));
        assertFalse(RemoteHostDiagnostics.isWindowsServer(
                "SSH-2.0-OpenSSH_9.6p1 Ubuntu-3ubuntu13.5"));
        assertFalse(RemoteHostDiagnostics.isWindowsServer(
                "SSH-2.0-OpenSSH_9.9"));
        assertFalse(RemoteHostDiagnostics.isWindowsServer(null));
        assertFalse(RemoteHostDiagnostics.isWindowsServer("  "));
    }

    @Test
    public void reconoceElSintomaDeSftpInterceptado() {
        assertTrue(RemoteHostDiagnostics.looksLikeSftpInterception(
                "Fallo en la operación SFTP: 4: Received message is too long: 795029328"));
        assertTrue(RemoteHostDiagnostics.looksLikeSftpInterception(
                "Bad packet length 1234"));
        assertFalse(RemoteHostDiagnostics.looksLikeSftpInterception(
                "No such file"));
        assertFalse(RemoteHostDiagnostics.looksLikeSftpInterception(null));
    }

    @Test
    public void reconoceElShellDeWindowsSinComandosPosix() {
        assertTrue(RemoteHostDiagnostics.looksLikeWindowsShellFailure(
                "'mkdir' no se reconoce como un comando interno o externo"));
        assertTrue(RemoteHostDiagnostics.looksLikeWindowsShellFailure(
                "'mkdir' is not recognized as an internal or external command"));
        assertFalse(RemoteHostDiagnostics.looksLikeWindowsShellFailure(
                "mkdir: cannot create directory '/x': Permission denied"));
    }

    @Test
    public void distingueJsonRpcDeTextoPlano() {
        assertFalse(RemoteHostDiagnostics.looksLikeNonAcpOutput(
                "{\"jsonrpc\":\"2.0\",\"id\":1}"));
        assertFalse(RemoteHostDiagnostics.looksLikeNonAcpOutput("   { }"));
        assertFalse(RemoteHostDiagnostics.looksLikeNonAcpOutput(""));
        assertTrue(RemoteHostDiagnostics.looksLikeNonAcpOutput(
                "/c/Users/daniel/proyectos/c_project"));
        assertTrue(RemoteHostDiagnostics.looksLikeNonAcpOutput(
                "OpenCode 2.2.5"));
    }

    @Test
    public void clasificaIncidenciasDeCompatibilidadDeWindows() {
        assertTrue(RemoteHostDiagnostics.isWindowsCompatibilityIssue(
                "Fallo en la operación SFTP: 4: Received message is too long: 795029328"));
        assertTrue(RemoteHostDiagnostics.isWindowsCompatibilityIssue(
                "El canal ACP devolvió texto que no es JSON-RPC: /c/Users/x"));
        assertTrue(RemoteHostDiagnostics.isWindowsCompatibilityIssue(
                "No se pudo preparar la carpeta remota: 'mkdir' no se reconoce"
                        + RemoteHostDiagnostics.windowsShellHint()));
        assertFalse(RemoteHostDiagnostics.isWindowsCompatibilityIssue(
                "Autenticación requerida: inicia sesión en el host"));
        assertFalse(RemoteHostDiagnostics.isWindowsCompatibilityIssue(
                "No se pudo conectar: Connection refused"));
        assertFalse(RemoteHostDiagnostics.isWindowsCompatibilityIssue(null));
    }

    @Test
    public void lasPistasDirigenALaGuiaWindowsDeLaApp() {
        assertTrue(RemoteHostDiagnostics.sftpInterceptionHint()
                .contains("guía ACP/SSH"));
        assertTrue(RemoteHostDiagnostics.acpNonJsonHint()
                .contains("Windows nativo"));
        assertTrue(RemoteHostDiagnostics.windowsShellHint()
                .contains("DefaultShell"));
    }
}
