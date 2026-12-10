package com.diamon.ptc.remote;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.diamon.ptc.BillingManager;
import com.diamon.ptc.R;
import com.diamon.ptc.ads.RewardedAdManager;
import com.diamon.ptc.databinding.ActivityRemoteAgentBinding;
import com.diamon.ptc.pro.ProAccessDialog;
import com.diamon.ptc.pro.ProPassManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ventana de configuración de la conexión ACP/SSH.
 *
 * <p>Solo contiene los perfiles, las credenciales cifradas y el estado de la
 * sesión. La conversación con el agente vive en la pestaña AGENTE del panel de
 * log de la pantalla principal; Git y GitHub tienen su propia ventana.</p>
 */
public final class RemoteAgentActivity extends AppCompatActivity {
    private static final String TAG = "RemoteAgentActivity";
    private static final Pattern FINGERPRINT = Pattern.compile("SHA256:[A-Za-z0-9+/=]+");
    private static final int MAX_KEY_BYTES = 128 * 1024;

    private ActivityRemoteAgentBinding binding;
    private RemoteProfileStore profileStore;
    private SecureStore secureStore;
    private BillingManager billingManager;
    private ProPassManager proPassManager;
    private RewardedAdManager rewardedAdManager;

    private final List<RemoteProfile> profiles = new ArrayList<>();
    private RemoteProfile draft;
    private final AtomicBoolean trustDialogShown = new AtomicBoolean(false);
    private boolean windowsIssueDialogShown = false;
    private ActivityResultLauncher<String[]> keyPicker;

