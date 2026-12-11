package com.lynra.kafkatower.security;

import com.lynra.kafkatower.model.SecuritySettings;
import org.springframework.ldap.core.support.LdapContextSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.naming.directory.DirContext;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks security settings before they are saved, so a wrong value cannot lock everyone out:
 * shape rules, plus a real LDAP bind or OIDC endpoint call for the mode that would be activated.
 * Failures throw {@link IllegalArgumentException} with a message fit to show the admin.
 */
@Component
public class SecuritySettingsVerifier {

    static final int MIN_API_TOKEN_LENGTH = 16;
    private static final Set<String> MODES = Set.of(SecuritySettings.MODE_JAAS, SecuritySettings.MODE_LDAP,
            SecuritySettings.MODE_OIDC);
    private static final Set<String> ROLES = Set.of("ADMIN", "USER");
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(5);
    private static final String OIDC_JWKS_PATH = "/.well-known/jwks.json";

    public void verify(SecuritySettings settings) {
        if (!MODES.contains(settings.mode())) {
            throw new IllegalArgumentException("The mode must be one of " + MODES + ".");
        }
        verifyRoles(settings.topicContentRoles());
        verifyApiClients(settings.apiClients());
        if (SecuritySettings.MODE_LDAP.equals(settings.mode())) {
            verifyLdap(settings.ldap());
        } else if (SecuritySettings.MODE_OIDC.equals(settings.mode())) {
            verifyOidc(settings.oidc());
        }
    }

    private void verifyRoles(List<String> roles) {
        if (roles.isEmpty() || !ROLES.containsAll(roles)) {
            throw new IllegalArgumentException("Topic content roles must be a non-empty subset of " + ROLES + ".");
        }
    }

    private void verifyApiClients(List<SecuritySettings.ApiClient> clients) {
        Set<String> names = new HashSet<>();
        for (SecuritySettings.ApiClient client : clients) {
            if (!StringUtils.hasText(client.name()) || !names.add(client.name())) {
                throw new IllegalArgumentException("API client names must be present and unique.");
            }
            if (client.token() == null || client.token().length() < MIN_API_TOKEN_LENGTH) {
                throw new IllegalArgumentException("The token of API client '" + client.name()
                        + "' must be at least " + MIN_API_TOKEN_LENGTH + " characters.");
            }
        }
    }

    private void verifyLdap(SecuritySettings.Ldap ldap) {
        require(ldap.url(), "LDAP URL");
        require(ldap.base(), "LDAP base");
        require(ldap.userSearchBase(), "LDAP user search base");
        require(ldap.userSearchFilter(), "LDAP user search filter");
        String error = probeLdap(ldap);
        if (error != null) {
            throw new IllegalArgumentException("Cannot bind to the LDAP server at " + ldap.url() + ": " + error);
        }
    }

    private void verifyOidc(SecuritySettings.Oidc oidc) {
        require(oidc.issuerUri(), "OIDC issuer URI");
        require(oidc.clientId(), "OIDC client id");
        require(oidc.clientSecret(), "OIDC client secret");
        require(oidc.adminClaim(), "OIDC admin claim");
        String error = probeOidc(oidc.issuerUri());
        if (error != null) {
            throw new IllegalArgumentException("Cannot reach the OIDC provider at " + oidc.issuerUri() + ": " + error);
        }
    }

    private static void require(String value, String label) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException(label + " is required.");
        }
    }

    /** Null when the bind works. Overridable in tests. */
    protected String probeLdap(SecuritySettings.Ldap ldap) {
        try {
            LdapContextSource source = new LdapContextSource();
            source.setUrl(ldap.url());
            source.setBase(ldap.base());
            source.setUserDn(ldap.userDn());
            source.setPassword(ldap.password());
            source.setPooled(false);
            if (ldap.sslNoVerify()) {
                source.setBaseEnvironmentProperties(
                        Map.of("java.naming.ldap.factory.socket", TrustAllSslSocketFactory.class.getName()));
            }
            source.afterPropertiesSet();
            DirContext context = source.getReadOnlyContext();
            context.close();
            return null;
        } catch (Exception e) {
            return e.getMessage();
        }
    }

    /** Null when the provider's key endpoint answers 200. Overridable in tests. */
    protected String probeOidc(String issuerUri) {
        try {
            HttpResponse<Void> response = HttpClient.newBuilder().connectTimeout(PROBE_TIMEOUT).build().send(
                    HttpRequest.newBuilder(URI.create(issuerUri + OIDC_JWKS_PATH)).timeout(PROBE_TIMEOUT).GET().build(),
                    HttpResponse.BodyHandlers.discarding());
            return response.statusCode() == 200 ? null : "HTTP " + response.statusCode() + " from " + OIDC_JWKS_PATH;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "interrupted";
        } catch (Exception e) {
            return e.getMessage();
        }
    }
}
