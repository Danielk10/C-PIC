package com.diamon.ptc.remote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.diamon.ptc.R;

/**
 * Guía visual y copiable para conectar C PIC Compiler con un agente ACP/SSH.
 *
 * <p>La guía es gratuita y se abre desde el botón ACP/SSH del panel AGENTE y
 * desde el menú principal. Linux, Windows, macOS y Termux tienen secciones
 * independientes, cada una con su propio color y comandos copiables.</p>
 */
public final class RemoteGuideDialog {

    private static final int COLOR_BG = 0xFF0D1117;
    private static final int COLOR_CARD = 0xFF161B22;
    private static final int COLOR_CARD_STROKE = 0xFF30363D;
    private static final int COLOR_COMMAND_BG = 0xFF0A0E14;
    private static final int COLOR_TEXT = 0xFFE6EDF3;
    private static final int COLOR_MUTED = 0xFF9DA7B3;
    private static final int COLOR_ACCENT = 0xFF58A6FF;
    private static final int COLOR_LINUX = 0xFF7EE787;
    private static final int COLOR_WINDOWS = 0xFF58A6FF;
    private static final int COLOR_MACOS = 0xFFFFB86C;
    private static final int COLOR_TERMUX = 0xFF3FB950;
    private static final int COLOR_TIP = 0xFFD2A8FF;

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

    private RemoteGuideDialog() {
    }

