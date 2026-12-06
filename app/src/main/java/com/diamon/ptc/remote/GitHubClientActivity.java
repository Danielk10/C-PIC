package com.diamon.ptc.remote;

import androidx.appcompat.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.CompoundButtonCompat;

import com.diamon.ptc.ProjectStore;
import com.diamon.ptc.R;
import com.diamon.ptc.databinding.ActivityGithubClientBinding;
import com.diamon.ptc.pro.ProPassManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Ventana Git y GitHub del proyecto.
 *
 * <p>Permite iniciar sesión con un token personal, consultar y crear
 * repositorios con {@link GitHubApiClient}, y ejecutar operaciones Git reales
 * ({@code init}, {@code clone}, {@code status}, {@code commit}, {@code push},
 * {@code pull}, {@code checkout}) mediante {@link JGitEngine} sobre el
 * proyecto local de C-PIC. No necesita una sesión SSH activa.
 */
public final class GitHubClientActivity extends AppCompatActivity {

    private static final String TAG = "GitHubClientActivity";

    private static final String GITHUB_TOKEN_CREATE_URL =
            "https://github.com/settings/tokens/new?scopes=repo,user:email&description=C%20PIC%20Compiler";

    /** Ignore independiente para proyectos C (SDCC). */
    private static final String GITIGNORE_C =
            "# C / SDCC build outputs\n"
                    + "*.o\n"
                    + "*.obj\n"
                    + "*.a\n"
                    + "*.lib\n"
                    + "*.elf\n"
                    + "*.hex\n"
                    + "*.ihx\n"
                    + "*.bin\n"
                    + "*.map\n"
                    + "*.lst\n"
                    + "*.sym\n"
                    + "*.cof\n"
                    + "*.cod\n"
                    + "*.d\n"
                    + "*.p1\n"
                    + "*.pre\n"
                    + "*.sdb\n"
                    + "*.abs\n"
                    + "*.out\n"
                    + "*.exe\n"
                    + "*.so\n"
                    + "*.so.*\n"
                    + "*.dylib\n"
                    + "*.dll\n"
                    + "\n"
                    + "# Temporary and editor files\n"
                    + "*.swp\n"
                    + "*~\n"
                    + ".DS_Store\n";

    /** Ignore independiente para proyectos ASM (GPUTILS). */
    private static final String GITIGNORE_ASM =
            "# ASM / GPUTILS build outputs\n"
                    + "*.o\n"
                    + "*.obj\n"
                    + "*.hex\n"
                    + "*.ihx\n"
                    + "*.bin\n"
                    + "*.map\n"
                    + "*.lst\n"
                    + "*.sym\n"
                    + "*.cof\n"
                    + "*.cod\n"
                    + "*.err\n"
                    + "*.sdb\n"
                    + "*.abs\n"
                    + "*.out\n"
                    + "*.exe\n"
                    + "*.so\n"
                    + "*.so.*\n"
                    + "*.dylib\n"
                    + "*.dll\n"
                    + "\n"
                    + "# Temporary and editor files\n"
                    + "*.swp\n"
                    + "*~\n"
                    + ".DS_Store\n";

