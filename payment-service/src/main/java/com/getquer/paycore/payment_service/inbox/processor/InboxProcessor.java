package com.getquer.paycore.payment_service.inbox.processor;

import com.getquer.paycore.payment_service.inbox.PaymentCommandMessage;
import com.getquer.paycore.payment_service.inbox.service.InboxFailureService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class InboxProcessor {

    private final InboxExecutionService executionService;
    private final InboxFailureService inboxFailureService;


    public void process(PaymentCommandMessage message) {
        try {
            executionService.execute(message);
        } catch (TransientDataAccessException | RecoverableDataAccessException |
                 DataAccessResourceFailureException | CannotCreateTransactionException e) {
            log.error("Ошибка БД при обработке inbox-события: eventId={}",
                    message.eventId(), e);
        } catch (Exception e) {
            var status = inboxFailureService.recordFailure(message, e);
            if (status.isEmpty()){
                log.error(
                        "Состояние для eventId = {} после ошибки не обновилось "
                        ,message.eventId()
                );
            }else{
                log.error(
                        "Ошибка обработки входящего события: eventId={}, operationId={}",
                        message.eventId(),
                        message.operationId(),
                        e
                );
            }
        }
    }
}
