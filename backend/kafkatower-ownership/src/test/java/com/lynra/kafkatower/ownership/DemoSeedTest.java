package com.lynra.kafkatower.ownership;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * config/kafkatower/demo-ownership.sql against the V8 schema (H2 in PostgreSQL mode) and the files it must agree with.
 * H2 only knows {@code ON CONFLICT DO NOTHING} without a conflict target, so the target is dropped before running.
 */
class DemoSeedTest {

    private static final Path CONFIG = Path.of("..", "..", "config");
    private static final String CLUSTER = "demo";
    private static final String TOPIC_OWNERS = "SELECT COUNT(*) FROM ownership_topic_owners";

    private DataSource dataSource;
    private JdbcTemplate db;

    @BeforeEach
    void migrate() throws Exception {
        dataSource = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE", "sa", "");
        String schema = new String(new ClassPathResource("db/migration/postgresql/V8__topic_ownership.sql")
                .getInputStream().readAllBytes(), StandardCharsets.UTF_8).replace("TIMESTAMPTZ", "TIMESTAMP WITH TIME ZONE");
        run(schema);
        db = new JdbcTemplate(dataSource);
    }

    private void run(String script) throws Exception {
        try (var connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new EncodedResource(new ByteArrayResource(script.getBytes(StandardCharsets.UTF_8))));
        }
    }

    private void seed() throws Exception {
        run(Files.readString(CONFIG.resolve("kafkatower/demo-ownership.sql")).replaceAll("ON CONFLICT \\([^)]*\\)", "ON CONFLICT"));
    }

    private static List<String> matches(String file, String regex) throws IOException {
        Matcher matcher = Pattern.compile(regex).matcher(Files.readString(CONFIG.resolve("..").resolve(file)));
        return matcher.results().map(result -> result.group(1)).toList();
    }

    @Test
    void seedsThreeTeamsTheirMembersAndOneOwnerPerDemoTopic() throws Exception {
        seed();

        assertThat(db.queryForList("SELECT name FROM ownership_teams ORDER BY name", String.class))
                .containsExactly("Fulfillment", "Logistics", "Orders");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ownership_team_members WHERE direct AND NOT via_group", Integer.class)).isEqualTo(6);
        assertThat(db.queryForObject(TOPIC_OWNERS, Integer.class)).isEqualTo(topicsOfInitScript().size());
    }

    @Test
    void runningItTwiceLeavesEveryRowCountUnchanged() throws Exception {
        seed();
        List<Integer> before = counts();

        seed();

        assertThat(counts()).isEqualTo(before);
    }

    @Test
    void runsAfterAdminAndUserHaveSignedInWithoutTouchingTheirRows() throws Exception {
        db.update("INSERT INTO ownership_users (id, display_name, last_login) VALUES ('admin', 'Real Admin', CURRENT_TIMESTAMP)");

        seed();

        assertThat(db.queryForObject("SELECT display_name FROM ownership_users WHERE id = 'admin'", String.class)).isEqualTo("Real Admin");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ownership_users", Integer.class)).isEqualTo(8);
    }

    @Test
    void everyTopicOfTheInitScriptHasExactlyOneOwnerAndOneAssignEvent() throws Exception {
        seed();

        for (String topic : topicsOfInitScript()) {
            assertThat(db.queryForObject("SELECT COUNT(*) FROM ownership_topic_owners WHERE cluster_name = ? AND topic_name = ?",
                    Integer.class, CLUSTER, topic)).as(topic).isEqualTo(1);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM ownership_history WHERE topic_name = ? AND event_type = 'ADMIN_ASSIGNED' AND actor_id = 'admin'",
                    Integer.class, topic)).as(topic).isEqualTo(1);
        }
    }

    @Test
    void theTopicsResolveToTheTeamsOfTheDemoApps() throws Exception {
        seed();

        assertThat(ownerOf("orders.events")).isEqualTo("Orders");
        assertThat(ownerOf("finance.settlements")).isEqualTo("Orders");
        assertThat(ownerOf("fulfillment.fast-track")).isEqualTo("Fulfillment");
        assertThat(ownerOf("platform.events")).isEqualTo("Fulfillment");
        assertThat(ownerOf("shipments.finance")).isEqualTo("Logistics");
        assertThat(ownerOf("orders.commands.provider.v2")).isEqualTo("Logistics");
        assertThat(ownerOf("inventory.snapshots")).isEqualTo("Logistics");
    }

    @Test
    void pendingRequestsHaveTheCurrentOwnerAsCounterpartyAndNoOutcome() throws Exception {
        seed();

        assertThat(db.queryForObject("SELECT COUNT(*) FROM ownership_requests", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ownership_requests r JOIN ownership_topic_owners w "
                + "ON w.cluster_name = r.cluster_name AND w.topic_name = r.topic_name AND w.team_id = r.counterparty_team_id "
                + "AND w.team_id = r.owner_team_id WHERE r.initiator_team_id <> w.team_id AND r.request_type = 'TAKE'", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM ownership_request_outcomes", Integer.class)).isZero();
    }

    @Test
    void theSeededMembersAreExactlytheJaasUsersOfCompose() throws Exception {
        seed();

        List<String> composeUsers = matches("compose.yml", "APP_SECURITY_JAAS_USERS_\\d+_USERNAME:\\s*(\\S+)");
        List<String> members = db.queryForList("SELECT user_id FROM ownership_team_members", String.class);

        assertThat(composeUsers).containsAll(List.of("admin", "user"));
        assertThat(composeUsers.stream().filter(name -> !name.equals("admin") && !name.equals("user")).toList())
                .containsExactlyInAnyOrderElementsOf(members);
    }

    @Test
    void composeUsesTheClusterNameOfTheScript() throws IOException {
        assertThat(matches("compose.yml", "KAFKA_CLUSTERS_(\\w+)_BOOTSTRAPSERVERS")).containsExactly(CLUSTER.toUpperCase());
    }

    private String ownerOf(String topic) {
        return db.queryForObject("SELECT t.name FROM ownership_topic_owners w JOIN ownership_teams t ON t.id = w.team_id "
                + "WHERE w.cluster_name = ? AND w.topic_name = ?", String.class, CLUSTER, topic);
    }

    private List<Integer> counts() {
        return List.of("ownership_users", "ownership_teams", "ownership_team_members", "ownership_topic_owners",
                        "ownership_history", "ownership_requests").stream()
                .map(table -> db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).toList();
    }

    private static List<String> topicsOfInitScript() throws IOException {
        String script = Files.readString(CONFIG.resolve("kafka/init-topics.sh"));
        String list = script.substring(script.indexOf("TOPIC_NAMES=("), script.indexOf("\n)", script.indexOf("TOPIC_NAMES=(")));
        return list.lines().map(String::strip).filter(line -> !line.isEmpty() && !line.startsWith("#") && !line.contains("=")).toList();
    }
}
