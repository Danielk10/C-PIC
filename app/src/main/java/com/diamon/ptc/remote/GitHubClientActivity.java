package com.diamon.ptc.remote;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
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
 * Cliente GitHub independiente (sin depender de una sesión SSH).
 *
 * <p>Permite iniciar sesión mediante Token personal (PAT) o correo + token,
 * consultar y crear repositorios con {@link GitHubApiClient}, y ejecutar
 * operaciones Git reales ({@code init}, {@code clone}, {@code status},
 * {@code commit}, {@code push}, {@code pull}, {@code checkout}) mediante
 * {@link JGitEngine} sobre el proyecto local de C-PIC.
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
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        binding.toolbar.setNavigationOnClickListener(view -> finish());

        accountStore = new GitHubAccountStore(this);
        secureStore = new SecureStore(this);
        gitEngine = new JGitEngine(this, null, secureStore, new HostKeyStore(this));

        account = accountStore.load();
        populateAccountUi();
        setupRepoSpinner();
        setupListeners();
        updateLocalProjectLabel();

        if (!JGitEngine.isSupported()) {
            binding.textGitStatus.setText(R.string.github_jgit_unsupported);
            setGitButtonsEnabled(false);
        } else {
            refreshGitStatus();
        }
        if (accountStore.hasToken()) {
            refreshRepositories(false);
        }
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void populateAccountUi() {
        binding.editGithubEmail.setText(account.email);
        binding.editGithubName.setText(account.name);
        binding.editRepoUrl.setText(account.repoUrl);
        binding.editGithubToken.setText("");

        if (account.isSignedIn() && accountStore.hasToken()) {
            String userLabel = !account.login.isEmpty() ? "@" + account.login : account.name;
            String emailLabel = account.email.isEmpty() ? "" : " (" + account.email + ")";
            binding.textAccountStatus.setText(
                    getString(R.string.github_signed_in_as, userLabel + emailLabel));
        } else if (!account.email.isEmpty()) {
            binding.textAccountStatus.setText(
                    getString(R.string.github_email_saved_need_token, account.email));
        } else {
            binding.textAccountStatus.setText(R.string.github_not_signed_in);
        }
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
            labels.add(item.fullName + (item.isPrivate ? " (private)" : ""));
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
    }

    private void signIn() {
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
        accountStore.signOut();
        account = new GitHubAccountStore.Account();
        populateAccountUi();
        updateRepoSpinner(new ArrayList<>());
        appendLog(getString(R.string.github_signed_out));
    }

    private void refreshRepositories(boolean notifyIfMissing) {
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
        String token = readEffectiveToken();
        if (token == null || token.isEmpty()) {
            toast(getString(R.string.github_token_required_for_email));
            return;
        }

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);

        EditText nameInput = new EditText(this);
        nameInput.setHint(R.string.github_new_repo_name_hint);
        String activeName = RemoteAgentRuntime.get().activeAppProjectName();
        if (!activeName.isEmpty()) {
            nameInput.setText(activeName);
        }
        container.addView(nameInput);

        EditText descInput = new EditText(this);
        descInput.setHint(R.string.github_new_repo_desc_hint);
        container.addView(descInput);

        CheckBox privateBox = new CheckBox(this);
        privateBox.setText(R.string.github_new_repo_private);
        privateBox.setChecked(true);
        container.addView(privateBox);

        new AlertDialog.Builder(this)
                .setTitle(R.string.github_new_repo)
                .setView(container)
                .setPositiveButton(R.string.github_create_action, (dialog, which) -> {
                    String name = nameInput.getText().toString().trim();
                    String desc = descInput.getText().toString().trim();
                    boolean isPrivate = privateBox.isChecked();
                    worker.execute(() -> {
                        try {
                            GitHubApiClient.RepoInfo created =
                                    GitHubApiClient.createRepository(token, name, desc, isPrivate);
                            List<GitHubApiClient.RepoInfo> repos =
                                    GitHubApiClient.listRepositories(token);
                            runOnUiThread(() -> {
                                updateRepoSpinner(repos);
                                binding.editRepoUrl.setText(created.cloneUrl);
                                account.repoUrl = created.cloneUrl;
                                accountStore.save(account);
                                appendLog(getString(R.string.github_repo_created, created.fullName));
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

    // ------------------------------------------------------------------
    // Git local independiente (sin SSH)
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
        if (!JGitEngine.isSupported()) {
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
        if (!JGitEngine.isSupported()) {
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
        if (!JGitEngine.isSupported()) {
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
        if (!JGitEngine.isSupported()) {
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
        if (!JGitEngine.isSupported()) {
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
        if (!JGitEngine.isSupported()) {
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
        String typed = binding.editGithubToken.getText().toString().trim();
        if (!typed.isEmpty()) {
            return typed;
        }
        try {
            return accountStore.loadToken();
        } catch (SecureStore.SecureStoreException error) {
            appendLog(getString(R.string.remote_error_secret_store_read));
            toast(getString(R.string.remote_error_secret_store_read));
            return "";
        }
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
