package com.nexsys.marketplace.inventory.infra;

import com.nexsys.marketplace.inventory.domain.StockReservation;
import com.nexsys.marketplace.inventory.domain.StockReservationRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface StockReservationJpaRepository extends JpaRepository<StockReservation, UUID>,
        StockReservationRepository {

    @Override
    @Query(value = """
            select * from stock_reservation
             where status = 'HELD' and expires_at < :now
             order by expires_at asc
             limit :limit
             for update skip locked
            """, nativeQuery = true)
    List<StockReservation> lockExpiredHeld(@Param("now") Instant now, @Param("limit") int limit);
}
