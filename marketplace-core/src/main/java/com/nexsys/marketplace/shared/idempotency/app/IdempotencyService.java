package com.nexsys.marketplace.shared.idempotency.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.idempotency.domain.IdempotencyKey;
import com.nexsys.marketplace.shared.idempotency.domain.IdempotencyRecord;
import com.nexsys.marketplace.shared.idempotency.domain.IdempotencyRepository;
import com.nexsys.marketplace.shared.idempotency.domain.IdempotencyStatus;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Idempotencia HTTP en el borde (WF-29, 05 §3.1).
 *
 * <p>El registro {@code idempotency_record} se inserta {@code IN_PROGRESS} <b>antes</b> de ejecutar el
 * caso de uso y en <b>la misma transaccion</b> que el efecto: si el caso de uso falla o responde 4xx/5xx,
 * la transaccion se revierte y no queda registro ni efecto. Al terminar con exito, la respuesta se guarda
 * en el mismo registro ({@code COMPLETED}, status y cuerpo). Un reintento con la misma clave y la misma
 * huella recibe la respuesta guardada; con otra huella, {@code 422 IDEMPOTENCY_KEY_REUSED}.</p>
 *
 * <p>Si dos solicitudes con la misma clave entran a la vez, la segunda choca con la PK
 * {@code (tenant_id, key)} al insertar (PostgreSQL la bloquea hasta que la primera confirma); entonces se
 * relee el registro ya confirmado y se reproduce la respuesta, o se responde
 * {@code 409 IDEMPOTENCY_IN_PROGRESS} si sigue en curso.</p>
 */
@Service
public class IdempotencyService {

    public static final String HEADER = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotency-Replayed";
    public static final Duration TTL = Duration.ofHours(24);
    public static final int MAX_RESPONSE_BYTES = 64 * 1024;

    /** UUID (36) o ULID (26) y cualquier identificador seguro de 16 a 64 caracteres. */
    private static final Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");

    private final IdempotencyRepository repository;
    private final TransactionTemplate transactions;
    private final ObjectMapper objectMapper;

    public IdempotencyService(IdempotencyRepository repository, TransactionTemplate transactions,
                              ObjectMapper objectMapper) {
        this.repository = repository;
        this.transactions = transactions;
        this.objectMapper = objectMapper;
    }

    /** Comando HTTP ya identificado: tenant, clave, operacion y huella de la solicitud. */
    public record PreparedCommand(UUID tenantId, String key, String operation, String requestHash) {
    }

    /** Resultado: si es reproduccion, la respuesta guardada; si no, la respuesta recien producida. */
    public record Outcome(boolean replayed, int status, String body) {
    }

    /** Vista de la respuesta que el filtro captura mientras corre el caso de uso. */
    public interface ResponseCapture {

        int status();

        String body();
    }

    /** Ejecucion del resto de la cadena (controlador + manejo de errores). */
    @FunctionalInterface
    public interface Downstream {

        void run() throws Exception;
    }

