package com.diamon.ptc.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** Pruebas del archivo de instrucciones que se deja al agente CLI. */
public class AgentInstructionsTest {

    @Test
    public void cadaAgenteUsaSuArchivoDeInstrucciones() {
        assertEquals("AGENTS.md", AgentInstructions.fileNameFor(
                RemoteProfile.AgentKind.CODEX_ACP, "codex-acp"));
        assertEquals("CLAUDE.md", AgentInstructions.fileNameFor(
                RemoteProfile.AgentKind.CLAUDE_ACP, "claude-agent-acp"));
        assertEquals("GEMINI.md", AgentInstructions.fileNameFor(
                RemoteProfile.AgentKind.GEMINI_ACP, "gemini --acp"));
        assertEquals("AGENTS.md", AgentInstructions.fileNameFor(
                RemoteProfile.AgentKind.OPENCODE_ACP, "opencode acp"));
        assertEquals("AGENTS.md", AgentInstructions.fileNameFor(
                RemoteProfile.AgentKind.ANTIGRAVITY_ACP, "agy acp"));
    }

    @Test
    public void elComandoPersonalizadoEligeElArchivoCorrecto() {
        assertEquals("GEMINI.md", AgentInstructions.fileNameFor(
                RemoteProfile.AgentKind.CUSTOM, "gemini --experimental-acp"));
        assertEquals("CLAUDE.md", AgentInstructions.fileNameFor(
                RemoteProfile.AgentKind.CUSTOM, "claude-agent-acp"));
        assertEquals("AGENTS.md", AgentInstructions.fileNameFor(
                RemoteProfile.AgentKind.CUSTOM, "opencode acp"));
        assertEquals("AGENTS.md", AgentInstructions.fileNameFor(
                RemoteProfile.AgentKind.CUSTOM, "mi-agente --acp"));
    }

    @Test
    public void elContenidoExplicaCompilacionLogYModoActual() {
        String content = AgentInstructions.build(
                "motor_c", "C", "PIC14 · PIC16F628A", "motor_c.c",
                Arrays.asList("motor_c.c", "board.h"));

        assertTrue(content.contains("C PIC Compiler"));
        assertTrue(content.contains("motor_c"));
        assertTrue(content.contains("PIC16F628A"));
        assertTrue(content.contains("motor_c.c"));
        assertTrue(content.contains("board.h"));
        assertTrue(content.contains("modo C"));
        assertTrue(content.contains("cpic_build_output.txt"));
        assertTrue(content.contains("No ejecutes `sdcc`"));
        assertTrue(content.contains("pide siempre permiso al usuario"));
        assertTrue(content.contains("en C usa `.c` y `.h`"));
        assertTrue(content.contains(AgentInstructions.START_MARKER));
        assertTrue(content.contains(AgentInstructions.END_MARKER));
    }

    @Test
    public void elContenidoAsmMencionaGputilsYEnsamblado() {
        String content = AgentInstructions.build(
                "asm_project", "ASM", "PIC14", "asm_project.asm",
                Arrays.asList("asm_project.asm"));

        assertTrue(content.contains("ensamblador (ASM)"));
        assertTrue(content.contains("GPUTILS"));
        assertTrue(content.contains("modo ASM"));
        assertTrue(content.contains("en ASM usa `.asm` y `.inc`"));
        assertTrue(content.contains("cpic_build_output.txt"));
    }

    @Test
    public void mergeConservaLasNotasDelUsuarioYActualizaElBloque() {
        String oldBlock = AgentInstructions.build(
                "proyecto_viejo", "C", "PIC14", "viejo.c",
                Arrays.asList("viejo.c"));
        String custom = "## Nota del usuario\n\nNo borrar esta sección.\n\n" + oldBlock;
        String newBlock = AgentInstructions.build(
                "proyecto_nuevo", "ASM", "PIC14", "nuevo.asm",
                Arrays.asList("nuevo.asm"));

        String merged = AgentInstructions.merge(custom, newBlock);

        assertTrue(merged.startsWith("## Nota del usuario"));
        assertTrue(merged.contains("No borrar esta sección."));
        assertTrue(merged.contains("proyecto_nuevo"));
        assertFalse(merged.contains("proyecto_viejo"));
        assertEquals(1, countOccurrences(merged, AgentInstructions.START_MARKER));
        assertEquals(1, countOccurrences(merged, AgentInstructions.END_MARKER));
    }

    @Test
    public void mergeAnadeElBloqueSiElArchivoNoTieneMarcadores() {
        String generated = AgentInstructions.build(
                "mi_proyecto", "C", "PIC14", "main.c",
                Arrays.asList("main.c"));

        String merged = AgentInstructions.merge(
                "# Mis instrucciones\n\nMantén el estilo existente.\n", generated);

        assertTrue(merged.startsWith("# Mis instrucciones"));
        assertTrue(merged.contains("Mantén el estilo existente."));
        assertTrue(merged.contains("mi_proyecto"));
        assertTrue(merged.contains(AgentInstructions.START_MARKER));
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
    }
}
