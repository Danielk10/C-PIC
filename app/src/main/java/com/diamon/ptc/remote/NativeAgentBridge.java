package com.diamon.ptc.remote;

import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Puente con el motor nativo del agente remoto.
 *
 * <p>La app ya carga la librería {@code libptc.so} desde {@code MainActivity};
 * esta clase la reutiliza cuando está disponible y cae a implementaciones Java
 * cuando la carga falla (por ejemplo en tests de JVM o en un ABI no soportado).
 */
public final class NativeAgentBridge {
    private static final String TAG = "NativeAgentBridge";

    private static final Object LOAD_LOCK = new Object();
    private static boolean loadAttempted;
    private static boolean available;

    private NativeAgentBridge() {
    }

    public static boolean isAvailable() {
        synchronized (LOAD_LOCK) {
            if (!loadAttempted) {
                loadAttempted = true;
                try {
                    System.loadLibrary("ptc");
                    available = true;
                } catch (Throwable error) {
                    Log.w(TAG, "libptc.so no disponible, se usa la ruta Java", error);
                    available = false;
                }
            }
            return available;
        }
    }

    public static String sha256Text(String text) {
        if (text == null) {
            return null;
        }
        if (isAvailable()) {
            try {
                return nativeSha256Text(text);
            } catch (Throwable error) {
                Log.w(TAG, "nativeSha256Text falló", error);
            }
        }
        return sha256Hex(text.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256File(File file) {
        if (file == null || !file.isFile()) {
            return null;
        }
        if (isAvailable()) {
            try {
                return nativeSha256File(file.getAbsolutePath());
            } catch (Throwable error) {
                Log.w(TAG, "nativeSha256File falló", error);
            }
        }
        try (InputStream input = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            return toHex(digest.digest());
        } catch (Exception error) {
            Log.w(TAG, "No se pudo hashear " + file, error);
            return null;
        }
    }

    public static String[] manifest(File root, String[] excludes) {
        if (root == null || !root.isDirectory()) {
            return new String[0];
        }
        if (isAvailable()) {
            try {
                String[] result = nativeManifest(root.getAbsolutePath(), excludes);
                if (result != null) {
                    return result;
                }
            } catch (Throwable error) {
                Log.w(TAG, "nativeManifest falló", error);
            }
        }
        return javaManifest(root, excludes);
    }

    public static String[] diffManifest(String[] before, String[] after) {
        if (before == null) {
            before = new String[0];
        }
        if (after == null) {
            after = new String[0];
        }
        if (isAvailable()) {
            try {
                String[] result = nativeManifestDiff(before, after);
                if (result != null) {
                    return result;
                }
            } catch (Throwable error) {
                Log.w(TAG, "nativeManifestDiff falló", error);
            }
        }
        return RemoteManifest.diff(before, after);
    }

    /**
     * Hunks de líneas cambiadas: {@code [oldStart, oldCount, newStart, newCount]}.
     *
     * @return arreglo aplanado o {@code null} si el motor nativo no está
     *         disponible; quien llama debe reemplazar el texto completo.
     */
    public static int[] lineHunks(String oldText, String newText) {
        if (oldText == null || newText == null) {
            return null;
        }
        if (!isAvailable()) {
            return null;
        }
        try {
            return nativeLineHunks(oldText, newText);
        } catch (Throwable error) {
            Log.w(TAG, "nativeLineHunks falló", error);
            return null;
        }
    }

    public static boolean isSafeRelativePath(String path) {
        if (!RemotePaths.isSafeRelative(path)) {
            return false;
        }
        if (!isAvailable()) {
            return true;
        }
        try {
            return nativeIsSafeRelativePath(path);
        } catch (Throwable error) {
            Log.w(TAG, "nativeIsSafeRelativePath falló", error);
            return true;
        }
    }

    public static String sanitizeRelativePath(String path) {
        if (isAvailable()) {
            try {
                String result = nativeSanitizeRelativePath(path);
                if (result != null) {
                    return result;
                }
            } catch (Throwable error) {
                Log.w(TAG, "nativeSanitizeRelativePath falló", error);
            }
        }
        return RemotePaths.sanitize(path);
    }

    private static String[] javaManifest(File root, String[] excludes) {
        List<String> patterns = excludes == null
                ? Collections.<String>emptyList()
                : Arrays.asList(excludes);
        List<String> lines = new ArrayList<>();
        collectManifest(root, "", patterns, lines);
        Collections.sort(lines);
        return lines.toArray(new String[0]);
    }

    private static void collectManifest(File directory,
                                        String relative,
                                        List<String> patterns,
                                        List<String> out) {
        File[] children = directory.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            String childRelative = relative.isEmpty()
                    ? child.getName()
                    : relative + "/" + child.getName();
            if (RemotePaths.isExcluded(childRelative, child.isDirectory(), patterns)) {
                continue;
            }
            if (child.isDirectory()) {
                collectManifest(child, childRelative, patterns, out);
                continue;
            }
            if (!child.isFile()) {
                continue;
            }
            String hash = sha256File(child);
            if (hash == null) {
                continue;
            }
            out.add(childRelative + "|" + child.length() + "|" + (child.lastModified() / 1000L) + "|" + hash);
        }
    }

    private static String sha256Hex(byte[] data) {
        try {
            return toHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (Exception error) {
            Log.e(TAG, "SHA-256 no disponible", error);
            return null;
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            builder.append(Character.forDigit((value >> 4) & 0x0f, 16));
            builder.append(Character.forDigit(value & 0x0f, 16));
        }
        return builder.toString();
    }

    // Motor nativo (app/src/main/cpp/agent/agent_jni.cpp)

    private static native String nativeSha256Text(String text);

    private static native String nativeSha256File(String absolutePath);

    private static native String[] nativeManifest(String rootPath, String[] excludes);

    private static native String[] nativeManifestDiff(String[] before, String[] after);

    private static native int[] nativeLineHunks(String oldText, String newText);

    private static native boolean nativeIsSafeRelativePath(String path);

    private static native String nativeSanitizeRelativePath(String path);
}
