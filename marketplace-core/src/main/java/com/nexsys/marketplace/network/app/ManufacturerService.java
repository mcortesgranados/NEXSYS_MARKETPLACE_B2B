package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.AuthorizationPolicy;
import com.nexsys.marketplace.network.domain.Certification;
import com.nexsys.marketplace.network.domain.CertificationRepository;
import com.nexsys.marketplace.network.domain.Manufacturer;
import com.nexsys.marketplace.network.domain.ManufacturerAuthorization;
import com.nexsys.marketplace.network.domain.ManufacturerAuthorizationRepository;
import com.nexsys.marketplace.network.domain.ManufacturerProgram;
import com.nexsys.marketplace.network.domain.ManufacturerProgramRepository;
import com.nexsys.marketplace.network.domain.ManufacturerRepository;
import com.nexsys.marketplace.network.domain.PartnerRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Red comercial, fabricantes (WF-05): registro de fabricantes con sus programas, concesion y revocacion
 * de autorizaciones a partners, registro de certificaciones y consulta de autorizacion.
 *
 * <p>Cada comando escribe su evento en el outbox ({@code ManufacturerRegistered},
 * {@code AuthorizationGranted}, {@code AuthorizationRevoked}) en la misma transaccion y deja
 * {@code audit_event} encadenado via {@link Audited}. El partner debe pertenecer al tenant del token y
 * la revocacion surte efecto en la siguiente evaluacion de {@link AuthorizationPolicy}.</p>
 */
@Service
public class ManufacturerService {

    private static final String AGGREGATE_TYPE = "Manufacturer";
    private static final int EVENT_VERSION = 1;

    private final ManufacturerRepository manufacturers;
    private final ManufacturerProgramRepository programs;
    private final ManufacturerAuthorizationRepository authorizations;
    private final CertificationRepository certifications;
    private final PartnerRepository partners;
    private final AuthorizationPolicy authorizationPolicy;
    private final OutboxWriter outboxWriter;

    public ManufacturerService(ManufacturerRepository manufacturers, ManufacturerProgramRepository programs,
                               ManufacturerAuthorizationRepository authorizations,
                               CertificationRepository certifications, PartnerRepository partners,
                               AuthorizationPolicy authorizationPolicy, OutboxWriter outboxWriter) {
        this.manufacturers = manufacturers;
        this.programs = programs;
        this.authorizations = authorizations;
        this.certifications = certifications;
        this.partners = partners;
        this.authorizationPolicy = authorizationPolicy;
        this.outboxWriter = outboxWriter;
    }

