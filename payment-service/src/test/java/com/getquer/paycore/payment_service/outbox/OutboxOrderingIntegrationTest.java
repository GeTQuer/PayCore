package com.getquer.paycore.payment_service.outbox;

import com.getquer.paycore.payment_service.TestcontainersConfiguration;
import com.getquer.paycore.payment_service.inbox.processor.InboxRetryWorker;
import com.getquer.paycore.payment_service.outbox.repository.OutboxEntity;
import com.getquer.paycore.payment_service.outbox.repository.OutboxRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@MockitoBean(types = {InboxRetryWorker.class, OutboxScheduler.class})
@Transactional
class OutboxOrderingIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired OutboxRepository outbox;

    @Test
    void largeUuidDoesNotStarveBehindNewerEvents() {
        jdbc.update("DELETE FROM outbox_events");
        var oldest = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
        jdbc.update("""
                INSERT INTO outbox_events (event_id, operation_id, status)
                SELECT lpad(to_hex(n), 32, '0')::uuid, gen_random_uuid(), 'SUCCESS'
                FROM generate_series(1, 20) AS n
                """);
        jdbc.update("""
                INSERT INTO outbox_events (event_id, operation_id, status, created_at)
                VALUES (?, gen_random_uuid(), 'SUCCESS', CURRENT_TIMESTAMP - INTERVAL '1 hour')
                """, oldest);

        assertThat(outbox.findToPublish()).extracting(OutboxEntity::getEventId)
                .hasSize(20).startsWith(oldest, new UUID(0, 1)).endsWith(new UUID(0, 19));
        assertThat(outbox.findToPublish()).extracting(OutboxEntity::getEventId)
                .containsExactly(new UUID(0, 20));
        assertThat(outbox.findToPublish()).isEmpty();
    }
}
