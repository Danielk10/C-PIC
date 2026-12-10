package com.diamon.ptc.remote;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import com.diamon.ptc.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Guía visual y copiable para conectar C PIC Compiler con un agente ACP/SSH.
 *
 * <p>Presenta todos los pasos en un diseño uniforme, ordenado y sin bordes de
 * colores alrededor de las secciones.</p>
 */
public final class RemoteGuideDialog {

    private static final int COLOR_BG = 0xFF10141B;
    private static final int COLOR_CARD = 0xFF171C26;
    private static final int COLOR_COMMAND_BG = 0xFF0D1117;
    private static final int COLOR_DIVIDER = 0xFF252C38;
    private static final int COLOR_TEXT = 0xFFE6EDF3;
    private static final int COLOR_MUTED = 0xFF9DA7B3;
    private static final int COLOR_ACCENT = 0xFF82AAFF;
    private static final int COLOR_COMMAND_TEXT = 0xFFC3E88D;

    private static final String[] LINUX_COMMANDS = {
            "sudo apt update",
            "sudo apt install -y openssh-server",
            "sudo systemctl enable --now ssh",
            "hostname -I"
    };

    private static final String[] WINDOWS_COMMANDS = {
            "Add-WindowsCapability -Online -Name OpenSSH.Server~~~~0.0.1.0",
            "Start-Service sshd",
            "Set-Service -Name sshd -StartupType Automatic",
            "ipconfig"
    };

    private static final String[] MACOS_COMMANDS = {
            "sudo systemsetup -setremotelogin on",
            "sudo systemsetup -getremotelogin",
            "ipconfig getifaddr en0"
    };

    private static final String[] TERMUX_COMMANDS = {
            "pkg update",
            "pkg install openssh",
            "passwd",
            "whoami",
            "sshd",
            "termux-wake-lock",
            "ssh -p 8022 $(whoami)@127.0.0.1"
    };

    private static final String[] TERMUX_CHECK_COMMANDS = {
            "opencode --version",
            "opencode doctor",
            "opencode auth login",
            "opencode repair"
    };

    private static final String[] CLAUDE_COMMANDS = {
            "npm install -g @agentclientprotocol/claude-agent-acp",
            "claude"
    };

    private static final String[] CODEX_COMMANDS = {
            "npm install -g @agentclientprotocol/codex-acp",
            "codex"
    };

    private static final String[] GEMINI_COMMANDS = {
            "npm install -g @google/gemini-cli",
            "gemini"
    };

    private static final String[] ANTIGRAVITY_COMMANDS = {
            "curl -fsSL https://antigravity.google/cli/install.sh | bash",
            "agy acp --login"
    };

    private static final String[] OPENCODE_COMMANDS = {
            "curl -fsSL https://opencode.ai/install | bash",
            "opencode auth login"
    };

    private static final String[] SSH_KEY_GENERATE_COMMANDS = {
            "ssh-keygen -t ed25519 -C \"c-pic\""
    };

    private static final String[] SSH_KEY_COPY_COMMANDS = {
            "ssh-copy-id usuario@host"
    };

    private static final String[] SSH_KEY_TEST_COMMANDS = {
            "ssh -i ~/.ssh/id_ed25519 usuario@host"
    };

    /** Windows sin ForceCommand: shell POSIX y sftp-server de Git. */
    private static final String[] WINDOWS_FIX_SETUP = {
            "notepad C:\\ProgramData\\ssh\\sshd_config",
            "Subsystem sftp \"C:\\Program Files\\Git\\usr\\lib\\ssh\\sftp-server.exe\"",
            "New-ItemProperty -Path \"HKLM:\\SOFTWARE\\OpenSSH\" -Name DefaultShell "
                    + "-Value \"C:\\Program Files\\Git\\bin\\bash.exe\" "
                    + "-PropertyType String -Force",
            "Restart-Service sshd"
    };

    /** Windows con ForceCommand: adaptador que detecta SFTP/ACP por stdin. */
    private static final String[] WINDOWS_FIX_ADAPTER = {
            "ForceCommand C:\\Users\\<usuario>\\bin\\ssh-exec.cmd",
            "Subsystem sftp \"C:\\Program Files\\Git\\usr\\lib\\ssh\\sftp-server.exe\"",
            "Restart-Service sshd"
    };

    /** Datos y prueba de conexión del perfil Windows. */
    private static final String[] WINDOWS_FIX_CONNECT = {
            "whoami",
            "ipconfig",
            "ssh <usuario>@<IP-LAN>",
            "adb reverse tcp:2223 tcp:2223"
    };

    private RemoteGuideDialog() {
    }

