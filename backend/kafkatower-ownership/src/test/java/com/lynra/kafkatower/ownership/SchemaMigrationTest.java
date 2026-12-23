package com.lynra.kafkatower.ownership;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The V8 migration of both dialects. The postgresql script runs on H2 in PostgreSQL mode, which catches
 * syntax and constraint errors without a PostgreSQL server; H2 only lacks the {@code TIMESTAMPTZ}
 * alias, which is read as the standard {@code TIMESTAMP WITH TIME ZONE} it stands for.
 */
class SchemaMigrationTest {

    private static final List<String> TABLES = List.of("OWNERSHIP_USERS", "OWNERSHIP_TEAMS", "OWNERSHIP_TEAM_MEMBERS",
            "OWNERSHIP_TEAM_GROUPS", "OWNERSHIP_TOPIC_OWNERS", "OWNERSHIP_REQUESTS", "OWNERSHIP_REQUEST_OUTCOMES",
            "OWNERSHIP_COUNTERPARTY_DECISIONS", "OWNERSHIP_HISTORY");
    private static final String COLUMNS = "SELECT UPPER(table_name) || '.' || UPPER(column_name) FROM information_schema.columns "
            + "WHERE UPPER(table_name) LIKE 'OWNERSHIP_%' ORDER BY 1";

    private static DataSource migrated(String name, String options, String vendor) throws Exception {
        DataSource dataSource = new DriverManagerDataSource("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1" + options, "sa", "");
        String script = new String(new ClassPathResource("db/migration/" + vendor + "/V8__topic_ownership.sql")
                .getInputStream().readAllBytes(), StandardCharsets.UTF_8).replace("TIMESTAMPTZ", "TIMESTAMP WITH TIME ZONE");
        try (var connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new EncodedResource(
                    new org.springframework.core.io.ByteArrayResource(script.getBytes(StandardCharsets.UTF_8))));
        }
        return dataSource;
    }

    private static List<String> tables(DataSource dataSource) {
        return new JdbcTemplate(dataSource).queryForList(
                "SELECT UPPER(table_name) FROM information_schema.tables WHERE UPPER(table_name) LIKE 'OWNERSHIP_%'", String.class);
    }

    @Test
    void theH2MigrationCreatesTheOwnershipTables() throws Exception {
        assertThat(tables(migrated("ownership_h2", "", "h2"))).containsExactlyInAnyOrderElementsOf(TABLES);
    }

    @Test
    void thePostgresqlMigrationCreatesTheSameTables() throws Exception {
        DataSource pg = migrated("ownership_pg", ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE", "postgresql");

        assertThat(tables(pg)).containsExactlyInAnyOrderElementsOf(TABLES);
    }

    @Test
    void bothDialectsDefineTheSameColumns() throws Exception {
        DataSource h2 = migrated("ownership_cols_h2", "", "h2");
        DataSource pg = migrated("ownership_cols_pg", ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE", "postgresql");

        assertThat(new JdbcTemplate(pg).queryForList(COLUMNS, String.class))
                .isEqualTo(new JdbcTemplate(h2).queryForList(COLUMNS, String.class));
    }

    @Test
    void aTeamNameCanOnlyExistOnce() throws Exception {
        JdbcTemplate db = new JdbcTemplate(migrated("ownership_constraints", "", "h2"));
        db.update("INSERT INTO ownership_teams (name, created_at) VALUES ('A', CURRENT_TIMESTAMP)");

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> db.update("INSERT INTO ownership_teams (name, created_at) VALUES ('A', CURRENT_TIMESTAMP)"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
}
