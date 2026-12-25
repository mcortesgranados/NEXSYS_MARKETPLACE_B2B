package com.nexsys.marketplace.shared.inbox.infra;

import com.nexsys.marketplace.shared.inbox.domain.InboxMessage;
import com.nexsys.marketplace.shared.inbox.domain.InboxMessageId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InboxMessageJpaRepository extends JpaRepository<InboxMessage, InboxMessageId> {
}
