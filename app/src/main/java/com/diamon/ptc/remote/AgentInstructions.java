package com.diamon.ptc.remote;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Genera el archivo de instrucciones que la app deja en el proyecto remoto
 * para el agente CLI conectado por ACP/SSH.
 *
 * <p>Cada agente lee su propio archivo: {@code AGENTS.md} para Codex,
 * OpenCode y Antigravity, {@code CLAUDE.md} para Claude Code y
 * {@code GEMINI.md} para Gemini CLI. El bloque generado queda delimitado por
 * marcadores para poder actualizarlo sin borrar las notas que añada el
 * usuario.</p>
 */
public final class AgentInstructions {

    public static final String CODEX_FILE = "AGENTS.md";
    public static final String CLAUDE_FILE = "CLAUDE.md";
    public static final String GEMINI_FILE = "GEMINI.md";

    /** Nombre del log que la app publica en el proyecto remoto. */
    public static final String BUILD_LOG_FILE = "cpic_build_output.txt";

    static final String START_MARKER = "<!-- cpic-agent-instructions:start -->";
    static final String END_MARKER = "<!-- cpic-agent-instructions:end -->";

    private static final int MAX_LISTED_FILES = 80;

    private AgentInstructions() {
    }

    /** Archivo que corresponde al perfil configurado. */
    public static String fileNameFor(RemoteProfile profile) {
        if (profile == null) {
            return CODEX_FILE;
        }
        return fileNameFor(profile.agentKind, profile.effectiveAgentCommand());
    }

    public static String fileNameFor(RemoteProfile.AgentKind kind, String command) {
        if (kind == RemoteProfile.AgentKind.CLAUDE_ACP) {
            return CLAUDE_FILE;
        }
        if (kind == RemoteProfile.AgentKind.GEMINI_ACP) {
            return GEMINI_FILE;
        }
        if (kind == RemoteProfile.AgentKind.CUSTOM) {
            String lower = command == null ? "" : command.toLowerCase(Locale.US);
            if (lower.contains("claude")) {
                return CLAUDE_FILE;
            }
            if (lower.contains("gemini")) {
                return GEMINI_FILE;
            }
        }
        // Codex, OpenCode y Antigravity comparten el estándar AGENTS.md.
        return CODEX_FILE;
    }

