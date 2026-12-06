package com.diamon.ptc.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pruebas de sincronización entre el proyecto de la app y directorios locales/remotos. */
public class RemoteAgentRuntimeSyncTest {

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void isSyncableSourceFileAceptaSoloFuentes() {
        assertTrue(RemoteAgentRuntime.isSyncableSourceFile("main.c"));
        assertTrue(RemoteAgentRuntime.isSyncableSourceFile("include/led.h"));
        assertTrue(RemoteAgentRuntime.isSyncableSourceFile("blink.ASM"));
        assertTrue(RemoteAgentRuntime.isSyncableSourceFile("defs.inc"));

        assertFalse(RemoteAgentRuntime.isSyncableSourceFile("build/main.o"));
        assertFalse(RemoteAgentRuntime.isSyncableSourceFile("firmware.hex"));
        assertFalse(RemoteAgentRuntime.isSyncableSourceFile("image.png"));
        assertFalse(RemoteAgentRuntime.isSyncableSourceFile(null));
        assertFalse(RemoteAgentRuntime.isSyncableSourceFile(RemoteAgentRuntime.BUILD_LOG_FILE));
        assertFalse(RemotePaths.isExcludedPath(
                RemoteAgentRuntime.BUILD_LOG_FILE, RemotePaths.defaultExcludes()));
    }

    @Test
    public void exportEImportSincronizanArchivosConProjectBridge() throws Exception {
        RemoteAgentRuntime runtime = RemoteAgentRuntime.get();
        Map<String, String> appFiles = new LinkedHashMap<>();
        appFiles.put("main.c", "void main(void) {}\n");
        appFiles.put("led.h", "#define LED 1\n");

        Map<String, String> receivedUpdates = new LinkedHashMap<>();
        RemoteAgentRuntime.ProjectBridge bridge = new RemoteAgentRuntime.ProjectBridge() {
            @Override
            public String getActiveProjectName() {
                return "demo_pic";
            }

            @Override
            public Map<String, String> snapshotProjectFiles() {
                return appFiles;
            }

            @Override
            public void applyRemoteProjectSync(Map<String, String> updatedFiles, List<String> deletedFiles) {
                receivedUpdates.putAll(updatedFiles);
            }
        };

        runtime.bindProjectBridge(bridge);
        try {
            File gitDir = temp.newFolder("repo");
            int exported = runtime.exportAppProjectToDirectory(gitDir);
            assertEquals(2, exported);
            assertTrue(new File(gitDir, "main.c").isFile());
            assertTrue(new File(gitDir, "led.h").isFile());

            // Simula un archivo creado/actualizado en disco (por ejemplo tras git pull)
            // y un binario compilado que no debe importarse como pestaña.
            File subDir = new File(gitDir, "src");
            assertTrue(subDir.mkdirs());
            try (FileOutputStream out = new FileOutputStream(new File(subDir, "uart.c"))) {
                out.write("void uart_init(void) {}\n".getBytes(StandardCharsets.UTF_8));
            }
            try (FileOutputStream out = new FileOutputStream(new File(gitDir, "out.hex"))) {
                out.write(":00000001FF\n".getBytes(StandardCharsets.UTF_8));
            }

            int imported = runtime.importDirectoryToAppProject(gitDir);
            assertEquals(3, imported);
            assertEquals(3, receivedUpdates.size());
            assertTrue(receivedUpdates.containsKey("main.c"));
            assertTrue(receivedUpdates.containsKey("led.h"));
            assertEquals("void uart_init(void) {}\n", receivedUpdates.get("uart.c"));
            assertFalse(receivedUpdates.containsKey("out.hex"));
        } finally {
            runtime.unbindProjectBridge(bridge);
        }
    }

