package com.diamon.ptc.remote;

import android.util.Log;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.SftpException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sincronización bidireccional del proyecto con el host.
 *
 * <p>Estrategia:
 * <ol>
 *   <li>Se pide un listado ligero ({@code find -printf}) con tamaño y mtime.</li>
 *   <li>Solo los archivos nuevos o con metadatos distintos se hashean en el
 *       host con {@code sha256sum}/{@code shasum}.</li>
 *   <li>El hash evita descargar cuando el agente guardó sin cambiar nada.</li>
 *   <li>Los archivos editados en el teléfono se suben solo si la base remota
 *       sigue intacta; si el agente tocó el mismo archivo, se reporta conflicto
 *       en lugar de sobrescribir.</li>
 * </ol>
 *
 * <p>El watcher usa {@code inotifywait} cuando existe (latencia de cientos de
 * milisegundos) y cae a sondeo periódico cuando el host no lo tiene (macOS,
 * contenedores mínimos).
 */
public final class RemoteSyncEngine {
    private static final String TAG = "RemoteSyncEngine";
    private static final int HASH_BATCH_SIZE = 80;
    private static final long WATCH_DEBOUNCE_MS = 350;

    public enum ConflictKind {
        REMOTE_MODIFIED,
        LOCAL_MODIFIED_BOTH
    }

    public static final class Conflict {
        public final String path;
        public final ConflictKind kind;
        public final String localHash;
        public final String remoteHash;

        Conflict(String path, ConflictKind kind, String localHash, String remoteHash) {
            this.path = path;
            this.kind = kind;
            this.localHash = localHash;
            this.remoteHash = remoteHash;
        }
    }

    public static final class SyncReport {
        public final List<String> downloaded = new ArrayList<>();
        public final List<String> uploaded = new ArrayList<>();
        public final List<String> deleted = new ArrayList<>();
        public final List<Conflict> conflicts = new ArrayList<>();
        public int scannedFiles;
        public boolean success = true;
        public String message = "";

        public boolean hasChanges() {
            return !downloaded.isEmpty() || !uploaded.isEmpty() || !deleted.isEmpty();
        }
    }

    public interface Listener {
        void onSyncStatus(String message);

        void onRemoteChanges(List<String> changedPaths);

        void onConflicts(List<Conflict> conflicts);

        void onSyncError(String message, Throwable error);
    }

