package com.nexsys.marketplace.shared.inbox.infra;

import com.nexsys.marketplace.shared.inbox.domain.InboxMessage;
import com.nexsys.marketplace.shared.inbox.domain.InboxMessageId;
import com.nexsys.marketplace.shared.inbox.domain.InboxRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Repository
public class JpaInboxRepositoryAdapter implements InboxRepository {

    private final InboxMessageJpaRepository jpa;
    private final JdbcTemplate jdbc;

    public JpaInboxRepositoryAdapter(InboxMessageJpaRepository jpa, JdbcTemplate jdbc) {
        this.jpa = jpa;
        this.jdbc = jdbc;
    }

    @Override
    public InboxMessage save(InboxMessage message) {
        return jpa.save(message);
    }

    @Override
    public boolean exists(InboxMessageId id) {
        return jpa.existsById(id);
    }

    @Override
    public boolean insertIfAbsent(InboxMessage message) {
        int inserted = jdbc.update("""
                INSERT INTO inbox_message (consumer, message_id, tenant_id, processed_at, status, error)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (consumer, message_id) DO NOTHING
                """,
                message.getId().getConsumer(),
                message.getId().getMessageId(),
                message.getTenantId(),
                toOffsetDateTime(message.getProcessedAt()),
                message.getStatus().name(),
                message.getError());
        return inserted == 1;
    }

    private static OffsetDateTime toOffsetDateTime(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
