package com.diamon.ptc;

import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Almacén persistente de proyectos por arquitectura y lenguaje.
 *
 * <p>Cada espacio de trabajo (por ejemplo {@code pic14_c}, {@code pic14_asm} o
 * {@code mcs51}) tiene su propia carpeta dentro de
 * {@code filesDir/workspace/<espacio>/}. Cada proyecto guarda sus fuentes
 * ({@code .c}, {@code .h}, {@code .asm} y {@code .inc}) y un archivo de
 * metadatos con el nombre visible, el modo activo y el archivo activo. La
 * plantilla es un proyecto más: se puede renombrar y borrar como cualquier
 * otro.</p>
 */
public final class ProjectStore {

    private static final String TAG = "ProjectStore";
    public static final String TEMPLATE_ID = "_template";
    public static final String META_FILE = ".cpic-project.properties";
    public static final String MODE_C = "c";
    public static final String MODE_ASM = "asm";
    private static final String LEGACY_MARKER = ".legacy-projects-migrated";
    private static final Comparator<File> FILE_NAME_ORDER = (left, right) ->
            left.getName().compareToIgnoreCase(right.getName());

    /** Proyecto cargado desde disco. */
    public static final class Project {
        public final String id;
        public final File dir;
        public final boolean template;
        public String name;
        public String mode = MODE_C;
        public String activeC = "";
        public String activeAsm = "";
        public int subArch = 0;
        public long updatedAt = 0L;

        Project(String id, String name, File dir, boolean template) {
            this.id = id;
            this.name = name == null || name.trim().isEmpty() ? id : name;
            this.dir = dir;
            this.template = template;
        }
    }

    /** Contenido completo de un proyecto: fuentes C, fuentes ASM y estado. */
    public static final class Snapshot {
        public final LinkedHashMap<String, String> cFiles = new LinkedHashMap<>();
        public final LinkedHashMap<String, String> asmFiles = new LinkedHashMap<>();
        public String activeC = "";
        public String activeAsm = "";
        public String mode = MODE_C;
        public int subArch = 0;

        public boolean isEmpty() {
            return cFiles.isEmpty() && asmFiles.isEmpty();
        }

        public LinkedHashMap<String, String> allFiles() {
            LinkedHashMap<String, String> all = new LinkedHashMap<>();
            all.putAll(cFiles);
            all.putAll(asmFiles);
            return all;
        }
    }

    private final File root;
    private final File legacyRoot;

    /** Constructor para pruebas o para usar una raíz explícita. */
    public ProjectStore(File root) {
        this(root, null);
    }

    public ProjectStore(File root, File legacyRoot) {
        this.root = root;
        this.legacyRoot = legacyRoot;
        if (root != null && !root.exists()) {
            //noinspection ResultOfMethodCallIgnored
            root.mkdirs();
        }
    }

    public File getRoot() {
        return root;
    }

