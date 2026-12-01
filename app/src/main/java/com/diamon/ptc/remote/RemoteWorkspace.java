package com.diamon.ptc.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Espejo local del proyecto remoto.
 *
 * <p>Los archivos viven en el almacenamiento privado de la app
 * ({@code filesDir/remote/<perfil>/}) para que el editor pueda abrirlos sin
 * permisos de almacenamiento y para que ningún otro proceso pueda leerlos. El
 * estado de sincronización (manifiesto y archivos sucios) se guarda aparte,
 * fuera del árbol que se sincroniza.
 */
public final class RemoteWorkspace {
    private static final String TAG = "RemoteWorkspace";

    private final File root;
    private final File stateDir;
    private final SharedPreferences preferences;

    public RemoteWorkspace(Context context, String profileId) {
        File base = new File(context.getApplicationContext().getFilesDir(), "remote");
        this.root = new File(base, profileId);
        this.stateDir = new File(new File(context.getApplicationContext().getFilesDir(), "remote-state"),
                profileId);
        this.preferences = context.getApplicationContext()
                .getSharedPreferences("cpic_remote_workspace_" + profileId, Context.MODE_PRIVATE);

        if (!root.exists() && !root.mkdirs()) {
            Log.e(TAG, "No se pudo crear el espejo local " + root);
        }
        if (!stateDir.exists() && !stateDir.mkdirs()) {
            Log.e(TAG, "No se pudo crear el estado local " + stateDir);
        }
    }

    public File root() {
        return root;
    }

    public File resolve(String relativePath) throws IOException {
        return RemotePaths.resolveWithin(root, relativePath);
    }

    public boolean exists() {
        return root.isDirectory();
    }

    public void clear() {
        deleteRecursively(root);
        deleteRecursively(stateDir);
        preferences.edit().clear().apply();
        if (!root.exists() && !root.mkdirs()) {
            Log.e(TAG, "No se pudo recrear el espejo local " + root);
        }
        if (!stateDir.exists() && !stateDir.mkdirs()) {
            Log.e(TAG, "No se pudo recrear el estado local " + stateDir);
        }
    }

    // ------------------------------------------------------------------
    // Manifiesto
    // ------------------------------------------------------------------

    public synchronized String[] loadManifest() {
        File file = new File(stateDir, "manifest.txt");
        if (!file.isFile()) {
            return new String[0];
        }
        List<String> valid = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    valid.add(line);
                }
            }
        } catch (IOException error) {
            Log.w(TAG, "No se pudo leer el manifiesto local", error);
            return new String[0];
        }
        return valid.toArray(new String[0]);
    }

    public synchronized void saveManifest(String[] manifest) {
        File file = new File(stateDir, "manifest.txt");
        try (FileOutputStream output = new FileOutputStream(file)) {
            StringBuilder builder = new StringBuilder();
            for (String line : RemoteManifest.sorted(manifest)) {
                builder.append(line).append('\n');
            }
            output.write(builder.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException error) {
            Log.w(TAG, "No se pudo guardar el manifiesto local", error);
        }
    }

    // ------------------------------------------------------------------
    // Archivos sucios (editados en el teléfono)
    // ------------------------------------------------------------------

    /** Marca un archivo local como pendiente de subir, recordando su base remota. */
    public synchronized void markDirty(String relativePath, String remoteBaseHash) {
        String raw = preferences.getString("dirty", "{}");
        try {
            JSONObject object = new JSONObject(raw);
            object.put(relativePath, remoteBaseHash == null ? "" : remoteBaseHash);
            preferences.edit().putString("dirty", object.toString()).apply();
        } catch (JSONException error) {
            Log.e(TAG, "No se pudo marcar el archivo sucio", error);
        }
    }

    public synchronized void clearDirty(String relativePath) {
        String raw = preferences.getString("dirty", "{}");
        try {
            JSONObject object = new JSONObject(raw);
            object.remove(relativePath);
            preferences.edit().putString("dirty", object.toString()).apply();
        } catch (JSONException error) {
            Log.e(TAG, "No se pudo limpiar el archivo sucio", error);
        }
    }

    public synchronized Map<String, String> dirtyFiles() {
        Map<String, String> dirty = new LinkedHashMap<>();
        String raw = preferences.getString("dirty", "{}");
        try {
            JSONObject object = new JSONObject(raw);
            Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                dirty.put(key, object.optString(key, ""));
            }
        } catch (JSONException error) {
            Log.e(TAG, "Estado de archivos sucios corrupto", error);
        }
        return dirty;
    }

    public String localHash(String relativePath) {
        try {
            File file = resolve(relativePath);
            return file.isFile() ? NativeAgentBridge.sha256File(file) : null;
        } catch (IOException error) {
            return null;
        }
    }

    public synchronized String readText(String relativePath) {
        try {
            File file = resolve(relativePath);
            if (!file.isFile()) {
                return "";
            }
            byte[] data = new byte[(int) file.length()];
            try (FileInputStream input = new FileInputStream(file)) {
                int offset = 0;
                while (offset < data.length) {
                    int read = input.read(data, offset, data.length - offset);
                    if (read < 0) {
                        break;
                    }
                    offset += read;
                }
            }
            return new String(data, StandardCharsets.UTF_8);
        } catch (IOException error) {
            Log.w(TAG, "No se pudo leer " + relativePath, error);
            return "";
        }
    }

    public synchronized boolean writeText(String relativePath, String content) {
        try {
            File file = resolve(relativePath);
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return false;
            }
            try (FileOutputStream output = new FileOutputStream(file)) {
                output.write(content.getBytes(StandardCharsets.UTF_8));
            }
            return true;
        } catch (IOException error) {
            Log.w(TAG, "No se pudo escribir " + relativePath, error);
            return false;
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
