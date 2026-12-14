package com.getquer.paycore.transfer_service.repository;

import com.getquer.paycore.transfer_service.dto.request.TransferCommand;
import com.getquer.paycore.transfer_service.entity.Transfer;
import com.getquer.paycore.transfer_service.status.TransferStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {
    Optional<Transfer> findByIdempotencyKey(UUID idempotencyKey);

    @Modifying
    @Query(value = """
        INSERT INTO transfers (
            operation_id,
            idempotency_key,
            operation_type,
            sender_uuid,
            recipient_uuid,
            amount,
            currency,
            status
        )
        VALUES (
            :#{#command.operationId()},
            :idempotencyKey,
            :#{#command.operationType().name()},
            :#{#command.senderUuid()},
            :#{#command.recipientUuid()},
            :#{#command.amount()},
            :#{#command.currency().name()},
            'CREATED'
        )
        ON CONFLICT (idempotency_key) DO NOTHING
        """, nativeQuery = true)
    int insertIfAbsent(@Param("command") TransferCommand command,
                       @Param("idempotencyKey") UUID idempotencyKey);


    @Modifying
    @Query(value = """
            UPDATE transfers
            SET status = 'IN_PROGRESS',
                updated_at = CURRENT_TIMESTAMP,
                version = version + 1
            WHERE operation_id = :operationId
              AND status = 'CREATED'
            """, nativeQuery = true)
    int markInProgress(
            @Param("operationId") UUID operationId
    );

    @Query(value = """
            SELECT status
            FROM transfers
            WHERE operation_id = :operationId
            """, nativeQuery = true)
    Optional<TransferStatus> findStatusByOperationId(@Param("operationId") UUID operationId);

    @Modifying
    @Query(value = """
            UPDATE transfers
            SET status = :status,
                error_message = CASE
                                    WHEN :status = 'FAILED' THEN :lastError
                                    ELSE NULL
                                END,
                updated_at = CURRENT_TIMESTAMP,
                version = version + 1
            WHERE operation_id = :operationId
              AND status NOT IN ('SUCCESS', 'FAILED')
            """, nativeQuery = true)
    int markDone(
            @Param("status") String status,
            @Param("operationId") UUID operationId,
            @Param("lastError") String lastError
    );

}
