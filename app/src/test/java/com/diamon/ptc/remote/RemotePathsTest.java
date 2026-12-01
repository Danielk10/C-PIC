package com.diamon.ptc.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/** Pruebas de validación de rutas, exclusiones y resolución dentro del espejo. */
public class RemotePathsTest {

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void aceptaRutasRelativasNormales() {
        assertTrue(RemotePaths.isSafeRelative("main.c"));
        assertTrue(RemotePaths.isSafeRelative("src/main.c"));
        assertTrue(RemotePaths.isSafeRelative("src/componentes/display.h"));
        assertTrue(RemotePaths.isSafeRelative("carpeta con espacios/archivo.txt"));
        assertTrue(RemotePaths.isSafeRelative("acentuación/ñandú.c"));
    }

    @Test
    public void rechazaEscapesYEntradasVacias() {
        assertFalse(RemotePaths.isSafeRelative(null));
        assertFalse(RemotePaths.isSafeRelative(""));
        assertFalse(RemotePaths.isSafeRelative("/etc/passwd"));
        assertFalse(RemotePaths.isSafeRelative("\\Windows\\system32"));
        assertFalse(RemotePaths.isSafeRelative("C:/Windows"));
        assertFalse(RemotePaths.isSafeRelative("c:archivo.c"));
        assertFalse(RemotePaths.isSafeRelative("../fuera.c"));
        assertFalse(RemotePaths.isSafeRelative("src/../../fuera.c"));
        assertFalse(RemotePaths.isSafeRelative("src/./main.c"));
        assertFalse(RemotePaths.isSafeRelative("src//main.c"));
        assertFalse(RemotePaths.isSafeRelative("src/main.c/"));
        assertFalse(RemotePaths.isSafeRelative("src\\main.c"));
        assertFalse(RemotePaths.isSafeRelative("con\u0000nulo"));
        assertFalse(RemotePaths.isSafeRelative("salto\nlinea"));
    }

    @Test
    public void rechazaRutasDemasiadoLargas() {
        char[] large = new char[4097];
        Arrays.fill(large, 'a');
        assertFalse(RemotePaths.isSafeRelative(new String(large)));
    }

    @Test
    public void sanitizeNormalizaSeparadoresYEliminaPuntos() {
        assertEquals("etc/passwd", RemotePaths.sanitize("../../etc/passwd"));
        assertEquals("a/b/c", RemotePaths.sanitize("a\\b//c"));
        assertEquals("a/b", RemotePaths.sanitize("./a/./b/"));
        assertEquals("", RemotePaths.sanitize(null));
        assertEquals("", RemotePaths.sanitize(".."));
    }

    @Test
    public void resolveWithinDevuelveElArchivoDentroDeLaRaiz() throws IOException {
        File root = temporaryFolder.newFolder("proyecto");

        File resolved = RemotePaths.resolveWithin(root, "src/main.c");

        assertEquals(new File(root, "src/main.c").getCanonicalFile(),
                resolved.getCanonicalFile());
    }

    @Test
    public void resolveWithinRechazaTraversalYAbsolutas() throws IOException {
        File root = temporaryFolder.newFolder("proyecto");

        assertThrows(() -> RemotePaths.resolveWithin(root, "../fuera.c"));
        assertThrows(() -> RemotePaths.resolveWithin(root, "/etc/passwd"));
        assertThrows(() -> RemotePaths.resolveWithin(null, "main.c"));
    }

    @Test
    public void resolveWithinRechazaSymlinkQueEscapa() throws IOException {
        File root = temporaryFolder.newFolder("proyecto");
        File outside = temporaryFolder.newFolder("fuera");
        File link = new File(root, "enlace");
        try {
            java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath());
        } catch (UnsupportedOperationException | IOException error) {
            return; // El sistema de archivos no permite symlinks: no aplica.
        }