    @Test
    public void replaceSinPuenteSeAplicaAlReconectar() throws Exception {
        RemoteAgentRuntime runtime = RemoteAgentRuntime.get();

        // Deja el runtime sin puente, como cuando la actividad está destruida
        // mientras la ventana Git termina el clonado.
        RemoteAgentRuntime.ProjectBridge detached = new RemoteAgentRuntime.ProjectBridge() {
            @Override
            public String getActiveProjectName() {
                return "temporal";
            }

            @Override
            public Map<String, String> snapshotProjectFiles() {
                return Collections.emptyMap();
            }

            @Override
            public void applyRemoteProjectSync(Map<String, String> updatedFiles,
                                               List<String> deletedFiles) {
            }
        };
        runtime.bindProjectBridge(detached);
        runtime.unbindProjectBridge(detached);

        File clone = temp.newFolder("clone_sin_puente");
        try (FileOutputStream out = new FileOutputStream(new File(clone, "nuevo.c"))) {
            out.write("void nuevo(void) {}\n".getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(1, runtime.replaceAppProjectFromDirectory(clone));

        Map<String, String> oldFiles = new LinkedHashMap<>();
        oldFiles.put("anterior.c", "void anterior(void) {}\n");
        oldFiles.put("viejo.h", "#define VIEJO 1\n");
        Map<String, String> receivedUpdates = new LinkedHashMap<>();
        Map<String, String> receivedDeletes = new LinkedHashMap<>();
        RemoteAgentRuntime.ProjectBridge reconnected = new RemoteAgentRuntime.ProjectBridge() {
            @Override
            public String getActiveProjectName() {
                return "demo_pic";
            }

            @Override
            public Map<String, String> snapshotProjectFiles() {
                return oldFiles;
            }

            @Override
            public void applyRemoteProjectSync(Map<String, String> updatedFiles,
                                               List<String> deletedFiles) {
                receivedUpdates.putAll(updatedFiles);
                for (String deleted : deletedFiles) {
                    receivedDeletes.put(deleted, deleted);
                }
            }
        };
        runtime.bindProjectBridge(reconnected);
        try {
            assertEquals("void nuevo(void) {}\n", receivedUpdates.get("nuevo.c"));
            assertFalse(receivedUpdates.containsKey("anterior.c"));
            assertTrue(receivedDeletes.containsKey("anterior.c"));
            assertTrue(receivedDeletes.containsKey("viejo.h"));
        } finally {
            runtime.unbindProjectBridge(reconnected);
        }
    }

    @Test
    public void replaceEliminaLasFuentesAusentesEnElClon() throws Exception {
        RemoteAgentRuntime runtime = RemoteAgentRuntime.get();
        Map<String, String> appFiles = new LinkedHashMap<>();
        appFiles.put("main.c", "void main(void) {}\n");
        appFiles.put("old.h", "#define OLD 1\n");

        Map<String, String> receivedUpdates = new LinkedHashMap<>();
        Map<String, String> receivedDeletes = new LinkedHashMap<>();
        RemoteAgentRuntime.ProjectBridge bridge = new RemoteAgentRuntime.ProjectBridge() {
            @Override
            public String getActiveProjectName() {
                return "demo_pic";
            }

            @Override
            public Map<String, String> snapshotProjectFiles() {
                return appFiles;
            }

            @Override
            public void applyRemoteProjectSync(Map<String, String> updatedFiles,
                                               List<String> deletedFiles) {
                receivedUpdates.putAll(updatedFiles);
                for (String deleted : deletedFiles) {
                    receivedDeletes.put(deleted, deleted);
                }
            }
        };

        runtime.bindProjectBridge(bridge);
        try {
            File clone = temp.newFolder("clone");
            try (FileOutputStream out = new FileOutputStream(new File(clone, "new.c"))) {
                out.write("void nuevo(void) {}\n".getBytes(StandardCharsets.UTF_8));
            }

            int imported = runtime.replaceAppProjectFromDirectory(clone);

            assertEquals(1, imported);
            assertEquals("void nuevo(void) {}\n", receivedUpdates.get("new.c"));
            assertFalse(receivedUpdates.containsKey("main.c"));
            assertFalse(receivedUpdates.containsKey("old.h"));
            assertTrue(receivedDeletes.containsKey("main.c"));
            assertTrue(receivedDeletes.containsKey("old.h"));
        } finally {
            runtime.unbindProjectBridge(bridge);
        }
    }
}
