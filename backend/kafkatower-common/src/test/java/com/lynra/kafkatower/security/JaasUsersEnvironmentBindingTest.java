package com.lynra.kafkatower.security;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** The demo KafkaTower of compose.yml gets its sign-in users from environment variables. */
class JaasUsersEnvironmentBindingTest {

    private static final Path COMPOSE = Path.of("..", "..", "compose.yml");
    private static final Pattern JAAS_VARIABLE = Pattern.compile("^\\s+(APP_SECURITY_JAAS_USERS_\\d+_\\w+):\\s*(\\S+)\\s*$");

    private static SecurityProperties bind(Map<String, Object> environment) {
        StandardEnvironment springEnvironment = new StandardEnvironment();
        springEnvironment.getPropertySources().replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, environment));
        return new Binder(ConfigurationPropertySources.get(springEnvironment))
                .bind("app.security", SecurityProperties.class).get();
    }

    private static List<String> describe(SecurityProperties properties) {
        return properties.getJaas().getUsers().stream()
                .map(user -> user.getUsername() + "/" + user.getPassword() + "/" + user.getRole()).toList();
    }

    @Test
    void indexedEnvironmentVariablesBindToTheUsersInOrder() {
        SecurityProperties properties = bind(Map.of(
                "APP_SECURITY_JAAS_USERS_0_USERNAME", "admin",
                "APP_SECURITY_JAAS_USERS_0_PASSWORD", "admin123",
                "APP_SECURITY_JAAS_USERS_0_ROLE", "ADMIN",
                "APP_SECURITY_JAAS_USERS_1_USERNAME", "alice.orders",
                "APP_SECURITY_JAAS_USERS_1_PASSWORD", "alice123",
                "APP_SECURITY_JAAS_USERS_1_ROLE", "USER"));

        assertThat(describe(properties)).containsExactly("admin/admin123/ADMIN", "alice.orders/alice123/USER");
    }

    @Test
    void withoutEnvironmentVariablesThereAreNoDefaultUsers() {
        assertThat(new SecurityProperties().getJaas().getUsers()).isNull();
    }

    @Test
    void theUsersOfComposeBindWithTheAdminAndUserOfApplicationYmlFirst() throws IOException {
        Map<String, Object> environment = new LinkedHashMap<>();
        for (String line : Files.readAllLines(COMPOSE)) {
            var matcher = JAAS_VARIABLE.matcher(line);
            if (matcher.matches()) {
                environment.put(matcher.group(1), matcher.group(2));
            }
        }

        List<String> users = describe(bind(environment));

        assertThat(users).hasSize(8).startsWith("admin/admin123/ADMIN", "user/user123/USER");
        assertThat(users.subList(2, users.size())).allMatch(user -> user.endsWith("/USER"));
    }
}
