package com.nexsys.marketplace.pricing.app;

import jakarta.validation.constraints.Size;

/** Decision sobre una solicitud de aprobacion de descuento (WF-17): nota o motivo opcional. */
public record DiscountApprovalDecisionRequest(@Size(max = 500) String reason) {
}
