package com.diamon.ptc.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Pruebas de perfiles de conexión y comandos ACP por defecto. */
public class RemoteProfileTest {

    @Test
    public void comandosAcpPorDefectoSonLosOficiales() {
        assertEquals("codex-acp", RemoteProfile.AgentKind.CODEX_ACP.defaultCommand);
        assertEquals("claude-agent-acp", RemoteProfile.AgentKind.CLAUDE_ACP.defaultCommand);
        assertEquals("gemini --acp", RemoteProfile.AgentKind.GEMINI_ACP.defaultCommand);
        assertEquals("agy acp", RemoteProfile.AgentKind.ANTIGRAVITY_ACP.defaultCommand);
        assertEquals("opencode acp", RemoteProfile.AgentKind.OPENCODE_ACP.defaultCommand);
        assertEquals("", RemoteProfile.AgentKind.CUSTOM.defaultCommand);
    }

    @Test
    public void effectiveAgentCommandUsaPersonalizadoCuandoExiste() {
        RemoteProfile profile = new RemoteProfile();
        profile.agentKind = RemoteProfile.AgentKind.GEMINI_ACP;
        assertEquals("gemini --acp", profile.effectiveAgentCommand());

        profile.agentCommand = "  opencode --print-logs acp  ";
        assertEquals("opencode --print-logs acp", profile.effectiveAgentCommand());
    }

    @Test
    public void isCompleteExigeHostUsuarioRutaYComando() {
        RemoteProfile profile = new RemoteProfile();
        assertFalse(profile.isComplete());

        profile.host = "vps.ejemplo.com";
        profile.user = "dev";
        profile.remotePath = "~/proyectos/pic";
        profile.agentKind = RemoteProfile.AgentKind.CLAUDE_ACP;
        assertTrue(profile.isComplete());

        profile.agentKind = RemoteProfile.AgentKind.CUSTOM;
        profile.agentCommand = " ";
        assertFalse(profile.isComplete());

        profile.agentCommand = "custom-acp --stdio";
        assertTrue(profile.isComplete());
    }
}
