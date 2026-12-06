package com.diamon.ptc.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.PersonIdent;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pruebas unitarias para el comportamiento de push Git sin cambios, formato de
 * transcripción del agente, limpieza real del historial y paridad de recursos.
 */
public class AgentAndGitUiLogicTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void jgitPushSoloMarcaCompletedCuandoHayCambiosReales() throws Exception {
        File remoteDir = temp.newFolder("remote.git");
        try (Git bare = Git.init().setDirectory(remoteDir).setBare(true).call()) {
            // Repositorio remoto desnudo listo.
        }

        File localDir = temp.newFolder("local");
        try (Git git = Git.init().setDirectory(localDir).setInitialBranch("main").call()) {
            File mainC = new File(localDir, "main.c");
            try (FileOutputStream out = new FileOutputStream(mainC)) {
                out.write("void main(void) {}\n".getBytes(StandardCharsets.UTF_8));
            }
            git.add().addFilepattern(".").call();
            PersonIdent ident = new PersonIdent("Test", "test@example.com");
            git.commit().setMessage("Initial").setAuthor(ident).setCommitter(ident).call();
            git.getRepository().getConfig().setString(
                    "remote", "origin", "url", remoteDir.toURI().toString());
            git.getRepository().getConfig().save();
        }

        JGitEngine engine = new JGitEngine(null, null, null);
        GitEngine.Result firstPush = engine.pushInternal(localDir);
        assertTrue(firstPush.success);
        assertTrue("El primer push con commit debe marcar changed=true", firstPush.changed);
        assertEquals("Push completado", firstPush.message);

        GitEngine.Result redundantPush = engine.pushInternal(localDir);
        assertTrue(redundantPush.success);
        assertFalse("Un push sin cambios nuevos no debe marcar changed=true", redundantPush.changed);
        assertFalse("Sin cambios no debe decir Push completado",
                "Push completado".equals(redundantPush.message));

        try (Git git = Git.open(localDir)) {
            File mainC = new File(localDir, "main.c");
            try (FileOutputStream out = new FileOutputStream(mainC)) {
                out.write("void main(void) { while (1) {} }\n".getBytes(StandardCharsets.UTF_8));
            }
            git.add().addFilepattern(".").call();
            PersonIdent ident = new PersonIdent("Test", "test@example.com");
            git.commit().setMessage("Second").setAuthor(ident).setCommitter(ident).call();
        }

