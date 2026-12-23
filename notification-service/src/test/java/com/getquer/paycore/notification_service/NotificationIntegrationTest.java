package com.getquer.paycore.notification_service;

import com.getquer.paycore.notification_service.notification.NotificationType;
import com.getquer.paycore.notification_service.notification.SavedNotification;
import com.getquer.paycore.contracts.PaymentResult;
import com.getquer.paycore.notification_service.notification.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import com.getquer.paycore.contracts.Currency;
import com.getquer.paycore.contracts.OperationType;
import com.getquer.paycore.contracts.PaymentResultStatus;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;


@SpringBootTest
@Import(TestcontainersConfiguration.class)
class NotificationIntegrationTest {

    @Autowired
    private NotificationService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void savesOneNotificationForEachTransferParticipant(){
        UUID eventId = UUID.randomUUID();
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();

        PaymentResult result = new PaymentResult(
                eventId,
                UUID.randomUUID(),
                PaymentResultStatus.SUCCESS,
                null,
                OperationType.TRANSFER,
                sender,
                recipient,
                new BigDecimal("1000.00"),
                Currency.RUB,
                null
        );

        service.execute(result);

        var rows = notificationsFor(eventId);
        assertThat(rows).containsExactlyInAnyOrder(
                new SavedNotification(sender,"TRANSFER_OUT"),
                new SavedNotification(recipient,"TRANSFER_IN")
        );
    }

    @Test
    void saveOnlyOneNotificationWithoutDuplicate(){
        UUID eventId = UUID.randomUUID();
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();

        UUID operationId = UUID.randomUUID();

        PaymentResult firstRes = new PaymentResult(
                eventId,
                operationId,
                PaymentResultStatus.SUCCESS,
                null,
                OperationType.TRANSFER,
                sender,
                recipient,
                new BigDecimal("1000.00"),
                Currency.RUB,
                null
        );
        PaymentResult secondRes = new PaymentResult(
                eventId,
                operationId,
                PaymentResultStatus.SUCCESS,
                null,
                OperationType.TRANSFER,
                sender,
                recipient,
                new BigDecimal("1000.00"),
                Currency.RUB,
                null
        );

        service.execute(firstRes);
        service.execute(secondRes);

        Integer count = jdbc.queryForObject("""
        SELECT COUNT(*)
        FROM notifications
        WHERE event_id = ?
          AND owner_id = ?
          AND notification_type = ?
        """,
                Integer.class,
                eventId,
                sender,
                NotificationType.TRANSFER_OUT.name());

        assertThat(count).isEqualTo(1);
    }

    @Test
    void savesOnlyOneNotificationForTransferBetweenOwnAccounts() {
        UUID eventId = UUID.randomUUID();
        UUID owner = UUID.randomUUID();

        PaymentResult result = new PaymentResult(
                eventId,
                UUID.randomUUID(),
                PaymentResultStatus.SUCCESS,
                null,
                OperationType.TRANSFER,
                owner,
                owner,
                new BigDecimal("1000.00"),
                Currency.RUB,
                null
        );

        service.execute(result);

        assertThat(notificationsFor(eventId)).containsExactly(
                new SavedNotification(owner, NotificationType.TRANSFER_IN.name())
        );
    }

    private List<SavedNotification> notificationsFor(UUID eventId) {
        return jdbc.query(
                """
                    SELECT owner_id,notification_type
                    FROM notifications
                    WHERE event_id = ?
                    """,
                (rs,rowNum) -> new SavedNotification(
                        rs.getObject("owner_id",UUID.class),
                        rs.getString("notification_type")),
                eventId);
    }
}
