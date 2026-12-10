package com.diamon.ptc.remote;

import android.app.AlertDialog;
import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import com.diamon.ptc.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Utilidades compartidas de UI para mostrar la transcripción ACP, diálogos de
 * permisos y resolución de conflictos tanto en {@link RemoteAgentActivity} como
 * en el panel en vivo de {@code MainActivity}.
 */
public final class AgentDialogHelper {

    public static final int COLOR_USER = 0xFF82AAFF;
    public static final int COLOR_AGENT = 0xFFC3E88D;
    public static final int COLOR_THOUGHT = 0xFF9E9E9E;
    public static final int COLOR_TOOL = 0xFFFFCB6B;
    public static final int COLOR_SYSTEM = 0xFF89DDFF;

    private AgentDialogHelper() {
    }

    /** Segmento con color listo para pintar o validar en pruebas JVM. */
    public static final class StyledSegment {
        public final String text;
        public final int color;

        StyledSegment(String text, int color) {
            this.text = text;
            this.color = color;
        }
    }

    /** Limpia el estado de formato acumulado asociado al {@link TextView}. */
    public static void resetState(TextView target) {
        if (target != null) {
            target.setTag(R.id.text_inline_transcript, null);
        }
    }

    public static void renderTranscript(TextView target,
                                        ScrollView scrollView,
                                        List<RemoteAgentController.TranscriptEvent> events) {
        if (target == null) {
            return;
        }
        SpannableStringBuilder builder = new SpannableStringBuilder();
        RemoteAgentController.TranscriptKind lastKind = null;
        if (events != null) {
            for (RemoteAgentController.TranscriptEvent event : events) {
                StyledSegment segment = formatEventSegment(builder, lastKind, event);
                if (segment != null) {
                    appendSpan(builder, segment.text, segment.color);
                    lastKind = event.kind;
                }
            }
        }
        target.setText(builder);
        target.setTag(R.id.text_inline_transcript, lastKind);
        scrollToBottom(scrollView);
    }

    public static void appendTranscriptEvent(TextView target,
                                             ScrollView scrollView,
                                             RemoteAgentController.TranscriptEvent event) {
        if (target == null || event == null) {
            return;
        }
        Object rawTag = target.getTag(R.id.text_inline_transcript);
        RemoteAgentController.TranscriptKind lastKind =
                rawTag instanceof RemoteAgentController.TranscriptKind
                        ? (RemoteAgentController.TranscriptKind) rawTag
                        : null;
        CharSequence existing = target.getText();
        StyledSegment segment = formatEventSegment(existing, lastKind, event);
        if (segment == null) {
            return;
        }
        SpannableStringBuilder span = new SpannableStringBuilder();
        appendSpan(span, segment.text, segment.color);
        target.append(span);
        target.setTag(R.id.text_inline_transcript, event.kind);
        scrollToBottom(scrollView);
    }

    public static void appendColoredLine(TextView target,
                                         ScrollView scrollView,
                                         String text,
                                         int color) {
        if (target == null || text == null) {
            return;
        }
        String clean = stripTrailingNewlines(text);
        if (clean.isEmpty()) {
            return;
        }
        CharSequence existing = target.getText();
        StringBuilder prefix = new StringBuilder();
        if (existing != null && existing.length() > 0
                && existing.charAt(existing.length() - 1) != '\n') {
            prefix.append('\n');
        }
        SpannableStringBuilder span = new SpannableStringBuilder();
        appendSpan(span, prefix + clean + "\n", color);
        target.append(span);
        target.setTag(R.id.text_inline_transcript, null);
        scrollToBottom(scrollView);
    }

    /**
     * Formatea un evento de transcripción preservando la continuidad de los
     * fragmentos de respuesta en streaming del agente sin añadir saltos entre
     * tokens ni mezclar líneas de herramientas o usuario.
     */
    public static StyledSegment formatEventSegment(CharSequence existing,
                                                   RemoteAgentController.TranscriptKind lastKind,
                                                   RemoteAgentController.TranscriptEvent event) {
        if (event == null || event.text == null) {
            return null;
        }
        int len = existing == null ? 0 : existing.length();
        boolean endsWithNewline = len > 0 && existing.charAt(len - 1) == '\n';
        boolean endsWithBlankLine = len >= 2
                && existing.charAt(len - 1) == '\n'
                && existing.charAt(len - 2) == '\n';

        if (event.kind == RemoteAgentController.TranscriptKind.AGENT) {
            String chunk = event.text;
            if (chunk.isEmpty()) {
                return null;
            }
            if (lastKind != RemoteAgentController.TranscriptKind.AGENT) {
                chunk = stripLeadingNewlines(chunk);
                if (chunk.isEmpty()) {
                    return null;
                }
                String sep = "";
                if (len > 0) {
                    sep = endsWithBlankLine ? "" : (endsWithNewline ? "\n" : "\n\n");
                }
                return new StyledSegment(sep + chunk, COLOR_AGENT);
            }
            return new StyledSegment(chunk, COLOR_AGENT);
        }

        String trimmed = event.text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String clean = stripTrailingNewlines(event.text);
        StringBuilder out = new StringBuilder();

        if (event.kind == RemoteAgentController.TranscriptKind.USER) {
            if (len > 0) {
                if (!endsWithNewline) {
                    out.append("\n\n");
                } else if (!endsWithBlankLine) {
                    out.append('\n');
                }
            }
            out.append("❯ ").append(clean.trim()).append('\n');
            return new StyledSegment(out.toString(), COLOR_USER);
        }

        if (len > 0) {
            if (!endsWithNewline) {
                out.append('\n');
            }
            if (lastKind == RemoteAgentController.TranscriptKind.AGENT && !endsWithBlankLine) {
                out.append('\n');
            }
        }

        int color;
        String prefix;
        switch (event.kind) {
            case THOUGHT:
                color = COLOR_THOUGHT;
                prefix = "… ";
                break;
            case TOOL:
                color = COLOR_TOOL;
                prefix = "";
                break;
            case SYSTEM:
            default:
                color = COLOR_SYSTEM;
                prefix = "· ";
                break;
        }
        out.append(prefix).append(clean).append('\n');
        return new StyledSegment(out.toString(), color);
    }

