package com.diamon.ptc.remote;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Map;

/** Pruebas del manifiesto de archivos remotos (formato, índice y diff). */
public class RemoteManifestTest {

    @Test
    public void formatYParseConservanLosCampos() {
        RemoteManifest.Entry entry =
                new RemoteManifest.Entry("src/main.c", 120, 1_700_000_000L, "abc123");

        RemoteManifest.Entry parsed = RemoteManifest.parse(RemoteManifest.format(entry));

        assertEquals("src/main.c", parsed.path);
        assertEquals(120L, parsed.size);
        assertEquals(1_700_000_000L, parsed.mtimeSeconds);
        assertEquals("abc123", parsed.sha256);
    }

    @Test
    public void parseAceptaBarrasEnElNombre() {
        RemoteManifest.Entry parsed =
                RemoteManifest.parse("docs/a|b.txt|10|20|hash");

        assertEquals("docs/a|b.txt", parsed.path);
        assertEquals(10L, parsed.size);
        assertEquals(20L, parsed.mtimeSeconds);
        assertEquals("hash", parsed.sha256);
    }

    @Test
    public void parseRechazaLineasInvalidas() {
        assertNull(RemoteManifest.parse(null));
        assertNull(RemoteManifest.parse(""));
        assertNull(RemoteManifest.parse("sin separadores"));
        assertNull(RemoteManifest.parse("solo|tres|campos"));
        assertNull(RemoteManifest.parse("ruta|no-numerico|20|hash"));
        assertNull(RemoteManifest.parse("ruta|1|no-numerico|hash"));
        assertNull(RemoteManifest.parse("|1|2|hash"));
        // Un hash vacío es válido: representa un archivo que el host aún no
        // pudo hashear y debe conservarse en el manifiesto para no borrarlo.
        RemoteManifest.Entry pending = RemoteManifest.parse("ruta|1|2|");
        assertTrue(pending != null);
        assertEquals("", pending.sha256);
    }

    @Test
    public void indexOmiteLineasInvalidas() {
        Map<String, RemoteManifest.Entry> index = RemoteManifest.index(new String[]{
                "a.c|1|10|aaa",
                "basura",
                "b.c|2|20|bbb"
        });

        assertEquals(2, index.size());
        assertTrue(index.containsKey("a.c"));
        assertTrue(index.containsKey("b.c"));
    }

    @Test
    public void diffDetectaAltasModificacionesYBajas() {
        String[] before = {
                "igual.c|10|1|aaa",
                "cambia.c|10|1|aaa",
                "borra.c|10|1|aaa"
        };
        String[] after = {
                "igual.c|10|2|aaa",
                "cambia.c|10|2|bbb",
                "nuevo.c|5|2|ccc"
        };

        assertArrayEquals(new String[]{
                "A|nuevo.c",
                "D|borra.c",
                "M|cambia.c"
        }, RemoteManifest.diff(before, after));
    }

    @Test
    public void diffIgnoraElMtimeSiElContenidoEsIgual() {
        assertArrayEquals(new String[0], RemoteManifest.diff(
                new String[]{"a.c|10|1|aaa"},
                new String[]{"a.c|10|99|aaa"}));
    }

    @Test
    public void diffConManifiestosVacios() {
        assertArrayEquals(new String[]{"A|a.c"},
                RemoteManifest.diff(new String[0], new String[]{"a.c|1|1|aaa"}));
        assertArrayEquals(new String[]{"D|a.c"},
                RemoteManifest.diff(new String[]{"a.c|1|1|aaa"}, new String[0]));
        assertArrayEquals(new String[0], RemoteManifest.diff(null, null));
    }

    @Test
    public void changeKindYPathLeenElFormato() {
        assertEquals("M", RemoteManifest.changeKind("M|src/main.c"));
        assertEquals("src/main.c", RemoteManifest.changePath("M|src/main.c"));
        assertEquals("", RemoteManifest.changeKind(null));
        assertEquals("", RemoteManifest.changeKind("X"));
        assertEquals("", RemoteManifest.changePath("sin-formato"));
    }

    @Test
    public void sortedNoMutaElArregloOriginal() {
        String[] lines = {"b", "a"};

        assertArrayEquals(new String[]{"a", "b"}, RemoteManifest.sorted(lines));
        assertArrayEquals(new String[]{"b", "a"}, lines);
        assertArrayEquals(new String[0], RemoteManifest.sorted(null));
    }

    @Test
    public void sameContentComparaTamanoYHash() {
        RemoteManifest.Entry base =
                new RemoteManifest.Entry("a.c", 10, 1, "aaa");
        RemoteManifest.Entry other =
                new RemoteManifest.Entry("a.c", 10, 99, "aaa");

        assertTrue(base.sameContent(other));
        assertFalse(base.sameContent(new RemoteManifest.Entry("a.c", 11, 1, "aaa")));
        assertFalse(base.sameContent(new RemoteManifest.Entry("a.c", 10, 1, "bbb")));
        assertFalse(base.sameContent(null));
        // Sin hash no se puede afirmar que el contenido sea el mismo.
        assertFalse(base.sameContent(new RemoteManifest.Entry("a.c", 10, 1, "")));
        assertFalse(new RemoteManifest.Entry("a.c", 10, 1, "")
                .sameContent(new RemoteManifest.Entry("a.c", 10, 1, "")));
    }
}
