package com.nexsys.marketplace.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base de las pruebas de contexto y API sobre H2 en modo PostgreSQL.
 *
 * <p>Las propiedades van en linea (prioridad maxima) a proposito: en una estacion de trabajo puede
 * existir una variable de entorno global {@code SPRING_DATASOURCE_URL} que gane a cualquier YAML de
 * perfil y apunte a otra base. Para RLS, {@code SKIP LOCKED} y concurrencia real usar
 * {@link AbstractPostgresTest}, nunca esta base.</p>
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:nexsys;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "nexsys.tenancy.bind-tenant=false",
        "nexsys.outbox.scheduling-enabled=false",
        "nexsys.security.mode=local",
        "nexsys.security.local.secret=test-local-secret-0123456789-0123456789"
})
@ActiveProfiles("h2")
public abstract class AbstractH2Test {
}