        GitEngine.Result secondPush = engine.pushInternal(localDir);
        assertTrue(secondPush.success);
        assertTrue("Con un nuevo commit debe volver a subir", secondPush.changed);
        assertEquals("Push completado", secondPush.message);
    }

    @Test
    public void streamingDeAgenteNoRompePalabrasEnLineasSeparadas() {
        List<RemoteAgentController.TranscriptEvent> events = Arrays.asList(
                new RemoteAgentController.TranscriptEvent(
                        RemoteAgentController.TranscriptKind.SYSTEM, "Sesión ACP lista"),
                new RemoteAgentController.TranscriptEvent(
                        RemoteAgentController.TranscriptKind.USER, "Revisa main.c"),
                new RemoteAgentController.TranscriptEvent(
                        RemoteAgentController.TranscriptKind.TOOL, "▶ Read main.c"),
                new RemoteAgentController.TranscriptEvent(
                        RemoteAgentController.TranscriptKind.TOOL, "• completed"),
                new RemoteAgentController.TranscriptEvent(
                        RemoteAgentController.TranscriptKind.AGENT, "Hola"),
                new RemoteAgentController.TranscriptEvent(
                        RemoteAgentController.TranscriptKind.AGENT, ", "),
                new RemoteAgentController.TranscriptEvent(
                        RemoteAgentController.TranscriptKind.AGENT, "todo "),
                new RemoteAgentController.TranscriptEvent(
                        RemoteAgentController.TranscriptKind.AGENT, "bien."),
                new RemoteAgentController.TranscriptEvent(
                        RemoteAgentController.TranscriptKind.SYSTEM, "Turno terminado: end_turn")
        );

        String rendered = AgentDialogHelper.formatTranscriptText(events);
        assertTrue("Los chunks del agente deben concatenarse sin saltos artificiales",
                rendered.contains("Hola, todo bien."));
        assertFalse("No debe insertar doble salto entre tokens",
                rendered.contains("Hola\n\n,"));
        assertTrue(rendered.contains("❯ Revisa main.c\n"));
        assertTrue(rendered.contains("▶ Read main.c\n• completed\n"));
        assertTrue(rendered.contains("· Turno terminado: end_turn\n"));
    }

    @Test
    public void clearTranscriptLimpiaPensamientoYSalidaDelRuntime() {
        RemoteAgentRuntime runtime = RemoteAgentRuntime.get();
        RemoteAgentController.Listener listener = runtime.createControllerListener();
        runtime.clearTranscript();
        assertTrue(runtime.transcript().isEmpty());

        listener.onTranscript(new RemoteAgentController.TranscriptEvent(
                RemoteAgentController.TranscriptKind.USER, "Hola"));
        listener.onTranscript(new RemoteAgentController.TranscriptEvent(
                RemoteAgentController.TranscriptKind.THOUGHT, "Analizando "));
        listener.onTranscript(new RemoteAgentController.TranscriptEvent(
                RemoteAgentController.TranscriptKind.THOUGHT, "código"));
        listener.onTranscript(new RemoteAgentController.TranscriptEvent(
                RemoteAgentController.TranscriptKind.AGENT, "Respuesta "));
        listener.onTranscript(new RemoteAgentController.TranscriptEvent(
                RemoteAgentController.TranscriptKind.AGENT, "final"));

        List<RemoteAgentController.TranscriptEvent> saved = runtime.transcript();
        assertEquals("Los chunks consecutivos de THOUGHT y AGENT deben agruparse", 3, saved.size());
        assertEquals("Analizando código", saved.get(1).text);
        assertEquals("Respuesta final", saved.get(2).text);

        runtime.clearTranscript();
        assertTrue("clearTranscript debe vaciar por completo el historial del agente",
                runtime.transcript().isEmpty());
    }

    @Test
    public void paridadCompletaDeClavesEnStringsXml() throws Exception {
        File base = resolveResFile("values/strings.xml");
        File en = resolveResFile("values-en/strings.xml");
        File es = resolveResFile("values-es/strings.xml");

        Set<String> baseKeys = extractStringKeys(base);
        Set<String> enKeys = extractStringKeys(en);
        Set<String> esKeys = extractStringKeys(es);

        assertEquals("values/strings.xml y values-en/strings.xml deben tener exactamente las mismas claves",
                baseKeys, enKeys);
        assertEquals("values/strings.xml y values-es/strings.xml deben tener exactamente las mismas claves",
                baseKeys, esKeys);

        String[] requiredNewKeys = {
                "inline_agent_thought_done",
                "remote_agent_connected",
                "github_push_completed",
                "github_push_no_changes",
                "github_push_commit_first"
        };
        for (String key : requiredNewKeys) {
            assertTrue("Falta la clave " + key, baseKeys.contains(key));
        }
    }

    private static File resolveResFile(String relative) {
        File direct = new File("app/src/main/res/" + relative);
        if (direct.exists()) {
            return direct;
        }
        return new File("src/main/res/" + relative);
    }

    private static Set<String> extractStringKeys(File xmlFile) throws Exception {
        String content = new String(Files.readAllBytes(xmlFile.toPath()), StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile("<string\\s+name=\"([^\"]+)\"").matcher(content);
        Set<String> keys = new LinkedHashSet<>();
        while (matcher.find()) {
            keys.add(matcher.group(1));
        }
        return keys;
    }
}
