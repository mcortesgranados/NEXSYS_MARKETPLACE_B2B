package com.nexsys.marketplace.logistics.app;

import com.nexsys.marketplace.logistics.domain.Serial;

import java.time.Instant;
import java.util.UUID;

/** Lectura de un serial (WF-38): estado, SKU y envio activo si viaja. */
public record SerialResponse(
        UUID id,
        UUID skuId,
        String serialNumber,
        String status,
        UUID warehouseId,
        UUID activeShipmentId,
        Instant createdAt
) {

    public static SerialResponse from(Serial serial) {
        return new SerialResponse(serial.getId(), serial.getSkuId(), serial.getSerialNumber(),
                serial.getStatus().name(), serial.getWarehouseId(), serial.getActiveShipmentId(),
                serial.getCreatedAt());
    }
}