    public File getArchitectureDir(String archKey) {
        File dir = new File(root, sanitizeId(archKey));
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public Project get(String archKey, String projectId) {
        if (projectId == null || projectId.trim().isEmpty()) {
            return null;
        }
        File dir = new File(getArchitectureDir(archKey), sanitizeId(projectId));
        if (!dir.isDirectory()) {
            return null;
        }
        Project project = new Project(dir.getName(), dir.getName(), dir,
                TEMPLATE_ID.equals(dir.getName()));
        readMeta(project);
        return project;
    }

    public List<Project> list(String archKey) {
        List<Project> projects = new ArrayList<>();
        File[] children = getArchitectureDir(archKey).listFiles();
        if (children == null) {
            return projects;
        }
        Arrays.sort(children, FILE_NAME_ORDER);
        for (File child : children) {
            if (!child.isDirectory()) {
                continue;
            }
            Project project = new Project(child.getName(), child.getName(), child,
                    TEMPLATE_ID.equals(child.getName()));
            readMeta(project);
            projects.add(project);
        }
        Collections.sort(projects, (left, right) ->
                left.name.compareToIgnoreCase(right.name));
        return projects;
    }

    /**
     * Devuelve la plantilla del espacio de trabajo. Si todavía no existe, la
     * crea con el código de ejemplo recibido. La plantilla no se reescribe
     * cuando ya tiene fuentes, para no borrar los cambios del usuario.
     */
    public Project getOrCreateTemplate(String archKey, String templateName, int subArch,
                                       String cCode, String asmCode) {
        File dir = new File(getArchitectureDir(archKey), TEMPLATE_ID);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        Project project = new Project(TEMPLATE_ID, templateName, dir, true);
        readMeta(project);
        Snapshot snapshot = load(project);
        if (snapshot.isEmpty()) {
            // El archivo principal de la plantilla usa su nombre visible, igual
            // que cualquier proyecto (por ejemplo asm_project.asm).
            String base = sanitizeId(templateName);
            if (base.isEmpty()) {
                base = "template";
            }
            String cName = base + ".c";
            String asmName = base + ".asm";
            if (cCode != null && !cCode.isEmpty()) {
                snapshot.cFiles.put(cName, cCode);
                snapshot.activeC = cName;
            }
            if (asmCode != null && !asmCode.isEmpty()) {
                snapshot.asmFiles.put(asmName, asmCode);
                snapshot.activeAsm = asmName;
            }
            if (snapshot.isEmpty()) {
                snapshot.cFiles.put(cName, "");
                snapshot.activeC = cName;
            }
            snapshot.mode = snapshot.cFiles.isEmpty() ? MODE_ASM : MODE_C;
            snapshot.subArch = subArch;
            save(project, snapshot);
        } else {
            writeMeta(project);
        }
        return project;
    }

    public Snapshot load(Project project) {
        Snapshot snapshot = new Snapshot();
        if (project == null || !project.dir.isDirectory()) {
            return snapshot;
        }
        File[] files = project.dir.listFiles();
        if (files != null) {
            Arrays.sort(files, FILE_NAME_ORDER);
            for (File file : files) {
                if (!file.isFile() || !isSourceFile(file.getName())) {
                    continue;
                }
                String content = readFile(file);
                if (isCFile(file.getName())) {
                    snapshot.cFiles.put(file.getName(), content);
                } else {
                    snapshot.asmFiles.put(file.getName(), content);
                }
            }
        }
        snapshot.activeC = project.activeC;
        snapshot.activeAsm = project.activeAsm;
        snapshot.subArch = project.subArch;
        if (snapshot.cFiles.isEmpty() && !snapshot.asmFiles.isEmpty()) {
            snapshot.mode = MODE_ASM;
        } else if (snapshot.asmFiles.isEmpty() && !snapshot.cFiles.isEmpty()) {
            snapshot.mode = MODE_C;
        } else {
            snapshot.mode = project.mode;
        }
        return snapshot;
    }

    public boolean save(Project project, Snapshot snapshot) {
        if (project == null || snapshot == null) {
            return false;
        }
        if (!project.dir.exists() && !project.dir.mkdirs()) {
            return false;
        }
        LinkedHashMap<String, String> allFiles = snapshot.allFiles();
        File[] existing = project.dir.listFiles();
        if (existing != null) {
            for (File file : existing) {
                if (file.isFile() && isSourceFile(file.getName())
                        && !allFiles.containsKey(file.getName())) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
            }
        }
        for (Map.Entry<String, String> entry : allFiles.entrySet()) {
            String name = safeSourceName(entry.getKey());
            if (name.isEmpty()) {
                continue;
            }
            if (!writeFile(new File(project.dir, name),
                    entry.getValue() == null ? "" : entry.getValue())) {
                return false;
            }
        }
        project.mode = snapshot.mode == null ? MODE_C : snapshot.mode;
        project.activeC = snapshot.activeC == null ? "" : snapshot.activeC;
        project.activeAsm = snapshot.activeAsm == null ? "" : snapshot.activeAsm;
        project.subArch = snapshot.subArch;
        project.updatedAt = System.currentTimeMillis();
        return writeMeta(project);
    }

    /**
     * Crea un proyecto nuevo. Devuelve {@code null} si el nombre está vacío o
     * si ya existe otro proyecto con el mismo identificador.
     */
    public Project create(String archKey, String name, Snapshot seed) {
        String cleanName = sanitizeId(name);
        if (cleanName.isEmpty() || TEMPLATE_ID.equals(cleanName)) {
            return null;
        }
        if (findProjectDirIgnoreCase(archKey, cleanName) != null) {
            return null;
        }
        File dir = new File(getArchitectureDir(archKey), cleanName);
        return createInternal(cleanName, cleanName, dir, seed);
    }

    /** Busca una carpeta de proyecto sin distinguir mayúsculas. */
    private File findProjectDirIgnoreCase(String archKey, String projectId) {
        File[] children = getArchitectureDir(archKey).listFiles();
        if (children == null) {
            return null;
        }
        for (File child : children) {
            if (child.isDirectory() && child.getName().equalsIgnoreCase(projectId)) {
                return child;
            }
        }
        return null;
    }

    /** Variante para migraciones: añade un sufijo solo si el nombre ya existe. */
    private Project createUnique(String archKey, String name, Snapshot seed) {
        String base = sanitizeId(name);
        if (base.isEmpty()) {
            base = "proyecto";
        }
        if (TEMPLATE_ID.equals(base)) {
            base = "proyecto";
        }
        String id = base;
        int suffix = 2;
        while (new File(getArchitectureDir(archKey), id).exists()) {
            id = base + "_" + suffix;
            suffix++;
        }
        return createInternal(id, name, new File(getArchitectureDir(archKey), id), seed);
    }

    private Project createInternal(String id, String name, File dir, Snapshot seed) {
        if (!dir.exists() && !dir.mkdirs()) {
            return null;
        }
        Project project = new Project(id, sanitizeId(name), dir, false);
        Snapshot snapshot = seed == null ? new Snapshot() : seed;
        if (snapshot.isEmpty()) {
            snapshot.cFiles.put(id + ".c", "");
            snapshot.activeC = id + ".c";
            snapshot.mode = MODE_C;
        }
        if (snapshot.activeC == null) {
            snapshot.activeC = "";
        }
        if (snapshot.activeAsm == null) {
            snapshot.activeAsm = "";
        }
        if (!save(project, snapshot)) {
            return null;
        }
        return project;
    }

    public boolean delete(Project project) {
        if (project == null || !project.dir.isDirectory()) {
            return false;
        }
        deleteRecursively(project.dir);
        return !project.dir.exists();
    }

    /**
     * Copia una sola vez los proyectos antiguos de {@code filesDir/projects}
     * a la nueva estructura por arquitectura. Los proyectos {@code asm_project*}
     * se asignan a PIC, porque solo PIC tiene modo ensamblador.
     *
     * @return cantidad de proyectos migrados
     */
    public int migrateLegacy(String defaultArchKey, String asmArchKey) {
        if (legacyRoot == null || !legacyRoot.isDirectory()) {
            return 0;
        }
        File marker = new File(root, LEGACY_MARKER);
        if (marker.exists()) {
            return 0;
        }
        int migrated = 0;
        File[] children = legacyRoot.listFiles();
        if (children != null) {
            Arrays.sort(children, FILE_NAME_ORDER);
            for (File child : children) {
                if (!child.isDirectory() || child.getName().startsWith(".")) {
                    continue;
                }
                Snapshot snapshot = snapshotFromDirectory(child);
                if (snapshot.isEmpty()) {
                    continue;
                }
                String targetArch = asmArchKey != null
                        && child.getName().startsWith("asm_project")
                        ? asmArchKey : defaultArchKey;
                if (createUnique(targetArch, child.getName(), snapshot) != null) {
                    migrated++;
                }
            }
        }
        try {
            //noinspection ResultOfMethodCallIgnored
            marker.createNewFile();
        } catch (IOException error) {
            Log.w(TAG, "No se pudo marcar la migración de proyectos", error);
        }
        return migrated;
    }

    private Snapshot snapshotFromDirectory(File directory) {
        Snapshot snapshot = new Snapshot();
        List<File> sources = new ArrayList<>();
        collectSourceFiles(directory, sources);
        for (File file : sources) {
            String name = file.getName();
            if (isCFile(name)) {
                snapshot.cFiles.put(uniqueName(snapshot.cFiles, name), readFile(file));
            } else {
                snapshot.asmFiles.put(uniqueName(snapshot.asmFiles, name), readFile(file));
            }
        }
        if (snapshot.cFiles.containsKey(directory.getName() + ".c")) {
            snapshot.activeC = directory.getName() + ".c";
        } else if (!snapshot.cFiles.isEmpty()) {
            snapshot.activeC = snapshot.cFiles.keySet().iterator().next();
        }
        if (snapshot.asmFiles.containsKey(directory.getName() + ".asm")) {
            snapshot.activeAsm = directory.getName() + ".asm";
        } else if (!snapshot.asmFiles.isEmpty()) {
            snapshot.activeAsm = snapshot.asmFiles.keySet().iterator().next();
        }
        snapshot.mode = snapshot.cFiles.isEmpty() ? MODE_ASM : MODE_C;
        return snapshot;
    }

    private static void collectSourceFiles(File directory, List<File> out) {
        File[] children = directory.listFiles();
        if (children == null) {
            return;
        }
        Arrays.sort(children, FILE_NAME_ORDER);
        for (File child : children) {
            if (child.isDirectory()) {
                if (!child.getName().equals(".git")) {
                    collectSourceFiles(child, out);
                }
            } else if (isSourceFile(child.getName())) {
                out.add(child);
            }
        }
    }

    private static String uniqueName(Map<String, String> files, String name) {
        if (!files.containsKey(name)) {
            return name;
        }
        String base = name;
        String extension = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            extension = name.substring(dot);
        }
        int suffix = 2;
        while (files.containsKey(base + "_" + suffix + extension)) {
            suffix++;
        }
        return base + "_" + suffix + extension;
    }

