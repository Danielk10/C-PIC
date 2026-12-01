package com.diamon.ptc.remote;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.diamon.ptc.R;
import com.diamon.ptc.databinding.ActivityRemoteAgentBinding;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pantalla del agente remoto.
 *
 * <p>Permite configurar el host, importar la clave SSH (cifrada en Keystore),
 * conectar, conversar con el agente ACP, resolver conflictos de sincronización y
 * operar Git sobre el espejo local del proyecto.
 */
public final class RemoteAgentActivity extends AppCompatActivity {
    private static final String TAG = "RemoteAgentActivity";
    private static final Pattern FINGERPRINT = Pattern.compile("SHA256:[A-Za-z0-9+/=]+");
    private static final int MAX_KEY_BYTES = 128 * 1024;

    private ActivityRemoteAgentBinding binding;
    private RemoteProfileStore profileStore;
    private SecureStore secureStore;

    private final List<RemoteProfile> profiles = new ArrayList<>();
    private RemoteProfile draft;
    private boolean guideExpanded;
    private final AtomicBoolean trustDialogShown = new AtomicBoolean(false);
    private ActivityResultLauncher<String[]> keyPicker;

    private final RemoteAgentRuntime.Listener runtimeListener = new RemoteAgentRuntime.Listener() {
        @Override
        public void onConnectionState(SshTransport.State state, String message) {
            setStatus(message);
            binding.btnConnect.setEnabled(state != SshTransport.State.CONNECTED);
            binding.btnDisconnect.setEnabled(state == SshTransport.State.CONNECTED
                    || state == SshTransport.State.CONNECTING);
        }

        @Override
        public void onAgentState(AcpClient.State state, String message) {
            setStatus(message);
        }

        @Override
        public void onTranscript(RemoteAgentController.TranscriptEvent event) {
            appendTranscript(event);
        }

        @Override
        public void onSyncStatus(String message) {
            binding.textSyncStatus.setText(message);
            setStatus(message);
        }

        @Override
        public void onConflicts(List<RemoteSyncEngine.Conflict> conflicts) {
            showNextConflict(new ArrayList<>(conflicts), 0);
        }

        @Override
        public void onPermissionRequest(RemoteAgentController.PermissionRequest request) {
            showPermissionDialog(request);
        }

        @Override
        public void onGitStatus(GitStatus status) {
            binding.textGitStatus.setText(status.summary());
        }

        @Override
        public void onError(String message, Throwable error) {
            setStatus(message);
            appendLine("⚠ " + message, 0xFFF07178);
            maybeAskHostTrust(message);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRemoteAgentBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        binding.toolbar.setNavigationOnClickListener(view -> finish());

        profileStore = new RemoteProfileStore(this);
        secureStore = new SecureStore(this);

        setupSpinners();
        setupKeyPicker();
        setupListeners();
        loadProfiles(null);
        renderTranscript();
    }

    @Override
    protected void onStart() {
        super.onStart();
        RemoteAgentRuntime.get().addListener(runtimeListener);
        setStatus(RemoteAgentRuntime.get().lastStatus());
        if (RemoteAgentRuntime.get().isConnected()) {
            binding.btnConnect.setEnabled(false);
            binding.btnDisconnect.setEnabled(true);
        }
        renderTranscript();
    }

    @Override
    protected void onStop() {
        RemoteAgentRuntime.get().removeListener(runtimeListener);
        super.onStop();
    }

    // ------------------------------------------------------------------
    // Configuración
    // ------------------------------------------------------------------

    private void setupSpinners() {
        ArrayAdapter<String> authAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{getString(R.string.remote_auth_key), getString(R.string.remote_auth_password)});
        authAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spinnerAuth.setAdapter(authAdapter);

        ArrayAdapter<String> agentAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{
                        agentLabel(RemoteProfile.AgentKind.CLAUDE_ACP),
                        agentLabel(RemoteProfile.AgentKind.CODEX_ACP),
                        agentLabel(RemoteProfile.AgentKind.GEMINI_ACP),
                        agentLabel(RemoteProfile.AgentKind.ANTIGRAVITY_ACP),
                        agentLabel(RemoteProfile.AgentKind.OPENCODE_ACP),
                        agentLabel(RemoteProfile.AgentKind.CUSTOM)});
        agentAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spinnerAgent.setAdapter(agentAdapter);

