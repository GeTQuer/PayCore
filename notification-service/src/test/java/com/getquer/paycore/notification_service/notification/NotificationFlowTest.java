package com.getquer.paycore.notification_service.notification;

import com.getquer.paycore.notification_service.OperationType;
import com.getquer.paycore.notification_service.PaymentResultStatus;
import com.getquer.paycore.notification_service.notification.consumer.PaymentResult;
import com.getquer.paycore.notification_service.notification.consumer.PaymentResultListener;
import com.getquer.paycore.notification_service.notification.controller.NotificationController;
import com.getquer.paycore.notification_service.notification.service.NotificationService;
import com.getquer.paycore.notification_service.notification.service.NotificationStream;
import com.getquer.paycore.notification_service.notification.strategy.DepositStrategy;
import com.getquer.paycore.notification_service.notification.strategy.TransferInStrategy;
import com.getquer.paycore.notification_service.notification.strategy.TransferOutStrategy;
import com.getquer.paycore.notification_service.notification.strategy.WithdrawStrategy;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class NotificationFlowTest {
    private final UUID sender = UUID.randomUUID();
    private final UUID recipient = UUID.randomUUID();
    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final NotificationService service = new NotificationService(repository, publisher,
            List.of(new DepositStrategy(repository), new WithdrawStrategy(repository),
                    new TransferInStrategy(repository), new TransferOutStrategy(repository)));
    private final NotificationStream stream = new NotificationStream();
    private final Notification notification = new Notification(UUID.randomUUID(), UUID.randomUUID(),
            UUID.randomUUID(), sender, "TRANSFER_OUT", "Transfer", false, OffsetDateTime.now());

    private PaymentResult transfer(UUID target) {
        return new PaymentResult(notification.eventId(), notification.operationId(), PaymentResultStatus.SUCCESS,
                null, OperationType.TRANSFER, sender, target, BigDecimal.TEN, Currency.getInstance("RUB"), null);
    }

    @Test
    void createsBothSidesAndOnlyPublishesInsertedRows() {
        var result = transfer(recipient);
        var mapper = JsonMapper.builder().build();
        var listener = new PaymentResultListener(mapper, service);
        when(repository.registerEvent(any(), eq(result), eq(sender), eq(NotificationType.TRANSFER_OUT), anyString()))
                .thenReturn(Optional.of(notification)).thenReturn(Optional.empty());
        var record = new ConsumerRecord<>("payment-results", 0, 1, "key", mapper.writeValueAsString(result));
        listener.consume(record);
        listener.consume(record);
        verify(repository, times(2)).registerEvent(any(), eq(result), eq(recipient),
                eq(NotificationType.TRANSFER_IN), eq("Вам перевели 10 RUB."));
        verify(publisher).publishEvent(notification);
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void sendsOneNotificationForOwnAccounts() {
        service.execute(transfer(sender));
        verify(repository).registerEvent(any(), any(), eq(sender), eq(NotificationType.TRANSFER_IN),
                contains("между вашими счетами"));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void failedTransferWithMissingRecipientOnlyNotifiesSender() {
        service.execute(new PaymentResult(UUID.randomUUID(), UUID.randomUUID(), PaymentResultStatus.FAILED,
                null, OperationType.TRANSFER, sender, null, BigDecimal.ONE, Currency.getInstance("USD"), "ACCOUNT_NOT_FOUND"));
        verify(repository).registerEvent(any(), any(), eq(sender), eq(NotificationType.TRANSFER_OUT),
                contains("Не удалось"));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void depositGoesToRecipientAndWithdrawalToSender() {
        var currency = Currency.getInstance("RUB");
        service.execute(new PaymentResult(UUID.randomUUID(), UUID.randomUUID(), PaymentResultStatus.SUCCESS,
                null, OperationType.DEPOSIT, null, recipient, BigDecimal.TEN, currency, null));
        service.execute(new PaymentResult(UUID.randomUUID(), UUID.randomUUID(), PaymentResultStatus.FAILED,
                null, OperationType.WITHDRAW, sender, null, BigDecimal.TEN, currency, "INSUFFICIENT_FUNDS"));
        verify(repository).registerEvent(any(), any(), eq(recipient), eq(NotificationType.DEPOSIT),
                eq("Ваш счёт пополнен на 10 RUB."));
        verify(repository).registerEvent(any(), any(), eq(sender), eq(NotificationType.WITHDRAW),
                eq("Не удалось снять 10 RUB."));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void rejectsInvalidParticipantsBeforeSaving() {
        for (var type : List.of(OperationType.DEPOSIT, OperationType.WITHDRAW)) {
            var invalid = new PaymentResult(UUID.randomUUID(), UUID.randomUUID(), PaymentResultStatus.SUCCESS,
                    null, type, sender, recipient, BigDecimal.TEN, Currency.getInstance("RUB"), null);
            assertThrows(IllegalArgumentException.class, () -> service.execute(invalid));
        }
        verifyNoInteractions(repository, publisher);
    }

    @Test
    void propagatesSecondInsertFailureToTransactionBoundary() {
        var result = transfer(recipient);
        var failure = new org.springframework.dao.DataAccessResourceFailureException("Database unavailable");
        when(repository.registerEvent(any(), eq(result), eq(sender), eq(NotificationType.TRANSFER_OUT), anyString()))
                .thenReturn(Optional.of(notification));
        when(repository.registerEvent(any(), eq(result), eq(recipient), eq(NotificationType.TRANSFER_IN), anyString()))
                .thenThrow(failure);

        assertSame(failure, assertThrows(failure.getClass(), () -> service.execute(result)));
        verify(repository).registerEvent(any(), eq(result), eq(sender), eq(NotificationType.TRANSFER_OUT), anyString());
    }

    @Test
    void scopesHistoryAndReadToOwner() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new NotificationController(service, stream)).build();
        when(repository.findByOwner(sender, 20, 20L)).thenReturn(List.of(notification));
        when(repository.markRead(sender, notification.id())).thenReturn(true);
        mvc.perform(get("/api/v1/notifications").param("ownerId", sender.toString()).param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(notification.id().toString()));
        mvc.perform(get("/api/v1/notifications").param("ownerId", sender.toString()).param("size", "101"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/notifications/{id}/read", notification.id()).param("ownerId", sender.toString()))
                .andExpect(status().isNoContent());
        mvc.perform(patch("/api/v1/notifications/{id}/read", notification.id()).param("ownerId", recipient.toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void streamsOnlyToMatchingOwner() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new NotificationController(service, stream)).build();
        var first = mvc.perform(get("/api/v1/notifications/stream").param("ownerId", sender.toString()))
                .andExpect(request().asyncStarted()).andReturn();
        var second = mvc.perform(get("/api/v1/notifications/stream").param("ownerId", recipient.toString()))
                .andExpect(request().asyncStarted()).andReturn();
        stream.send(notification);
        assertTrue(first.getResponse().getContentAsString().contains(notification.id().toString()));
        assertFalse(second.getResponse().getContentAsString().contains(notification.id().toString()));
    }
}
