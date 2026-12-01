package com.diamon.ptc.remote;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Utilidades de rutas del espacio remoto.
 *
 * <p>Todo lo que llega por SFTP o por el protocolo ACP se valida aquí antes de
 * tocar el disco. Es la primera línea de defensa contra rutas que escapan del
 * espejo local ({@code ..}, rutas absolutas, unidades de Windows).
 */
public final class RemotePaths {

    private RemotePaths() {
    }

    /** Devuelve {@code true} si la ruta es relativa y no intenta escapar. */
    public static boolean isSafeRelative(String path) {
        if (path == null || path.isEmpty() || path.length() > 4096) {
            return false;
        }
        if (path.charAt(0) == '/' || path.charAt(0) == '\\') {
            return false;
        }
        if (path.length() >= 2 && Character.isLetter(path.charAt(0)) && path.charAt(1) == ':') {
            return false;
        }
        for (int i = 0; i < path.length(); i++) {
            char value = path.charAt(i);
            if (value == '\\' || value == '\0' || value < 0x20 || value == 0x7f) {
                return false;
            }
        }
        String[] segments = path.split("/", -1);
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    /** Normaliza separadores y elimina segmentos vacíos, "." y "..". */
    public static String sanitize(String path) {
        if (path == null) {
            return "";
        }
        List<String> segments = new ArrayList<>();
        for (String segment : path.split("[/\\\\]+")) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                continue;
            }
            StringBuilder cleaned = new StringBuilder(segment.length());
            for (int i = 0; i < segment.length(); i++) {
                char value = segment.charAt(i);
                cleaned.append(value < 0x20 || value == 0x7f ? '_' : value);
            }
            segments.add(cleaned.toString());
        }
        return join(segments);
    }

    /**
     * Resuelve {@code relative} dentro de {@code root} comprobando que el
     * resultado canónico sigue estando dentro del espacio privado.
     */
    public static File resolveWithin(File root, String relative) throws IOException {
        if (root == null) {
            throw new IOException("Raíz nula");
        }
        if (!isSafeRelative(relative)) {
            throw new IOException("Ruta remota insegura: " + relative);
        }
        String canonicalRoot = root.getCanonicalPath();
        File candidate = new File(root, relative);
        String canonicalCandidate = candidate.getCanonicalPath();
        if (!canonicalCandidate.equals(canonicalRoot)
                && !canonicalCandidate.startsWith(canonicalRoot + File.separator)) {
            throw new IOException("La ruta escapa del proyecto: " + relative);
        }
        return candidate;
    }

    /**
     * Normaliza una ruta absoluta y exige que quede dentro de {@code root}.
     *
     * <p>Se usa con las rutas que llegan por ACP ({@code fs/read_text_file} y
     * {@code fs/write_text_file}). Sin esta comprobación, una ruta como
     * {@code /proyecto/../../etc/passwd} superaría una simple comparación de
     * prefijos. Aquí se eliminan {@code .} y segmentos vacíos, se rechaza
     * cualquier {@code ..} y se verifica el resultado contra la raíz.
     *
     * @throws IllegalArgumentException si la ruta es nula, vacía, contiene NUL
     *                                  o escapa de la raíz.
     */
    public static String normalizeAbsoluteWithin(String root, String path) {
        if (root == null || path == null) {
            throw new IllegalArgumentException("Ruta nula");
        }
        String base = root.trim().replace('\\', '/');
        if (!base.startsWith("/")) {
            throw new IllegalArgumentException("La raíz remota no es absoluta: " + root);
        }
        while (base.length() > 1 && base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }

        String value = path.trim().replace('\\', '/');
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Ruta remota vacía");
        }
        if (value.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("La ruta contiene NUL");
        }
        if (!value.startsWith("/")) {
            value = ("/".equals(base) ? "" : base) + "/" + value;
        }

        StringBuilder normalized = new StringBuilder();
        for (String segment : value.split("/")) {
            if (segment.isEmpty() || ".".equals(segment)) {
                continue;
            }
            if ("..".equals(segment)) {
                throw new IllegalArgumentException("La ruta contiene '..': " + path);
            }
            normalized.append('/').append(segment);
        }
        if (normalized.length() == 0) {
            normalized.append('/');
        }
        String result = normalized.toString();
        boolean withinRoot = "/".equals(base)
                || result.equals(base)
                || result.startsWith(base + "/");
        if (!withinRoot) {
            throw new IllegalArgumentException("La ruta escapa de la raíz: " + path);
        }
        return result;
    }

    /** Rutas que nunca deben sincronizarse ni hashearse. */
    public static List<String> defaultExcludes() {
        return Collections.unmodifiableList(Arrays.asList(
                ".git/",
                ".gradle/",
                "build/",
                "node_modules/",
                "__pycache__/",
                ".idea/",
                ".vscode/",
                "*.o",
                "*.obj",
                "*.apk",
                "*.aab",
                "*.class",
                "*.log",
                "*.tmp",
                "terminal_cache.tmp"));
    }

    public static boolean isExcluded(String relativePath, boolean isDirectory, List<String> patterns) {
        if (patterns == null || patterns.isEmpty()) {
            return false;
        }
        String baseName = baseName(relativePath);
        for (String raw : patterns) {
            if (raw == null || raw.isEmpty() || raw.startsWith("#")) {
                continue;
            }
            boolean directoryOnly = raw.endsWith("/");
            String pattern = directoryOnly ? raw.substring(0, raw.length() - 1) : raw;
            if (directoryOnly) {
                if (!isDirectory) {
                    continue;
                }
                if (pattern.indexOf('/') < 0) {
                    if (matchesGlob(pattern, baseName) || relativePath.startsWith(pattern + "/")
                            || relativePath.contains("/" + pattern + "/")) {
                        return true;
                    }
                } else if (matchesGlob(pattern, relativePath) || relativePath.startsWith(pattern + "/")) {
                    return true;
                }
                continue;
            }

            if (pattern.indexOf('/') < 0) {
                if (matchesGlob(pattern, baseName)) {
                    return true;
                }
            } else if (matchesGlob(pattern, relativePath)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Variante para rutas de archivo sueltas que llegan del listado remoto:
     * los patrones de directorio ({@code build/}, {@code .git/}) se aplican
     * como prefijo en cualquier nivel.
     */
    public static boolean isExcludedPath(String relativePath, List<String> patterns) {
        if (relativePath == null || patterns == null || patterns.isEmpty()) {
            return false;
        }
        String baseName = baseName(relativePath);
        for (String raw : patterns) {
            if (raw == null || raw.isEmpty() || raw.startsWith("#")) {
                continue;
            }
            if (raw.endsWith("/")) {
                String directory = raw.substring(0, raw.length() - 1);
                if (relativePath.equals(directory)
                        || relativePath.startsWith(directory + "/")
                        || relativePath.contains("/" + directory + "/")) {
                    return true;
                }
                continue;
            }
            if (raw.indexOf('/') < 0) {
                if (matchesGlob(raw, baseName)) {
                    return true;
                }
            } else if (matchesGlob(raw, relativePath)) {
                return true;
            }
        }
        return false;
    }

    public static String baseName(String path) {
        if (path == null) {
            return "";
        }
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    public static String parentOf(String path) {
        if (path == null) {
            return "";
        }
        int slash = path.lastIndexOf('/');
        return slash <= 0 ? "" : path.substring(0, slash);
    }

    public static String join(List<String> segments) {
        StringBuilder builder = new StringBuilder();
        for (String segment : segments) {
            if (segment.isEmpty()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('/');
            }
            builder.append(segment);
        }
        return builder.toString();
    }

    static boolean matchesGlob(String pattern, String text) {
        int patternIndex = 0;
        int textIndex = 0;
        int starIndex = -1;
        int starTextIndex = -1;

        while (textIndex < text.length()) {
            if (patternIndex < pattern.length()
                    && (pattern.charAt(patternIndex) == '?' || pattern.charAt(patternIndex) == text.charAt(textIndex))) {
                patternIndex++;
                textIndex++;
            } else if (patternIndex < pattern.length() && pattern.charAt(patternIndex) == '*') {
                starIndex = patternIndex++;
                starTextIndex = textIndex;
            } else if (starIndex != -1) {
                patternIndex = starIndex + 1;
                textIndex = ++starTextIndex;
            } else {
                return false;
            }
        }
        while (patternIndex < pattern.length() && pattern.charAt(patternIndex) == '*') {
            patternIndex++;
        }
        return patternIndex == pattern.length();
    }

    public interface WalkVisitor {
        void visit(File file, String relativePath);
    }

    /** Recorre un árbol local omitiendo symlinks y patrones excluidos. */
    public static void walkTree(File current,
                                String prefix,
                                List<String> excludes,
                                WalkVisitor visitor) {
        if (current == null) {
            return;
        }
        String canonicalRoot;
        try {
            canonicalRoot = current.getCanonicalPath();
        } catch (IOException error) {
            return;
        }
        walkTree(current, prefix, excludes, visitor, canonicalRoot);
    }

    private static void walkTree(File current,
                                 String prefix,
                                 List<String> excludes,
                                 WalkVisitor visitor,
                                 String canonicalRoot) {
        File[] children = current.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            String relative = prefix.isEmpty() ? child.getName() : prefix + "/" + child.getName();
            if (isExcluded(relative, child.isDirectory(), excludes)) {
                continue;
            }
            // getCanonicalPath resuelve symlinks: si el destino sale del árbol,
            // no se visita. Así un enlace creado por SFTP no filtra archivos
            // externos al manifiesto ni al espejo.
            String canonicalChild;
            try {
                canonicalChild = child.getCanonicalPath();
            } catch (IOException error) {
                continue;
            }
            if (!canonicalChild.equals(canonicalRoot)
                    && !canonicalChild.startsWith(canonicalRoot + File.separator)) {
                continue;
            }
            if (child.isDirectory()) {
                walkTree(child, relative, excludes, visitor, canonicalRoot);
            } else if (child.isFile()) {
                visitor.visit(child, relative);
            }
        }
    }
}
