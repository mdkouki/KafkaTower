package com.lynra.kafkatower.security;

import com.lynra.kafkatower.model.SecuritySettings;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecuritySettingsVerifierTest {

    private String ldapProbe;
    private String oidcProbe;

    private final SecuritySettingsVerifier verifier = new SecuritySettingsVerifier() {
        @Override
        protected String probeLdap(SecuritySettings.Ldap ldap) {
            return ldapProbe;
        }

        @Override
        protected String probeOidc(String issuerUri) {
            return oidcProbe;
        }
    };

    private static final SecuritySettings.Ldap LDAP = new SecuritySettings.Ldap("ldap://h", "dc=x", "cn=a", "pw",
            "ou=people", "(uid={0})", null, null, "cudgroup", false, "USER", null);
    private static final SecuritySettings.Oidc OIDC = new SecuritySettings.Oidc("https://idp", "cid", "sec",
            "groups", "admins", "users");

    private static SecuritySettings settings(String mode, List<SecuritySettings.ApiClient> clients,
                                             SecuritySettings.Ldap ldap, SecuritySettings.Oidc oidc) {
        return new SecuritySettings(mode, List.of("ADMIN"), clients, ldap, oidc);
    }

    @Test
    void jaasNeedsNoProbe() {
        assertThatCode(() -> verifier.verify(settings("jaas", List.of(), null, null))).doesNotThrowAnyException();
    }

    @Test
    void anUnknownModeIsRejected() {
        assertThatThrownBy(() -> verifier.verify(settings("saml", List.of(), null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mode");
    }

    @Test
    void topicContentRolesMustBeKnownAndNotEmpty() {
        assertThatThrownBy(() -> verifier.verify(new SecuritySettings("jaas", List.of(), List.of(), null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> verifier.verify(new SecuritySettings("jaas", List.of("ROOT"), List.of(), null, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void apiClientsNeedUniqueNamesAndLongTokens() {
        var ok = new SecuritySettings.ApiClient("ci", "0123456789abcdef");

        assertThatCode(() -> verifier.verify(settings("jaas", List.of(ok), null, null))).doesNotThrowAnyException();
        assertThatThrownBy(() -> verifier.verify(settings("jaas", List.of(ok, ok), null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("unique");
        assertThatThrownBy(() -> verifier.verify(settings("jaas",
                List.of(new SecuritySettings.ApiClient("ci", "short")), null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("16");
        assertThatThrownBy(() -> verifier.verify(settings("jaas",
                List.of(new SecuritySettings.ApiClient(" ", "0123456789abcdef")), null, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ldapModeBindsBeforeItIsAccepted() {
        ldapProbe = null;
        assertThatCode(() -> verifier.verify(settings("ldap", List.of(), LDAP, null))).doesNotThrowAnyException();

        ldapProbe = "Invalid credentials";
        assertThatThrownBy(() -> verifier.verify(settings("ldap", List.of(), LDAP, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Invalid credentials");
    }

    @Test
    void ldapModeRequiresItsParameters() {
        ldapProbe = null;
        var noUrl = new SecuritySettings.Ldap("", "dc=x", null, null, "ou=p", "(uid={0})", null, null, null,
                false, null, null);

        assertThatThrownBy(() -> verifier.verify(settings("ldap", List.of(), noUrl, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("LDAP URL");
    }

    @Test
    void oidcModeChecksTheProviderBeforeItIsAccepted() {
        oidcProbe = null;
        assertThatCode(() -> verifier.verify(settings("oidc", List.of(), null, OIDC))).doesNotThrowAnyException();

        oidcProbe = "HTTP 404";
        assertThatThrownBy(() -> verifier.verify(settings("oidc", List.of(), null, OIDC)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("HTTP 404");
    }

    @Test
    void ldapAndOidcAreNotProbedWhileTheirModeIsInactive() {
        ldapProbe = "would fail";
        oidcProbe = "would fail";

        assertThatCode(() -> verifier.verify(settings("jaas", List.of(), LDAP, OIDC))).doesNotThrowAnyException();
    }
}
