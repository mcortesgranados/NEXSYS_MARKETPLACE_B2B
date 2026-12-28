package com.nexsys.marketplace.logistics.app;

import com.nexsys.marketplace.logistics.domain.Serial;
import com.nexsys.marketplace.logistics.domain.SerialRepository;
import com.nexsys.marketplace.logistics.domain.SerialStatus;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

/**
 * Alta y consulta de seriales (WF-38): la unidad trazable de un SKU serializado. Nace {@code IN_STOCK}
 * en el almacen indicado; el numero es unico por tenant ({@code uk_serial_tenant_number} → 409).
 */
@Service
public class SerialService {

    private final SerialRepository serials;
    private final Clock clock;

    public SerialService(SerialRepository serials, Clock clock) {
        this.serials = serials;
        this.clock = clock;
    }

    @Transactional
    @Audited(action = "SerialRegistered", resourceType = "Serial")
    public SerialResponse register(RegisterSerialRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        String number = request.serialNumber().trim();
        if (serials.findBySerialNumber(number).isPresent()) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe un serial con el numero " + number);
        }
        Serial serial = Serial.inStock(tenantId, request.skuId(), number, request.warehouseId(), clock.instant());
        try {
            List<Serial> saved = serials.saveAllAndFlush(List.of(serial));
            return SerialResponse.from(saved.get(0));
        } catch (DataIntegrityViolationException clash) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe un serial con el numero " + number);
        }
    }

    @Transactional(readOnly = true)
    public List<SerialResponse> list(UUID skuId, SerialStatus status) {
        List<Serial> found = skuId == null
                ? serials.findByTenantIdOrderByCreatedAtDesc(TenantContextHolder.require())
                : serials.findBySkuId(skuId);
        return found.stream()
                .filter(serial -> status == null || serial.getStatus() == status)
                .map(SerialResponse::from)
                .toList();
    }
}