    /** Formatea una lista completa de eventos como texto plano (útil en pruebas). */
    public static String formatTranscriptText(List<RemoteAgentController.TranscriptEvent> events) {
        StringBuilder sb = new StringBuilder();
        RemoteAgentController.TranscriptKind lastKind = null;
        if (events != null) {
            for (RemoteAgentController.TranscriptEvent event : events) {
                StyledSegment segment = formatEventSegment(sb, lastKind, event);
                if (segment != null) {
                    sb.append(segment.text);
                    lastKind = event.kind;
                }
            }
        }
        return sb.toString();
    }

    private static void appendSpan(SpannableStringBuilder target, String text, int color) {
        int start = target.length();
        target.append(text);
        target.setSpan(new ForegroundColorSpan(color), start, target.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void scrollToBottom(ScrollView scrollView) {
        if (scrollView != null) {
            scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
        }
    }

    private static String stripLeadingNewlines(String text) {
        int start = 0;
        while (start < text.length() && text.charAt(start) == '\n') {
            start++;
        }
        return start == 0 ? text : text.substring(start);
    }

    private static String stripTrailingNewlines(String text) {
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) {
            end--;
        }
        return end == text.length() ? text : text.substring(0, end);
    }

    /**
     * Aviso accionable para el fallo de Win32-OpenSSH. El botón abre la guía
     * ACP/SSH integrada en la sección Windows nativo.
     */
    public static void showWindowsHostIssueDialog(Context context, String detail) {
        if (context == null) {
            return;
        }
        String extra = detail == null ? "" : detail.trim();
        String message = extra.isEmpty()
                ? context.getString(R.string.remote_windows_issue_message_generic)
                : context.getString(R.string.remote_windows_issue_message, extra);
        new AlertDialog.Builder(context)
                .setTitle(R.string.remote_windows_issue_title)
                .setMessage(message)
                .setPositiveButton(R.string.remote_windows_issue_view_guide,
                        (dialog, which) -> {
                            if (context instanceof android.app.Activity) {
                                RemoteGuideDialog.showWindowsSolution(
                                        (android.app.Activity) context);
                            }
                        })
                .setNegativeButton(R.string.guide_close, null)
                .show();
    }

    public static void showPermissionDialog(Context context,
                                            RemoteAgentController.PermissionRequest request) {
        List<String> labels = new ArrayList<>(request.optionLabels);
        if (labels.isEmpty()) {
            request.cancel();
            return;
        }
        String[] options = labels.toArray(new String[0]);
        new AlertDialog.Builder(context)
                .setTitle(R.string.remote_permission_title)
                .setMessage(request.title)
                .setCancelable(false)
                .setItems(options, (dialog, which) -> request.select(which))
                .setNegativeButton(R.string.remote_permission_cancel,
                        (dialog, which) -> request.cancel())
                .show();
    }

    public static void showConflictDialogs(Context context,
                                           List<RemoteSyncEngine.Conflict> conflicts,
                                           int index) {
        if (conflicts == null || index >= conflicts.size()) {
            return;
        }
        RemoteSyncEngine.Conflict conflict = conflicts.get(index);
        new AlertDialog.Builder(context)
                .setTitle(R.string.remote_conflict_title)
                .setMessage(context.getString(R.string.remote_conflict_message, conflict.path))
                .setPositiveButton(R.string.remote_conflict_remote, (dialog, which) -> {
                    RemoteAgentRuntime.get().acceptRemote(conflict.path);
                    showConflictDialogs(context, conflicts, index + 1);
                })
                .setNeutralButton(R.string.remote_conflict_local, (dialog, which) -> {
                    RemoteAgentRuntime.get().keepLocal(conflict.path);
                    showConflictDialogs(context, conflicts, index + 1);
                })
                .setNegativeButton(R.string.remote_conflict_skip, (dialog, which) ->
                        showConflictDialogs(context, conflicts, index + 1))
                .show();
    }
}
