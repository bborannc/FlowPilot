package com.enoca.flowpilot;

import org.flywaydb.core.Flyway;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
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
        "security.jwt.expiration=900",
        "JWT_SECRET=XFh7Nb1zKBlQPMWrspIZs6ei78CavxdZpo0wPfsElbE="
})
@AutoConfigureMockMvc
@Testcontainers
class FlywayMigrationIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JwtEncoder encoder;

    @Test
    void seedLoginReturnsConfiguredLifetime() throws Exception {
        mvc.perform(post("/api/auth/login").contentType("application/json").content("""
                {"email":"boran.employee@company.com","password":"FlowPilotDev!42"}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(900));
    }

    @Test
    void wrongPasswordReturnsUnauthorized() throws Exception {
        mvc.perform(post("/api/auth/login").contentType("application/json").content("""
                {"email":"boran.employee@company.com","password":"wrong"}
                """)).andExpect(status().isUnauthorized());
    }

    @Test
    void malformedLoginReturnsBadRequest() throws Exception {
        mvc.perform(post("/api/auth/login").contentType("application/json").content("{"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("flowpilot").subject("boran.employee@company.com")
                .claim("employeeId", 4L).issuedAt(now.minusSeconds(900)).expiresAt(now.minusSeconds(180)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        mvc.perform(get("/api/requests/my-requests").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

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