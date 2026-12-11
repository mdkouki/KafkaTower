package com.lynra.kafkatower.model;

import com.lynra.kafkatower.crypto.EncryptedSecret;

import java.util.List;
import java.util.Map;

/**
 * The sign-in configuration saved from the admin console. The JAAS users are not part of it: they
 * stay in application.yml as the always-available fallback.
 */
public record SecuritySettings(String mode, List<String> topicContentRoles, List<ApiClient> apiClients,
                               Ldap ldap, Oidc oidc) {

    public static final String SECTION = "security";

    public static final String MODE_JAAS = "jaas";
    public static final String MODE_LDAP = "ldap";
    public static final String MODE_OIDC = "oidc";

    public SecuritySettings {
        topicContentRoles = topicContentRoles == null ? List.of() : List.copyOf(topicContentRoles);
        apiClients = apiClients == null ? List.of() : List.copyOf(apiClients);
        ldap = ldap == null ? new Ldap(null, null, null, null, null, null, null, null, null, false, null, null) : ldap;
        oidc = oidc == null ? new Oidc(null, null, null, null, null, null) : oidc;
    }

    public record ApiClient(String name, @EncryptedSecret String token) {}

    public record Ldap(String url, String base, String userDn, @EncryptedSecret String password,
                       String userSearchBase, String userSearchFilter, String groupSearchBase,
                       String groupSearchFilter, String userRoleAttribute, boolean sslNoVerify,
                       String defaultRole, Map<String, String> roleMappings) {
        public Ldap {
            roleMappings = roleMappings == null ? Map.of() : Map.copyOf(roleMappings);
        }
    }

    public record Oidc(String issuerUri, String clientId, @EncryptedSecret String clientSecret,
                       String adminClaim, String adminGroupValue, String userGroupValue) {}
}
