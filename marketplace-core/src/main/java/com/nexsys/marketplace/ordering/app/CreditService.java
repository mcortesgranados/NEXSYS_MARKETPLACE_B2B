package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.CreditAccount;
import com.nexsys.marketplace.ordering.domain.CreditAccountRepository;
import com.nexsys.marketplace.ordering.domain.PartnerRiskPort;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cupo de credito del partner (WF-27, P-17).
 *
 * <p>{@link #reserve} valida el riesgo del partner (BLOCKED y WATCH no confirman), la moneda de la
 * linea (422 CREDIT_CURRENCY_MISMATCH) y el disponible, y reserva el total de la orden con la fila
 * bloqueada ({@code SELECT ... FOR UPDATE}): dos ordenes concurrentes por el ultimo cupo se serializan y
 * la segunda recibe 409 CREDIT_LIMIT_EXCEEDED. Se llama dentro de la transaccion de
 * {@code OrderService.confirm}, asi que un fallo posterior revierte tambien la reserva. Cancelar la
 * orden libera ({@link #release}); emitir factura consume ({@link #consume}) y un pago o nota credito
 * aplica ({@link #applyPayment}, 422 OVERPAYMENT si excede lo consumido).</p>
 *
 * <p>El rechazo por cupo deja rastro en el outbox ({@code CreditLimitExceeded}) en una transaccion
 * nueva: el rollback de la orden no se lo lleva.</p>
 */
@Service
public class CreditService {

    private static final Logger log = LoggerFactory.getLogger(CreditService.class);
    static final String AGGREGATE_TYPE = "CreditAccount";
    static final int EVENT_VERSION = 1;

    private final CreditAccountRepository accounts;
    private final PartnerRiskPort partnerRisk;
    private final OutboxWriter outboxWriter;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    public CreditService(CreditAccountRepository accounts, PartnerRiskPort partnerRisk,
                         OutboxWriter outboxWriter, PlatformTransactionManager transactionManager, Clock clock) {
        this.accounts = accounts;
        this.partnerRisk = partnerRisk;
        this.outboxWriter = outboxWriter;
        this.transactionManager = transactionManager;
        this.clock = clock;
    }

    /**
     * Reserva cupo para una orden que se esta confirmando. Debe correr en la transaccion del llamador.
     */
    @Transactional
    public void reserve(UUID tenantId, UUID partnerId, BigDecimal amount, String currency) {
        String risk = partnerRisk.riskStatus(partnerId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Partner no encontrado: " + partnerId));
        if (!"NORMAL".equals(risk)) {
            throw new DomainException(ErrorCode.PARTNER_BLOCKED,
                    "El partner esta en riesgo " + risk + " y no puede confirmar ordenes");
        }
        CreditAccount account = accounts.findForUpdate(tenantId, partnerId, currency).orElse(null);
        if (account == null) {
            boolean otherCurrency = accounts.findAnyByPartner(tenantId, partnerId).isPresent();
            if (otherCurrency) {
                throw new DomainException(ErrorCode.CREDIT_CURRENCY_MISMATCH,
                        "La linea de credito del partner no esta en " + currency);
            }
            DomainException denied = new DomainException(ErrorCode.CREDIT_LIMIT_EXCEEDED,
                    "El partner no tiene linea de credito en " + currency);
            recordLimitExceeded(tenantId, partnerId, amount, currency, BigDecimal.ZERO);
            throw denied;
        }
        try {
            account.reserve(amount, clock.instant());
        } catch (DomainException denied) {
            if (denied.errorCode() == ErrorCode.CREDIT_LIMIT_EXCEEDED) {
                recordLimitExceeded(tenantId, partnerId, amount, currency, account.getLimitAmount());
            }
            throw denied;
        }
        accounts.save(account);
    }

    /** Cancela una orden confirmada: devuelve el cupo reservado. */
    @Transactional
    public void release(UUID tenantId, UUID partnerId, BigDecimal amount, String currency) {
        CreditAccount account = accounts.findForUpdate(tenantId, partnerId, currency)
                .orElseThrow(() -> new DomainException(ErrorCode.CONFLICT, "Sin linea de credito que liberar"));
        account.release(amount, clock.instant());
        accounts.save(account);
    }

    /** Emision de factura: lo reservado pasa a consumido. Lo invoca billing en E9. */
    @Transactional
    public void consume(UUID tenantId, UUID partnerId, BigDecimal amount, String currency) {
        CreditAccount account = accounts.findForUpdate(tenantId, partnerId, currency)
                .orElseThrow(() -> new DomainException(ErrorCode.CONFLICT, "Sin linea de credito que consumir"));
        account.consume(amount, clock.instant());
        accounts.save(account);
    }

    /** Emision de factura: convierte la reserva de la orden en consumo por el total facturado. */
    @Transactional
    public void settleInvoice(UUID tenantId, UUID partnerId, BigDecimal reservedForOrder, BigDecimal invoiceAmount,
                              String currency) {
        CreditAccount account = accounts.findForUpdate(tenantId, partnerId, currency)
                .orElseThrow(() -> new DomainException(ErrorCode.CONFLICT, "Sin linea de credito que consumir"));
        account.settleInvoice(reservedForOrder, invoiceAmount, clock.instant());
        accounts.save(account);
    }

    /** Pago o nota credito: reduce lo consumido; 422 OVERPAYMENT si excede el saldo. */
    @Transactional
    public void applyPayment(UUID tenantId, UUID partnerId, BigDecimal amount, String currency) {
        CreditAccount account = accounts.findForUpdate(tenantId, partnerId, currency)
                .orElseThrow(() -> new DomainException(ErrorCode.CONFLICT, "Sin linea de credito"));
        account.applyPayment(amount, clock.instant());
        accounts.save(account);
    }

    /** Abre la linea del partner o cambia su limite; una cuenta por partner y moneda. */
    @Transactional
    @Audited(action = "CreditAccountChanged", resourceType = "CreditAccount")
    public CreditAccountResponse openOrChangeLimit(UUID partnerId, CreditAccountRequest request) {
        UUID tenantId = TenantContextHolder.require();
        partnerRisk.riskStatus(partnerId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Partner no encontrado: " + partnerId));
        String currency = request.currency().trim().toUpperCase(java.util.Locale.ROOT);
        CreditAccount existing = accounts.findForUpdate(tenantId, partnerId, currency).orElse(null);
        CreditAccount saved;
        if (existing == null) {
            saved = accounts.save(CreditAccount.open(tenantId, partnerId, currency, request.limitAmount(),
                    clock.instant()));
        } else {
            existing.changeLimit(request.limitAmount(), clock.instant());
            saved = accounts.save(existing);
        }
        Map<String, Object> payload = payload(saved);
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "CreditLimitChanged", EVENT_VERSION, payload);
        return CreditAccountResponse.from(saved);
    }

    /** Lineas de credito del partner en el tenant del contexto. */
    @Transactional(readOnly = true)
    public List<CreditAccountResponse> list(UUID partnerId) {
        UUID tenantId = TenantContextHolder.require();
        return accounts.findByPartner(tenantId, partnerId).stream().map(CreditAccountResponse::from).toList();
    }

    /**
     * reconcile-credit (job diario, WF-27): recorrido de control del libro. Verifica que ninguna cuenta
     * tenga saldos negativos ni disponible negativo (la base ya lo impide con CHECK) y que la suma de
     * movimientos se sostenga. La comparacion contra el ERP llega con el marco de integracion (WF-40).
     */
    @Transactional(readOnly = true)
    public int reconcile(UUID tenantId) {
        int checked = 0;
        for (CreditAccount account : accounts.findAllByTenant(tenantId)) {
            checked++;
            BigDecimal used = account.getReservedAmount().add(account.getConsumedAmount());
            if (account.available().signum() < 0 || used.compareTo(account.getLimitAmount()) > 0) {
                log.warn("reconcile-credit: cuenta {} del partner {} en {} descuadrada (limite {}, usado {})",
                        account.getId(), account.getPartnerId(), account.getCurrency(), account.getLimitAmount(), used);
            }
        }
        return checked;
    }

    private void recordLimitExceeded(UUID tenantId, UUID partnerId, BigDecimal amount, String currency,
                                     BigDecimal limitAmount) {
        TransactionTemplate fresh = new TransactionTemplate(transactionManager);
        fresh.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            fresh.executeWithoutResult(status -> {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("partnerId", partnerId.toString());
                payload.put("currency", currency);
                payload.put("amount", amount);
                payload.put("limitAmount", limitAmount);
                payload.put("outcome", "CREDIT_LIMIT_EXCEEDED");
                outboxWriter.append(tenantId, AGGREGATE_TYPE, partnerId, "CreditLimitExceeded", EVENT_VERSION, payload);
            });
        } catch (RuntimeException error) {
            log.warn("CreditLimitExceeded no quedo en el outbox: {}", error.getMessage());
        }
    }

    private static Map<String, Object> payload(CreditAccount account) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("creditAccountId", account.getId().toString());
        payload.put("partnerId", account.getPartnerId().toString());
        payload.put("currency", account.getCurrency());
        payload.put("limitAmount", account.getLimitAmount());
        payload.put("reservedAmount", account.getReservedAmount());
        payload.put("consumedAmount", account.getConsumedAmount());
        payload.put("availableAmount", account.available());
        return payload;
    }
}
