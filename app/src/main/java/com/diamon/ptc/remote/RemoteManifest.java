package com.diamon.ptc.remote;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Manifiesto de archivos de un proyecto remoto.
 *
 * <p>Formato de línea: {@code ruta/relativa|bytes|mtime|sha256}. El motor nativo
 * produce este mismo formato; esta clase existe para poder probarlo en la JVM y
 * para el camino de respaldo cuando la librería nativa no está disponible.
 */
public final class RemoteManifest {

    private RemoteManifest() {
    }

    public static final class Entry {
        public final String path;
        public final long size;
        public final long mtimeSeconds;
        public final String sha256;

        public Entry(String path, long size, long mtimeSeconds, String sha256) {
            this.path = path;
            this.size = size;
            this.mtimeSeconds = mtimeSeconds;
            this.sha256 = sha256;
        }

        public boolean sameContent(Entry other) {
            return other != null && size == other.size
                    && sha256 != null && !sha256.isEmpty()
                    && sha256.equals(other.sha256);
        }
    }

    public static String format(Entry entry) {
        return entry.path + "|" + entry.size + "|" + entry.mtimeSeconds + "|" + entry.sha256;
    }

    public static Entry parse(String line) {
        if (line == null) {
            return null;
        }
        int hashSeparator = line.lastIndexOf('|');
        if (hashSeparator <= 0) {
            return null;
        }
        int mtimeSeparator = line.lastIndexOf('|', hashSeparator - 1);
        if (mtimeSeparator <= 0) {
            return null;
        }
        int sizeSeparator = line.lastIndexOf('|', mtimeSeparator - 1);
        if (sizeSeparator <= 0) {
            return null;
        }
        try {
            String path = line.substring(0, sizeSeparator);
            long size = Long.parseLong(line.substring(sizeSeparator + 1, mtimeSeparator));
            long mtime = Long.parseLong(line.substring(mtimeSeparator + 1, hashSeparator));
            String hash = line.substring(hashSeparator + 1);
            if (path.isEmpty()) {
                return null;
            }
            return new Entry(path, size, mtime, hash);
        } catch (NumberFormatException error) {
            return null;
        }
    }

    public static Map<String, Entry> index(String[] lines) {
        Map<String, Entry> entries = new HashMap<>();
        if (lines == null) {
            return entries;
        }
        for (String line : lines) {
            Entry entry = parse(line);
            if (entry != null) {
                entries.put(entry.path, entry);
            }
        }
        return entries;
    }

    /**
     * Compara dos manifiestos y devuelve {@code A|ruta}, {@code M|ruta} o
     * {@code D|ruta} por cada archivo añadido, modificado o borrado.
     */
    public static String[] diff(String[] before, String[] after) {
        Map<String, Entry> previous = index(before);
        Map<String, Entry> current = index(after);

        List<String> changes = new ArrayList<>();
        for (Map.Entry<String, Entry> item : current.entrySet()) {
            Entry old = previous.get(item.getKey());
            if (old == null) {
                changes.add("A|" + item.getKey());
            } else if (!old.sameContent(item.getValue())) {
                changes.add("M|" + item.getKey());
            }
        }
        for (String path : previous.keySet()) {
            if (!current.containsKey(path)) {
                changes.add("D|" + path);
            }
        }
        Collections.sort(changes);
        return changes.toArray(new String[0]);
    }

    public static String changeKind(String change) {
        if (change == null || change.length() < 2 || change.charAt(1) != '|') {
            return "";
        }
        return change.substring(0, 1);
    }

    public static String changePath(String change) {
        if (change == null || change.length() < 2 || change.charAt(1) != '|') {
            return "";
        }
        return change.substring(2);
    }

    /** Convierte un manifiesto en líneas ordenadas (para persistir o probar). */
    public static String[] sorted(String[] lines) {
        String[] copy = lines == null ? new String[0] : Arrays.copyOf(lines, lines.length);
        Arrays.sort(copy);
        return copy;
    }
}
