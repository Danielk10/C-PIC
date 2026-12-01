package com.diamon.ptc.remote;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistencia de la sesión del cliente GitHub independiente.
 *
 * <p>Los metadatos no sensibles (usuario, correo, nombre de autor y URL del
 * repositorio activo) se guardan en {@link SharedPreferences}. El token personal
 * de GitHub se almacena cifrado en {@link SecureStore} con Android Keystore.
 */
public final class GitHubAccountStore {

    public static final String SECRET_KEY_TOKEN = "github-standalone-token";

    private static final String PREFS_NAME = "cpic_github_account";
    private static final String KEY_LOGIN = "login";
    private static final String KEY_NAME = "name";
    private static final String KEY_EMAIL = "email";
    private static final String KEY_REPO_URL = "repo_url";

    public static final class Account {
        public String login = "";
        public String name = "";
        public String email = "";
        public String repoUrl = "";

        public boolean isSignedIn() {
            return !login.trim().isEmpty() || !email.trim().isEmpty();
        }
    }

    private final SharedPreferences preferences;
    private final SecureStore secureStore;

    public GitHubAccountStore(Context context) {
        Context app = context.getApplicationContext();
        this.preferences = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.secureStore = new SecureStore(app);
    }

    public Account load() {
        Account account = new Account();
        account.login = preferences.getString(KEY_LOGIN, "");
        account.name = preferences.getString(KEY_NAME, "");
        account.email = preferences.getString(KEY_EMAIL, "");
        account.repoUrl = preferences.getString(KEY_REPO_URL, "");
        return account;
    }

    public void save(Account account) {
        if (account == null) {
            return;
        }
        preferences.edit()
                .putString(KEY_LOGIN, safe(account.login))
                .putString(KEY_NAME, safe(account.name))
                .putString(KEY_EMAIL, safe(account.email))
                .putString(KEY_REPO_URL, safe(account.repoUrl))
                .apply();
    }

    public void saveToken(String token) throws SecureStore.SecureStoreException {
        if (token == null || token.trim().isEmpty()) {
            secureStore.remove(SECRET_KEY_TOKEN);
            return;
        }
        secureStore.put(SECRET_KEY_TOKEN, token.trim());
    }

    public String loadToken() throws SecureStore.SecureStoreException {
        return secureStore.get(SECRET_KEY_TOKEN);
    }

    public boolean hasToken() {
        return secureStore.contains(SECRET_KEY_TOKEN);
    }

    public void signOut() {
        preferences.edit().clear().apply();
        secureStore.remove(SECRET_KEY_TOKEN);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