    @Transactional
    @Audited(action = "ManufacturerRegistered", resourceType = "Manufacturer")
    public ManufacturerResponse register(RegisterManufacturerRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Manufacturer manufacturer = Manufacturer.register(UUID.randomUUID(), request.code(), request.legalName(),
                request.brandName(), request.country(), request.website());
        if (manufacturers.existsByCode(manufacturer.getCode())) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "Ya existe un fabricante con el codigo " + manufacturer.getCode());
        }
        Manufacturer saved = manufacturers.save(manufacturer);
        List<ManufacturerProgram> created = new ArrayList<>();
        for (RegisterManufacturerRequest.ProgramRequest program : request.programs() == null
                ? List.<RegisterManufacturerRequest.ProgramRequest>of() : request.programs()) {
            created.add(programs.save(ManufacturerProgram.create(UUID.randomUUID(), saved.getId(), program.code(),
                    program.name(), program.tier(), program.validFrom(), program.validTo())));
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("manufacturerId", saved.getId().toString());
        payload.put("code", saved.getCode());
        payload.put("legalName", saved.getLegalName());
        payload.put("country", saved.getCountry());
        payload.put("programs", created.stream().map(ManufacturerProgram::getCode).toList());
        outboxWriter.append(tenantId, AGGREGATE_TYPE, saved.getId(), "ManufacturerRegistered", EVENT_VERSION, payload);
        return ManufacturerResponse.from(saved, created);
    }

    @Transactional
    @Audited(action = "AuthorizationGranted", resourceType = "ManufacturerAuthorization")
    public AuthorizationResponse grant(UUID manufacturerId, GrantAuthorizationRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Manufacturer manufacturer = requireManufacturer(manufacturerId);
        if (!manufacturer.isActive()) {
            throw new DomainException(ErrorCode.CONFLICT, "El fabricante " + manufacturer.getCode() + " esta inactivo");
        }
        requirePartnerInTenant(tenantId, request.partnerId());
        ManufacturerAuthorization authorization = ManufacturerAuthorization.grant(UUID.randomUUID(), tenantId,
                manufacturerId, request.partnerId(), request.authorizationType(), request.territory(),
                request.segment(), request.validFrom(), request.validTo(), actorId);
        if (authorizations.existsActiveDuplicate(tenantId, manufacturerId, request.partnerId(),
                authorization.getAuthorizationType(), authorization.getTerritory(), authorization.getSegment())) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "Ya existe una autorizacion activa para ese partner, tipo, territorio y segmento");
        }
        ManufacturerAuthorization saved = authorizations.save(authorization);
        outboxWriter.append(tenantId, AGGREGATE_TYPE, manufacturerId, "AuthorizationGranted", EVENT_VERSION,
                authorizationPayload(saved));
        return AuthorizationResponse.from(saved);
    }

    @Transactional
    @Audited(action = "AuthorizationRevoked", resourceType = "ManufacturerAuthorization")
    public AuthorizationResponse revoke(UUID manufacturerId, UUID authorizationId, RevokeAuthorizationRequest request,
                                        UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        ManufacturerAuthorization authorization = authorizations.findById(tenantId, authorizationId)
                .filter(found -> found.getManufacturerId().equals(manufacturerId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Autorizacion no encontrada"));
        authorization.revoke(actorId, request == null ? null : request.reason(), Instant.now());
        ManufacturerAuthorization saved = authorizations.save(authorization);
        outboxWriter.append(tenantId, AGGREGATE_TYPE, manufacturerId, "AuthorizationRevoked", EVENT_VERSION,
                authorizationPayload(saved));
        return AuthorizationResponse.from(saved);
    }

    @Transactional
    @Audited(action = "CertificationRegistered", resourceType = "Certification")
    public CertificationResponse registerCertification(UUID manufacturerId, RegisterCertificationRequest request,
                                                       UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        requireManufacturer(manufacturerId);
        requirePartnerInTenant(tenantId, request.partnerId());
        Certification certification = Certification.register(UUID.randomUUID(), tenantId, manufacturerId,
                request.partnerId(), request.code(), request.validFrom(), request.validTo(), actorId);
        if (certifications.existsByCode(tenantId, request.partnerId(), manufacturerId, certification.getCode())) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "El partner ya tiene la certificacion " + certification.getCode() + " de este fabricante");
        }
        return CertificationResponse.from(certifications.save(certification));
    }

    @Transactional(readOnly = true)
    public List<AuthorizationResponse> listAuthorizations(UUID manufacturerId, UUID partnerId) {
        requireManufacturer(manufacturerId);
        return authorizations.findByManufacturer(manufacturerId, partnerId).stream()
                .map(AuthorizationResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public AuthorizationCheckResponse checkAuthorization(UUID manufacturerId, UUID partnerId, String territory,
                                                         String segment, LocalDate onDate) {
        requireManufacturer(manufacturerId);
        LocalDate day = onDate == null ? authorizationPolicy.today() : onDate;
        if (!authorizationPolicy.isAuthorized(partnerId, manufacturerId, territory, segment, day)) {
            throw new DomainException(ErrorCode.NOT_AUTHORIZED,
                    "El partner no tiene autorizacion vigente del fabricante para " + territory + "/" + segment
                            + " el " + day);
        }
        return new AuthorizationCheckResponse(true, partnerId, manufacturerId, territory, segment, day);
    }

    private Manufacturer requireManufacturer(UUID manufacturerId) {
        return manufacturers.findById(manufacturerId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Fabricante no encontrado"));
    }

    private void requirePartnerInTenant(UUID tenantId, UUID partnerId) {
        partners.findById(partnerId)
                .filter(partner -> partner.getTenantId().equals(tenantId))
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Partner no encontrado"));
    }

    private static Map<String, Object> authorizationPayload(ManufacturerAuthorization authorization) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("authorizationId", authorization.getId().toString());
        payload.put("manufacturerId", authorization.getManufacturerId().toString());
        payload.put("partnerId", authorization.getPartnerId().toString());
        payload.put("authorizationType", authorization.getAuthorizationType().name());
        payload.put("territory", authorization.getTerritory());
        payload.put("segment", authorization.getSegment());
        payload.put("status", authorization.getStatus().name());
        payload.put("validFrom", authorization.getValidFrom().toString());
        payload.put("validTo", authorization.getValidTo().toString());
        return payload;
    }
}
