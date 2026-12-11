package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.config.ApplicationRestarter;
import com.lynra.kafkatower.model.SecuritySettings;
import com.lynra.kafkatower.security.SecurityProperties;
import com.lynra.kafkatower.security.SecuritySettingsVerifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static com.lynra.kafkatower.controller.SettingsSecrets.isSet;
import static com.lynra.kafkatower.controller.SettingsSecrets.keepOrReplace;
import static com.lynra.kafkatower.controller.SettingsSecrets.nz;

@RestController
@RequestMapping("/api/admin/settings/security")
public class SecuritySettingsController {

    private final AdminSettingsStore store;
    private final ApplicationRestarter restarter;
    private final SecurityProperties effective;
    private final SecuritySettingsVerifier verifier;

    public SecuritySettingsController(AdminSettingsStore store, ApplicationRestarter restarter,
                                      SecurityProperties effective, SecuritySettingsVerifier verifier) {
        this.store = store;
        this.restarter = restarter;
        this.effective = effective;
        this.verifier = verifier;
    }

    /** What is in effect: the saved settings, else the yml/env values the application started with. */
    private SecuritySettings current() {
        return store.read(SecuritySettings.SECTION, SecuritySettings.class).orElseGet(this::fromEffectiveProperties);
    }

    private SecuritySettings fromEffectiveProperties() {
        SecurityProperties.LdapConfig l = effective.getLdap();
        SecurityProperties.OidcConfig o = effective.getOidc();
        return new SecuritySettings(effective.getMode(), effective.getTopicContentRoles(),
                effective.getApiClients().stream()
                        .map(c -> new SecuritySettings.ApiClient(c.getName(), c.getToken())).toList(),
                new SecuritySettings.Ldap(l.getUrl(), l.getBase(), l.getUserDn(), l.getPassword(),
                        l.getUserSearchBase(), l.getUserSearchFilter(), l.getGroupSearchBase(),
                        l.getGroupSearchFilter(), l.getUserRoleAttribute(), l.isSslNoVerify(),
                        l.getDefaultRole(), l.getRoleMappings()),
                new SecuritySettings.Oidc(o.getIssuerUri(), o.getClientId(), o.getClientSecret(),
                        o.getAdminClaim(), o.getAdminGroupValue(), o.getUserGroupValue()));
    }

    @GetMapping
    public SecurityResponse get() {
        SecuritySettings s = current();
        SecuritySettings.Ldap l = s.ldap();
        SecuritySettings.Oidc o = s.oidc();
        return new SecurityResponse(s.mode(), s.topicContentRoles(),
                s.apiClients().stream().map(c -> new ApiClientView(c.name(), isSet(c.token()))).toList(),
                new LdapView(nz(l.url()), nz(l.base()), nz(l.userDn()), isSet(l.password()),
                        nz(l.userSearchBase()), nz(l.userSearchFilter()), nz(l.groupSearchBase()),
                        nz(l.groupSearchFilter()), nz(l.userRoleAttribute()), l.sslNoVerify(),
                        nz(l.defaultRole()), l.roleMappings()),
                new OidcView(nz(o.issuerUri()), nz(o.clientId()), isSet(o.clientSecret()),
                        nz(o.adminClaim()), nz(o.adminGroupValue()), nz(o.userGroupValue())));
    }

    @PutMapping
    public ResponseEntity<SettingsSaveResponse> save(@RequestBody SecurityRequest request) {
        SecuritySettings before = current();
        SecuritySettings after = merge(request, before);
        try {
            verifier.verify(after);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
        }
        if (after.equals(before) && store.read(SecuritySettings.SECTION, SecuritySettings.class).isPresent()) {
            return ResponseEntity.ok(new SettingsSaveResponse("saved", "Verified. No change.", false));
        }
        store.write(SecuritySettings.SECTION, after);
        restarter.restart();
        return ResponseEntity.ok(new SettingsSaveResponse("saved",
                "Verified and saved. The application restarts and you will have to sign in again.", true));
    }

    private static SecuritySettings merge(SecurityRequest r, SecuritySettings before) {
        LdapRequest l = r.ldap() == null ? LdapRequest.EMPTY : r.ldap();
        OidcRequest o = r.oidc() == null ? OidcRequest.EMPTY : r.oidc();
        return new SecuritySettings(nz(r.mode()).trim(), r.topicContentRoles(), mergeClients(r.apiClients(), before),
                new SecuritySettings.Ldap(trim(l.url()), trim(l.base()), trim(l.userDn()),
                        keepOrReplace(l.password(), Boolean.TRUE.equals(l.clearPassword()), before.ldap().password()),
                        trim(l.userSearchBase()), trim(l.userSearchFilter()), trim(l.groupSearchBase()),
                        trim(l.groupSearchFilter()), trim(l.userRoleAttribute()), l.sslNoVerify(),
                        trim(l.defaultRole()), l.roleMappings()),
                new SecuritySettings.Oidc(trim(o.issuerUri()), trim(o.clientId()),
                        keepOrReplace(o.clientSecret(), Boolean.TRUE.equals(o.clearClientSecret()),
                                before.oidc().clientSecret()),
                        trim(o.adminClaim()), trim(o.adminGroupValue()), trim(o.userGroupValue())));
    }

    /** A client submitted without a token keeps the token it already has. */
    private static List<SecuritySettings.ApiClient> mergeClients(List<ApiClientRequest> submitted,
                                                                 SecuritySettings before) {
        if (submitted == null) return List.of();
        return submitted.stream().map(c -> new SecuritySettings.ApiClient(trim(c.name()),
                keepOrReplace(c.token(), false, existingToken(before, trim(c.name()))))).toList();
    }

    private static String existingToken(SecuritySettings before, String name) {
        return before.apiClients().stream().filter(c -> name.equals(c.name())).map(SecuritySettings.ApiClient::token)
                .findFirst().orElse("");
    }

    private static String trim(String value) {
        return nz(value).trim();
    }

    public record SecurityRequest(String mode, List<String> topicContentRoles, List<ApiClientRequest> apiClients,
                                  LdapRequest ldap, OidcRequest oidc) {}
    public record ApiClientRequest(String name, String token) {}
    public record LdapRequest(String url, String base, String userDn, String password, Boolean clearPassword,
                              String userSearchBase, String userSearchFilter, String groupSearchBase,
                              String groupSearchFilter, String userRoleAttribute, boolean sslNoVerify,
                              String defaultRole, Map<String, String> roleMappings) {
        static final LdapRequest EMPTY = new LdapRequest(null, null, null, null, false, null, null, null, null,
                null, false, null, Map.of());
    }
    public record OidcRequest(String issuerUri, String clientId, String clientSecret, Boolean clearClientSecret,
                              String adminClaim, String adminGroupValue, String userGroupValue) {
        static final OidcRequest EMPTY = new OidcRequest(null, null, null, false, null, null, null);
    }

    record SecurityResponse(String mode, List<String> topicContentRoles, List<ApiClientView> apiClients,
                            LdapView ldap, OidcView oidc) {}
    record ApiClientView(String name, boolean tokenSet) {}
    record LdapView(String url, String base, String userDn, boolean passwordSet, String userSearchBase,
                    String userSearchFilter, String groupSearchBase, String groupSearchFilter,
                    String userRoleAttribute, boolean sslNoVerify, String defaultRole,
                    Map<String, String> roleMappings) {}
    record OidcView(String issuerUri, String clientId, boolean clientSecretSet, String adminClaim,
                    String adminGroupValue, String userGroupValue) {}
}
