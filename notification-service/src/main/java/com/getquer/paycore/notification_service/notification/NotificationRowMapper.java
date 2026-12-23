package com.getquer.paycore.notification_service.notification;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.UUID;

@Component
public class NotificationRowMapper implements RowMapper<Notification> {

    @Override
    public Notification mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new Notification(
                rs.getObject("id", UUID.class),
                rs.getObject("event_id", UUID.class),
                rs.getObject("operation_id", UUID.class),
                rs.getObject("owner_id", UUID.class),
                rs.getString("notification_type"),
                rs.getString("message"),
                rs.getBoolean("is_read"),
                rs.getObject("created_at", OffsetDateTime.class)
        );
    }
}
