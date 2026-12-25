package com.nexsys.marketplace.shared.tenant;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant de la solicitud en curso. Es la unica fuente autorizada del {@code tenant_id}: no se lee del
 * cuerpo ni del path. El filtro de autenticacion (WF-12) abre el ambito a partir del claim {@code tid};
 * el gestor de transacciones lo traduce a {@code SET LOCAL app.tenant_id}.
 *
 * <p>En Java 17 no existe {@code ScopedValue} (Java 21+), asi que el ambito se implementa con
 * {@link ThreadLocal} y cierre explicito ({@link Scope}). El contrato es el mismo: al salir del bloque
 * se restaura el valor anterior y no se filtra entre hilos.</p>
 */
public final class TenantContextHolder {

    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

    private TenantContextHolder() {
    }

    /** Abre un ambito para el tenant indicado; cerrarlo restaura el ambito previo. */
    public static Scope open(UUID tenantId) {
        Objects.requireNonNull(tenantId, "tenantId");
        UUID previous = CURRENT.get();
        CURRENT.set(tenantId);
        return new Scope(previous);
    }

    public static Optional<UUID> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static UUID require() {
        UUID tenantId = CURRENT.get();
        if (tenantId == null) {
            throw new IllegalStateException("No hay tenant en el contexto de la solicitud");
        }
        return tenantId;
    }

    public static void clear() {
        CURRENT.remove();
    }

    /** Ambito de tenant; usar con try-with-resources. */
    public static final class Scope implements AutoCloseable {

        private final UUID previous;

        private Scope(UUID previous) {
            this.previous = previous;
        }

        @Override
        public void close() {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}