    private final RemoteAgentRuntime.Listener runtimeListener = new RemoteAgentRuntime.Listener() {
        @Override
        public void onConnectionState(SshTransport.State state, String message) {
            setStatus(message);
            if (state == SshTransport.State.CONNECTING) {
                windowsIssueDialogShown = false;
            }
            boolean connected = state == SshTransport.State.CONNECTED;
            boolean busy = connected || state == SshTransport.State.CONNECTING;
            binding.btnConnect.setEnabled(!busy);
            binding.btnDisconnect.setVisibility(connected ? View.VISIBLE : View.GONE);
            binding.btnDisconnect.setEnabled(connected);
        }

        @Override
        public void onAgentState(AcpClient.State state, String message) {
            setStatus(state == AcpClient.State.BUSY
                    ? getString(R.string.inline_agent_working) : message);
        }

        @Override
        public void onSyncStatus(String message) {
            setStatus(RemoteAgentRuntime.get().isAgentBusy()
                    ? getString(R.string.inline_agent_working) : message);
        }

        @Override
        public void onConflicts(List<RemoteSyncEngine.Conflict> conflicts) {
            AgentDialogHelper.showConflictDialogs(
                    RemoteAgentActivity.this, new ArrayList<>(conflicts), 0);
        }

        @Override
        public void onPermissionRequest(RemoteAgentController.PermissionRequest request) {
            AgentDialogHelper.showPermissionDialog(RemoteAgentActivity.this, request);
        }

        @Override
        public void onError(String message, Throwable error) {
            setStatus(message);
            maybeAskHostTrust(message);
        }

        @Override
        public void onWindowsHostIssue(String message) {
            setStatus(message);
            if (windowsIssueDialogShown || isFinishing() || isDestroyed()) {
                return;
            }
            windowsIssueDialogShown = true;
            AgentDialogHelper.showWindowsHostIssueDialog(RemoteAgentActivity.this, message);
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
        proPassManager = new ProPassManager(this);
        rewardedAdManager = new RewardedAdManager(this, getString(R.string.ad_rewarded_id));
        billingManager = new BillingManager(this, new BillingManager.BillingListener() {
            @Override
            public void onAdsRemovedChanged(boolean adsRemoved) {
                if (adsRemoved) {
                    runOnUiThread(() -> Toast.makeText(RemoteAgentActivity.this,
                            R.string.pro_lifetime_active, Toast.LENGTH_SHORT).show());
                }
            }

            @Override
            public void onPriceLoaded(String formattedPrice) {
                // El diálogo Pro consulta el precio directamente.
            }
        });
        billingManager.startConnection();

        setupSpinners();
        setupKeyPicker();
        setupListeners();
        loadProfiles(null);
    }

    @Override
    protected void onStart() {
        super.onStart();
        RemoteAgentRuntime.get().addListener(runtimeListener);
        setStatus(RemoteAgentRuntime.get().lastStatus());
        if (RemoteAgentRuntime.get().isConnected()) {
            binding.btnConnect.setEnabled(false);
            binding.btnDisconnect.setVisibility(View.VISIBLE);
            binding.btnDisconnect.setEnabled(true);
        } else {
            binding.btnConnect.setEnabled(true);
            binding.btnDisconnect.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onStop() {
        RemoteAgentRuntime.get().removeListener(runtimeListener);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (billingManager != null) {
            billingManager.destroy();
        }
        if (rewardedAdManager != null) {
            rewardedAdManager.destroy();
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------------
    // Configuración
    // ------------------------------------------------------------------

    private void setupSpinners() {
        ArrayAdapter<String> authAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{getString(R.string.remote_auth_key),
                        getString(R.string.remote_auth_password)});
        authAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spinnerAuth.setAdapter(authAdapter);
        binding.spinnerAuth.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateAuthFields();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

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
        binding.spinnerAgent.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateAgentCommandFields();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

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
        binding.btnNewProfile.setOnClickListener(view -> {
            draft = new RemoteProfile();
            String appProject = RemoteAgentRuntime.get().activeAppProjectName();
            if (!appProject.isEmpty()) {
                draft.remotePath = "~/proyectos/" + RemotePaths.sanitize(appProject);
            }
            populate(draft);
            binding.textKeyStatus.setText(R.string.remote_key_missing);
        });

        binding.btnPickKey.setOnClickListener(view ->
                keyPicker.launch(new String[]{"*/*"}));

        binding.btnDeleteProfile.setOnClickListener(view -> confirmDeleteProfile());

        binding.btnConnect.setOnClickListener(view -> connect());
        binding.btnDisconnect.setOnClickListener(view -> {
            binding.btnDisconnect.setVisibility(View.GONE);
            binding.btnConnect.setEnabled(true);
            RemoteAgentRuntime.get().disconnect(this);
            setStatus(getString(R.string.remote_status_disconnected));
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
            labels.add(getString(R.string.remote_no_profiles));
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
        } else {
            draft = new RemoteProfile();
            String appProject = RemoteAgentRuntime.get().activeAppProjectName();
            if (!appProject.isEmpty()) {
                draft.remotePath = "~/proyectos/" + RemotePaths.sanitize(appProject);
            }
            populate(draft);
        }
        updateProfileActions();
    }

    /** Borrar solo tiene sentido para un perfil ya guardado, no para el borrador nuevo. */
    private void updateProfileActions() {
        if (binding == null || binding.btnDeleteProfile == null) {
            return;
        }
        boolean stored = false;
        if (draft != null) {
            for (RemoteProfile profile : profiles) {
                if (profile.id.equals(draft.id)) {
                    stored = true;
                    break;
                }
            }
        }
        binding.btnDeleteProfile.setEnabled(stored);
    }

    private void confirmDeleteProfile() {
        final RemoteProfile target = draft;
        boolean stored = false;
        if (target != null) {
            for (RemoteProfile profile : profiles) {
                if (profile.id.equals(target.id)) {
                    stored = true;
                    break;
                }
            }
        }
        if (!stored) {
            toast(getString(R.string.remote_no_profile_selected));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.remote_delete_profile_title)
                .setMessage(getString(
                        R.string.remote_delete_profile_message, target.displayName()))
                .setPositiveButton(R.string.remote_delete_profile_confirm,
                        (dialog, which) -> deleteProfile(target))
                .setNegativeButton(R.string.remote_cancel, null)
                .show();
    }

    private void deleteProfile(RemoteProfile target) {
        RemoteProfile runtimeProfile = RemoteAgentRuntime.get().profile();
        boolean wasRuntimeProfile = runtimeProfile != null
                && target.id.equals(runtimeProfile.id);

        profileStore.delete(target.id);
        // Los secretos viven fuera del perfil: hay que borrarlos también para
        // que una clave o contraseña antigua no quede huérfana en el almacén.
        secureStore.remove("ssh-key:" + target.id);
        secureStore.remove(target.secretKeyPassword());
        secureStore.remove(target.secretKeyPassphrase());
        secureStore.remove(target.secretGitToken());

        if (wasRuntimeProfile) {
            RemoteAgentRuntime.get().disconnect(this);
        }
        draft = null;
        loadProfiles(null);
        String deleted = getString(R.string.remote_profile_deleted, target.displayName());
        setStatus(deleted);
        toast(deleted);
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
        binding.editPassword.setText("");
        binding.editPassphrase.setText("");

        boolean hasKey = false;
        try {
            hasKey = secureStore.contains("ssh-key:" + profile.id);
        } catch (Exception ignored) {
        }
        binding.textKeyStatus.setText(hasKey ? R.string.remote_key_loaded : R.string.remote_key_missing);
        updateAuthFields();
        updateAgentCommandFields();
        updateProfileActions();
    }

    /**
     * El comando solo se escribe para el agente personalizado. Para los agentes
     * de la lista se muestra el comando que se ejecutará automáticamente.
     */
    private void updateAgentCommandFields() {
        int index = binding.spinnerAgent.getSelectedItemPosition();
        RemoteProfile.AgentKind kind = agentFromIndex(index);
        boolean custom = kind == RemoteProfile.AgentKind.CUSTOM;
        binding.groupAgentCommand.setVisibility(custom ? View.VISIBLE : View.GONE);
        binding.textAgentCommandPreview.setVisibility(custom ? View.GONE : View.VISIBLE);
        if (custom) {
            binding.textAgentCommandPreview.setText("");
        } else {
            binding.textAgentCommandPreview.setText(
                    getString(R.string.remote_agent_command_preview, kind.defaultCommand));
        }
    }

    /**
     * Muestra solo los campos de la autenticación elegida: contraseña para el
     * modo contraseña, o importación de clave y frase para el modo clave.
     */
    private void updateAuthFields() {
        boolean password = binding.spinnerAuth.getSelectedItemPosition() == 1;
        binding.groupPassword.setVisibility(password ? View.VISIBLE : View.GONE);
        binding.groupKey.setVisibility(password ? View.GONE : View.VISIBLE);
        binding.textAuthHelp.setText(password
                ? R.string.remote_auth_help_password
                : R.string.remote_auth_help_key);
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
        profile.agentCommand = profile.agentKind == RemoteProfile.AgentKind.CUSTOM
                ? binding.editAgentCommand.getText().toString().trim()
                : "";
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
            if (profile.authMode == RemoteProfile.AuthMode.PASSWORD) {
                String password = binding.editPassword.getText().toString();
                if (!password.isEmpty()) {
                    secureStore.put(profile.secretKeyPassword(), password);
                }
            } else {
                String passphrase = binding.editPassphrase.getText().toString();
                if (!passphrase.isEmpty()) {
                    secureStore.put(profile.secretKeyPassphrase(), passphrase);
                }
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
        if (!proPassManager.isProActive(billingManager)) {
            ProAccessDialog.show(this, billingManager, proPassManager,
                    rewardedAdManager, this::connect);
            return;
        }
        RemoteProfile profile = collectProfile();
        if (profile == null) {
            return;
        }
        persistSecrets(profile);
        profileStore.save(profile);
        draft = profile;
        loadProfiles(profile.id);

        if (profile.authMode == RemoteProfile.AuthMode.PASSWORD) {
            try {
                if (!secureStore.contains(profile.secretKeyPassword())) {
                    toast(getString(R.string.remote_hint_password));
                    return;
                }
            } catch (Exception ignored) {
            }
        } else {
            try {
                if (!secureStore.contains("ssh-key:" + profile.id)) {
                    toast(getString(R.string.remote_key_required));
                    return;
                }
            } catch (Exception ignored) {
            }
        }

        requestNotificationPermission();
        try {
            RemoteAgentRuntime.get().connect(this, profile);
            setStatus(getString(R.string.remote_notification_connecting));
        } catch (RuntimeException error) {
            Log.e(TAG, "No se pudo iniciar el servicio de agente remoto", error);
            toast(getString(R.string.remote_error_service_start));
            setStatus(getString(R.string.remote_status_disconnected));
        }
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

    // ------------------------------------------------------------------
    // Diálogos
    // ------------------------------------------------------------------

    private void maybeAskHostTrust(String message) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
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

    private void setStatus(String status) {
        if (binding == null || isFinishing() || isDestroyed()) {
            return;
        }
        binding.textStatus.setText(status == null ? "" : status);
    }

    private void toast(String message) {
        if (message == null || message.isEmpty() || isFinishing() || isDestroyed()) {
            return;
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
