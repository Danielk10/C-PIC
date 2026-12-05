package com.diamon.ptc.remote;

import android.os.Looper;
import android.text.Editable;
import android.widget.EditText;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * Aplica cambios que llegan del host sobre el editor abierto.
 *
 * <p>En lugar de reemplazar todo el texto (lo que mueve el cursor al final y
 * rompe el scroll), se calculan los hunks de líneas en el motor nativo y se
 * aplican en orden inverso. El cursor se reajusta según el delta de caracteres
 * de los hunks que quedan antes de su posición.
 */
public final class EditorBridge {

    public interface Callback {
        void onRemoteApplied(String path, int hunkCount);

        void onRemoteReloaded(String path);
    }

    private WeakReference<EditText> editorRef = new WeakReference<>(null);
    private volatile String openPath;
    private volatile boolean applying;

    public void attach(EditText editor, String relativePath) {
        editorRef = new WeakReference<>(editor);
        openPath = relativePath;
    }

    public void detach() {
        editorRef = new WeakReference<>(null);
        openPath = null;
    }

    public boolean isAttached() {
        return editorRef.get() != null;
    }

    public String openPath() {
        return openPath;
    }

    /** {@code true} mientras el texto lo está escribiendo el agente. */
    public boolean isApplying() {
        return applying;
    }

    /**
     * Aplica {@code content} si el editor muestra {@code relativePath}.
     *
     * @return {@code true} si el texto cambió.
     */
    public boolean applyRemote(String relativePath, String content, Callback callback) {
        EditText editor = editorRef.get();
        if (editor == null || relativePath == null || !relativePath.equals(openPath)) {
            return false;
        }
        if (content == null) {
            return false;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            editor.post(() -> applyRemote(relativePath, content, callback));
            return true;
        }

        Editable editable = editor.getText();
        String current = editable == null ? "" : editable.toString();
        if (current.equals(content)) {
            return false;
        }

        int cursor = editor.getSelectionStart();
        int[] hunks = NativeAgentBridge.lineHunks(current, content);
        if (hunks != null && hunks.length % 4 != 0) {
            // Un resultado corrupto del motor nativo nunca debe indexar fuera
            // del texto: se descarta y se reemplaza el contenido completo.
            hunks = null;
        }
        applying = true;
        try {
            if (hunks == null || hunks.length == 0) {
                return replaceAll(editor, content, cursor, relativePath, callback);
            }

            int[] oldStarts = lineStarts(current);
            int[] newStarts = lineStarts(content);
            int hunkCount = hunks.length / 4;
            int cursorDelta = 0;

            List<int[]> pending = new ArrayList<>();
            int previousOldEnd = 0;
            int previousNewEnd = 0;
            for (int i = 0; i < hunkCount; i++) {
                int oldStartLine = hunks[i * 4];
                int oldCount = hunks[i * 4 + 1];
                int newStartLine = hunks[i * 4 + 2];
                int newCount = hunks[i * 4 + 3];

                if (oldStartLine < 0 || oldCount < 0 || newStartLine < 0 || newCount < 0
                        || oldStartLine < previousOldEnd
                        || newStartLine < previousNewEnd
                        || oldStartLine + oldCount > oldStarts.length - 1
                        || newStartLine + newCount > newStarts.length - 1) {
                    return replaceAll(editor, content, cursor, relativePath, callback);
                }
                previousOldEnd = oldStartLine + oldCount;
                previousNewEnd = newStartLine + newCount;

                int oldStartChar = oldStarts[oldStartLine];
                int oldEndChar = oldStarts[oldStartLine + oldCount];
                int newStartChar = newStarts[newStartLine];
                int newEndChar = newStarts[newStartLine + newCount];

                if (oldStartChar < 0 || oldEndChar < oldStartChar
                        || oldEndChar > editable.length()
                        || newStartChar < 0 || newEndChar < newStartChar
                        || newEndChar > content.length()) {
                    return replaceAll(editor, content, cursor, relativePath, callback);
                }

                if (oldEndChar <= cursor) {
                    cursorDelta += (newEndChar - newStartChar) - (oldEndChar - oldStartChar);
                } else if (oldStartChar < cursor) {
                    cursor = oldStartChar;
                }
                pending.add(new int[]{oldStartChar, oldEndChar, newStartChar, newEndChar});
            }

            for (int i = pending.size() - 1; i >= 0; i--) {
                int[] hunk = pending.get(i);
                editable.replace(hunk[0], hunk[1], content.substring(hunk[2], hunk[3]));
            }

            if (!editable.toString().equals(content)) {
                // Los hunks se aplicaron sobre un texto que cambió mientras
                // tanto: el reemplazo completo garantiza el resultado.
                return replaceAll(editor, content, cursor + cursorDelta, relativePath, callback);
            }

            int end = editable.length();
            editor.setSelection(clamp(cursor + cursorDelta, end));
            if (callback != null) {
                callback.onRemoteApplied(relativePath, hunkCount);
            }
            return true;
        } finally {
            applying = false;
        }
    }

    /** Reemplazo completo, usado cuando los hunks no son seguros de aplicar. */
    private boolean replaceAll(EditText editor,
                               String content,
                               int cursor,
                               String relativePath,
                               Callback callback) {
        editor.setText(content);
        int end = editor.getText() == null ? 0 : editor.getText().length();
        editor.setSelection(clamp(cursor, end));
        if (callback != null) {
            callback.onRemoteReloaded(relativePath);
        }
        return true;
    }

    private static int[] lineStarts(String text) {
        List<Integer> starts = new ArrayList<>();
        starts.add(0);
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                starts.add(i + 1);
            }
        }
        // Sentinela de fin de archivo: permite representar inserciones al final
        // cuando la última línea no termina en '\n'.
        if (!text.isEmpty() && text.charAt(text.length() - 1) != '\n') {
            starts.add(text.length());
        }
        int[] result = new int[starts.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = starts.get(i);
        }
        return result;
    }

    private static int clamp(int value, int max) {
        if (value < 0) {
            return 0;
        }
        return Math.min(value, max);
    }
}