    public static List<String> listSourceFiles(File dir) {
        List<String> names = new ArrayList<>();
        File[] files = dir == null ? null : dir.listFiles();
        if (files != null) {
            Arrays.sort(files, FILE_NAME_ORDER);
            for (File file : files) {
                if (file.isFile() && isSourceFile(file.getName())) {
                    names.add(file.getName());
                }
            }
        }
        return names;
    }

    public static boolean isSourceFile(String name) {
        return isCFile(name) || isAsmFile(name);
    }

    public static boolean isCFile(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".c") || lower.endsWith(".h");
    }

    public static boolean isAsmFile(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".asm") || lower.endsWith(".inc");
    }

    public static String sanitizeId(String value) {
        if (value == null) {
            return "";
        }
        String clean = value.trim().replaceAll("[^a-zA-Z0-9_]", "_");
        while (clean.contains("__")) {
            clean = clean.replace("__", "_");
        }
        // Un identificador solo de guiones bajos no aporta ningún nombre útil.
        if (clean.isEmpty() || !clean.matches(".*[A-Za-z0-9].*")) {
            return "";
        }
        return clean;
    }

    private static String safeSourceName(String name) {
        if (name == null) {
            return "";
        }
        String clean = name.trim().replace('\\', '/');
        int slash = clean.lastIndexOf('/');
        if (slash >= 0) {
            clean = clean.substring(slash + 1);
        }
        if (clean.isEmpty() || clean.equals(".") || clean.equals("..")
                || !isSourceFile(clean)) {
            return "";
        }
        return clean;
    }

    private void readMeta(Project project) {
        File meta = new File(project.dir, META_FILE);
        if (!meta.isFile()) {
            project.updatedAt = project.dir.lastModified();
            return;
        }
        Properties properties = new Properties();
        try (InputStreamReader reader = new InputStreamReader(
                new FileInputStream(meta), StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException error) {
            Log.w(TAG, "No se pudo leer " + meta, error);
        }
        project.name = properties.getProperty("name", project.name);
        project.mode = properties.getProperty("mode", project.mode);
        project.activeC = properties.getProperty("activeC", "");
        project.activeAsm = properties.getProperty("activeAsm", "");
        project.subArch = parseInt(properties.getProperty("subArch", "0"));
        project.updatedAt = meta.lastModified();
    }

    private boolean writeMeta(Project project) {
        Properties properties = new Properties();
        properties.setProperty("name", project.name == null ? project.id : project.name);
        properties.setProperty("mode", project.mode == null ? MODE_C : project.mode);
        properties.setProperty("activeC", project.activeC == null ? "" : project.activeC);
        properties.setProperty("activeAsm", project.activeAsm == null ? "" : project.activeAsm);
        properties.setProperty("subArch", Integer.toString(project.subArch));
        try (OutputStreamWriter writer = new OutputStreamWriter(
                new FileOutputStream(new File(project.dir, META_FILE)),
                StandardCharsets.UTF_8)) {
            properties.store(writer, "C-PIC project");
            return true;
        } catch (IOException error) {
            Log.e(TAG, "No se pudo guardar " + project.dir, error);
            return false;
        }
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static String readFile(File file) {
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int total = 0;
            while (total < data.length) {
                int read = input.read(data, total, data.length - total);
                if (read < 0) {
                    break;
                }
                total += read;
            }
            if (total <= 0) {
                return "";
            }
            return new String(data, 0, total, StandardCharsets.UTF_8);
        } catch (IOException error) {
            Log.w(TAG, "No se pudo leer " + file, error);
            return "";
        }
    }

    private static boolean writeFile(File file, String content) {
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(content.getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException error) {
            Log.e(TAG, "No se pudo escribir " + file, error);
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
