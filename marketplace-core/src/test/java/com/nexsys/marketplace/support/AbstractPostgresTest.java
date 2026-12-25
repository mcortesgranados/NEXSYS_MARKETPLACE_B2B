package com.nexsys.marketplace.support;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

/**
 * Base de las pruebas de integracion con PostgreSQL real (16+).
 *
 * <p>Dos modos, misma semantica:</p>
 * <ul>
 *   <li><b>Testcontainers</b> (por defecto, si hay Docker): PostgreSQL 16-alpine.</li>
 *   <li><b>Base externa</b> (si existe {@code NEXSYS_TEST_DB_URL}): se usa esa base; usuarios en
 *       {@code NEXSYS_TEST_DB_USER} / {@code NEXSYS_TEST_DB_PASSWORD}.</li>
 * </ul>
 *
 * <p>En ambos modos la aplicacion se conecta con un rol <b>sin SUPERUSER ni BYPASSRLS</b>
 * ({@code marketplace_app}), creado aqui; Flyway corre con el usuario administrador. Asi las pruebas
 * ejercen de verdad las politicas RLS de V3, que un superusuario saltaria.</p>
 */
@SpringBootTest
@ActiveProfiles("test")
@ExtendWith(PostgresAvailabilityCondition.class)
public abstract class AbstractPostgresTest {

    static final String APP_ROLE = "marketplace_app";
    static final String APP_PASSWORD = "marketplace_app";

    private static final String ENV_URL = System.getenv("NEXSYS_TEST_DB_URL");
    private static final String ENV_USER = System.getenv("NEXSYS_TEST_DB_USER") == null
            ? "nexsys" : System.getenv("NEXSYS_TEST_DB_USER");
    private static final String ENV_PASSWORD = System.getenv("NEXSYS_TEST_DB_PASSWORD") == null
            ? "" : System.getenv("NEXSYS_TEST_DB_PASSWORD");

    private static PostgreSQLContainer<?> container;
    private static String adminUrl;
    private static String adminUser;
    private static String adminPassword;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) throws Exception {
        startDatabase();
        prepareAppRole();
        registry.add("spring.datasource.url", () -> adminUrl);
        registry.add("spring.datasource.username", () -> APP_ROLE);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);
        registry.add("spring.flyway.url", () -> adminUrl);
        registry.add("spring.flyway.user", () -> adminUser);
        registry.add("spring.flyway.password", () -> adminPassword);
        registry.add("nexsys.tenancy.bind-tenant", () -> "true");
        // El relay y el sweeper no corren solos en pruebas: cada test invoca relayOnce/sweepOnce con reloj explicito.
        registry.add("nexsys.outbox.scheduling-enabled", () -> "false");
        registry.add("nexsys.security.mode", () -> "local");
        registry.add("nexsys.security.local.secret", () -> "test-local-secret-0123456789-0123456789");
        // La base local de pruebas ya tiene V14/V14_1/V14_2 aplicadas antes de E2-E7 (V4-V13 reservadas):
        // en una base nueva Flyway aplica en orden y esto no cambia nada; aqui permite aplicar V8 (E4) despues.
        registry.add("spring.flyway.out-of-order", () -> "true");
    }

    /** Conexion administrativa (para ver el efecto de RLS cuando el rol de aplicacion la bloquea). */
    public static Connection adminConnection() throws Exception {
        startDatabase();
        return DriverManager.getConnection(adminUrl, adminUser, adminPassword);
    }

    private static synchronized void startDatabase() {
        if (adminUrl != null) {
            return;
        }
        if (ENV_URL != null && !ENV_URL.isBlank()) {
            adminUrl = ENV_URL;
            adminUser = ENV_USER;
            adminPassword = ENV_PASSWORD;
            return;
        }
        container = new PostgreSQLContainer<>("postgres:16-alpine")
                .withDatabaseName("nexsys")
                .withUsername("nexsys")
                .withPassword("nexsys");
        container.start();
        adminUrl = container.getJdbcUrl();
        adminUser = container.getUsername();
        adminPassword = container.getPassword();
    }

    private static void prepareAppRole() throws Exception {
        try (Connection connection = DriverManager.getConnection(adminUrl, adminUser, adminPassword);
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    DO $$ BEGIN
                        IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'marketplace_app') THEN
                            CREATE ROLE marketplace_app LOGIN PASSWORD 'marketplace_app'
                                NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
                        END IF;
                    END $$;
                    """);
            statement.execute("GRANT USAGE ON SCHEMA public TO marketplace_app");
            statement.execute("ALTER DEFAULT PRIVILEGES FOR ROLE " + adminUser
                    + " IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO marketplace_app");
            statement.execute("ALTER DEFAULT PRIVILEGES FOR ROLE " + adminUser
                    + " IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO marketplace_app");
        }
    }
}