        binding.spinnerProfile.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < profiles.size()) {
                    draft = profiles.get(position);
                    populate(draft);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void setupKeyPicker() {
        keyPicker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri != null) {
                importKey(uri);
            }
        });
    }

    private void setupListeners() {
        binding.btnToggleGuide.setOnClickListener(view -> setGuideExpanded(!guideExpanded));

        binding.btnNewProfile.setOnClickListener(view -> {
            draft = new RemoteProfile();
            String appProject = RemoteAgentRuntime.get().activeAppProjectName();
            if (!appProject.isEmpty()) {
                draft.remotePath = "~/proyectos/" + RemotePaths.sanitize(appProject);
            }
            populate(draft);
            binding.textKeyStatus.setText(R.string.remote_key_missing);
        });

        binding.btnSaveProfile.setOnClickListener(view -> {
            RemoteProfile saved = collectProfile();
            if (saved == null) {
                return;
            }
            persistSecrets(saved);
            profileStore.save(saved);
            draft = saved;
            loadProfiles(saved.id);
            toast(getString(R.string.remote_profile_saved));
        });

        binding.btnPickKey.setOnClickListener(view ->
                keyPicker.launch(new String[]{"*/*"}));

        binding.btnConnect.setOnClickListener(view -> connect());
        binding.btnDisconnect.setOnClickListener(view -> {
            RemoteAgentRuntime.get().disconnect(this);
            setStatus(getString(R.string.remote_status_disconnected));
        });

        binding.btnSend.setOnClickListener(view -> sendPrompt());
        binding.btnCancelPrompt.setOnClickListener(view ->
                RemoteAgentRuntime.get().cancelPrompt());
        binding.btnReconnectAgent.setOnClickListener(view -> {
            if (ensureConnected()) {
                RemoteAgentRuntime.get().reconnectAgent();
            }
        });

        binding.btnSync.setOnClickListener(view -> {
            if (ensureConnected()) {
                RemoteAgentRuntime.get().syncNow();
            }
        });

        binding.btnUpload.setOnClickListener(view -> {
            if (!ensureConnected()) {
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle(R.string.remote_upload_project)
                    .setMessage(R.string.remote_upload_confirm)
                    .setPositiveButton(R.string.remote_upload_action, (dialog, which) ->
                            RemoteAgentRuntime.get().uploadProject())
                    .setNegativeButton(R.string.remote_cancel, null)
                    .show();
        });

        binding.btnGitStatus.setOnClickListener(view -> {
            if (ensureConnected()) {
                RemoteAgentRuntime.get().gitStatus();
            }
        });
        binding.btnGitInit.setOnClickListener(view -> {
            if (ensureConnected()) {
                RemoteAgentRuntime.get().gitInit();
            }
        });
        binding.btnGitClone.setOnClickListener(view -> {
            if (!ensureConnected()) {
                return;
            }
            RemoteProfile profile = collectProfile();
            if (profile == null) {
                return;
            }
            if (profile.gitRemoteUrl == null || profile.gitRemoteUrl.trim().isEmpty()) {
                toast(getString(R.string.remote_hint_git_url));
                return;
            }
            persistSecrets(profile);
            profileStore.save(profile);
            new AlertDialog.Builder(this)
                    .setTitle(R.string.remote_git_clone)
                    .setMessage(R.string.remote_git_clone_confirm)
                    .setPositiveButton(R.string.remote_git_clone, (dialog, which) ->
                            RemoteAgentRuntime.get().gitClone(profile.gitRemoteUrl,
                                    binding.editGitToken.getText().toString().trim()))
                    .setNegativeButton(R.string.remote_cancel, null)
                    .show();
        });
        binding.btnGitCommit.setOnClickListener(view -> {
            if (!ensureConnected()) {
                return;
            }
            RemoteProfile profile = collectProfile();
            if (profile == null) {
                return;
            }
            String message = binding.editCommitMessage.getText().toString().trim();
            if (message.isEmpty()) {
                toast(getString(R.string.remote_hint_commit_message));
                return;
            }
            RemoteAgentRuntime.get().gitCommit(message, profile.gitUserName, profile.gitUserEmail);
        });
        binding.btnGitPush.setOnClickListener(view -> {
            if (ensureConnected()) {
                RemoteAgentRuntime.get().gitPush();
            }
        });
        binding.btnGitPull.setOnClickListener(view -> {
            if (ensureConnected()) {
                RemoteAgentRuntime.get().gitPull();
            }
        });
        binding.btnOpenGithub.setOnClickListener(view ->
                startActivity(new Intent(this, GitHubClientActivity.class)));

        binding.textTranscript.setOnLongClickListener(view -> {
            copyTranscript();
            return true;
        });
        binding.toolbar.setOnLongClickListener(view -> {
            copyTranscript();
            return true;
        });
    }

    private void loadProfiles(String selectId) {
        profiles.clear();
        profiles.addAll(profileStore.list());
        List<String> labels = new ArrayList<>();
        for (RemoteProfile profile : profiles) {
            labels.add(profile.displayName());
        }
        if (labels.isEmpty()) {
            labels.add(getString(R.string.remote_new_profile));
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spinnerProfile.setAdapter(adapter);

        String activeId = selectId != null ? selectId : profileStore.getActiveId();
        int selection = 0;
        for (int i = 0; i < profiles.size(); i++) {
            if (profiles.get(i).id.equals(activeId)) {
                selection = i;
                break;
            }
        }
        if (!profiles.isEmpty()) {
            draft = profiles.get(selection);
            binding.spinnerProfile.setSelection(selection);
            populate(draft);
            setGuideExpanded(false);
        } else {
            draft = new RemoteProfile();
            String appProject = RemoteAgentRuntime.get().activeAppProjectName();
            if (!appProject.isEmpty()) {
                draft.remotePath = "~/proyectos/" + RemotePaths.sanitize(appProject);
            }
            populate(draft);
            setGuideExpanded(true);
        }
    }

    private void setGuideExpanded(boolean expanded) {
        guideExpanded = expanded;
        binding.textRemoteGuide.setVisibility(expanded ? View.VISIBLE : View.GONE);
        binding.btnToggleGuide.setText(expanded
                ? R.string.remote_guide_hide
                : R.string.remote_guide_show);
    }

    private void populate(RemoteProfile profile) {
        binding.editName.setText(profile.name);
        binding.editHost.setText(profile.host);
        binding.editPort.setText(String.valueOf(profile.port));
        binding.editUser.setText(profile.user);
        binding.spinnerAuth.setSelection(
                profile.authMode == RemoteProfile.AuthMode.PASSWORD ? 1 : 0);
        binding.editRemotePath.setText(profile.remotePath);
        binding.spinnerAgent.setSelection(agentIndex(profile.agentKind));
        binding.editAgentCommand.setText(profile.agentCommand);
        binding.editGitUrl.setText(profile.gitRemoteUrl);
        GitHubAccountStore.Account githubAccount = new GitHubAccountStore(this).load();
        String gitName = !profile.gitUserName.isEmpty() ? profile.gitUserName : githubAccount.name;
        String gitEmail = !profile.gitUserEmail.isEmpty() ? profile.gitUserEmail : githubAccount.email;
        binding.editGitName.setText(gitName);
        binding.editGitEmail.setText(gitEmail);
        binding.editPassword.setText("");
        binding.editPassphrase.setText("");
        binding.editGitToken.setText("");

        boolean hasKey = false;
        try {
            hasKey = secureStore.contains("ssh-key:" + profile.id);
        } catch (Exception ignored) {
        }
        binding.textKeyStatus.setText(hasKey ? R.string.remote_key_loaded : R.string.remote_key_missing);
    }

    private String agentLabel(RemoteProfile.AgentKind kind) {
        switch (kind) {
            case CODEX_ACP:
                return getString(R.string.remote_agent_codex);
            case GEMINI_ACP:
                return getString(R.string.remote_agent_gemini);
            case ANTIGRAVITY_ACP:
                return getString(R.string.remote_agent_antigravity);
            case OPENCODE_ACP:
                return getString(R.string.remote_agent_opencode);
            case CUSTOM:
                return getString(R.string.remote_agent_custom);
            case CLAUDE_ACP:
            default:
                return getString(R.string.remote_agent_claude);
        }
    }

    private static int agentIndex(RemoteProfile.AgentKind kind) {
        switch (kind) {
            case CODEX_ACP:
                return 1;
            case GEMINI_ACP:
                return 2;
            case ANTIGRAVITY_ACP:
                return 3;
            case OPENCODE_ACP:
                return 4;
            case CUSTOM:
                return 5;
            case CLAUDE_ACP:
            default:
                return 0;
        }
    }

    private static RemoteProfile.AgentKind agentFromIndex(int index) {
        switch (index) {
            case 1:
                return RemoteProfile.AgentKind.CODEX_ACP;
            case 2:
                return RemoteProfile.AgentKind.GEMINI_ACP;
            case 3:
                return RemoteProfile.AgentKind.ANTIGRAVITY_ACP;
            case 4:
                return RemoteProfile.AgentKind.OPENCODE_ACP;
            case 5:
                return RemoteProfile.AgentKind.CUSTOM;
            case 0:
            default:
                return RemoteProfile.AgentKind.CLAUDE_ACP;
        }
    }

    private RemoteProfile collectProfile() {
        RemoteProfile profile = draft == null ? new RemoteProfile() : draft;
        profile.name = binding.editName.getText().toString().trim();
        profile.host = binding.editHost.getText().toString().trim();
        profile.user = binding.editUser.getText().toString().trim();
        profile.remotePath = binding.editRemotePath.getText().toString().trim();
        profile.authMode = binding.spinnerAuth.getSelectedItemPosition() == 1
                ? RemoteProfile.AuthMode.PASSWORD
                : RemoteProfile.AuthMode.PRIVATE_KEY;
        profile.agentKind = agentFromIndex(binding.spinnerAgent.getSelectedItemPosition());
        profile.agentCommand = binding.editAgentCommand.getText().toString().trim();
        profile.gitRemoteUrl = binding.editGitUrl.getText().toString().trim();
        profile.gitUserName = binding.editGitName.getText().toString().trim();
        profile.gitUserEmail = binding.editGitEmail.getText().toString().trim();
        try {
            profile.port = Integer.parseInt(binding.editPort.getText().toString().trim());
        } catch (NumberFormatException error) {
            profile.port = 22;
        }
        if (profile.port <= 0 || profile.port > 65535) {
            profile.port = 22;
        }
        if (!profile.isComplete()) {
            toast(getString(R.string.remote_error_missing_fields));
            return null;
        }
        if (profile.agentKind == RemoteProfile.AgentKind.CUSTOM
                && profile.agentCommand.isEmpty()) {
            toast(getString(R.string.remote_agent_command_required));
            return null;
        }
        return profile;
    }

    private void persistSecrets(RemoteProfile profile) {
        try {
            String password = binding.editPassword.getText().toString();
            if (!password.isEmpty()) {
                secureStore.put(profile.secretKeyPassword(), password);
            }
            String passphrase = binding.editPassphrase.getText().toString();
            if (!passphrase.isEmpty()) {
                secureStore.put(profile.secretKeyPassphrase(), passphrase);
            }
            String token = binding.editGitToken.getText().toString().trim();
            if (!token.isEmpty()) {
                secureStore.put(profile.secretGitToken(), token);
            }
        } catch (SecureStore.SecureStoreException error) {
            toast(getString(R.string.remote_error_secret_store));
            Log.e(TAG, "Error guardando secretos", error);
        }
    }

    private void importKey(Uri uri) {
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) {
                return;
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) != -1) {
                if (buffer.size() + read > MAX_KEY_BYTES) {
                    toast(getString(R.string.remote_error_key_too_large));
                    return;
                }
                buffer.write(chunk, 0, read);
            }
            String pem = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            if (!pem.contains("PRIVATE KEY")) {
                toast(getString(R.string.remote_error_key_format));
                return;
            }
            RemoteProfile profile = draft == null ? new RemoteProfile() : draft;
            secureStore.put("ssh-key:" + profile.id, pem);
            binding.textKeyStatus.setText(R.string.remote_key_loaded);
        } catch (Exception error) {
            Log.e(TAG, "No se pudo importar la clave", error);
            toast(getString(R.string.remote_error_key_read));
        }
    }

    private void connect() {
        RemoteProfile profile = collectProfile();
        if (profile == null) {
            return;
        }
        persistSecrets(profile);
        profileStore.save(profile);
        draft = profile;

        if (profile.authMode == RemoteProfile.AuthMode.PASSWORD) {
            try {
                if (!secureStore.contains(profile.secretKeyPassword())) {
                    toast(getString(R.string.remote_hint_password));
                    return;
                }
            } catch (Exception ignored) {
            }
        }

        requestNotificationPermission();
        RemoteAgentRuntime.get().connect(this, profile);
        setStatus(getString(R.string.remote_notification_connecting));
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 421);
        }
    }

    private void sendPrompt() {
        if (!ensureConnected()) {
            return;
        }
        String text = binding.editPrompt.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        binding.editPrompt.setText("");
        RemoteAgentRuntime.get().prompt(text);
    }

    private boolean ensureConnected() {
        if (!RemoteAgentRuntime.get().isConnected()) {
            toast(getString(R.string.remote_status_disconnected));
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Diálogos
    // ------------------------------------------------------------------

    private void showPermissionDialog(RemoteAgentController.PermissionRequest request) {
        List<String> labels = new ArrayList<>(request.optionLabels);
        if (labels.isEmpty()) {
            request.cancel();
            return;
        }
        String[] options = labels.toArray(new String[0]);
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(R.string.remote_permission_title)
                .setMessage(request.title)
                .setCancelable(false);
        builder.setItems(options, (dialog, which) -> request.select(which));
        builder.setNegativeButton(R.string.remote_permission_cancel,
                (dialog, which) -> request.cancel());
        builder.show();
    }

    private void showNextConflict(List<RemoteSyncEngine.Conflict> conflicts, int index) {
        if (index >= conflicts.size()) {
            return;
        }
        RemoteSyncEngine.Conflict conflict = conflicts.get(index);
        new AlertDialog.Builder(this)
                .setTitle(R.string.remote_conflict_title)
                .setMessage(getString(R.string.remote_conflict_message, conflict.path))
                .setPositiveButton(R.string.remote_conflict_remote, (dialog, which) -> {
                    RemoteAgentRuntime.get().acceptRemote(conflict.path);
                    showNextConflict(conflicts, index + 1);
                })
                .setNeutralButton(R.string.remote_conflict_local, (dialog, which) -> {
                    RemoteAgentRuntime.get().keepLocal(conflict.path);
                    showNextConflict(conflicts, index + 1);
                })
                .setNegativeButton(R.string.remote_conflict_skip, (dialog, which) ->
                        showNextConflict(conflicts, index + 1))
                .show();
    }

    private void maybeAskHostTrust(String message) {
        if (message == null || !message.toLowerCase(java.util.Locale.US).contains("host desconocido")
                && !message.toLowerCase(java.util.Locale.US).contains("host key")) {
            return;
        }
        Matcher matcher = FINGERPRINT.matcher(message);
        if (!matcher.find()) {
            return;
        }
        if (!trustDialogShown.compareAndSet(false, true)) {
            return;
        }
        String fingerprint = matcher.group();
        new AlertDialog.Builder(this)
                .setTitle(R.string.remote_trust_host_title)
                .setMessage(getString(R.string.remote_trust_host_message, fingerprint))
                .setPositiveButton(R.string.remote_trust_host_accept, (dialog, which) -> {
                    trustDialogShown.set(false);
                    RemoteAgentRuntime.get().trustHostFingerprint(fingerprint);
                })
                .setNegativeButton(R.string.remote_trust_host_reject, (dialog, which) ->
                        trustDialogShown.set(false))
                .setCancelable(false)
                .show();
    }

    // ------------------------------------------------------------------
    // UI helpers
    // ------------------------------------------------------------------

    private void renderTranscript() {
        binding.textTranscript.setText("");
        for (RemoteAgentController.TranscriptEvent event : RemoteAgentRuntime.get().transcript()) {
            appendTranscript(event);
        }
    }

    private void appendTranscript(RemoteAgentController.TranscriptEvent event) {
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
        appendLine(prefix + event.text, color);
    }

    private void appendLine(String text, int color) {
        SpannableString span = new SpannableString(text + "\n");
        span.setSpan(new ForegroundColorSpan(color), 0, span.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        binding.textTranscript.append(span);
        binding.textTranscript.post(() -> {
            View parent = (View) binding.textTranscript.getParent();
            if (parent instanceof android.widget.ScrollView) {
                ((android.widget.ScrollView) parent).fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private void setStatus(String status) {
        binding.textStatus.setText(status == null ? "" : status);
    }

    private void copyTranscript() {
        CharSequence text = binding.textTranscript.getText();
        if (text == null || text.length() == 0) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("agente-remoto", text));
            toast(getString(R.string.remote_copy_log));
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