    private final RemoteProfile profile;
    private final SshTransport transport;
    private final RemoteWorkspace workspace;
    private final Listener listener;
    private final List<String> excludes;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "remote-sync");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean syncQueued = new AtomicBoolean(false);
    private final Object syncLock = new Object();

    private volatile boolean started;
    private volatile boolean paused;
    private volatile long lastSyncAt;
    private volatile String lastStatus = "Sin sincronizar";
    private volatile String hashCommand;
    private volatile Map<String, RemoteManifest.Entry> lastManifest = Collections.emptyMap();
    private volatile SyncReport lastReport;
    private Thread watcherThread;

    public RemoteSyncEngine(RemoteProfile profile,
                            SshTransport transport,
                            RemoteWorkspace workspace,
                            Listener listener) {
        this.profile = profile;
        this.transport = transport;
        this.workspace = workspace;
        this.listener = listener;
        this.excludes = RemotePaths.defaultExcludes();
    }

    public synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        long interval = Math.max(500, profile.pollIntervalMs);
        scheduler.scheduleWithFixedDelay(this::syncSafely, 100, interval, TimeUnit.MILLISECONDS);
        startWatcher();
    }

    public synchronized void stop() {
        started = false;
        scheduler.shutdownNow();
        Thread watcher = watcherThread;
        watcherThread = null;
        if (watcher != null) {
            watcher.interrupt();
        }
    }

    /** Fuerza una sincronización con debounce (útil tras un evento ACP). */
    public void requestSync() {
        if (!started) {
            return;
        }
        if (syncQueued.compareAndSet(false, true)) {
            try {
                scheduler.schedule(() -> {
                    syncQueued.set(false);
                    syncSafely();
                }, WATCH_DEBOUNCE_MS, TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                syncQueued.set(false);
            }
        }
    }

    public SyncReport syncNow() {
        return syncSafely();
    }

    /**
     * Pausa la sincronización y espera a que termine un ciclo en curso. La usa
     * el clonado de Git, que necesita el espejo vacío y sin descargas en vuelo.
     */
    public void pause() {
        paused = true;
        synchronized (syncLock) {
            // Espera a que el ciclo activo (si lo hay) libere el candado.
        }
    }

    public void resume() {
        paused = false;
        requestSync();
    }

    public String lastStatus() {
        return lastStatus;
    }

    public long lastSyncAt() {
        return lastSyncAt;
    }

    public Map<String, RemoteManifest.Entry> manifestIndex() {
        return lastManifest;
    }

    public boolean isWatcherActive() {
        return watcherThread != null && watcherThread.isAlive();
    }

    // ------------------------------------------------------------------
    // Núcleo de sincronización
    // ------------------------------------------------------------------

    private SyncReport syncSafely() {
        synchronized (syncLock) {
            if (paused) {
                SyncReport skipped = new SyncReport();
                skipped.message = "Sincronización en pausa";
                return skipped;
            }
            return syncSafelyLocked();
        }
    }

    private SyncReport syncSafelyLocked() {
        SyncReport report = new SyncReport();
        if (!transport.isConnected()) {
            report.success = false;
            report.message = "SSH desconectado";
            return report;
        }
        try {
            report = syncOnce();
        } catch (Exception error) {
            report.success = false;
            report.message = error.getMessage() == null ? "Error de sincronización" : error.getMessage();
            Log.e(TAG, "Sincronización fallida", error);
            setStatus("Error: " + report.message);
            if (listener != null) {
                listener.onSyncError(report.message, error);
            }
        }
        lastSyncAt = System.currentTimeMillis();
        lastReport = report;
        return report;
    }

    private SyncReport syncOnce() throws SshTransport.SshException {
        SyncReport report = new SyncReport();
        setStatus("Sincronizando…");

        String[] stored = workspace.loadManifest();
        Map<String, RemoteManifest.Entry> previous = RemoteManifest.index(stored);

        Map<String, RemoteManifest.Entry> current = fetchRemoteManifest(previous);
        report.scannedFiles = current.size();

        List<String> changed = new ArrayList<>();
        List<Conflict> conflicts = new ArrayList<>();

        List<String> toDownload = new ArrayList<>();
        List<String> toDelete = new ArrayList<>();

        Map<String, String> dirty = workspace.dirtyFiles();

        for (RemoteManifest.Entry entry : current.values()) {
            RemoteManifest.Entry old = previous.get(entry.path);
            if (old != null && old.sameContent(entry)) {
                continue;
            }
            if (dirty.containsKey(entry.path)) {
                String localHash = workspace.localHash(entry.path);
                if (localHash != null && localHash.equals(entry.sha256)) {
                    workspace.clearDirty(entry.path);
                    continue;
                }
                conflicts.add(new Conflict(entry.path, ConflictKind.LOCAL_MODIFIED_BOTH,
                        localHash, entry.sha256));
                continue;
            }
            toDownload.add(entry.path);
        }

        for (String path : previous.keySet()) {
            if (current.containsKey(path)) {
                continue;
            }
            if (dirty.containsKey(path)) {
                conflicts.add(new Conflict(path, ConflictKind.LOCAL_MODIFIED_BOTH,
                        workspace.localHash(path), null));
                continue;
            }
            toDelete.add(path);
        }

        downloadFiles(toDownload, current, report);
        deleteLocalFiles(toDelete, report);

        pushDirtyFiles(current, report, conflicts);

        // El manifiesto se persiste aunque haya conflictos: así el próximo
        // ciclo solo reintenta lo pendiente.
        String[] nextManifest = new String[current.size()];
        int index = 0;
        for (RemoteManifest.Entry entry : current.values()) {
            nextManifest[index++] = RemoteManifest.format(entry);
        }
        workspace.saveManifest(nextManifest);
        lastManifest = current;
        changed.addAll(report.downloaded);
        changed.addAll(report.deleted);

        if (!changed.isEmpty() && listener != null) {
            listener.onRemoteChanges(Collections.unmodifiableList(changed));
        }
        if (!conflicts.isEmpty() && listener != null) {
            listener.onConflicts(conflicts);
        }

        report.success = true;
        String summary = String.format(Locale.US,
                "%d archivos · %d bajados · %d subidos · %d conflictos",
                report.scannedFiles, report.downloaded.size(), report.uploaded.size(),
                report.conflicts.size());
        report.message = summary;
        setStatus(summary);
        return report;
    }

    // ------------------------------------------------------------------
    // Listado y hashing remoto
    // ------------------------------------------------------------------

    private Map<String, RemoteManifest.Entry> fetchRemoteManifest(
            Map<String, RemoteManifest.Entry> previous) throws SshTransport.SshException {

        String projectPath = transport.remoteProjectPath();
        String command = "cd " + SshTransport.quote(projectPath)
                + " && LC_ALL=C find . -type f -printf '%P|%s|%T@\\n' 2>/dev/null";
        SshTransport.CommandResult listing = transport.runCommand(command, 60_000);
        if (!listing.isSuccess() && listing.stdout.isEmpty()) {
            throw new SshTransport.SshException(
                    "No se pudo listar el proyecto remoto: " + listing.stderr, null);
        }

        Map<String, RemoteManifest.Entry> entries = new LinkedHashMap<>();
        List<String> needHash = new ArrayList<>();

        for (String line : listing.stdout.split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            int second = line.lastIndexOf('|');
            if (second <= 0) {
                continue;
            }
            int first = line.lastIndexOf('|', second - 1);
            if (first <= 0) {
                continue;
            }
            String path = line.substring(0, first);
            if (!NativeAgentBridge.isSafeRelativePath(path) || RemotePaths.isExcludedPath(path, excludes)) {
                continue;
            }
            long size;
            long mtime;
            try {
                size = Long.parseLong(line.substring(first + 1, second));
                String rawMtime = line.substring(second + 1).trim();
                int dot = rawMtime.indexOf('.');
                mtime = Long.parseLong(dot > 0 ? rawMtime.substring(0, dot) : rawMtime);
            } catch (NumberFormatException error) {
                continue;
            }

            RemoteManifest.Entry old = previous.get(path);
            if (old != null && old.size == size && old.mtimeSeconds == mtime) {
                entries.put(path, old);
            } else {
                entries.put(path, new RemoteManifest.Entry(path, size, mtime, ""));
                needHash.add(path);
            }
        }

        if (!needHash.isEmpty()) {
            Map<String, String> hashes = fetchRemoteHashes(needHash);
            Map<String, RemoteManifest.Entry> resolved = new LinkedHashMap<>();
            for (RemoteManifest.Entry entry : entries.values()) {
                String hash = entry.sha256;
                if (hash.isEmpty()) {
                    hash = hashes.get(entry.path);
                }
                if (hash == null || hash.isEmpty()) {
                    // Archivo que desapareció entre el listado y el hash, o sin
                    // permiso: se omite del manifiesto y se reintenta después.
                    continue;
                }
                resolved.put(entry.path,
                        new RemoteManifest.Entry(entry.path, entry.size, entry.mtimeSeconds, hash));
            }
            return resolved;
        }

        return entries;
    }

    private Map<String, String> fetchRemoteHashes(List<String> paths) throws SshTransport.SshException {
        Map<String, String> hashes = new HashMap<>();
        String tool = resolveHashCommand();
        if (tool == null) {
            throw new SshTransport.SshException(
                    "El host no tiene sha256sum ni shasum; instala coreutils", null);
        }

        String projectPath = transport.remoteProjectPath();
        for (int start = 0; start < paths.size(); start += HASH_BATCH_SIZE) {
            int end = Math.min(paths.size(), start + HASH_BATCH_SIZE);
            StringBuilder command = new StringBuilder();
            command.append("cd ").append(SshTransport.quote(projectPath)).append(" && ")
                    .append(tool).append(" --");
            for (int i = start; i < end; i++) {
                command.append(' ').append(SshTransport.quote(paths.get(i)));
            }
            command.append(" 2>/dev/null");

            SshTransport.CommandResult result = transport.runCommand(command.toString(), 60_000);
            for (String line : result.stdout.split("\n")) {
                int space = line.indexOf(' ');
                if (space != 64) {
                    continue;
                }
                String hash = line.substring(0, 64).toLowerCase(Locale.US);
                String path = line.substring(65).trim();
                if (path.startsWith("*")) {
                    path = path.substring(1);
                }
                if (path.startsWith("./")) {
                    path = path.substring(2);
                }
                hashes.put(path, hash);
            }
        }
        return hashes;
    }

    private String resolveHashCommand() throws SshTransport.SshException {
        String cached = hashCommand;
        if (cached != null) {
            return cached.isEmpty() ? null : cached;
        }
        SshTransport.CommandResult result = transport.runCommand(
                "command -v sha256sum >/dev/null 2>&1 && echo sha256sum "
                        + "|| (command -v shasum >/dev/null 2>&1 && echo 'shasum -a 256') || true",
                15_000);
        String value = result.stdout.trim();
        if (value.contains("sha256sum")) {
            hashCommand = "sha256sum";
        } else if (value.contains("shasum")) {
            hashCommand = "shasum -a 256";
        } else {
            hashCommand = "";
            return null;
        }
        return hashCommand;
    }

    // ------------------------------------------------------------------
    // Transferencias
    // ------------------------------------------------------------------

    private void downloadFiles(List<String> paths,
                               Map<String, RemoteManifest.Entry> manifest,
                               SyncReport report) throws SshTransport.SshException {
        if (paths.isEmpty()) {
            return;
        }
        transport.withSftp(sftp -> {
            // El canal SFTP abre en el home del usuario: situarse en la raíz
            // del proyecto para que las rutas relativas del manifiesto
            // apunten al sitio correcto.
            sftp.cd(transport.remoteProjectPath());
            for (String path : paths) {
                RemoteManifest.Entry entry = manifest.get(path);
                if (entry == null) {
                    continue;
                }
                File target = workspace.resolve(path);
                File parent = target.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    continue;
                }
                File temp = new File(target.getPath() + ".cpic-download");
                try {
                    sftp.get(path, temp.getAbsolutePath());
                    String localHash = NativeAgentBridge.sha256File(temp);
                    if (localHash != null && localHash.equals(entry.sha256)) {
                        if (target.exists() && !target.delete()) {
                            Log.w(TAG, "No se pudo reemplazar " + target);
                        }
                        if (!temp.renameTo(target)) {
                            copyFile(temp, target);
                            //noinspection ResultOfMethodCallIgnored
                            temp.delete();
                        }
                        report.downloaded.add(path);
                    } else {
                        //noinspection ResultOfMethodCallIgnored
                        temp.delete();
                        Log.w(TAG, "Hash inesperado tras descargar " + path);
                    }
                } catch (SftpException error) {
                    //noinspection ResultOfMethodCallIgnored
                    temp.delete();
                    Log.w(TAG, "No se pudo descargar " + path, error);
                }
            }
            return null;
        });
    }

    private void deleteLocalFiles(List<String> paths, SyncReport report) {
        for (String path : paths) {
            try {
                File file = workspace.resolve(path);
                if (file.isFile() && file.delete()) {
                    report.deleted.add(path);
                }
            } catch (IOException error) {
                Log.w(TAG, "Ruta local insegura al borrar: " + path, error);
            }
        }
    }

    private void pushDirtyFiles(Map<String, RemoteManifest.Entry> current,
                                SyncReport report,
                                List<Conflict> conflicts) throws SshTransport.SshException {
        final Map<String, String> dirty = workspace.dirtyFiles();
        if (dirty.isEmpty()) {
            return;
        }

        transport.withSftp(sftp -> {
            sftp.cd(transport.remoteProjectPath());
            for (Map.Entry<String, String> item : dirty.entrySet()) {
                String path = item.getKey();
                String baseHash = item.getValue();
                File localFile;
                try {
                    localFile = workspace.resolve(path);
                } catch (IOException error) {
                    conflicts.add(new Conflict(path, ConflictKind.REMOTE_MODIFIED,
                            null, null));
                    continue;
                }
                if (!localFile.isFile()) {
                    workspace.clearDirty(path);
                    continue;
                }

                String localHash = NativeAgentBridge.sha256File(localFile);
                RemoteManifest.Entry remote = current.get(path);
                String remoteHash = remote == null ? null : remote.sha256;

                boolean baseMatches = baseHash == null || baseHash.isEmpty()
                        || (remote != null && baseHash.equals(remote.sha256))
                        || (remote == null && localHash != null && baseHash.equals(localHash));
                if (!baseMatches) {
                    conflicts.add(new Conflict(path, ConflictKind.REMOTE_MODIFIED, localHash, remoteHash));
                    continue;
                }
                if (remote != null && localHash != null && localHash.equals(remote.sha256)) {
                    workspace.clearDirty(path);
                    continue;
                }

                try {
                    ensureRemoteDirectory(sftp, RemotePaths.parentOf(path));
                    String tempRemote = path + ".cpic-upload";
                    try (InputStream input = new FileInputStream(localFile)) {
                        sftp.put(input, tempRemote);
                    }
                    try {
                        sftp.rm(path);
                    } catch (SftpException ignored) {
                        // El archivo remoto aún no existía.
                    }
                    sftp.rename(tempRemote, path);

                    long size = localFile.length();
                    long mtime = localFile.lastModified() / 1000L;
                    current.put(path, new RemoteManifest.Entry(path, size, mtime,
                            localHash == null ? "" : localHash));
                    workspace.clearDirty(path);
                    report.uploaded.add(path);
                } catch (Exception error) {
                    Log.w(TAG, "No se pudo subir " + path, error);
                }
            }
            return null;
        });
    }

    /** Subida inicial completa del proyecto local al host. */
    public SyncReport uploadProject() throws SshTransport.SshException {
        SyncReport report = new SyncReport();
        List<File> files = new ArrayList<>();
        List<String> relatives = new ArrayList<>();
        RemotePaths.walkTree(workspace.root(), "", excludes, (file, relative) -> {
            files.add(file);
            relatives.add(relative);
        });

        transport.withSftp(sftp -> {
            sftp.cd(transport.remoteProjectPath());
            for (int i = 0; i < files.size(); i++) {
                String relative = relatives.get(i);
                ensureRemoteDirectory(sftp, RemotePaths.parentOf(relative));
                try (InputStream input = new FileInputStream(files.get(i))) {
                    sftp.put(input, relative);
                    report.uploaded.add(relative);
                } catch (Exception error) {
                    Log.w(TAG, "No se pudo subir " + relative, error);
                }
            }
            return null;
        });

        report.success = true;
        report.message = report.uploaded.size() + " archivos subidos";
        setStatus(report.message);
        requestSync();
        return report;
    }

    /** Acepta la versión remota de un conflicto. */
    public void acceptRemote(String path) throws SshTransport.SshException {
        transport.withSftp(sftp -> {
            sftp.cd(transport.remoteProjectPath());
            File target = workspace.resolve(path);
            File parent = target.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return null;
            }
            sftp.get(path, target.getAbsolutePath());
            return null;
        });
        workspace.clearDirty(path);
        requestSync();
    }

    /** Fuerza la subida de la versión local de un conflicto. */
    public void keepLocal(String path) throws SshTransport.SshException {
        workspace.markDirty(path, "");
        requestSync();
    }

    public void markLocalEdit(String path) {
        RemoteManifest.Entry entry = lastManifest.get(path);
        workspace.markDirty(path, entry == null ? "" : entry.sha256);
    }

    public SyncReport lastReport() {
        return lastReport;
    }

    // ------------------------------------------------------------------
    // Watcher inotify
    // ------------------------------------------------------------------

    private void startWatcher() {
        Thread thread = new Thread(this::watchLoop, "remote-inotify");
        thread.setDaemon(true);
        watcherThread = thread;
        thread.start();
    }

    private void watchLoop() {
        String projectPath = transport.remoteProjectPath();
        String command = "command -v inotifywait >/dev/null 2>&1 && cd "
                + SshTransport.quote(projectPath)
                + " && exec inotifywait -m -r -e modify,create,delete,move --format '%e|%w%f' .";
        SshTransport.ShellChannel shell = null;
        try {
            shell = transport.openShell(command);
            shell.connect();
            java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(shell.input(), "UTF-8"));
            String line;
            while (started && (line = reader.readLine()) != null) {
                if (line.contains("|")) {
                    requestSync();
                }
            }
        } catch (Exception error) {
            Log.d(TAG, "watcher inotify no disponible: " + error.getMessage());
        } finally {
            if (shell != null) {
                shell.close();
            }
        }
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private static void ensureRemoteDirectory(ChannelSftp sftp, String relativeDirectory)
            throws SftpException {
        if (relativeDirectory == null || relativeDirectory.isEmpty()) {
            return;
        }
        String[] segments = relativeDirectory.split("/");
        StringBuilder current = new StringBuilder();
        for (String segment : segments) {
            if (segment.isEmpty()) {
                continue;
            }
            if (current.length() > 0) {
                current.append('/');
            }
            current.append(segment);
            try {
                sftp.stat(current.toString());
            } catch (SftpException missing) {
                sftp.mkdir(current.toString());
            }
        }
    }

    private static void copyFile(File source, File target) throws IOException {
        try (InputStream input = new FileInputStream(source);
             FileOutputStream output = new FileOutputStream(target)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
        }
    }

    private void setStatus(String status) {
        lastStatus = status;
        if (listener != null) {
            listener.onSyncStatus(status);
        }
    }
}
