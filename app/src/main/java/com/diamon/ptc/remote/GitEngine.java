package com.diamon.ptc.remote;

import java.io.File;
import java.util.List;

/**
 * Operaciones Git sobre el espejo local.
 *
 * <p>No se usa la API REST de GitHub para clonar o hacer push: esa API solo
 * sirve para consultar repos y crear archivos sueltos. Las operaciones reales
 * (clone/commit/push/pull/merge) las hace JGit contra el repositorio, y la API
 * de GitHub se usa únicamente para autenticar y listar repos.
 */
public interface GitEngine {

    final class GitException extends Exception {
        public final List<String> conflicts;

        public GitException(String message, Throwable cause) {
            this(message, cause, null);
        }

        public GitException(String message, Throwable cause, List<String> conflicts) {
            super(message, cause);
            this.conflicts = conflicts;
        }
    }

    final class Result {
        public final boolean success;
        public final String message;
        public final List<String> conflicts;
        public final boolean changed;

        public Result(boolean success, String message, List<String> conflicts) {
            this(success, message, conflicts, success);
        }

        public Result(boolean success, String message, List<String> conflicts, boolean changed) {
            this.success = success;
            this.message = message;
            this.conflicts = conflicts;
            this.changed = changed;
        }
    }

    boolean isRepository(File directory);

    void init(File directory) throws GitException;

    Result cloneRepository(String url, File directory, String token) throws GitException;

    GitStatus status(File directory) throws GitException;

    Result stageAll(File directory) throws GitException;

    Result commit(File directory, String message, String authorName, String authorEmail)
            throws GitException;

    Result pull(File directory) throws GitException;

    Result push(File directory) throws GitException;

    List<String> branches(File directory) throws GitException;

    String currentBranch(File directory) throws GitException;

    Result checkout(File directory, String branch, boolean create) throws GitException;

    void setRemoteUrl(File directory, String remoteName, String url) throws GitException;

    List<String> recentCommits(File directory, int limit) throws GitException;
}
