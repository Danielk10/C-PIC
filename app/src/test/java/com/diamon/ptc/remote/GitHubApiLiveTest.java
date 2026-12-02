package com.diamon.ptc.remote;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import org.junit.Assume;
import org.junit.Test;

import java.util.List;

/**
 * Prueba de integración real contra la API de GitHub.
 *
 * <p>Se ejecuta solo cuando la variable de entorno {@code GITHUB_TOKEN} está
 * presente. Sirve para validar localmente el token del dueño sin imprimirlo ni
 * escribirlo en disco:</p>
 *
 * <pre>
 * GITHUB_TOKEN="$(gh auth token)" ./gradlew testDebugUnitTest --tests '*GitHubApiLiveTest'
 * </pre>
 */
public class GitHubApiLiveTest {

    @Test
    public void fetchUserAndRepositoriesWithRealToken() throws Exception {
        String token = System.getenv("GITHUB_TOKEN");
        Assume.assumeTrue("GITHUB_TOKEN no configurado; prueba de red omitida",
                token != null && !token.trim().isEmpty());

        GitHubApiClient.UserProfile user = GitHubApiClient.fetchUser(token.trim());
        assertNotNull(user);
        assertFalse("GitHub debe devolver un login", user.login.isEmpty());

        List<GitHubApiClient.RepoInfo> repos =
                GitHubApiClient.listRepositories(token.trim());
        assertNotNull(repos);
    }
}
