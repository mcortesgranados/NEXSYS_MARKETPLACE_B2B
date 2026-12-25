package com.nexsys.marketplace.support;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.DockerClientFactory;

/**
 * Habilita las pruebas PostgreSQL cuando hay daemon Docker (Testcontainers) o cuando se apunta a una
 * base existente con {@code NEXSYS_TEST_DB_URL}. Si no, las omite en lugar de fallar.
 */
public class PostgresAvailabilityCondition implements ExecutionCondition {

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        String externalUrl = System.getenv("NEXSYS_TEST_DB_URL");
        if (externalUrl != null && !externalUrl.isBlank()) {
            return ConditionEvaluationResult.enabled("PostgreSQL externo configurado por NEXSYS_TEST_DB_URL");
        }
        if (DockerClientFactory.instance().isDockerAvailable()) {
            return ConditionEvaluationResult.enabled("Docker disponible para Testcontainers");
        }
        return ConditionEvaluationResult.disabled(
                "Sin daemon Docker y sin NEXSYS_TEST_DB_URL: prueba PostgreSQL omitida");
    }
}
