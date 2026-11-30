package com.getquer.paycore.payment_service.operation.repository;

import com.getquer.paycore.payment_service.operation.entity.PaymentOperation;
import com.getquer.paycore.payment_service.operation.repository.mapper.PaymentOperationRowMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class JdbcPaymentOperationRepository implements PaymentOperationRepository {

    private final JdbcTemplate jdbcTemplate;
    private final PaymentOperationRowMapper rowMapper = new PaymentOperationRowMapper();

    @Override
    public boolean registerOperation(PaymentOperation operation) {
        return jdbcTemplate.update("""
                INSERT INTO payment_operations (
                    operation_id, sender_uuid, recipient_uuid, operation_type, amount, currency
                )
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (operation_id) DO NOTHING
                """, operation.getOperationId(), operation.getSenderUuid(), operation.getRecipientUuid(),
                operation.getOperationType().name(), operation.getAmount(), operation.getCurrency().name()) == 1;
    }

    @Override
    public Optional<PaymentOperation> findById(UUID operationId) {
        return DataAccessUtils.optionalResult(jdbcTemplate.query("""
                SELECT operation_id, sender_uuid, recipient_uuid, operation_type, amount, currency, created_at
                FROM payment_operations
                WHERE operation_id = ?
                """, rowMapper, operationId));
    }
}
