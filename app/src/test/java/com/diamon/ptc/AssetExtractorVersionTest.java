package com.diamon.ptc;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.*;

/**
 * Verifica que la actualización de SDCC refresque los assets extraídos sin tocar archivos ajenos.
 */
public class AssetExtractorVersionTest {

    @Test
    public void testRequiresReextractionWhenMarkerMissingOrOutdated() throws Exception {
        File root = Files.createTempDirectory("cpic_assets_test").toFile();
        try {
            File gp = new File(root, "usr/share/gputils");
            File sdcc = new File(root, "usr/share/sdcc");
            File oldEz80 = new File(sdcc, "lib/ez80_z80/dummy.lib");
            File bin = new File(root, "usr/bin");
            assertTrue(gp.mkdirs());
            assertTrue(oldEz80.getParentFile().mkdirs());
            assertTrue(oldEz80.createNewFile());
            assertTrue(bin.mkdirs());

            // Sin marcador (instalación v1.4.28) debe volver a extraer.
            assertFalse(AssetExtractor.areAssetsExtracted(root));

            // Con marcador antiguo debe volver a extraer.
            File marker = new File(root, "usr/.assets_version");
            Files.write(marker.toPath(), "sdcc-4.5.0-gputils-1.5.2".getBytes(StandardCharsets.UTF_8));
            assertFalse(AssetExtractor.areAssetsExtracted(root));

            // Al limpiar solo share/sdcc desaparece ez80_z80 y se conservan gputils/bin.
            AssetExtractor.clearStaleSdccShare(root);
            assertFalse(sdcc.exists());
            assertTrue(gp.exists());
            assertTrue(bin.exists());

            // Tras re-extraer y marcar la versión vigente ya no requiere repetir el proceso.
            assertTrue(sdcc.mkdirs());
            AssetExtractor.markAssetsExtracted(root);
            assertTrue(AssetExtractor.areAssetsExtracted(root));
        } finally {
            deleteTree(root);
        }
    }

    private void deleteTree(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteTree(child);
                }
            }
        }
        f.delete();
    }
}
