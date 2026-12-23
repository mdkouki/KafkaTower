package com.lynra.kafkatower.config;

import com.lynra.kafkatower.model.AgentSettings;
import com.lynra.kafkatower.model.SecuritySettings;
import com.lynra.kafkatower.model.TopicOwnershipSettings;
import com.lynra.kafkatower.model.TracingSettings;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Turns saved admin sections into the Spring properties that override application.yml. */
final class AdminSectionProperties {

    private static final String SECURITY = "app.security.";

    private AdminSectionProperties() {
    }

    static Map<String, Object> security(SecuritySettings s) {
        Map<String, Object> props = new HashMap<>();
        putIfText(props, SECURITY + "mode", s.mode());
        props.put(SECURITY + "topic-content-roles", String.join(",", s.topicContentRoles()));
        apiClients(props, s.apiClients());
        ldap(props, s.ldap());
        oidc(props, s.oidc());
        return props;
    }

    private static void apiClients(Map<String, Object> props, List<SecuritySettings.ApiClient> clients) {
        if (clients.isEmpty()) {
            props.put(SECURITY + "api-clients", "");
            return;
        }
        for (int i = 0; i < clients.size(); i++) {
            props.put(SECURITY + "api-clients[" + i + "].name", clients.get(i).name());
            props.put(SECURITY + "api-clients[" + i + "].token", nz(clients.get(i).token()));
        }
    }

    private static void ldap(Map<String, Object> props, SecuritySettings.Ldap l) {
        String prefix = SECURITY + "ldap.";
        props.put(prefix + "url", nz(l.url()));
        props.put(prefix + "base", nz(l.base()));
        props.put(prefix + "user-dn", nz(l.userDn()));
        props.put(prefix + "password", nz(l.password()));
        props.put(prefix + "user-search-base", nz(l.userSearchBase()));
        props.put(prefix + "user-search-filter", nz(l.userSearchFilter()));
        props.put(prefix + "group-search-base", nz(l.groupSearchBase()));
        props.put(prefix + "group-search-filter", nz(l.groupSearchFilter()));
        putIfText(props, prefix + "user-role-attribute", l.userRoleAttribute());
        props.put(prefix + "ssl-no-verify", String.valueOf(l.sslNoVerify()));
        props.put(prefix + "default-role", nz(l.defaultRole()));
        l.roleMappings().forEach((role, group) -> props.put(prefix + "role-mappings[" + role + "]", group));
    }

    private static void oidc(Map<String, Object> props, SecuritySettings.Oidc o) {
        String prefix = SECURITY + "oidc.";
        props.put(prefix + "issuer-uri", nz(o.issuerUri()));
        props.put(prefix + "client-id", nz(o.clientId()));
        props.put(prefix + "client-secret", nz(o.clientSecret()));
        props.put(prefix + "admin-claim", nz(o.adminClaim()));
        props.put(prefix + "admin-group-value", nz(o.adminGroupValue()));
        props.put(prefix + "user-group-value", nz(o.userGroupValue()));
    }

    static Map<String, Object> agent(AgentSettings a) {
        return Map.of("agent.orchestration.max-rounds", String.valueOf(a.maxRounds()),
                "agent.llm.slow-call-warning-ms", String.valueOf(a.slowCallWarningMs()));
    }

    static Map<String, Object> topicOwnership(TopicOwnershipSettings topicOwnershipSettings) {
        return Map.of(TopicOwnershipSettings.ENABLED_PROPERTY, String.valueOf(topicOwnershipSettings.enabled()));
    }

    static Map<String, Object> tracing(TracingSettings t) {
        Map<String, Object> props = new HashMap<>();
        String prefix = "management.opentelemetry.tracing.export.otlp.";
        putIfText(props, prefix + "endpoint", t.endpoint());
        putIfText(props, prefix + "headers.authorization", t.authHeader());
        return props;
    }

    private static void putIfText(Map<String, Object> props, String key, String value) {
        if (StringUtils.hasText(value)) props.put(key, value);
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }
}
