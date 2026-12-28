package com.nexsys.marketplace.ordering.app;

import java.util.List;

public record QuotePageResponse(List<QuoteSummaryResponse> items, int page, int size, long totalElements,
                                int totalPages) {
}