    private ActivityGithubClientBinding binding;
    private GitHubAccountStore accountStore;
    private SecureStore secureStore;
    private JGitEngine gitEngine;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "cpic-github-client");
        thread.setDaemon(true);
        return thread;
    });

    private final List<GitHubApiClient.RepoInfo> repositories = new ArrayList<>();
    private GitHubAccountStore.Account account;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // La ventana Git/GitHub es Pro. MainActivity muestra el diálogo con el
        // pase de 15 minutos o la compra; esta comprobación protege aperturas
        // restauradas o lanzadas desde otro punto.
        if (!ProPassManager.isProActive(this)) {
            Toast.makeText(this, R.string.pro_github_requires_pro, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        binding = ActivityGithubClientBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        setSupportActionBar(binding.toolbar);
        // Sin flecha de cierre en la barra superior: el cierre visible queda
        // en el botón inferior de la ventana.
        binding.btnGithubClose.setOnClickListener(view -> finish());

        accountStore = new GitHubAccountStore(this);
        secureStore = new SecureStore(this);
        gitEngine = new JGitEngine(null, secureStore, new HostKeyStore(this));

        account = accountStore.load();
        populateAccountUi();
        setupRepoSpinner();
        setupListeners();
        updateLocalProjectLabel();

        updateGitAvailability();
        if (accountStore.isSignedIn()) {
            refreshRepositories(false);
        }
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
        binding = null;
    }

    private void populateAccountUi() {
        boolean connected = accountStore.isSignedIn();
        boolean hasSavedToken = accountStore.hasToken();
        binding.editGithubEmail.setText(account.email);
        binding.editGithubName.setText(account.name);
        binding.editRepoUrl.setText(account.repoUrl);

        if (hasSavedToken) {
            try {
                binding.editGithubToken.setText(maskToken(accountStore.loadToken()));
            } catch (SecureStore.SecureStoreException error) {
                binding.editGithubToken.setText("");
                appendLog(getString(R.string.remote_error_secret_store_read));
            }
        } else {
            binding.editGithubToken.setText("");
        }
        binding.editGithubToken.setHint(hasSavedToken && !connected
                ? R.string.github_hint_token_saved
                : R.string.github_hint_token);
        // Al tocar el campo enmascarado se selecciona todo, para que escribir
        // reemplace el token guardado en lugar de añadir texto a los asteriscos.
        binding.editGithubToken.setSelectAllOnFocus(hasSavedToken);

        setAccountFieldsLocked(connected);
        binding.textTokenNote.setText(connected
                ? R.string.github_token_connected_note
                : (hasSavedToken
                        ? R.string.github_token_saved_edit_note
                        : R.string.github_token_note));

        if (connected) {
            String userLabel = !account.login.isEmpty() ? "@" + account.login : account.name;
            String emailLabel = account.email.isEmpty() ? "" : " · " + account.email;
            String status = userLabel.isEmpty()
                    ? getString(R.string.github_token_saved)
                    : getString(R.string.github_signed_in_as, userLabel + emailLabel);
            binding.textAccountStatus.setText(status);
        } else if (hasSavedToken) {
            binding.textAccountStatus.setText(R.string.github_signed_out_saved);
        } else if (!account.email.isEmpty()) {
            binding.textAccountStatus.setText(
                    getString(R.string.github_email_saved_need_token, account.email));
        } else {
            binding.textAccountStatus.setText(R.string.github_not_signed_in);
        }
    }

    /**
     * Con la cuenta conectada, el token, el correo y el usuario quedan
     * bloqueados para evitar cambios accidentales. Al cerrar sesión se
     * desbloquean y los datos guardados siguen visibles y editables.
     */
    private void setAccountFieldsLocked(boolean locked) {
        binding.editGithubEmail.setEnabled(!locked);
        binding.editGithubName.setEnabled(!locked);
        binding.editGithubToken.setEnabled(!locked);
        // El token guardado se muestra siempre como prefijo + asteriscos, tanto
        // conectado como después de cerrar sesión.
        binding.editGithubToken.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        binding.btnGithubSignIn.setEnabled(!locked);
        binding.btnGithubCreateToken.setEnabled(!locked);
        // Cerrar sesión solo tiene sentido con una cuenta conectada.
        binding.btnGithubSignOut.setVisibility(locked ? View.VISIBLE : View.GONE);
    }

    /** Muestra solo el prefijo del token; el resto queda en asteriscos. */
    private static String maskToken(String token) {
        if (token == null || token.isEmpty()) {
            return "";
        }
        String clean = token.trim();
        int visible = Math.min(4, clean.length());
        StringBuilder masked = new StringBuilder(clean.length());
        masked.append(clean, 0, visible);
        for (int i = visible; i < clean.length(); i++) {
            masked.append('*');
        }
        return masked.toString();
    }

    private void setupRepoSpinner() {
        styleSpinner(binding.spinnerGithubRepos);
        updateRepoSpinner(new ArrayList<>());
        binding.spinnerGithubRepos.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                int repoIndex = position - 1;
                if (repoIndex >= 0 && repoIndex < repositories.size()) {
                    GitHubApiClient.RepoInfo info = repositories.get(repoIndex);
                    binding.editRepoUrl.setText(info.cloneUrl);
                    account.repoUrl = info.cloneUrl;
                    accountStore.save(account);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void updateRepoSpinner(List<GitHubApiClient.RepoInfo> items) {
        String previousUrl = binding.editRepoUrl.getText() == null
                ? "" : binding.editRepoUrl.getText().toString().trim();
        repositories.clear();
        repositories.addAll(items);
        List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.github_select_repo_placeholder));
        for (GitHubApiClient.RepoInfo item : items) {
            labels.add(item.fullName + (item.isPrivate
                    ? " · " + getString(R.string.github_repo_private_suffix)
                    : ""));
        }
        binding.spinnerGithubRepos.setAdapter(darkSpinnerAdapter(labels));
        selectRepositoryByUrl(previousUrl);
        updateGitAvailability();
    }

    /** Mantiene la selección del repositorio aunque la lista se refresque. */
    private void selectRepositoryByUrl(String cloneUrl) {
        if (cloneUrl == null || cloneUrl.trim().isEmpty()) {
            return;
        }
        for (int i = 0; i < repositories.size(); i++) {
            if (cloneUrl.equalsIgnoreCase(repositories.get(i).cloneUrl)) {
                binding.spinnerGithubRepos.setSelection(i + 1);
                return;
            }
        }
    }

    /** Selecciona el repositorio recién creado o clonado por su nombre completo. */
    private void selectRepositoryByName(String fullName) {
        if (fullName == null || fullName.trim().isEmpty()) {
            return;
        }
        for (int i = 0; i < repositories.size(); i++) {
            if (fullName.equalsIgnoreCase(repositories.get(i).fullName)) {
                binding.spinnerGithubRepos.setSelection(i + 1);
                return;
            }
        }
    }

    /**
     * Los desplegables heredan el tema oscuro de la app, pero el popup del
     * Spinner usa por defecto un fondo claro del tema del sistema. Estos
     * adaptadores fijan fondo y texto para que no se mezclen.
     */
    private ArrayAdapter<String> darkSpinnerAdapter(List<String> labels) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                R.layout.item_spinner_dark, labels);
        adapter.setDropDownViewResource(R.layout.item_spinner_dropdown_dark);
        return adapter;
    }

    private void styleSpinner(Spinner spinner) {
        spinner.setPopupBackgroundResource(R.color.surface);
    }

    private void setupListeners() {
        binding.btnGithubSignIn.setOnClickListener(view -> signIn());
        binding.btnGithubCreateToken.setOnClickListener(view -> openTokenCreationPage());
        binding.btnGithubSignOut.setOnClickListener(view -> signOut());

        binding.btnRefreshRepos.setOnClickListener(view -> refreshRepositories(true));
        binding.btnNewGithubRepo.setOnClickListener(view -> showCreateRepoDialog());

        binding.btnGitStatus.setOnClickListener(view -> refreshGitStatus());
        binding.btnGitClone.setOnClickListener(view -> confirmClone());
        binding.btnGitCommit.setOnClickListener(view -> commitLocalRepo());
        binding.btnGitPush.setOnClickListener(view -> pushLocalRepo());
        binding.btnGitPull.setOnClickListener(view -> pullLocalRepo());
        binding.btnGitBranch.setOnClickListener(view -> showBranchDialog());

        binding.btnClearLog.setOnClickListener(view -> binding.textGitLog.setText(""));
        binding.textGitLog.setOnLongClickListener(view -> {
            CharSequence log = binding.textGitLog.getText();
            if (log != null && log.length() > 0) {
                ClipboardManager clipboard =
                        (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Git log", log));
                    toast(getString(R.string.github_log_copied));
                }
            }
            return true;
        });
    }

    private void signIn() {
        if (accountStore.isSignedIn()) {
            // Los datos están bloqueados: primero hay que cerrar la sesión.
            toast(getString(R.string.github_sign_out_to_edit));
            return;
        }
        String emailInput = binding.editGithubEmail.getText().toString().trim();
        String nameInput = binding.editGithubName.getText().toString().trim();
        String tokenInput = binding.editGithubToken.getText().toString().trim();
        // El campo puede contener el token guardado enmascarado; en ese caso
        // se reutiliza el valor real del almacén cifrado.
        boolean maskedInput = tokenInput.indexOf('*') >= 0;

        account.email = emailInput;
        account.name = nameInput;
        account.repoUrl = binding.editRepoUrl.getText().toString().trim();
        accountStore.save(account);

        String effectiveToken = maskedInput ? "" : tokenInput;
        if (effectiveToken.isEmpty()) {
            try {
                effectiveToken = accountStore.loadToken();
            } catch (SecureStore.SecureStoreException error) {
                appendLog(getString(R.string.remote_error_secret_store_read));
                toast(getString(R.string.remote_error_secret_store_read));
                return;
            }
        }

        if (effectiveToken == null || effectiveToken.trim().isEmpty()) {
            populateAccountUi();
            appendLog(getString(R.string.github_token_required_for_email));
            toast(getString(R.string.github_token_required_for_email));
            return;
        }

        final String tokenToVerify = effectiveToken.trim();
        appendLog(getString(R.string.github_verifying_account));
        submitWorker(() -> {
            try {
                GitHubApiClient.UserProfile user = GitHubApiClient.fetchUser(tokenToVerify);
                accountStore.saveToken(tokenToVerify);
                accountStore.setSignedIn(true);
                account.login = user.login;
                if (nameInput.isEmpty()) {
                    account.name = user.name;
                }
                if (emailInput.isEmpty() && !user.email.isEmpty()) {
                    account.email = user.email;
                }
                accountStore.save(account);
                List<GitHubApiClient.RepoInfo> repos = GitHubApiClient.listRepositories(tokenToVerify);
                runOnUi(() -> {
                    populateAccountUi();
                    updateRepoSpinner(repos);
                    updateGitAvailability();
                    appendLog(getString(R.string.github_connected_repos_count,
                            user.login, repos.size()));
                    toast(getString(R.string.github_profile_connected));
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    appendLog("⚠ " + describe(error));
                    toast(describe(error));
                });
            }
        });
    }

    private void openTokenCreationPage() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_TOKEN_CREATE_URL)));
        } catch (Exception error) {
            toast(describe(error));
        }
    }

    private void signOut() {
        // Cierra la sesión pero conserva correo, usuario y token cifrado.
        accountStore.signOut();
        account = accountStore.load();
        populateAccountUi();
        updateRepoSpinner(new ArrayList<>());
        updateGitAvailability();
        appendLog(getString(R.string.github_signed_out));
    }

    private void refreshRepositories(boolean notifyIfMissing) {
        if (!accountStore.isSignedIn()) {
            if (notifyIfMissing) {
                toast(getString(R.string.github_repo_sign_in_required));
            }
            return;
        }
        String token = readEffectiveToken();
        if (token == null || token.isEmpty()) {
            if (notifyIfMissing) {
                toast(getString(R.string.github_token_required_for_email));
            }
            return;
        }
        submitWorker(() -> {
            try {
                List<GitHubApiClient.RepoInfo> repos = GitHubApiClient.listRepositories(token);
                runOnUi(() -> {
                    updateRepoSpinner(repos);
                    appendLog(getString(R.string.github_repos_loaded, repos.size()));
                });
            } catch (Exception error) {
                runOnUi(() -> appendLog("⚠ " + describe(error)));
            }
        });
    }

    private void showCreateRepoDialog() {
        if (!accountStore.isSignedIn()) {
            toast(getString(R.string.github_repo_sign_in_required));
            return;
        }
        String token = readEffectiveToken();
        if (token == null || token.isEmpty()) {
            toast(getString(R.string.github_token_required_for_email));
            return;
        }

        int pad = dp(20);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, dp(8), pad, dp(4));

        EditText nameInput = newDialogEditText(
                R.string.github_new_repo_name_hint,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        String activeName = RemoteAgentRuntime.get().activeAppProjectName();
        if (!activeName.isEmpty()) {
            nameInput.setText(activeName);
        }
        container.addView(dialogLabel(R.string.github_label_repo));
        container.addView(nameInput);

        EditText descInput = newDialogEditText(
                R.string.github_new_repo_desc_hint,
                InputType.TYPE_CLASS_TEXT);
        container.addView(dialogLabel(R.string.github_label_description));
        container.addView(descInput);

        CheckBox privateBox = newDialogCheckBox(R.string.github_new_repo_private, true);
        LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        checkParams.topMargin = dp(8);
        privateBox.setLayoutParams(checkParams);
        container.addView(privateBox);

        CheckBox readmeBox = newDialogCheckBox(R.string.github_new_repo_readme, false);
        container.addView(readmeBox);

        String[] licenseKeys = {"mit", "apache-2.0", "gpl-3.0", null};
        Spinner licenseSpinner = newDialogSpinner(java.util.Arrays.asList(
                getString(R.string.github_license_mit),
                getString(R.string.github_license_apache),
                getString(R.string.github_license_gpl),
                getString(R.string.github_license_none)));
        container.addView(dialogLabel(R.string.github_label_license));
        container.addView(wrapDialogSpinner(licenseSpinner));

        // C y ASM tienen archivos .gitignore independientes. La licencia y el
        // ignore se pueden elegir sin marcar "Crear README automático".
        String[] gitignoreKeys = {"C", "ASM", null};
        Spinner gitignoreSpinner = newDialogSpinner(java.util.Arrays.asList(
                getString(R.string.github_gitignore_c),
                getString(R.string.github_gitignore_asm),
                getString(R.string.github_gitignore_none)));
        container.addView(dialogLabel(R.string.github_label_gitignore));
        container.addView(wrapDialogSpinner(gitignoreSpinner));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(container);

        final String[] identity = resolveCommitIdentity();
        new MaterialAlertDialogBuilder(this, R.style.DarkAlertDialogTheme)
                .setTitle(R.string.github_new_repo)
                .setView(scroll)
                .setPositiveButton(R.string.github_create_action, (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    String desc = descInput.getText().toString().trim();
                    boolean isPrivate = privateBox.isChecked();
                    String license = licenseKeys[licenseSpinner.getSelectedItemPosition()];
                    // La licencia y el .gitignore se aplican sin obligar a crear
                    // un README: GitHub solo necesita auto_init para generar la
                    // licencia en su primer commit.
                    boolean autoInit = readmeBox.isChecked() || license != null;
                    String gitignore = gitignoreKeys[gitignoreSpinner.getSelectedItemPosition()];
                    String gitignoreContent = "C".equals(gitignore)
                            ? GITIGNORE_C : ("ASM".equals(gitignore) ? GITIGNORE_ASM : null);
                    String projectName = RemoteAgentRuntime.get().activeAppProjectName();
                    submitWorker(() -> {
                        try {
                            GitHubApiClient.RepoInfo created = GitHubApiClient.createRepository(
                                    token, name, desc, isPrivate, autoInit, null, license);

                            File dir = activeGitDirectory();
                            deleteRecursively(dir);
                            if (!dir.exists() && !dir.mkdirs()) {
                                throw new GitEngine.GitException(
                                        "No se pudo preparar la carpeta local", null);
                            }
                            if (autoInit) {
                                gitEngine.cloneRepository(created.cloneUrl, dir, token);
                            } else {
                                gitEngine.init(dir, created.defaultBranch);
                                gitEngine.setRemoteUrl(dir, "origin", created.cloneUrl);
                            }

                            RemoteAgentRuntime.get().exportAppProjectToDirectory(dir);
                            if (gitignoreContent != null) {
                                writeTextFile(new File(dir, ".gitignore"), gitignoreContent);
                            }
                            gitEngine.stageAll(dir);
                            GitEngine.Result commit = gitEngine.commit(dir,
                                    "Initial commit: " + projectName,
                                    identity[0], identity[1]);
                            if (!commit.success) {
                                runOnUi(() -> appendLog(commit.message));
                            }
                            GitEngine.Result push = gitEngine.push(dir);
                            if (!push.success) {
                                throw new GitEngine.GitException(push.message, null);
                            }
                            GitStatus status = gitEngine.status(dir);

                            List<GitHubApiClient.RepoInfo> repos = null;
                            try {
                                repos = GitHubApiClient.listRepositories(token);
                            } catch (Exception ignored) {
                                // El proyecto ya está subido; la lista se puede
                                // refrescar después sin repetir la operación.
                            }
                            final List<GitHubApiClient.RepoInfo> finalRepos = repos;
                            runOnUi(() -> {
                                // La URL se fija antes de refrescar la lista para
                                // que el repositorio recién creado quede
                                // seleccionado en el spinner.
                                binding.editRepoUrl.setText(created.cloneUrl);
                                if (finalRepos != null) {
                                    updateRepoSpinner(finalRepos);
                                }
                                selectRepositoryByName(created.fullName);
                                binding.textGitStatus.setText(status.summary());
                                account.repoUrl = created.cloneUrl;
                                accountStore.save(account);
                                appendLog(getString(R.string.github_repo_created,
                                        created.fullName));
                                appendLog(getString(R.string.github_repo_uploaded,
                                        created.fullName,
                                        ProjectStore.listSourceFiles(dir).size()));
                            });
                        } catch (Exception error) {
                            runOnUi(() -> {
                                appendLog("⚠ " + describe(error));
                                toast(describe(error));
                            });
                        }
                    });
                })
                .setNegativeButton(R.string.remote_cancel, null)
                .show();
    }

    private String[] resolveCommitIdentity() {
        String authorName = binding.editGithubName.getText().toString().trim();
        String authorEmail = binding.editGithubEmail.getText().toString().trim();
        if (authorName.isEmpty()) {
            authorName = account.name;
        }
        if (authorName.isEmpty()) {
            authorName = account.login;
        }
        if (authorEmail.isEmpty()) {
            authorEmail = account.email;
        }
        if (authorEmail.isEmpty() && !account.login.isEmpty()) {
            authorEmail = account.login + "@users.noreply.github.com";
        }
        if (authorName.isEmpty()) {
            authorName = "C-PIC";
        }
        if (authorEmail.isEmpty()) {
            authorEmail = "cpic@localhost";
        }
        return new String[]{authorName, authorEmail};
    }

    private static void writeTextFile(File file, String content) throws Exception {
        try (java.io.FileOutputStream output = new java.io.FileOutputStream(file)) {
            output.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }


    private TextView dialogLabel(int textRes) {
        TextView label = new TextView(this);
        label.setText(textRes);
        label.setTextSize(12);
        label.setTextColor(0xFF90A4AE);
        label.setPadding(0, dp(10), 0, dp(4));
        return label;
    }

    private Context darkDialogContext() {
        return new ContextThemeWrapper(this, androidx.appcompat.R.style.ThemeOverlay_AppCompat_Dark);
    }

    private GradientDrawable createDialogInputBoxBackground() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF0D1117);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), 0xFF30363D);
        return bg;
    }

    private EditText newDialogEditText(int hintRes, int inputType) {
        EditText input = new EditText(darkDialogContext());
        input.setHint(hintRes);
        input.setSingleLine(true);
        input.setInputType(inputType);
        input.setTextColor(0xFFECEFF1);
        input.setHintTextColor(0xFF78909C);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        input.setBackground(createDialogInputBoxBackground());
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        return input;
    }

    private CheckBox newDialogCheckBox(int textRes, boolean checked) {
        CheckBox box = new CheckBox(darkDialogContext());
        box.setText(textRes);
        box.setChecked(checked);
        box.setTextColor(0xFFECEFF1);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        ColorStateList tint = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{}
                },
                new int[]{0xFF82AAFF, 0xFF90A4AE});
        CompoundButtonCompat.setButtonTintList(box, tint);
        return box;
    }

    private Spinner newDialogSpinner(List<String> labels) {
        Spinner spinner = new Spinner(darkDialogContext());
        styleSpinner(spinner);
        spinner.setBackground(null);
        spinner.setPadding(0, 0, 0, 0);
        if (labels != null) {
            spinner.setAdapter(darkSpinnerAdapter(labels));
        }
        return spinner;
    }

    private View wrapDialogSpinner(Spinner spinner) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(createDialogInputBoxBackground());
        box.addView(spinner, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));

        TextView arrow = new TextView(this);
        arrow.setText("▾");
        arrow.setTextColor(0xFFB0BEC5);
        arrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        arrow.setPadding(0, 0, dp(12), 0);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams arrowParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL);
        box.addView(arrow, arrowParams);
        box.setOnClickListener(view -> spinner.performClick());
        return box;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------
    // Proyecto local y Git
    // ------------------------------------------------------------------

    private File activeGitDirectory() {
        // El espejo usa el identificador estable del proyecto (arquitectura,
        // lenguaje C/ASM y carpeta): renombrarlo en la app no cambia la carpeta
        // ni pierde el repositorio clonado, y dos espacios no comparten espejo.
        String projectId = RemoteAgentRuntime.get().activeAppProjectId();
        if (projectId.isEmpty()) {
            projectId = RemoteAgentRuntime.get().activeAppProjectName();
        }
        String safeName = RemotePaths.sanitize(
                projectId.isEmpty() ? "default_project" : projectId);
        if (safeName.isEmpty()) {
            safeName = "default_project";
        }
        File dir = new File(new File(getFilesDir(), "github-projects"), safeName);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    private void updateLocalProjectLabel() {
        String name = RemoteAgentRuntime.get().activeAppProjectName();
        binding.textLocalProject.setText(getString(R.string.github_local_project_label,
                name.isEmpty() ? "default_project" : name));
    }

    private void refreshGitStatus() {
        if (!JGitEngine.isSupported()) {
            return;
        }
        File dir = activeGitDirectory();
        submitWorker(() -> {
            try {
                GitStatus status = gitEngine.status(dir);
                runOnUi(() -> binding.textGitStatus.setText(status.summary()));
            } catch (Exception error) {
                runOnUi(() -> appendLog("⚠ " + describe(error)));
            }
        });
    }

    private void confirmClone() {
        if (!requireGitSession()) {
            return;
        }
        String url = binding.editRepoUrl.getText().toString().trim();
        if (url.isEmpty()) {
            toast(getString(R.string.remote_hint_git_url));
            return;
        }
        new MaterialAlertDialogBuilder(this, R.style.DarkAlertDialogTheme)
                .setTitle(R.string.remote_git_clone)
                .setMessage(R.string.github_clone_confirm)
                .setPositiveButton(R.string.remote_git_clone, (dialog, which) -> cloneRepo(url))
                .setNegativeButton(R.string.remote_cancel, null)
                .show();
    }

    private void cloneRepo(String url) {
        String token = readEffectiveToken();
        File dir = activeGitDirectory();
        account.repoUrl = url;
        accountStore.save(account);
        submitWorker(() -> {
            try {
                deleteRecursively(dir);
                if (!dir.exists() && !dir.mkdirs()) {
                    throw new GitEngine.GitException("No se pudo preparar la carpeta local", null);
                }
                GitEngine.Result result = gitEngine.cloneRepository(url, dir, token);
                // El clon sustituye por completo al proyecto abierto: no deben
                // quedar fuentes ni includes del proyecto anterior.
                int imported = RemoteAgentRuntime.get().replaceAppProjectFromDirectory(dir);
                GitStatus status = gitEngine.status(dir);
                runOnUi(() -> {
                    binding.textGitStatus.setText(status.summary());
                    appendLog(result.message + " (" + imported + " archivos en editor)");
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    appendLog("⚠ " + describe(error));
                    toast(describe(error));
                });
            }
        });
    }

    private void commitLocalRepo() {
        if (!requireGitSession()) {
            return;
        }
        String message = binding.editCommitMessage.getText().toString().trim();
        if (message.isEmpty()) {
            toast(getString(R.string.remote_hint_commit_message));
            return;
        }
        String authorName = binding.editGithubName.getText().toString().trim();
        String authorEmail = binding.editGithubEmail.getText().toString().trim();
        if (authorName.isEmpty()) {
            authorName = account.name;
        }
        if (authorName.isEmpty()) {
            authorName = account.login;
        }
        if (authorEmail.isEmpty()) {
            authorEmail = account.email;
        }
        if (authorEmail.isEmpty() && !account.login.isEmpty()) {
            authorEmail = account.login + "@users.noreply.github.com";
        }
        account.name = authorName;
        account.email = authorEmail;
        accountStore.save(account);
        final String commitName = authorName;
        final String commitEmail = authorEmail;

        File dir = activeGitDirectory();
        String url = binding.editRepoUrl.getText().toString().trim();
        submitWorker(() -> {
            try {
                if (!gitEngine.isRepository(dir)) {
                    gitEngine.init(dir);
                }
                RemoteAgentRuntime.get().exportAppProjectToDirectory(dir);
                if (!url.isEmpty()) {
                    gitEngine.setRemoteUrl(dir, "origin", url);
                }
                GitEngine.Result staged = gitEngine.stageAll(dir);
                if (!staged.success) {
                    runOnUi(() -> appendLog(staged.message));
                    return;
                }
                GitEngine.Result commit = gitEngine.commit(dir, message, commitName, commitEmail);
                GitStatus status = gitEngine.status(dir);
                runOnUi(() -> {
                    binding.editCommitMessage.setText("");
                    binding.textGitStatus.setText(status.summary());
                    appendLog(commit.message);
                });
            } catch (Exception error) {
                runOnUi(() -> appendLog("⚠ " + describe(error)));
            }
        });
    }

    private void pushLocalRepo() {
        if (!requireGitSession()) {
            return;
        }
        File dir = activeGitDirectory();
        String url = binding.editRepoUrl.getText().toString().trim();
        submitWorker(() -> {
            try {
                if (!gitEngine.isRepository(dir)) {
                    throw new GitEngine.GitException(getString(R.string.github_init_first), null);
                }
                if (!url.isEmpty()) {
                    gitEngine.setRemoteUrl(dir, "origin", url);
                }
                if (gitEngine.recentCommits(dir, 1).isEmpty()) {
                    // Sin un commit local no hay nada que subir: se informa en
                    // el log igual que hacen los demás botones.
                    runOnUi(() -> appendLog(getString(R.string.github_push_no_commits)));
                    return;
                }
                GitStatus preStatus = gitEngine.status(dir);
                boolean uncommittedChanges = hasUncommittedProjectChanges(dir, preStatus);
                GitEngine.Result result = gitEngine.push(dir);
                GitStatus status = gitEngine.status(dir);
                String logMessage;
                if (!result.success) {
                    logMessage = result.message;
                } else if (result.changed) {
                    logMessage = getString(R.string.github_push_completed);
                } else if (uncommittedChanges) {
                    logMessage = getString(R.string.github_push_commit_first);
                } else {
                    logMessage = getString(R.string.github_push_no_changes);
                }
                runOnUi(() -> {
                    binding.textGitStatus.setText(status.summary());
                    appendLog(logMessage);
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    appendLog("⚠ " + describe(error));
                    toast(describe(error));
                });
            }
        });
    }

    private void pullLocalRepo() {
        if (!requireGitSession()) {
            return;
        }
        File dir = activeGitDirectory();
        String url = binding.editRepoUrl.getText().toString().trim();
        submitWorker(() -> {
            try {
                if (!gitEngine.isRepository(dir)) {
                    throw new GitEngine.GitException(getString(R.string.github_init_first), null);
                }
                if (!url.isEmpty()) {
                    gitEngine.setRemoteUrl(dir, "origin", url);
                }
                GitEngine.Result result = gitEngine.pull(dir);
                int imported = RemoteAgentRuntime.get().importDirectoryToAppProject(dir);
                GitStatus status = gitEngine.status(dir);
                runOnUi(() -> {
                    binding.textGitStatus.setText(status.summary());
                    appendLog(result.message + " (" + imported + " archivos sincronizados)");
                    if (result.conflicts != null && !result.conflicts.isEmpty()) {
                        appendLog("⚠ Conflictos: " + TextUtils.join(", ", result.conflicts));
                    }
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    appendLog("⚠ " + describe(error));
                    toast(describe(error));
                });
            }
        });
    }

    private void showBranchDialog() {
        if (!requireGitSession()) {
            return;
        }
        File dir = activeGitDirectory();
        submitWorker(() -> {
            try {
                if (!gitEngine.isRepository(dir)) {
                    runOnUi(() -> toast(getString(R.string.github_init_first)));
                    return;
                }
                List<String> branches = gitEngine.branches(dir);
                String current = gitEngine.currentBranch(dir);
                runOnUi(() -> {
                    int pad = dp(18);

                    LinearLayout layout = new LinearLayout(this);
                    layout.setOrientation(LinearLayout.VERTICAL);
                    layout.setPadding(pad, dp(8), pad, dp(4));

                    layout.addView(dialogLabel(R.string.github_branch_select));

                    Spinner branchSpinner = newDialogSpinner(null);
                    updateBranchSpinner(branchSpinner, branches, current);
                    layout.addView(wrapDialogSpinner(branchSpinner));

                    LinearLayout createRow = new LinearLayout(this);
                    createRow.setOrientation(LinearLayout.HORIZONTAL);
                    createRow.setGravity(Gravity.CENTER_VERTICAL);
                    createRow.setPadding(0, dp(12), 0, 0);

                    EditText branchInput = newDialogEditText(
                            R.string.github_branch_name_hint,
                            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    branchInput.setMinimumHeight(dp(44));
                    LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    inputParams.rightMargin = dp(8);
                    branchInput.setLayoutParams(inputParams);
                    createRow.addView(branchInput);

                    com.google.android.material.button.MaterialButton createButton =
                            new com.google.android.material.button.MaterialButton(this);
                    createButton.setText(R.string.github_branch_create);
                    createButton.setAllCaps(false);
                    createButton.setTextSize(12);
                    createButton.setTextColor(0xFF0D1117);
                    createButton.setBackgroundTintList(
                            ColorStateList.valueOf(0xFF82AAFF));
                    createButton.setCornerRadius(dp(8));
                    createButton.setMinHeight(dp(44));
                    createRow.addView(createButton);
                    layout.addView(createRow);

                    AlertDialog dialog = new MaterialAlertDialogBuilder(
                            this, R.style.DarkAlertDialogTheme)
                            .setTitle(getString(R.string.github_branches_title, current))
                            .setView(layout)
                            .setPositiveButton(R.string.github_branch_apply, (d, w) -> {
                                Object selected = branchSpinner.getSelectedItem();
                                if (selected != null) {
                                    checkoutBranch(dir, selected.toString(), false);
                                }
                            })
                            .setNegativeButton(R.string.remote_cancel, null)
                            .create();

                    createButton.setOnClickListener(view -> {
                        String target = branchInput.getText().toString().trim();
                        if (target.isEmpty()) {
                            toast(getString(R.string.github_branch_name_required));
                            return;
                        }
                        createButton.setEnabled(false);
                        submitWorker(() -> {
                            try {
                                GitEngine.Result result = gitEngine.checkout(dir, target, true);
                                int imported =
                                        RemoteAgentRuntime.get().importDirectoryToAppProject(dir);
                                List<String> updated = gitEngine.branches(dir);
                                GitStatus status = gitEngine.status(dir);
                                runOnUi(() -> {
                                    updateBranchSpinner(branchSpinner, updated, target);
                                    dialog.setTitle(getString(R.string.github_branches_title, target));
                                    binding.textGitStatus.setText(status.summary());
                                    appendLog(result.message + " (" + imported + " archivos)");
                                    branchInput.setText("");
                                    createButton.setEnabled(true);
                                });
                            } catch (Exception error) {
                                runOnUi(() -> {
                                    appendLog("⚠ " + describe(error));
                                    toast(describe(error));
                                    createButton.setEnabled(true);
                                });
                            }
                        });
                    });

                    dialog.show();
                });
            } catch (Exception error) {
                runOnUi(() -> appendLog("⚠ " + describe(error)));
            }
        });
    }

    private void updateBranchSpinner(Spinner spinner, List<String> branches, String selected) {
        spinner.setAdapter(darkSpinnerAdapter(new ArrayList<>(branches)));
        int index = branches.indexOf(selected);
        if (index >= 0) {
            spinner.setSelection(index);
        }
    }

    private void checkoutBranch(File dir, String branch, boolean create) {
        submitWorker(() -> {
            try {
                GitEngine.Result result = gitEngine.checkout(dir, branch, create);
                int imported = RemoteAgentRuntime.get().importDirectoryToAppProject(dir);
                GitStatus status = gitEngine.status(dir);
                runOnUi(() -> {
                    binding.textGitStatus.setText(status.summary());
                    appendLog(result.message + " (" + imported + " archivos)");
                });
            } catch (Exception error) {
                runOnUi(() -> appendLog("⚠ " + describe(error)));
            }
        });
    }

    private String readEffectiveToken() {
        // Con la sesión conectada el campo muestra asteriscos: el token real
        // se lee siempre del almacén cifrado. Sin sesión, un texto nuevo sin
        // asteriscos se usa tal cual; el token enmascarado o un campo vacío
        // reutilizan el valor guardado.
        String typed = binding.editGithubToken.getText().toString().trim();
        boolean masked = typed.indexOf('*') >= 0;
        if (!accountStore.isSignedIn() && !typed.isEmpty() && !masked) {
            return typed;
        }
        try {
            String stored = accountStore.loadToken();
            return stored == null ? "" : stored;
        } catch (SecureStore.SecureStoreException error) {
            appendLog(getString(R.string.remote_error_secret_store_read));
            toast(getString(R.string.remote_error_secret_store_read));
            return "";
        }
    }

    /**
     * Los botones Git permanecen activos. Si no hay sesión de GitHub, la
     * operación avisa que hay que conectar la cuenta antes de ejecutarse.
     */
    private void updateGitAvailability() {
        boolean supported = JGitEngine.isSupported();
        setGitButtonsEnabled(supported);
        if (!supported) {
            binding.textGitStatus.setText(R.string.github_jgit_unsupported);
        } else if (!accountStore.isSignedIn()) {
            binding.textGitStatus.setText(R.string.github_git_sign_in_required);
        } else {
            refreshGitStatus();
        }
    }

    private boolean requireGitSession() {
        if (!JGitEngine.isSupported()) {
            return false;
        }
        if (!accountStore.isSignedIn()) {
            toast(getString(R.string.github_git_sign_in_required));
            return false;
        }
        return true;
    }

    private void setGitButtonsEnabled(boolean enabled) {
        binding.btnGitStatus.setEnabled(enabled);
        binding.btnGitClone.setEnabled(enabled);
        binding.btnGitCommit.setEnabled(enabled);
        binding.btnGitPush.setEnabled(enabled);
        binding.btnGitPull.setEnabled(enabled);
        binding.btnGitBranch.setEnabled(enabled);
    }

    private void submitWorker(Runnable task) {
        if (task == null || isFinishing() || isDestroyed()) {
            return;
        }
        try {
            worker.execute(task);
        } catch (RejectedExecutionException error) {
            Log.d(TAG, "Trabajo Git ignorado: la actividad ya se cerró");
        }
    }

    /**
     * Publica en el hilo principal solo si la actividad sigue viva. Un cierre
     * mientras una consulta a GitHub está en vuelo ya no provoca un crash al
     * tocar vistas destruidas.
     */
    private void runOnUi(Runnable action) {
        if (action == null || isFinishing() || isDestroyed()) {
            return;
        }
        Runnable guarded = () -> {
            if (isFinishing() || isDestroyed() || binding == null) {
                return;
            }
            try {
                action.run();
            } catch (RuntimeException error) {
                Log.w(TAG, "Fallo actualizando la UI de GitHub", error);
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            guarded.run();
        } else {
            runOnUiThread(guarded);
        }
    }

    private static String describe(Throwable error) {
        if (error == null) {
            return "error desconocido";
        }
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName()
                : message;
    }

    private void appendLog(String line) {
        if (line == null || line.isEmpty()) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUi(() -> appendLog(line));
            return;
        }
        if (binding == null) {
            return;
        }
        CharSequence current = binding.textGitLog.getText();
        if (current != null && current.length() > 20_000) {
            binding.textGitLog.setText(current.subSequence(current.length() - 20_000,
                    current.length()));
        }
        binding.textGitLog.append("· " + line + "\n");
    }

    private void toast(String message) {
        if (message == null || message.isEmpty() || isFinishing() || isDestroyed()) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUi(() -> toast(message));
            return;
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private boolean hasUncommittedProjectChanges(File dir, GitStatus status) {
        if (status != null && !status.isClean()) {
            return true;
        }
        Map<String, String> appFiles = RemoteAgentRuntime.get().snapshotAppProjectFiles();
        for (Map.Entry<String, String> entry : appFiles.entrySet()) {
            String safePath = RemotePaths.sanitize(entry.getKey());
            if (safePath.isEmpty()) {
                continue;
            }
            try {
                File target = findRepoFile(dir, safePath);
                String expected = entry.getValue() == null ? "" : entry.getValue();
                if (target == null) {
                    if (!expected.isEmpty()) {
                        return true;
                    }
                    continue;
                }
                String actual = readUtf8File(target);
                if (!expected.equals(actual)) {
                    return true;
                }
            } catch (Exception error) {
                return true;
            }
        }
        return false;
    }

    private static File findRepoFile(File dir, String safePath) throws Exception {
        File direct = RemotePaths.resolveWithin(dir, safePath);
        if (direct.isFile()) {
            return direct;
        }
        final File[] found = new File[1];
        RemotePaths.walkTree(dir, "", RemotePaths.defaultExcludes(), (file, relative) -> {
            if (found[0] == null && safePath.equals(RemotePaths.baseName(relative))) {
                found[0] = file;
            }
        });
        return found[0];
    }

    private static String readUtf8File(File file) throws Exception {
        byte[] data = new byte[(int) file.length()];
        try (FileInputStream input = new FileInputStream(file)) {
            int offset = 0;
            while (offset < data.length) {
                int read = input.read(data, offset, data.length - offset);
                if (read < 0) {
                    break;
                }
                offset += read;
            }
        }
        return new String(data, StandardCharsets.UTF_8);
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