        assertThrows(() -> RemotePaths.resolveWithin(root, "enlace/archivo.c"));
    }

    @Test
    public void exclusionesDeDirectoriosSeAplicanEnCualquierNivel() {
        List<String> excludes = RemotePaths.defaultExcludes();

        assertTrue(RemotePaths.isExcluded("build", true, excludes));
        assertTrue(RemotePaths.isExcluded("app/build", true, excludes));
        assertTrue(RemotePaths.isExcluded("src/build", true, excludes));
        assertTrue(RemotePaths.isExcludedPath("app/build/salida.o", excludes));
        assertTrue(RemotePaths.isExcludedPath(".git/config", excludes));
        assertTrue(RemotePaths.isExcludedPath("node_modules/x/y.js", excludes));

        assertFalse(RemotePaths.isExcluded("src", true, excludes));
        assertFalse(RemotePaths.isExcluded("src/main.c", false, excludes));
        assertFalse(RemotePaths.isExcludedPath("src/main.c", excludes));
    }

    @Test
    public void exclusionesGlobSeAplicanAlNombreBase() {
        List<String> excludes = RemotePaths.defaultExcludes();

        assertTrue(RemotePaths.isExcluded("src/main.o", false, excludes));
        assertTrue(RemotePaths.isExcluded("app/release.apk", false, excludes));
        assertTrue(RemotePaths.isExcluded("debug.log", false, excludes));
        assertTrue(RemotePaths.isExcluded("temporal.tmp", false, excludes));
        assertTrue(RemotePaths.isExcluded("terminal_cache.tmp", false, excludes));
        assertFalse(RemotePaths.isExcluded("main.c", false, excludes));
        assertTrue(RemotePaths.isExcluded("main.obj", false, excludes));
    }

    @Test
    public void excluyePorRutaCompletaCuandoElPatronTieneBarra() {
        List<String> patterns = Arrays.asList("docs/privado/*.txt", "# comentario", "");

        assertTrue(RemotePaths.isExcluded("docs/privado/nota.txt", false, patterns));
        assertFalse(RemotePaths.isExcluded("docs/publico/nota.txt", false, patterns));
        assertFalse(RemotePaths.isExcluded("docs/privado/nota.md", false, patterns));
    }

    @Test
    public void matchesGlobSoportaAsteriscoEInterrogacion() {
        assertTrue(RemotePaths.matchesGlob("*.c", "main.c"));
        assertTrue(RemotePaths.matchesGlob("main.?", "main.c"));
        assertTrue(RemotePaths.matchesGlob("*", "cualquier-cosa"));
        assertTrue(RemotePaths.matchesGlob("a*b*c", "axxbyyc"));
        assertFalse(RemotePaths.matchesGlob("*.c", "main.h"));
        assertFalse(RemotePaths.matchesGlob("main.?", "main.cc"));
    }

    @Test
    public void baseNameYParentOf() {
        assertEquals("main.c", RemotePaths.baseName("src/main.c"));
        assertEquals("main.c", RemotePaths.baseName("main.c"));
        assertEquals("", RemotePaths.baseName(null));
        assertEquals("src", RemotePaths.parentOf("src/main.c"));
        assertEquals("", RemotePaths.parentOf("main.c"));
        assertEquals("", RemotePaths.parentOf(null));
    }

    @Test
    public void walkTreeOmiteExcluidosYNoSigueSymlinks() throws IOException {
        File root = temporaryFolder.newFolder("arbol");
        File src = new File(root, "src");
        assertTrue(src.mkdirs());
        assertTrue(new File(root, "main.c").createNewFile());
        assertTrue(new File(src, "display.c").createNewFile());
        File build = new File(root, "build");
        assertTrue(build.mkdirs());
        assertTrue(new File(build, "salida.o").createNewFile());

        File outside = temporaryFolder.newFolder("fuera");
        File secret = new File(outside, "secreto.c");
        assertTrue(secret.createNewFile());
        try {
            java.nio.file.Files.createSymbolicLink(
                    new File(root, "enlace.c").toPath(), secret.toPath());
            java.nio.file.Files.createSymbolicLink(
                    new File(root, "enlace_dir").toPath(), outside.toPath());
        } catch (UnsupportedOperationException | IOException error) {
            // Sin soporte de symlinks no hay nada que comprobar.
        }

        final int[] visited = {0};
        RemotePaths.walkTree(root, "", RemotePaths.defaultExcludes(), (file, relative) -> {
            visited[0]++;
            assertFalse(relative.startsWith("build/"));
            assertFalse(relative.startsWith("enlace"));
        });

        assertEquals(2, visited[0]);
    }

    @Test
    public void normalizeAbsoluteWithinAceptaRutasDentroDeLaRaiz() {
        assertEquals("/srv/app/src/main.c",
                RemotePaths.normalizeAbsoluteWithin("/srv/app", "/srv/app/src/main.c"));
        assertEquals("/srv/app/src/main.c",
                RemotePaths.normalizeAbsoluteWithin("/srv/app", "src/main.c"));
        assertEquals("/srv/app/src/main.c",
                RemotePaths.normalizeAbsoluteWithin("/srv/app/", "/srv/app/./src//main.c"));
        assertEquals("/srv/app/src/main.c",
                RemotePaths.normalizeAbsoluteWithin("/srv/app", "src\\main.c"));
        assertEquals("/srv/app", RemotePaths.normalizeAbsoluteWithin("/srv/app", "/srv/app"));
        assertEquals("/etc/passwd", RemotePaths.normalizeAbsoluteWithin("/", "/etc/passwd"));
    }

    @Test
    public void normalizeAbsoluteWithinRechazaEscapes() {
        assertRejectsIllegal(() ->
                RemotePaths.normalizeAbsoluteWithin("/srv/app", "/srv/app/../../etc/passwd"));
        assertRejectsIllegal(() ->
                RemotePaths.normalizeAbsoluteWithin("/srv/app", "/srv/application/x"));
        assertRejectsIllegal(() ->
                RemotePaths.normalizeAbsoluteWithin("/srv/app", "../app/x"));
        assertRejectsIllegal(() -> RemotePaths.normalizeAbsoluteWithin("/srv/app", ""));
        assertRejectsIllegal(() -> RemotePaths.normalizeAbsoluteWithin(null, "x"));
        assertRejectsIllegal(() -> RemotePaths.normalizeAbsoluteWithin("srv/app", "x"));
        final String withNul = "a" + Character.toString((char) 0) + "b";
        assertRejectsIllegal(() -> RemotePaths.normalizeAbsoluteWithin("/srv/app", withNul));
    }

    @Test
    public void joinUneSegmentosNoVacios() {
        assertEquals("a/b/c", RemotePaths.join(Arrays.asList("a", "", "b", "c")));
        assertEquals("", RemotePaths.join(Arrays.asList("", "")));
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void assertThrows(ThrowingRunnable runnable) {
        try {
            runnable.run();
            fail("Se esperaba IOException");
        } catch (IOException expected) {
            // Correcto.
        } catch (Exception other) {
            fail("Tipo de excepción inesperado: " + other);
        }
    }

    private static void assertRejectsIllegal(ThrowingRunnable runnable) {
        try {
            runnable.run();
            fail("Se esperaba IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // Correcto.
        } catch (Exception other) {
            fail("Tipo de excepción inesperado: " + other);
        }
    }
}
