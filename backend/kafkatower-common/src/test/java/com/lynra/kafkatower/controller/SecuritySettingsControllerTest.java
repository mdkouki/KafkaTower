package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.config.ApplicationRestarter;
import com.lynra.kafkatower.model.SecuritySettings;
import com.lynra.kafkatower.security.SecurityProperties;
import com.lynra.kafkatower.security.SecuritySettingsVerifier;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SecuritySettingsControllerTest {

    private final AdminSettingsStore store = mock(AdminSettingsStore.class);
    private final ApplicationRestarter restarter = mock(ApplicationRestarter.class);
    private final SecuritySettingsVerifier verifier = mock(SecuritySettingsVerifier.class);
    private final SecurityProperties effective = new SecurityProperties();
    private final SecuritySettingsController controller =
            new SecuritySettingsController(store, restarter, effective, verifier);

    private static SecuritySettingsController.SecurityRequest request(String mode,
            List<SecuritySettingsController.ApiClientRequest> clients) {
        return new SecuritySettingsController.SecurityRequest(mode, List.of("ADMIN"), clients, null, null);
    }

    @Test
    void withoutSavedSettingsTheEffectiveYmlValuesAreShownWithoutSecrets() {
        var client = new SecurityProperties.ApiClient();
        client.setName("kafka-ui");
        client.setToken("yml-token");
        effective.setApiClients(List.of(client));
        effective.getLdap().setPassword("ldap-secret");
        when(store.read(SecuritySettings.SECTION, SecuritySettings.class)).thenReturn(Optional.empty());

        var view = controller.get();

        assertThat(view.mode()).isEqualTo("jaas");
        assertThat(view.apiClients()).containsExactly(new SecuritySettingsController.ApiClientView("kafka-ui", true));
        assertThat(view.ldap().passwordSet()).isTrue();
        assertThat(view.toString()).doesNotContain("yml-token", "ldap-secret");
    }

    @Test
    void settingsThatFailVerificationAreNotSavedNorApplied() {
        when(store.read(SecuritySettings.SECTION, SecuritySettings.class)).thenReturn(Optional.empty());
        doThrow(new IllegalArgumentException("Cannot bind")).when(verifier).verify(any());

        assertThatThrownBy(() -> controller.save(request("ldap", List.of())))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Cannot bind");

        verify(store, never()).write(any(), any());
        verify(restarter, never()).restart();
    }

    @Test
    void verifiedSettingsAreSavedAndRestartTheContext() {
        when(store.read(SecuritySettings.SECTION, SecuritySettings.class)).thenReturn(Optional.empty());

        var response = controller.save(request("jaas", List.of()));

        verify(store).write(eq(SecuritySettings.SECTION), any(SecuritySettings.class));
        verify(restarter).restart();
        assertThat(response.getBody().restarting()).isTrue();
    }

    @Test
    void anApiClientSubmittedWithoutATokenKeepsItsStoredToken() {
        var stored = new SecuritySettings("jaas", List.of("ADMIN"),
                List.of(new SecuritySettings.ApiClient("ci", "stored-token-12345")), null, null);
        when(store.read(SecuritySettings.SECTION, SecuritySettings.class)).thenReturn(Optional.of(stored));

        controller.save(request("jaas", List.of(new SecuritySettingsController.ApiClientRequest("ci", ""),
                new SecuritySettingsController.ApiClientRequest("new", "new-token-1234567"))));

        ArgumentCaptor<Object> saved = ArgumentCaptor.forClass(Object.class);
        verify(store).write(eq(SecuritySettings.SECTION), saved.capture());
        assertThat(((SecuritySettings) saved.getValue()).apiClients()).containsExactly(
                new SecuritySettings.ApiClient("ci", "stored-token-12345"),
                new SecuritySettings.ApiClient("new", "new-token-1234567"));
    }

    @Test
    void blankLdapAndOidcSecretsKeepTheStoredOnesUnlessCleared() {
        var stored = new SecuritySettings("jaas", List.of("ADMIN"), List.of(),
                new SecuritySettings.Ldap("ldap://h", "dc=x", "cn=a", "ldap-pw", null, null, null, null, null,
                        false, null, Map.of()),
                new SecuritySettings.Oidc("https://idp", "cid", "oidc-secret", "groups", "a", "u"));
        when(store.read(SecuritySettings.SECTION, SecuritySettings.class)).thenReturn(Optional.of(stored));
        var ldap = new SecuritySettingsController.LdapRequest("ldap://h", "dc=x", "cn=a", "", true, null, null,
                null, null, null, false, null, Map.of());
        var oidc = new SecuritySettingsController.OidcRequest("https://idp", "cid", "", false, "groups", "a", "u");

        controller.save(new SecuritySettingsController.SecurityRequest("jaas", List.of("ADMIN"), List.of(), ldap, oidc));

        ArgumentCaptor<Object> saved = ArgumentCaptor.forClass(Object.class);
        verify(store).write(eq(SecuritySettings.SECTION), saved.capture());
        SecuritySettings written = (SecuritySettings) saved.getValue();
        assertThat(written.ldap().password()).isEmpty();
        assertThat(written.oidc().clientSecret()).isEqualTo("oidc-secret");
    }
}
