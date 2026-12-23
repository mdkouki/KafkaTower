package com.lynra.kafkatower.ownership;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import static org.assertj.core.api.Assertions.assertThat;

/** Hibernate validates every ownership entity against the tables the real Flyway migration created. */
@DataJpaTest(properties = {
        "topic-ownership.enabled=true",
        "spring.flyway.enabled=true",
        "spring.flyway.locations=classpath:db/migration/h2",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.datasource.url=jdbc:h2:mem:ownership_mapping;DB_CLOSE_DELAY=-1"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EntityScan(basePackageClasses = TopicKey.class)
@Import(MappingMatchesMigrationTest.OnlyOwnershipRepositories.class)
class MappingMatchesMigrationTest {

    @TestConfiguration
    @EnableJpaRepositories(basePackages = "com.lynra.kafkatower.ownership.domain")
    static class OnlyOwnershipRepositories {
    }

    @Autowired
    private EntityManager entityManager;

    @Test
    void theEntitiesMatchTheMigratedSchema() {
        assertThat(entityManager.getMetamodel().getEntities()).extracting("name")
                .contains("Team", "TopicOwner", "OwnershipRequest", "RequestOutcome", "CounterpartyDecision", "OwnershipEvent");
    }
}
