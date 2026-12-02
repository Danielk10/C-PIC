package com.diamon.ptc.remote;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.diamon.ptc.R;
import com.diamon.ptc.databinding.ActivityGithubClientBinding;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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

    private static final String GITHUB_TOKEN_CREATE_URL =
            "https://github.com/settings/tokens/new?scopes=repo,user:email&description=C%20PIC%20Compiler";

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
        binding = ActivityGithubClientBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        setSupportActionBar(binding.toolbar);
        // Sin flecha de cierre en la barra superior: el cierre visible queda
        // en el botón inferior de la ventana.
        binding.btnGithubClose.setOnClickListener(view -> finish());

        accountStore = new GitHubAccountStore(this);
        secureStore = new SecureStore(this);
        gitEngine = new JGitEngine(this, null, secureStore, new HostKeyStore(this));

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
    }

    private void populateAccountUi() {
        boolean connected = accountStore.isSignedIn();
        boolean hasSavedToken = accountStore.hasToken();
        binding.editGithubEmail.setText(account.email);
        binding.editGithubName.setText(account.name);
        binding.editRepoUrl.setText(account.repoUrl);

        if (connected) {
            try {
                binding.editGithubToken.setText(maskToken(accountStore.loadToken()));
            } catch (SecureStore.SecureStoreException error) {
                binding.editGithubToken.setText("");
                appendLog(getString(R.string.remote_error_secret_store_read));
            }
        } else {
            // El token guardado no se borra al cerrar sesión: el campo queda
            // vacío y editable, y se reutiliza si el usuario no escribe otro.
            binding.editGithubToken.setText("");
        }
        binding.editGithubToken.setHint(hasSavedToken && !connected
                ? R.string.github_hint_token_saved
                : R.string.github_hint_token);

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
        // Conectado se muestra el texto enmascarado con asteriscos; al
        // desconectar vuelve el modo contraseña para escribir uno nuevo.
        binding.editGithubToken.setInputType(locked
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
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
        repositories.clear();
        repositories.addAll(items);
        List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.github_select_repo_placeholder));
        for (GitHubApiClient.RepoInfo item : items) {
            labels.add(item.fullName + (item.isPrivate
                    ? " · " + getString(R.string.github_repo_private_suffix)
                    : ""));
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spinnerGithubRepos.setAdapter(adapter);
    }

    private void setupListeners() {
        binding.btnGithubSignIn.setOnClickListener(view -> signIn());
        binding.btnGithubCreateToken.setOnClickListener(view -> openTokenCreationPage());
        binding.btnGithubSignOut.setOnClickListener(view -> signOut());

        binding.btnRefreshRepos.setOnClickListener(view -> refreshRepositories(true));
        binding.btnNewGithubRepo.setOnClickListener(view -> showCreateRepoDialog());

        binding.btnGitStatus.setOnClickListener(view -> refreshGitStatus());
        binding.btnGitInit.setOnClickListener(view -> initLocalRepo());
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

        account.email = emailInput;
        account.name = nameInput;
        account.repoUrl = binding.editRepoUrl.getText().toString().trim();
        accountStore.save(account);

        String effectiveToken = tokenInput;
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
        worker.execute(() -> {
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
                runOnUiThread(() -> {
                    populateAccountUi();
                    updateRepoSpinner(repos);
                    updateGitAvailability();
                    appendLog(getString(R.string.github_connected_repos_count,
                            user.login, repos.size()));
                    toast(getString(R.string.github_profile_connected));
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    appendLog("⚠ " + error.getMessage());
                    toast(error.getMessage());
                });
            }
        });
    }

    private void openTokenCreationPage() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_TOKEN_CREATE_URL)));
        } catch (Exception error) {
            toast(error.getMessage());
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
        worker.execute(() -> {
            try {
                List<GitHubApiClient.RepoInfo> repos = GitHubApiClient.listRepositories(token);
                runOnUiThread(() -> {
                    updateRepoSpinner(repos);
                    appendLog(getString(R.string.github_repos_loaded, repos.size()));
                });
            } catch (Exception error) {
                runOnUiThread(() -> appendLog("⚠ " + error.getMessage()));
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

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad / 2, pad, 0);

        EditText nameInput = new EditText(this);
        nameInput.setHint(R.string.github_new_repo_name_hint);
        nameInput.setSingleLine(true);
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        String activeName = RemoteAgentRuntime.get().activeAppProjectName();
        if (!activeName.isEmpty()) {
            nameInput.setText(activeName);
        }
        container.addView(dialogLabel(R.string.github_label_repo));
        container.addView(nameInput);

        EditText descInput = new EditText(this);
        descInput.setHint(R.string.github_new_repo_desc_hint);
        descInput.setSingleLine(true);
        descInput.setInputType(InputType.TYPE_CLASS_TEXT);
        container.addView(dialogLabel(R.string.github_label_description));
        container.addView(descInput);

        CheckBox privateBox = new CheckBox(this);
        privateBox.setText(R.string.github_new_repo_private);
        privateBox.setChecked(true);
        container.addView(privateBox);

        CheckBox readmeBox = new CheckBox(this);
        readmeBox.setText(R.string.github_new_repo_readme);
        readmeBox.setChecked(true);
        container.addView(readmeBox);

        String[] licenseKeys = {"mit", "apache-2.0", "gpl-3.0", null};
        Spinner licenseSpinner = new Spinner(this);
        ArrayAdapter<String> licenseAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{
                        getString(R.string.github_license_mit),
                        getString(R.string.github_license_apache),
                        getString(R.string.github_license_gpl),
                        getString(R.string.github_license_none)
                });
        licenseAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        licenseSpinner.setAdapter(licenseAdapter);
        container.addView(dialogLabel(R.string.github_label_license));
        container.addView(licenseSpinner);

        String[] gitignoreKeys = {"C", "Android", "Java", null};
        Spinner gitignoreSpinner = new Spinner(this);
        ArrayAdapter<String> gitignoreAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item,
                new String[]{
                        getString(R.string.github_gitignore_c),
                        getString(R.string.github_gitignore_android),
                        getString(R.string.github_gitignore_java),
                        getString(R.string.github_gitignore_none)
                });
        gitignoreAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        gitignoreSpinner.setAdapter(gitignoreAdapter);
        container.addView(dialogLabel(R.string.github_label_gitignore));
        container.addView(gitignoreSpinner);

        readmeBox.setOnCheckedChangeListener((button, checked) -> {
            licenseSpinner.setEnabled(checked);
            gitignoreSpinner.setEnabled(checked);
        });

        ScrollView scroll = new ScrollView(this);
        scroll.addView(container);

        new AlertDialog.Builder(this)
                .setTitle(R.string.github_new_repo)
                .setView(scroll)
                .setPositiveButton(R.string.github_create_action, (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    String desc = descInput.getText().toString().trim();
                    boolean isPrivate = privateBox.isChecked();
                    boolean autoInit = readmeBox.isChecked();
                    String license = autoInit
                            ? licenseKeys[licenseSpinner.getSelectedItemPosition()] : null;
                    String gitignore = autoInit
                            ? gitignoreKeys[gitignoreSpinner.getSelectedItemPosition()] : null;
                    worker.execute(() -> {
                        try {
                            GitHubApiClient.RepoInfo created = GitHubApiClient.createRepository(
                                    token, name, desc, isPrivate, autoInit, gitignore, license);
                            List<GitHubApiClient.RepoInfo> repos =
                                    GitHubApiClient.listRepositories(token);
                            runOnUiThread(() -> {
                                updateRepoSpinner(repos);
                                binding.editRepoUrl.setText(created.cloneUrl);
                                account.repoUrl = created.cloneUrl;
                                accountStore.save(account);
                                appendLog(getString(autoInit
                                        ? R.string.github_repo_created_templates
                                        : R.string.github_repo_created, created.fullName));
                            });
                        } catch (Exception error) {
                            runOnUiThread(() -> {
                                appendLog("⚠ " + error.getMessage());
                                toast(error.getMessage());
                            });
                        }
                    });
                })
                .setNegativeButton(R.string.remote_cancel, null)
                .show();
    }

    private TextView dialogLabel(int textRes) {
        TextView label = new TextView(this);
        label.setText(textRes);
        label.setTextSize(12);
        label.setTextColor(0xFF90A4AE);
        label.setPadding(0, (int) (8 * getResources().getDisplayMetrics().density), 0, 0);
        return label;
    }

    // ------------------------------------------------------------------
    // Proyecto local y Git
    // ------------------------------------------------------------------

    private File activeGitDirectory() {
        String projectName = RemoteAgentRuntime.get().activeAppProjectName();
        String safeName = RemotePaths.sanitize(projectName.isEmpty() ? "default_project" : projectName);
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
        worker.execute(() -> {
            try {
                GitStatus status = gitEngine.status(dir);
                runOnUiThread(() -> binding.textGitStatus.setText(status.summary()));
            } catch (Exception error) {
                runOnUiThread(() -> appendLog("⚠ " + error.getMessage()));
            }
        });
    }

    private void initLocalRepo() {
        if (!requireGitSession()) {
            return;
        }
        File dir = activeGitDirectory();
        String url = binding.editRepoUrl.getText().toString().trim();
        worker.execute(() -> {
            try {
                int exported = RemoteAgentRuntime.get().exportAppProjectToDirectory(dir);
                gitEngine.init(dir);
                if (!url.isEmpty()) {
                    gitEngine.setRemoteUrl(dir, "origin", url);
                }
                GitStatus status = gitEngine.status(dir);
                runOnUiThread(() -> {
                    binding.textGitStatus.setText(status.summary());
                    appendLog(getString(R.string.github_repo_initialized, exported));
                });
            } catch (Exception error) {
                runOnUiThread(() -> appendLog("⚠ " + error.getMessage()));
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
        new AlertDialog.Builder(this)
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
        worker.execute(() -> {
            try {
                deleteRecursively(dir);
                if (!dir.exists() && !dir.mkdirs()) {
                    throw new GitEngine.GitException("No se pudo preparar la carpeta local", null);
                }
                GitEngine.Result result = gitEngine.cloneRepository(url, dir, token);
                int imported = RemoteAgentRuntime.get().importDirectoryToAppProject(dir);
                GitStatus status = gitEngine.status(dir);
                runOnUiThread(() -> {
                    binding.textGitStatus.setText(status.summary());
                    appendLog(result.message + " (" + imported + " archivos en editor)");
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    appendLog("⚠ " + error.getMessage());
                    toast(error.getMessage());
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
        account.name = authorName;
        account.email = authorEmail;
        accountStore.save(account);

        File dir = activeGitDirectory();
        worker.execute(() -> {
            try {
                if (!gitEngine.isRepository(dir)) {
                    gitEngine.init(dir);
                }
                RemoteAgentRuntime.get().exportAppProjectToDirectory(dir);
                String url = binding.editRepoUrl.getText().toString().trim();
                if (!url.isEmpty()) {
                    gitEngine.setRemoteUrl(dir, "origin", url);
                }
                GitEngine.Result staged = gitEngine.stageAll(dir);
                if (!staged.success) {
                    runOnUiThread(() -> appendLog(staged.message));
                    return;
                }
                GitEngine.Result commit = gitEngine.commit(dir, message, authorName, authorEmail);
                GitStatus status = gitEngine.status(dir);
                runOnUiThread(() -> {
                    binding.editCommitMessage.setText("");
                    binding.textGitStatus.setText(status.summary());
                    appendLog(commit.message);
                });
            } catch (Exception error) {
                runOnUiThread(() -> appendLog("⚠ " + error.getMessage()));
            }
        });
    }

    private void pushLocalRepo() {
        if (!requireGitSession()) {
            return;
        }
        File dir = activeGitDirectory();
        String url = binding.editRepoUrl.getText().toString().trim();
        worker.execute(() -> {
            try {
                if (!gitEngine.isRepository(dir)) {
                    throw new GitEngine.GitException(getString(R.string.github_init_first), null);
                }
                if (!url.isEmpty()) {
                    gitEngine.setRemoteUrl(dir, "origin", url);
                }
                GitEngine.Result result = gitEngine.push(dir);
                GitStatus status = gitEngine.status(dir);
                runOnUiThread(() -> {
                    binding.textGitStatus.setText(status.summary());
                    appendLog(result.message);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    appendLog("⚠ " + error.getMessage());
                    toast(error.getMessage());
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
        worker.execute(() -> {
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
                runOnUiThread(() -> {
                    binding.textGitStatus.setText(status.summary());
                    appendLog(result.message + " (" + imported + " archivos sincronizados)");
                    if (result.conflicts != null && !result.conflicts.isEmpty()) {
                        appendLog("⚠ Conflictos: " + TextUtils.join(", ", result.conflicts));
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    appendLog("⚠ " + error.getMessage());
                    toast(error.getMessage());
                });
            }
        });
    }

    private void showBranchDialog() {
        if (!requireGitSession()) {
            return;
        }
        File dir = activeGitDirectory();
        worker.execute(() -> {
            try {
                if (!gitEngine.isRepository(dir)) {
                    runOnUiThread(() -> toast(getString(R.string.github_init_first)));
                    return;
                }
                List<String> branches = gitEngine.branches(dir);
                String current = gitEngine.currentBranch(dir);
                runOnUiThread(() -> {
                    LinearLayout layout = new LinearLayout(this);
                    layout.setOrientation(LinearLayout.VERTICAL);
                    int pad = (int) (16 * getResources().getDisplayMetrics().density);
                    layout.setPadding(pad, pad / 2, pad, 0);

                    EditText branchInput = new EditText(this);
                    branchInput.setHint(R.string.github_branch_name_hint);
                    layout.addView(branchInput);

                    CheckBox createNew = new CheckBox(this);
                    createNew.setText(R.string.github_branch_create);
                    layout.addView(createNew);

                    String[] items = branches.toArray(new String[0]);
                    new AlertDialog.Builder(this)
                            .setTitle(getString(R.string.github_branches_title, current))
                            .setItems(items, (d, which) -> checkoutBranch(dir, items[which], false))
                            .setView(layout)
                            .setPositiveButton(R.string.github_branch_apply, (d, w) -> {
                                String target = branchInput.getText().toString().trim();
                                if (!target.isEmpty()) {
                                    checkoutBranch(dir, target, createNew.isChecked());
                                }
                            })
                            .setNegativeButton(R.string.remote_cancel, null)
                            .show();
                });
            } catch (Exception error) {
                runOnUiThread(() -> appendLog("⚠ " + error.getMessage()));
            }
        });
    }

    private void checkoutBranch(File dir, String branch, boolean create) {
        worker.execute(() -> {
            try {
                GitEngine.Result result = gitEngine.checkout(dir, branch, create);
                int imported = RemoteAgentRuntime.get().importDirectoryToAppProject(dir);
                GitStatus status = gitEngine.status(dir);
                runOnUiThread(() -> {
                    binding.textGitStatus.setText(status.summary());
                    appendLog(result.message + " (" + imported + " archivos)");
                });
            } catch (Exception error) {
                runOnUiThread(() -> appendLog("⚠ " + error.getMessage()));
            }
        });
    }

    private String readEffectiveToken() {
        // Con la sesión conectada el campo muestra asteriscos: el token real
        // se lee siempre del almacén cifrado. Sin sesión se usa lo que el
        // usuario escriba o, si deja el campo vacío, el token guardado.
        String typed = binding.editGithubToken.getText().toString().trim();
        if (!accountStore.isSignedIn() && !typed.isEmpty()) {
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
        binding.btnGitInit.setEnabled(enabled);
        binding.btnGitClone.setEnabled(enabled);
        binding.btnGitCommit.setEnabled(enabled);
        binding.btnGitPush.setEnabled(enabled);
        binding.btnGitPull.setEnabled(enabled);
        binding.btnGitBranch.setEnabled(enabled);
    }

    private void appendLog(String line) {
        if (line == null || line.isEmpty()) {
            return;
        }
        binding.textGitLog.append("· " + line + "\n");
    }

    private void toast(String message) {
        if (message != null && !message.isEmpty()) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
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
