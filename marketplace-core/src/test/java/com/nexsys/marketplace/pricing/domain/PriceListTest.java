package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PriceListTest {

    @Test
    void noSeActivaSinItems() {
        PriceList priceList = PriceList.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Lista 2026",
                "COP",
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 12, 31)
        );

        assertThrows(DomainException.class, priceList::activate);
    }

    @Test
    void agregaItemYActiva() {
        PriceList priceList = PriceList.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Lista 2026",
                "COP",
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 12, 31)
        );
        PriceListItem item = PriceListItem.create(
                UUID.randomUUID(),
                new BigDecimal("4200000"),
                1,
                null
        );

        priceList.addItem(item);
        priceList.activate();

        assertEquals(PriceListStatus.ACTIVE, priceList.getStatus());
        assertEquals(1, priceList.getItems().size());
    }

    @Test
    void rechazaItemDuplicado() {
        PriceList priceList = PriceList.create(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Lista 2026",
                "COP",
                LocalDate.of(2026, 1, 1),
                null
        );
        UUID skuId = UUID.randomUUID();

        priceList.addItem(PriceListItem.create(skuId, new BigDecimal("100"), 1, null));

        assertThrows(DomainException.class, () ->
                priceList.addItem(PriceListItem.create(skuId, new BigDecimal("90"), 1, null))
        );
    }
}