    public static void show(@NonNull Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        float density = activity.getResources().getDisplayMetrics().density;
        ScrollView scrollView = new ScrollView(activity);
        scrollView.setFillViewport(true);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18, density), dp(16, density), dp(18, density), dp(12, density));
        root.setBackgroundColor(COLOR_BG);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(activity);
        title.setText(R.string.guide_title);
        title.setTextSize(20);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(COLOR_ACCENT);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        root.addView(header);

        TextView subtitle = new TextView(activity);
        subtitle.setText(R.string.guide_subtitle);
        subtitle.setTextSize(13);
        subtitle.setTextColor(COLOR_MUTED);
        subtitle.setPadding(0, dp(4, density), 0, dp(14, density));
        root.addView(subtitle);

        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_intro_title),
                activity.getString(R.string.guide_intro_body), COLOR_ACCENT);

        addSectionTitle(activity, root, density, activity.getString(R.string.guide_step_os));
        addBody(activity, root, density, activity.getString(R.string.guide_step_os_body));
        addOsCard(activity, root, density, activity.getString(R.string.guide_linux),
                COLOR_LINUX, LINUX_COMMANDS);
        addOsCard(activity, root, density, activity.getString(R.string.guide_windows),
                COLOR_WINDOWS, WINDOWS_COMMANDS);
        addOsCard(activity, root, density, activity.getString(R.string.guide_macos),
                COLOR_MACOS, MACOS_COMMANDS);

        addSectionTitle(activity, root, density, activity.getString(R.string.guide_termux_section));
        addInfoCard(activity, root, density, null,
                activity.getString(R.string.guide_termux_requirement), COLOR_TERMUX);
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_termux_check),
                TERMUX_CHECK_COMMANDS, COLOR_TERMUX);
        addOsCard(activity, root, density, activity.getString(R.string.guide_termux),
                COLOR_TERMUX, TERMUX_COMMANDS);
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_termux_profile_title),
                activity.getString(R.string.guide_termux_profile_body), COLOR_TERMUX);

        addSectionTitle(activity, root, density, activity.getString(R.string.guide_step_agent));
        addBody(activity, root, density, activity.getString(R.string.guide_step_agent_body));
        addCommandCard(activity, root, density,
                activity.getString(R.string.remote_agent_claude), CLAUDE_COMMANDS, COLOR_ACCENT);
        addCommandCard(activity, root, density,
                activity.getString(R.string.remote_agent_codex), CODEX_COMMANDS, COLOR_ACCENT);
        addCommandCard(activity, root, density,
                activity.getString(R.string.remote_agent_gemini), GEMINI_COMMANDS, COLOR_ACCENT);
        addCommandCard(activity, root, density,
                activity.getString(R.string.remote_agent_opencode), OPENCODE_COMMANDS, COLOR_ACCENT);
        addCommandCard(activity, root, density,
                activity.getString(R.string.remote_agent_antigravity), ANTIGRAVITY_COMMANDS, COLOR_ACCENT);
        addBody(activity, root, density, activity.getString(R.string.guide_agent_note));

        addSectionTitle(activity, root, density, activity.getString(R.string.guide_step_key));
        addBody(activity, root, density, activity.getString(R.string.guide_step_key_body));
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_key_generate), SSH_KEY_GENERATE_COMMANDS, COLOR_ACCENT);
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_key_copy), SSH_KEY_COPY_COMMANDS, COLOR_LINUX);
        addCommandCard(activity, root, density,
                activity.getString(R.string.guide_key_test), SSH_KEY_TEST_COMMANDS, COLOR_MACOS);
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_key_windows_title),
                activity.getString(R.string.guide_key_windows_body), COLOR_WINDOWS);
        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_key_import_title),
                activity.getString(R.string.guide_key_import_body), COLOR_TIP);

        addSectionTitle(activity, root, density, activity.getString(R.string.guide_step_connect));
        addInfoCard(activity, root, density, null,
                activity.getString(R.string.guide_step_connect_body), COLOR_LINUX);

        addSectionTitle(activity, root, density, activity.getString(R.string.guide_step_work));
        addInfoCard(activity, root, density, null,
                activity.getString(R.string.guide_step_work_body), COLOR_WINDOWS);

        addInfoCard(activity, root, density,
                activity.getString(R.string.guide_tip_title),
                activity.getString(R.string.guide_tip_body), COLOR_TIP);

        com.google.android.material.button.MaterialButton closeBottom =
                new com.google.android.material.button.MaterialButton(activity);
        closeBottom.setText(R.string.guide_close);
        closeBottom.setTextSize(14);
        closeBottom.setTypeface(null, Typeface.BOLD);
        closeBottom.setTextColor(COLOR_BG);
        closeBottom.setMinHeight(dp(48, density));
        closeBottom.setCornerRadius(dp(10, density));
        closeBottom.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(COLOR_ACCENT));
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        closeParams.topMargin = dp(12, density);
        closeBottom.setLayoutParams(closeParams);
        root.addView(closeBottom);

        scrollView.addView(root);

        AlertDialog dialog = new AlertDialog.Builder(activity).setView(scrollView).create();
        closeBottom.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
        if (dialog.getWindow() != null) {
            int width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.95f);
            dialog.getWindow().setLayout(width, LinearLayout.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    // ──────────────────────────────────────────────────────────────
    //  Bloques visuales
    // ──────────────────────────────────────────────────────────────

    private static void addSectionTitle(Activity activity, LinearLayout root,
                                        float density, String text) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(15);
        view.setTypeface(null, Typeface.BOLD);
        view.setTextColor(COLOR_TEXT);
        view.setPadding(0, dp(18, density), 0, dp(6, density));
        root.addView(view);
    }

    private static void addBody(Activity activity, LinearLayout root,
                                float density, String text) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(12);
        view.setTextColor(COLOR_MUTED);
        view.setLineSpacing(dp(2, density), 1f);
        view.setPadding(0, 0, 0, dp(8, density));
        root.addView(view);
    }

    private static void addInfoCard(Activity activity, LinearLayout root, float density,
                                    String title, String body, int accentColor) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14, density), dp(12, density), dp(14, density), dp(12, density));
        GradientDrawable background = new GradientDrawable();
        background.setColor(COLOR_CARD);
        background.setCornerRadius(dp(10, density));
        background.setStroke(dp(1, density), COLOR_CARD_STROKE);
        card.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(6, density);
        card.setLayoutParams(params);

        if (title != null && !title.isEmpty()) {
            TextView titleView = new TextView(activity);
            titleView.setText(title);
            titleView.setTextSize(13);
            titleView.setTypeface(null, Typeface.BOLD);
            titleView.setTextColor(accentColor);
            titleView.setPadding(0, 0, 0, dp(4, density));
            card.addView(titleView);
        }

        TextView bodyView = new TextView(activity);
        bodyView.setText(body);
        bodyView.setTextSize(12);
        bodyView.setTextColor(COLOR_TEXT);
        bodyView.setLineSpacing(dp(2, density), 1f);
        card.addView(bodyView);
        root.addView(card);
    }

    private static void addOsCard(Activity activity, LinearLayout root, float density,
                                  String osName, int accentColor, String[] commands) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14, density), dp(10, density), dp(14, density), dp(10, density));
        GradientDrawable background = new GradientDrawable();
        background.setColor(COLOR_CARD);
        background.setCornerRadius(dp(10, density));
        background.setStroke(dp(2, density), accentColor);
        card.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8, density);
        card.setLayoutParams(params);

        TextView title = new TextView(activity);
        title.setText(osName);
        title.setTextSize(13);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(accentColor);
        title.setPadding(0, 0, 0, dp(6, density));
        card.addView(title);

        for (String command : commands) {
            card.addView(commandRow(activity, density, command, accentColor));
        }
        root.addView(card);
    }

    private static void addCommandCard(Activity activity, LinearLayout root, float density,
                                       String title, String[] commands, int accentColor) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14, density), dp(10, density), dp(14, density), dp(10, density));
        GradientDrawable background = new GradientDrawable();
        background.setColor(COLOR_CARD);
        background.setCornerRadius(dp(10, density));
        background.setStroke(dp(1, density), COLOR_CARD_STROKE);
        card.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8, density);
        card.setLayoutParams(params);

        if (title != null && !title.isEmpty()) {
            TextView titleView = new TextView(activity);
            titleView.setText(title);
            titleView.setTextSize(12);
            titleView.setTypeface(null, Typeface.BOLD);
            titleView.setTextColor(accentColor);
            titleView.setPadding(0, 0, 0, dp(6, density));
            card.addView(titleView);
        }

        for (String command : commands) {
            card.addView(commandRow(activity, density, command, accentColor));
        }
        root.addView(card);
    }

    private static View commandRow(Activity activity, float density,
                                   String command, int accentColor) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10, density), dp(7, density), dp(8, density), dp(7, density));
        GradientDrawable background = new GradientDrawable();
        background.setColor(COLOR_COMMAND_BG);
        background.setCornerRadius(dp(6, density));
        background.setStroke(dp(1, density), COLOR_CARD_STROKE);
        row.setBackground(background);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(5, density);
        row.setLayoutParams(rowParams);

        TextView commandView = new TextView(activity);
        commandView.setText(command);
        commandView.setTextSize(11);
        commandView.setTypeface(Typeface.MONOSPACE);
        commandView.setTextColor(accentColor);
        commandView.setTextIsSelectable(true);
        commandView.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(commandView);

        TextView copy = new TextView(activity);
        copy.setText(R.string.guide_copy);
        copy.setTextSize(11);
        copy.setTypeface(null, Typeface.BOLD);
        copy.setTextColor(COLOR_ACCENT);
        copy.setPadding(dp(8, density), dp(4, density), dp(2, density), dp(4, density));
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