    /**
     * Construye el bloque de instrucciones con el contexto del proyecto
     * activo. El resultado incluye los marcadores de gestión.
     */
    public static String build(String projectName,
                               String language,
                               String architecture,
                               String mainFile,
                               Collection<String> files) {
        boolean cProject = language != null && language.equalsIgnoreCase("C");
        boolean asmProject = language != null
                && (language.equalsIgnoreCase("ASM")
                || language.toLowerCase(Locale.US).contains("ensamblador"));

        StringBuilder out = new StringBuilder(2048);
        out.append(START_MARKER).append('\n');
        out.append("# Instrucciones para el agente · C PIC Compiler\n\n");
        out.append("Este archivo lo genera automáticamente **C PIC Compiler** al conectar ")
                .append("el agente ACP/SSH. Describe cómo trabajar en este proyecto remoto.\n\n");

        out.append("## Proyecto activo\n");
        out.append("- **Nombre:** `").append(safe(projectName, "proyecto activo")).append("`\n");
        out.append("- **Lenguaje:** ").append(languageLabel(cProject, asmProject)).append('\n');
        out.append("- **Arquitectura:** ").append(safe(architecture, "no especificada")).append('\n');
        if (mainFile != null && !mainFile.trim().isEmpty()) {
            out.append("- **Archivo principal:** `").append(mainFile.trim()).append("`\n");
        }
        List<String> sortedFiles = sortedFiles(files);
        if (!sortedFiles.isEmpty()) {
            out.append("- **Archivos del proyecto:**\n");
            int shown = Math.min(sortedFiles.size(), MAX_LISTED_FILES);
            for (int i = 0; i < shown; i++) {
                out.append("  - `").append(sortedFiles.get(i)).append("`\n");
            }
            if (sortedFiles.size() > shown) {
                out.append("  - … y ").append(sortedFiles.size() - shown).append(" más\n");
            }
        }
        out.append('\n');

        out.append("## Compilación y verificación\n");
        out.append("- La compilación oficial la ejecuta el usuario **dentro de la app ")
                .append("C PIC Compiler** en el teléfono, no en este host.\n");
        out.append("- Si el host tiene SDCC o GPUTILS instalados, puedes compilar o ensamblar ")
                .append("en local para verificar que el entorno lo permite, pero **pide siempre ")
                .append("permiso al usuario antes de ejecutar cualquier compilación**, instalación ")
                .append("o comando que modifique el sistema.\n");
        out.append("- No ejecutes `sdcc`, `gpasm`, `gplink` ni instales un toolchain sin esa ")
                .append("autorización expresa.\n");
        if (cProject) {
            out.append("- El usuario compila este proyecto **en modo C** desde la app. Mantén ")
                    .append("el código C y sus cabeceras compatibles con SDCC y con la ")
                    .append("arquitectura indicada.\n");
        } else if (asmProject) {
            out.append("- El usuario ensambla este proyecto **en modo ASM** desde la app. ")
                    .append("Mantén la sintaxis de GPUTILS y los `include` `.inc` compatibles ")
                    .append("con la arquitectura indicada.\n");
        } else {
            out.append("- El usuario compila o ensambla el proyecto desde la app en el modo ")
                    .append("que corresponda (C o ASM). Mantén el lenguaje actual del proyecto.\n");
        }
        out.append("- Después de cada compilación o ensamblado, la app escribe el log completo ")
                .append("en `").append(BUILD_LOG_FILE)
                .append("`, en la raíz de este proyecto. Léelo para corregir errores y no lo ")
                .append("edites.\n");
        out.append("- Al terminar un cambio, guarda los archivos y pide al usuario que compile ")
                .append("en la app; usa el log para comprobar el resultado.\n\n");

        out.append("## Reglas de trabajo\n");
        out.append("- Crea únicamente archivos con un lenguaje soportado por la app y ")
                .append("coherente con el lenguaje activo: en C usa `.c` y `.h`; en ASM usa ")
                .append("`.asm` y `.inc`. No mezcles ambos lenguajes en el mismo proyecto.\n");
        out.append("- Sincroniza solo los archivos del proyecto: `.c`, `.h`, `.asm` e `.inc`.\n");
        out.append("- No cambies el nombre del archivo principal, el lenguaje ni la arquitectura ")
                .append("sin confirmarlo con el usuario.\n");
        out.append("- No borres archivos ni ejecutes comandos destructivos sin autorización.\n");
        out.append("- No hagas commits, push ni cambios públicos en Git/GitHub sin autorización.\n");
        out.append("- Respeta el código y los comentarios existentes; haz cambios mínimos y ")
                .append("explica brevemente qué modificaste.\n");
        out.append("- Los cambios guardados aquí se sincronizan con el editor de la app. Revisa ")
                .append("el contenido actual antes de sobrescribir un archivo.\n");
        out.append(END_MARKER).append('\n');
        return out.toString();
    }

    /**
     * Sustituye el bloque gestionado por la app y conserva cualquier contenido
     * que el usuario haya añadido alrededor. Si el archivo no existe o no
     * tiene marcadores, el bloque se añade al final.
     */
    public static String merge(String existing, String generated) {
        String block = generated == null ? "" : generated.trim();
        if (block.isEmpty()) {
            return existing == null ? "" : existing;
        }
        String current = existing == null ? "" : existing;
        if (current.trim().isEmpty()) {
            return block + "\n";
        }

        int start = current.indexOf(START_MARKER);
        int end = current.indexOf(END_MARKER);
        if (start < 0 || end < start) {
            return current.trim() + "\n\n" + block + "\n";
        }

        String prefix = current.substring(0, start).replaceAll("\\s+$", "");
        String suffix = current.substring(end + END_MARKER.length())
                .replaceAll("^\\s+", "")
                .trim();
        StringBuilder merged = new StringBuilder(current.length() + block.length());
        if (!prefix.isEmpty()) {
            merged.append(prefix).append("\n\n");
        }
        merged.append(block);
        if (!suffix.isEmpty()) {
            merged.append("\n\n").append(suffix);
        }
        merged.append('\n');
        return merged.toString();
    }

    private static String languageLabel(boolean cProject, boolean asmProject) {
        if (cProject) {
            return "**C** (SDCC)";
        }
        if (asmProject) {
            return "**ensamblador (ASM)** (GPUTILS)";
        }
        return "no especificado";
    }

    private static List<String> sortedFiles(Collection<String> files) {
        if (files == null || files.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> sorted = new ArrayList<>();
        for (String file : files) {
            if (file != null && !file.trim().isEmpty()) {
                sorted.add(file.trim());
            }
        }
        Collections.sort(sorted);
        return sorted;
    }

    private static String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }
}
