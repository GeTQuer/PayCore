package com.getquer.paycore.notification_service.notification;

import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class JdbcNotificationRepository implements NotificationRepository{
    private final JdbcTemplate jdbcTemplate;
    private final NotificationRowMapper rowMapper;

    @Override
    public Optional<Notification> findById(UUID notificationId) {
        String sql = """
                select *
                from notifications
                where id = ?
                """;
        return Optional.ofNullable(
                DataAccessUtils.singleResult(jdbcTemplate.query(sql, rowMapper, notificationId))
        );
    }

    @Override
    public Optional<Notification> registerEvent(UUID id, PaymentResult result, UUID ownerId,
                                                NotificationType type, String message) {
        String sql = """
                insert into notifications(
                    id,
                    event_id,
                    operation_id,
                    owner_id,
                    notification_type,
                    message
                )
                values(?, ?, ?, ?, ?, ?)
                on conflict (event_id, owner_id, notification_type) do nothing
                returning *
                """;
        return DataAccessUtils.optionalResult(jdbcTemplate.query(sql, rowMapper, id, result.eventId(),
                result.operationId(), ownerId, type.name(), message));
    }

    @Override
    public List<Notification> findByOwner(UUID ownerId, int limit, long offset) {
        return jdbcTemplate.query("""
                SELECT * FROM notifications
                WHERE owner_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT ? OFFSET ?
                """, rowMapper, ownerId, limit, offset);
    }

    @Override
    public boolean markRead(UUID ownerId, UUID id) {
        return jdbcTemplate.update("""
                UPDATE notifications SET is_read = TRUE
                WHERE owner_id = ? AND id = ?
                """, ownerId, id) == 1;
    }
}
