package com.diamon.ptc.remote;

import android.app.AlertDialog;
import android.content.Context;
import android.text.SpannableString;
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

    private AgentDialogHelper() {
    }

    public static void renderTranscript(TextView target,
                                        ScrollView scrollView,
                                        List<RemoteAgentController.TranscriptEvent> events) {
        target.setText("");
        for (RemoteAgentController.TranscriptEvent event : events) {
            appendTranscriptEvent(target, scrollView, event);
        }
    }

    public static void appendTranscriptEvent(TextView target,
                                             ScrollView scrollView,
                                             RemoteAgentController.TranscriptEvent event) {
        if (event == null) {
            return;
        }
        int color;
        String prefix;
        switch (event.kind) {
            case USER:
                color = 0xFF82AAFF;
                prefix = "❯ ";
                break;
            case AGENT:
                color = 0xFFC3E88D;
                prefix = "";
                break;
            case THOUGHT:
                color = 0xFF9E9E9E;
                prefix = "… ";
                break;
            case TOOL:
                color = 0xFFFFCB6B;
                prefix = "";
                break;
            case SYSTEM:
            default:
                color = 0xFF89DDFF;
                prefix = "· ";
                break;
        }
        String body = prefix + event.text;
        if (event.kind == RemoteAgentController.TranscriptKind.AGENT) {
            // Un párrafo en blanco entre respuestas mejora la lectura de la
            // transcripción sin separar en exceso las líneas de herramientas.
            // Se normaliza el final para no acumular saltos si el agente ya
            // envió líneas vacías.
            int end = body.length();
            while (end > 0 && body.charAt(end - 1) == '\n') {
                end--;
            }
            body = body.substring(0, end) + "\n";
        }
        appendColoredLine(target, scrollView, body, color);
    }

    public static void appendColoredLine(TextView target,
                                         ScrollView scrollView,
                                         String text,
                                         int color) {
        SpannableString span = new SpannableString(text + "\n");
        span.setSpan(new ForegroundColorSpan(color), 0, span.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        target.append(span);
        if (scrollView != null) {
            scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
        }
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
