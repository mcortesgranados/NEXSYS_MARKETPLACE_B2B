package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.EndCustomer;
import com.nexsys.marketplace.network.domain.EndCustomerRepository;
import com.nexsys.marketplace.network.domain.Partner;
import com.nexsys.marketplace.network.domain.PartnerAddress;
import com.nexsys.marketplace.network.domain.PartnerAddressRepository;
import com.nexsys.marketplace.network.domain.PartnerContact;
import com.nexsys.marketplace.network.domain.PartnerContactRepository;
import com.nexsys.marketplace.network.domain.PartnerRepository;
import com.nexsys.marketplace.network.domain.PartnerType;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Red comercial, partners y clientes finales (WF-07): alta de partners con su perfil de credito,
 * contactos, direcciones (inmutables), bloqueo, cambio de limite y clientes finales colgados de un
 * reseller.
 *
 * <p>Eventos en el outbox: {@code PartnerRegistered}, {@code PartnerBlocked} y {@code CreditLimitChanged}.
 * La direccion no se modifica ni se borra: una orden emitida no cambia hacia atras. El contacto si se
 * puede borrar y hacerlo no altera las ordenes ya emitidas (no hay FK desde la orden al contacto).</p>
 */
@Service
public class PartnerService {

    private static final String AGGREGATE_TYPE = "Partner";
    private static final int EVENT_VERSION = 1;

    private final PartnerRepository partners;
    private final PartnerContactRepository contacts;
    private final PartnerAddressRepository addresses;
    private final EndCustomerRepository endCustomers;
    private final OutboxWriter outboxWriter;

    public PartnerService(PartnerRepository partners, PartnerContactRepository contacts,
                          PartnerAddressRepository addresses, EndCustomerRepository endCustomers,
                          OutboxWriter outboxWriter) {
        this.partners = partners;
        this.contacts = contacts;
        this.addresses = addresses;
        this.endCustomers = endCustomers;
        this.outboxWriter = outboxWriter;
    }

    @Transactional
    @Audited(action = "PartnerRegistered", resourceType = "Partner")
    public PartnerResponse register(RegisterPartnerRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        String normalizedCode = request.code().trim().toUpperCase(Locale.ROOT);
        if (partners.existsByTenantIdAndCode(tenantId, normalizedCode)) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe un partner con el codigo " + normalizedCode);
        }
        Partner partner = Partner.create(tenantId, request.code(), request.legalName(), request.type(), request.tier(),
                request.creditLimit(), request.creditCurrency(), request.parentId(), request.territory(),
                request.segment(), request.paymentTerms());
        if (partner.getParentId() != null) {
            requirePartner(tenantId, partner.getParentId());
        }
        Partner saved = partners.save(partner);
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "PartnerRegistered", EVENT_VERSION,
                partnerPayload(saved));
        return PartnerResponse.from(saved);
    }

    @Transactional
    @Audited(action = "PartnerContactAdded", resourceType = "PartnerContact")
    public PartnerContactResponse addContact(UUID partnerId, AddPartnerContactRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        requirePartner(tenantId, partnerId);
        PartnerContact contact = PartnerContact.add(UUID.randomUUID(), tenantId, partnerId, request.name(),
                request.email(), request.phone(), request.role());
        if (contacts.existsByEmail(tenantId, partnerId, contact.getEmail())) {
            throw new DomainException(ErrorCode.CONFLICT, "El partner ya tiene un contacto con ese correo");
        }
        return PartnerContactResponse.from(contacts.save(contact));
    }

    @Transactional
    @Audited(action = "PartnerContactRemoved", resourceType = "PartnerContact")
    public void removeContact(UUID partnerId, UUID contactId, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        requirePartner(tenantId, partnerId);
        PartnerContact contact = contacts.findById(tenantId, contactId)
                .filter(found -> found.getPartnerId().equals(partnerId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Contacto no encontrado"));
        if (!contacts.delete(tenantId, contact.getId())) {
            throw new DomainException(ErrorCode.NOT_FOUND, "Contacto no encontrado");
        }
    }

    @Transactional
    @Audited(action = "PartnerAddressAdded", resourceType = "PartnerAddress")
    public PartnerAddressResponse addAddress(UUID partnerId, AddPartnerAddressRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        requirePartner(tenantId, partnerId);
        PartnerAddress address = PartnerAddress.add(UUID.randomUUID(), tenantId, partnerId, request.type(),
                request.line1(), request.city(), request.region(), request.country(), request.postalCode());
        return PartnerAddressResponse.from(addresses.save(address));
    }

    @Transactional
    @Audited(action = "PartnerBlocked", resourceType = "Partner")
    public PartnerResponse block(UUID partnerId, String reason, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Partner partner = requirePartner(tenantId, partnerId);
        partner.block();
        Partner saved = partners.save(partner);
        Map<String, Object> payload = partnerPayload(saved);
        payload.put("reason", reason == null ? null : reason.trim());
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "PartnerBlocked", EVENT_VERSION, payload);
        return PartnerResponse.from(saved);
    }

    @Transactional
    @Audited(action = "CreditLimitChanged", resourceType = "Partner")
    public PartnerResponse changeCreditLimit(UUID partnerId, ChangeCreditLimitRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Partner partner = requirePartner(tenantId, partnerId);
        partner.changeCreditLimit(request.creditLimit(), request.creditCurrency());
        Partner saved = partners.save(partner);
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "CreditLimitChanged", EVENT_VERSION,
                partnerPayload(saved));
        return PartnerResponse.from(saved);
    }

    @Transactional
    @Audited(action = "EndCustomerRegistered", resourceType = "EndCustomer")
    public EndCustomerResponse registerEndCustomer(RegisterEndCustomerRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Partner reseller = requirePartner(tenantId, request.resellerId());
        if (reseller.getType() != PartnerType.RESELLER) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El cliente final debe colgar de un partner de tipo RESELLER");
        }
        EndCustomer endCustomer = EndCustomer.register(UUID.randomUUID(), tenantId, request.resellerId(),
                request.legalName(), request.taxId(), request.segment(), request.country());
        if (endCustomer.getTaxId() != null
                && endCustomers.existsByResellerAndTaxId(tenantId, request.resellerId(), endCustomer.getTaxId())) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "El reseller ya tiene un cliente final con ese identificador fiscal");
        }
        return EndCustomerResponse.from(endCustomers.save(endCustomer));
    }

    /** Clientes finales del tenant o, si se indica, de un reseller (404 si el reseller no es del tenant). */
    @Transactional(readOnly = true)
    public List<EndCustomerResponse> listEndCustomers(UUID resellerId) {
        UUID tenantId = TenantContextHolder.require();
        List<EndCustomer> found = resellerId == null
                ? endCustomers.findAll(tenantId)
                : endCustomers.findByResellerId(tenantId, requirePartner(tenantId, resellerId).getId());
        return found.stream().map(EndCustomerResponse::from).toList();
    }

    private Partner requirePartner(UUID tenantId, UUID partnerId) {
        return partners.findById(partnerId)
                .filter(partner -> partner.getTenantId().equals(tenantId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Partner no encontrado"));
    }

    private static Map<String, Object> partnerPayload(Partner partner) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("partnerId", partner.getId().toString());
        payload.put("code", partner.getCode());
        payload.put("type", partner.getType().name());
        payload.put("tier", partner.getTier());
        payload.put("status", partner.getStatus().name());
        payload.put("riskStatus", partner.getRiskStatus().name());
        payload.put("creditLimit", partner.getCreditLimit().toPlainString());
        payload.put("creditCurrency", partner.getCreditCurrency());
        return payload;
    }
}
