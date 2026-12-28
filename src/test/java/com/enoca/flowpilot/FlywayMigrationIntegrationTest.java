package com.enoca.flowpilot;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@org.springframework.test.context.ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "JWT_SECRET=XFh7Nb1zKBlQPMWrspIZs6ei78CavxdZpo0wPfsElbE="
})
@Testcontainers
class FlywayMigrationIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("dynamic_approval_test_db")
            .withUsername("test_user")
            .withPassword("test_password");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.flyway.enabled", () -> "true");
    }

    @Autowired(required = false)
    private Flyway flyway;

    @Test
    @DisplayName("Sıfır PostgreSQL konteyneri üzerinde tüm Flyway migration'ları başarıyla çalışmalıdır")
    void shouldApplyAllMigrationsSuccessfullyOnCleanDatabase() {
        // Eğer bean otomatik enjekte edilmediyse doğrudan konteyner bağlantısıyla Flyway'i ayağa kaldıralım
        if (flyway == null) {
            flyway = Flyway.configure()
                    .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .locations("classpath:db/migration", "classpath:db/seed")
                    .load();
            flyway.migrate();
        }

                MigrationInfo[] appliedMigrations = flyway.info().applied();

        // 1. Hiçbir migration'ın boş geçilmediğini ve en az 1 migration olduğunu doğrula
                assertThat(appliedMigrations).isNotEmpty();

        // 2. Tüm migration'ların başarıyla tamamlandığını (SUCCESS durumunda olduğunu) doğrula
                assertThat(appliedMigrations)
                        .allMatch(info -> info.getState().isApplied());
    }
}