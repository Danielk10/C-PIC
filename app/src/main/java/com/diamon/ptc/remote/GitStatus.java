package com.diamon.ptc.remote;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Estado de un repositorio Git local listo para pintar en la UI. */
public final class GitStatus {

    public final String branch;
    public final int ahead;
    public final int behind;
    public final List<String> staged;
    public final List<String> modified;
    public final List<String> untracked;
    public final List<String> missing;
    public final List<String> conflicting;

    public GitStatus(String branch,
                     int ahead,
                     int behind,
                     List<String> staged,
                     List<String> modified,
                     List<String> untracked,
                     List<String> missing,
                     List<String> conflicting) {
        this.branch = branch == null ? "" : branch;
        this.ahead = ahead;
        this.behind = behind;
        this.staged = immutable(staged);
        this.modified = immutable(modified);
        this.untracked = immutable(untracked);
        this.missing = immutable(missing);
        this.conflicting = immutable(conflicting);
    }

    public static GitStatus empty() {
        return new GitStatus("", 0, 0, null, null, null, null, null);
    }

    public boolean isClean() {
        return staged.isEmpty() && modified.isEmpty() && untracked.isEmpty()
                && missing.isEmpty() && conflicting.isEmpty();
    }

    public boolean hasConflicts() {
        return !conflicting.isEmpty();
    }

    public int changedCount() {
        return staged.size() + modified.size() + untracked.size() + missing.size();
    }

    public String summary() {
        if (!hasConflicts()) {
            if (isClean()) {
                return String.format(Locale.US, "%s · limpio (↑%d ↓%d)", branch, ahead, behind);
            }
            return String.format(Locale.US, "%s · %d cambios (↑%d ↓%d)",
                    branch, changedCount(), ahead, behind);
        }
        return String.format(Locale.US, "%s · %d conflictos", branch, conflicting.size());
    }

    private static List<String> immutable(List<String> values) {
        if (values == null || values.isEmpty()) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(new ArrayList<>(values));
    }
}