    public static void show(@NonNull Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        float density = activity.getResources().getDisplayMetrics().density;
        ScrollView scrollView = new ScrollView(activity);
        scrollView.setFillViewport(true);

        GradientDrawable dialogBg = new GradientDrawable();
        dialogBg.setColor(COLOR_BG);
        dialogBg.setCornerRadius(dp(14, density));
        scrollView.setBackground(dialogBg);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18, density), dp(18, density), dp(18, density), dp(16, density));

        TextView title = new TextView(activity);
        title.setText(R.string.guide_title);
        title.setTextSize(19);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(COLOR_ACCENT);
        root.addView(title);

        TextView subtitle = new TextView(activity);
        subtitle.setText(R.string.guide_subtitle);
        subtitle.setTextSize(12.5f);
        subtitle.setTextColor(COLOR_MUTED);
        subtitle.setLineSpacing(dp(2, density), 1f);
        subtitle.setPadding(0, dp(4, density), 0, dp(14, density));
        root.addView(subtitle);

        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_intro_title),
                activity.getString(R.string.guide_intro_body));

        // 1. Preparar el servidor SSH (Linux, Windows, macOS, Termux en orden uniforme)
        addSectionHeader(activity, root, density,
                activity.getString(R.string.guide_step_os),
                activity.getString(R.string.guide_step_os_body));
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_linux), null, LINUX_COMMANDS);
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_windows), null, WINDOWS_COMMANDS);
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_windows_native_title),
                activity.getString(R.string.guide_windows_native_body),
                activity.getString(R.string.guide_windows_native_button),
                view -> showWindowsSolution(activity));
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_macos), null, MACOS_COMMANDS);
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_termux),
                activity.getString(R.string.guide_termux_requirement),
                TERMUX_COMMANDS);
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_termux_check), null, TERMUX_CHECK_COMMANDS);
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_termux_profile_title),
                activity.getString(R.string.guide_termux_profile_body));

        // 2. Agente CLI
        addSectionHeader(activity, root, density,
                activity.getString(R.string.guide_step_agent),
                activity.getString(R.string.guide_step_agent_body));
        addCommandCard(activity, root, density,
                activity.getString(R.string.remote_agent_claude), null, CLAUDE_COMMANDS);
        addCommandCard(activity, root, density,
                activity.getString(R.string.remote_agent_codex), null, CODEX_COMMANDS);
        addCommandCard(activity, root, density,
                activity.getString(R.string.remote_agent_gemini), null, GEMINI_COMMANDS);
        addCommandCard(activity, root, density,
                activity.getString(R.string.remote_agent_opencode), null, OPENCODE_COMMANDS);
        addCommandCard(activity, root, density,
                activity.getString(R.string.remote_agent_antigravity), null, ANTIGRAVITY_COMMANDS);
        addInfoCard(activity, root, density, null,
                activity.getString(R.string.guide_agent_note));

        // 3. Clave SSH (opcional)
        addSectionHeader(activity, root, density,
                activity.getString(R.string.guide_step_key),
                activity.getString(R.string.guide_step_key_body));
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_key_generate), null, SSH_KEY_GENERATE_COMMANDS);
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_key_copy), null, SSH_KEY_COPY_COMMANDS);
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_key_test), null, SSH_KEY_TEST_COMMANDS);
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_key_windows_title),
                activity.getString(R.string.guide_key_windows_body));
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_key_import_title),
                activity.getString(R.string.guide_key_import_body));

        // 4. Conectar desde C PIC Compiler
        addSectionHeader(activity, root, density,
                activity.getString(R.string.guide_step_connect), null);
        addInfoCard(activity, root, density, null,
                activity.getString(R.string.guide_step_connect_body));

        // 5. Trabajar con el agente
        addSectionHeader(activity, root, density,
                activity.getString(R.string.guide_step_work), null);
        addInfoCard(activity, root, density, null,
                activity.getString(R.string.guide_step_work_body));

        // Red local, Tailscale o VPS
        addSectionHeader(activity, root, density,
                activity.getString(R.string.guide_tip_title), null);
        addInfoCard(activity, root, density, null,
                activity.getString(R.string.guide_tip_body));

        MaterialButton closeBottom = new MaterialButton(activity);
        closeBottom.setText(R.string.guide_close);
        closeBottom.setTextSize(14);
        closeBottom.setTypeface(null, Typeface.BOLD);
        closeBottom.setTextColor(COLOR_BG);
        closeBottom.setMinHeight(dp(48, density));
        closeBottom.setCornerRadius(dp(10, density));
        closeBottom.setBackgroundTintList(ColorStateList.valueOf(COLOR_ACCENT));
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        closeParams.topMargin = dp(10, density);
        closeBottom.setLayoutParams(closeParams);
        root.addView(closeBottom);

        scrollView.addView(root);

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.DarkAlertDialogTheme)
                .setView(scrollView)
                .create();
        closeBottom.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
        if (dialog.getWindow() != null) {
            int width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.94f);
            dialog.getWindow().setLayout(width, LinearLayout.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    /**
     * Solución completa para Windows nativo dentro de la propia guía ACP/SSH.
     *
     * <p>Explica qué debe hacer el usuario en el PC, qué hace la app sola y
     * cómo rellenar el perfil ACP/SSH para conectarse por Wi-Fi o USB.</p>
     */
    public static void showWindowsSolution(@NonNull Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        float density = activity.getResources().getDisplayMetrics().density;
        ScrollView scrollView = new ScrollView(activity);
        scrollView.setFillViewport(true);

        GradientDrawable dialogBg = new GradientDrawable();
        dialogBg.setColor(COLOR_BG);
        dialogBg.setCornerRadius(dp(14, density));
        scrollView.setBackground(dialogBg);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18, density), dp(18, density), dp(18, density), dp(16, density));

        TextView title = new TextView(activity);
        title.setText(R.string.guide_windows_fix_title);
        title.setTextSize(19);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(COLOR_ACCENT);
        root.addView(title);

        TextView subtitle = new TextView(activity);
        subtitle.setText(R.string.guide_windows_fix_intro);
        subtitle.setTextSize(12.5f);
        subtitle.setTextColor(COLOR_MUTED);
        subtitle.setLineSpacing(dp(2, density), 1f);
        subtitle.setPadding(0, dp(4, density), 0, dp(14, density));
        root.addView(subtitle);

        // Qué debe hacer el usuario y qué hace la app sola.
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_windows_fix_manual_title),
                activity.getString(R.string.guide_windows_fix_manual_body));
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_windows_fix_auto_title),
                activity.getString(R.string.guide_windows_fix_auto_body));

        addSectionHeader(activity, root, density,
                activity.getString(R.string.guide_windows_fix_option1_title),
                activity.getString(R.string.guide_windows_fix_option1_body));
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_windows_fix_config_title),
                null, WINDOWS_FIX_SETUP);

        addSectionHeader(activity, root, density,
                activity.getString(R.string.guide_windows_fix_option2_title),
                activity.getString(R.string.guide_windows_fix_option2_body));
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_windows_fix_config_title),
                null, WINDOWS_FIX_ADAPTER);

        addSectionHeader(activity, root, density,
                activity.getString(R.string.guide_windows_fix_connect_title),
                activity.getString(R.string.guide_windows_fix_connect_body));
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_windows_fix_connect_title),
                null, WINDOWS_FIX_CONNECT);

        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_windows_fix_key_title),
                activity.getString(R.string.guide_windows_fix_key_body));
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_windows_fix_sync_title),
                activity.getString(R.string.guide_windows_fix_sync_body));
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_windows_fix_usb_title),
                activity.getString(R.string.guide_windows_fix_usb_body));
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_windows_fix_wifi_title),
                activity.getString(R.string.guide_windows_fix_wifi_body));
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_windows_fix_docs_title),
                activity.getString(R.string.guide_windows_fix_docs_body));

        MaterialButton closeBottom = new MaterialButton(activity);
        closeBottom.setText(R.string.guide_close);
        closeBottom.setTextSize(14);
        closeBottom.setTypeface(null, Typeface.BOLD);
        closeBottom.setTextColor(COLOR_BG);
        closeBottom.setMinHeight(dp(48, density));
        closeBottom.setCornerRadius(dp(10, density));
        closeBottom.setBackgroundTintList(ColorStateList.valueOf(COLOR_ACCENT));
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        closeParams.topMargin = dp(10, density);
        closeBottom.setLayoutParams(closeParams);
        root.addView(closeBottom);

        scrollView.addView(root);

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity, R.style.DarkAlertDialogTheme)
                .setView(scrollView)
                .create();
        closeBottom.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
        if (dialog.getWindow() != null) {
            int width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.94f);
            dialog.getWindow().setLayout(width, LinearLayout.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    // ──────────────────────────────────────────────────────────────
    //  Bloques visuales uniformes y sin bordes
    // ──────────────────────────────────────────────────────────────

    private static void addSectionHeader(Activity activity, LinearLayout root,
                                         float density, String title, String description) {
        View divider = new View(activity);
        divider.setBackgroundColor(COLOR_DIVIDER);
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1, density));
        divParams.topMargin = dp(12, density);
        divParams.bottomMargin = dp(12, density);
        divider.setLayoutParams(divParams);
        root.addView(divider);

        TextView titleView = new TextView(activity);
        titleView.setText(title);
        titleView.setTextSize(15);
        titleView.setTypeface(null, Typeface.BOLD);
        titleView.setTextColor(COLOR_TEXT);
        titleView.setPadding(0, 0, 0, dp(description == null || description.isEmpty() ? 8 : 4, density));
        root.addView(titleView);

        if (description != null && !description.isEmpty()) {
            TextView descView = new TextView(activity);
            descView.setText(description);
            descView.setTextSize(12);
            descView.setTextColor(COLOR_MUTED);
            descView.setLineSpacing(dp(3, density), 1f);
            descView.setPadding(0, 0, 0, dp(10, density));
            root.addView(descView);
        }
    }

    private static LinearLayout createUniformCard(Activity activity, float density) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14, density), dp(12, density), dp(14, density), dp(12, density));
        GradientDrawable background = new GradientDrawable();
        background.setColor(COLOR_CARD);
        background.setCornerRadius(dp(10, density));
        card.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8, density);
        card.setLayoutParams(params);
        return card;
    }

    private static void addInfoCard(Activity activity, LinearLayout root, float density,
                                    String title, String body) {
        addInfoCard(activity, root, density, title, body, null, null);
    }

    private static void addInfoCard(Activity activity, LinearLayout root, float density,
                                    String title, String body,
                                    String actionLabel, View.OnClickListener action) {
        LinearLayout card = createUniformCard(activity, density);
        if (title != null && !title.isEmpty()) {
            TextView titleView = new TextView(activity);
            titleView.setText(title);
            titleView.setTextSize(13);
            titleView.setTypeface(null, Typeface.BOLD);
            titleView.setTextColor(COLOR_ACCENT);
            titleView.setPadding(0, 0, 0, dp(4, density));
            card.addView(titleView);
        }

        TextView bodyView = new TextView(activity);
        bodyView.setText(body);
        bodyView.setTextSize(12);
        bodyView.setTextColor(COLOR_TEXT);
        bodyView.setLineSpacing(dp(3, density), 1f);
        card.addView(bodyView);

        if (actionLabel != null && !actionLabel.isEmpty() && action != null) {
            TextView actionView = new TextView(activity);
            actionView.setText(actionLabel);
            actionView.setTextSize(12.5f);
            actionView.setTypeface(null, Typeface.BOLD);
            actionView.setTextColor(COLOR_ACCENT);
            actionView.setPadding(0, dp(10, density), 0, 0);
            actionView.setOnClickListener(action);
            card.addView(actionView);
        }
        root.addView(card);
    }

    private static void addCommandCard(Activity activity, LinearLayout root, float density,
                                       String title, String note, String[] commands) {
        LinearLayout card = createUniformCard(activity, density);

        if (title != null && !title.isEmpty()) {
            TextView titleView = new TextView(activity);
            titleView.setText(title);
            titleView.setTextSize(13);
            titleView.setTypeface(null, Typeface.BOLD);
            titleView.setTextColor(COLOR_ACCENT);
            titleView.setPadding(0, 0, 0, dp(note != null && !note.isEmpty() ? 4 : 8, density));
            card.addView(titleView);
        }

        if (note != null && !note.isEmpty()) {
            TextView noteView = new TextView(activity);
            noteView.setText(note);
            noteView.setTextSize(11.5f);
            noteView.setTextColor(COLOR_MUTED);
            noteView.setLineSpacing(dp(2, density), 1f);
            noteView.setPadding(0, 0, 0, dp(8, density));
            card.addView(noteView);
        }

        for (int i = 0; i < commands.length; i++) {
            boolean isLast = i == commands.length - 1;
            card.addView(commandRow(activity, density, commands[i], isLast));
        }
        root.addView(card);
    }

    private static View commandRow(Activity activity, float density,
                                   String command, boolean isLast) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10, density), dp(8, density), dp(10, density), dp(8, density));
        GradientDrawable background = new GradientDrawable();
        background.setColor(COLOR_COMMAND_BG);
        background.setCornerRadius(dp(8, density));
        row.setBackground(background);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = isLast ? 0 : dp(6, density);
        row.setLayoutParams(rowParams);

        TextView commandView = new TextView(activity);
        commandView.setText(command);
        commandView.setTextSize(11.5f);
        commandView.setTypeface(Typeface.MONOSPACE);
        commandView.setTextColor(COLOR_COMMAND_TEXT);
        commandView.setTextIsSelectable(true);
        commandView.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(commandView);

        TextView copy = new TextView(activity);
        copy.setText(R.string.guide_copy);
        copy.setTextSize(11);
        copy.setTypeface(null, Typeface.BOLD);
        copy.setTextColor(COLOR_ACCENT);
        copy.setPadding(dp(10, density), dp(4, density), dp(2, density), dp(4, density));
        row.addView(copy);

        View.OnClickListener listener = view -> copyCommand(activity, command);
        row.setOnClickListener(listener);
        commandView.setOnClickListener(listener);
        copy.setOnClickListener(listener);
        return row;
    }

    private static void copyCommand(Activity activity, String command) {
        ClipboardManager clipboard =
                (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("comando-acp-ssh", command));
            Toast.makeText(activity, R.string.guide_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private static int dp(int value, float density) {
        return Math.round(value * density);
    }
}