    /** Valida la clave y calcula la huella; la ausencia o mal formato es {@code 400 IDEMPOTENCY_KEY_REQUIRED}. */
    public PreparedCommand prepare(String method, String path, String rawKey, byte[] body) {
        UUID tenantId = TenantContextHolder.current()
                .orElseThrow(() -> new DomainException(ErrorCode.FORBIDDEN, "La solicitud no tiene un tenant autenticado"));
        String key = rawKey == null ? null : rawKey.trim();
        if (key == null || !KEY_PATTERN.matcher(key).matches()) {
            throw new DomainException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED,
                    "La cabecera Idempotency-Key es obligatoria con formato UUID o ULID de 16 a 64 caracteres");
        }
        String operation = method.toUpperCase() + " " + path;
        String canonicalBody = RequestFingerprint.canonicalBody(objectMapper, body);
        String hash = RequestFingerprint.hash(method, path, tenantId, canonicalBody);
        return new PreparedCommand(tenantId, key, operation, hash);
    }

    /**
     * Ejecuta el comando bajo idempotencia. Devuelve siempre un resultado: reproduccion de la respuesta
     * guardada o la respuesta capturada de esta ejecucion. Los rechazos de idempotencia se lanzan como
     * {@link DomainException} con el catalogo unico.
     */
    public Outcome execute(PreparedCommand command, ResponseCapture capture, Downstream downstream) {
        try {
            return transactions.execute(status -> runOnce(command, capture, downstream, status));
        } catch (DataIntegrityViolationException concurrentInsert) {
            // Otra solicitud con la misma clave gano la insercion: se relee lo ya confirmado.
            return readCommitted(command);
        }
    }

    private Outcome runOnce(PreparedCommand command, ResponseCapture capture, Downstream downstream,
                            org.springframework.transaction.TransactionStatus txStatus) {
        IdempotencyKey id = new IdempotencyKey(command.tenantId(), command.key());
        Instant now = Instant.now();
        Optional<IdempotencyRecord> existing = repository.findById(id);

        boolean fresh = existing.isEmpty();
        if (!fresh && !existing.get().getExpiresAt().isAfter(now)) {
            // Clave caducada: se trata como nueva reutilizando la fila (evita chocar con la PK).
            existing.get().restart(command.operation(), command.requestHash(), now, now.plus(TTL));
            repository.saveAndFlush(existing.get());
            fresh = true;
        }
        if (!fresh) {
            return evaluate(existing.get(), command);
        }
        if (existing.isEmpty()) {
            repository.saveAndFlush(IdempotencyRecord.inProgress(
                    id, command.operation(), command.requestHash(), now, now.plus(TTL)));
        }

        try {
            downstream.run();
        } catch (Exception failure) {
            txStatus.setRollbackOnly();
            throw new IllegalStateException("Fallo la ejecucion del comando " + command.operation(), failure);
        }

        int status = capture.status();
        if (status >= 400) {
            // Error de negocio o de contrato: no se guarda respuesta COMPLETED ni el registro IN_PROGRESS.
            txStatus.setRollbackOnly();
            return new Outcome(false, status, capture.body());
        }
        String body = capture.body();
        if (body.getBytes(StandardCharsets.UTF_8).length > MAX_RESPONSE_BYTES) {
            txStatus.setRollbackOnly();
            throw new DomainException(ErrorCode.INTERNAL_ERROR,
                    "La respuesta excede el limite de 64 KB que la idempotencia puede almacenar");
        }
        IdempotencyRecord record = repository.findById(id)
                .orElseThrow(() -> new IllegalStateException("El registro de idempotencia desaparecio de la transaccion"));
        record.complete(status, body);
        repository.save(record);
        return new Outcome(false, status, body);
    }

    private Outcome readCommitted(PreparedCommand command) {
        IdempotencyKey id = new IdempotencyKey(command.tenantId(), command.key());
        return transactions.execute(status -> repository.findById(id)
                .map(record -> {
                    if (!record.getExpiresAt().isAfter(Instant.now())) {
                        throw new DomainException(ErrorCode.CONFLICT,
                                "El registro de idempotencia caduco durante el conflicto; reintente la solicitud");
                    }
                    return evaluate(record, command);
                })
                .orElseThrow(() -> new DomainException(ErrorCode.CONFLICT,
                        "No se encontro el registro de idempotencia tras un conflicto de concurrencia")));
    }

    private Outcome evaluate(IdempotencyRecord record, PreparedCommand command) {
        if (!record.getRequestHash().equals(command.requestHash())) {
            throw new DomainException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    "La clave Idempotency-Key ya se uso con una solicitud distinta");
        }
        if (record.getStatus() == IdempotencyStatus.IN_PROGRESS) {
            throw new DomainException(ErrorCode.IDEMPOTENCY_IN_PROGRESS,
                    "La operacion con esa Idempotency-Key sigue en curso");
        }
        return new Outcome(true, record.getResponseStatus(), record.getResponseBody());
    }
}
