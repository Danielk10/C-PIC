package com.diamon.ptc;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Clase utilitaria para extraer archivos de assets al directorio interno de la
 * aplicacion.
 * Crea la estructura de subdirectorios exactamente como esta en assets.
 */
public class AssetExtractor {
    private static final String TAG = "AssetExtractor";
    private static final int BUFFER_SIZE = 8192;
    public static final String ASSETS_VERSION = "sdcc-4.6.0-gputils-1.5.2";
    private static final String MARKER_PATH = "usr/.assets_version";

    /**
     * Extrae recursivamente archivos desde assets al directorio de destino.
     * Solo copia archivos que no existan.
     *
     * @param context   Contexto de la aplicacion
     * @param assetPath Ruta dentro de assets (ej:
     *                  "data/data/com.diamon.ptc/files/usr/share")
     * @param destDir   Directorio de destino (ej: context.getFilesDir())
     * @return true si la extraccion fue exitosa
     */
    public static boolean extractAssets(Context context, String assetPath, File destDir) {
        return extractAssets(context, assetPath, destDir, false);
    }

    /**
     * Extrae recursivamente archivos desde assets al directorio de destino.
     *
     * @param context   Contexto de la aplicacion
     * @param assetPath Ruta dentro de assets
     * @param destDir   Directorio de destino
     * @param overwrite Si es true, reemplaza archivos existentes (actualización de toolchain)
     * @return true si la extraccion fue exitosa
     */
    public static boolean extractAssets(Context context, String assetPath, File destDir, boolean overwrite) {
        AssetManager assetManager = context.getAssets();

        try {
            String[] files = assetManager.list(assetPath);

            if (files == null || files.length == 0) {
                // Es un archivo, copiarlo
                return copyAssetFile(assetManager, assetPath, destDir, overwrite);
            } else {
                // Es un directorio, crearlo y procesar recursivamente
                if (!destDir.exists() && !destDir.mkdirs()) {
                    Log.e(TAG, "No se pudo crear directorio: " + destDir.getAbsolutePath());
                    return false;
                }

                for (String fileName : files) {
                    String childAssetPath = assetPath + "/" + fileName;
                    File childDestDir = new File(destDir, fileName);

                    // Verificar si es un directorio o archivo
                    String[] subFiles = assetManager.list(childAssetPath);
                    if (subFiles != null && subFiles.length > 0) {
                        // Es un subdirectorio
                        if (!extractAssets(context, childAssetPath, childDestDir, overwrite)) {
                            return false;
                        }
                    } else {
                        // Es un archivo
                        if (!copyAssetFile(assetManager, childAssetPath, destDir, overwrite)) {
                            return false;
                        }
                    }
                }
                return true;
            }
        } catch (IOException e) {
            Log.e(TAG, "Error extrayendo assets: " + e.getMessage());
            return false;
        }
    }

    /**
     * Copia un archivo individual desde assets.
     */
    private static boolean copyAssetFile(AssetManager assetManager, String assetPath, File destDir, boolean overwrite) {
        String fileName = assetPath.substring(assetPath.lastIndexOf('/') + 1);
        File destFile = new File(destDir, fileName);

        // Si el archivo ya existe y no se fuerza sobrescritura, omitir
        if (destFile.exists() && !overwrite) {
            return true;
        }

        // Asegurar que el directorio padre existe
        if (!destDir.exists() && !destDir.mkdirs()) {
            Log.e(TAG, "No se pudo crear directorio: " + destDir.getAbsolutePath());
            return false;
        }

        try (InputStream in = assetManager.open(assetPath);
                OutputStream out = new FileOutputStream(destFile)) {

            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
            Log.d(TAG, "Copiado: " + destFile.getAbsolutePath());
            return true;

        } catch (IOException e) {
            Log.e(TAG, "Error copiando " + assetPath + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * Elimina de forma segura el directorio de recursos SDCC obsoleto antes de
     * extraer una nueva versión del compilador (por ejemplo, al quitar ez80_z80 o asm/r2k).
     */
    public static void clearStaleSdccShare(File filesDir) {
        deleteRecursive(new File(filesDir, "usr/share/sdcc"));
    }

    private static void deleteRecursive(File target) {
        if (target == null || !target.exists()) {
            return;
        }
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        if (!target.delete()) {
            Log.w(TAG, "No se pudo eliminar: " + target.getAbsolutePath());
        }
    }

    /**
     * Verifica si los assets ya fueron extraidos para la versión actual del toolchain.
     */
    public static boolean areAssetsExtracted(Context context) {
        return areAssetsExtracted(context.getFilesDir());
    }

    static boolean areAssetsExtracted(File filesDir) {
        File gpUtilsDir = new File(filesDir, "usr/share/gputils");
        File sdccDir = new File(filesDir, "usr/share/sdcc");
        File binDir = new File(filesDir, "usr/bin");
        if (!gpUtilsDir.exists() || !sdccDir.exists() || !binDir.exists()) {
            return false;
        }
        File marker = new File(filesDir, MARKER_PATH);
        if (!marker.isFile()) {
            return false;
        }
        try (FileInputStream in = new FileInputStream(marker)) {
            byte[] buf = new byte[128];
            int len = in.read(buf);
            if (len <= 0) {
                return false;
            }
            String stored = new String(buf, 0, len, StandardCharsets.UTF_8).trim();
            return ASSETS_VERSION.equals(stored);
        } catch (IOException e) {
            return false;
        }
    }

    public static void markAssetsExtracted(Context context) {
        markAssetsExtracted(context.getFilesDir());
    }

    static void markAssetsExtracted(File filesDir) {
        File marker = new File(filesDir, MARKER_PATH);
        File parent = marker.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return;
        }
        try (FileOutputStream out = new FileOutputStream(marker)) {
            out.write(ASSETS_VERSION.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            Log.e(TAG, "Error guardando marcador de assets: " + e.getMessage());
        }
    }
}
