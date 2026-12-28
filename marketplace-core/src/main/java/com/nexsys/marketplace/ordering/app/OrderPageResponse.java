package com.nexsys.marketplace.ordering.app;

import java.util.List;

public record OrderPageResponse(List<OrderSummaryResponse> items, int page, int size, long totalElements,
                                int totalPages) {
}
