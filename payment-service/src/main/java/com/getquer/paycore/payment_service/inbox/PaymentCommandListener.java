package com.getquer.paycore.payment_service.inbox;

import com.getquer.paycore.payment_service.inbox.service.InboxService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentCommandListener {
    private final InboxService inboxService;

    @KafkaListener(
            topics = "${paycore.kafka.topics.payment-commands:payment-commands}",
            groupId = "${spring.kafka.consumer.group-id:payment-service}"
    )
    public void consumeMessage(ConsumerRecord<String, String> record) {

        log.info(
                "Received payment command: topic={}, partition={}, offset={}, key={}",
                record.topic(),
                record.partition(),
                record.offset(),
                record.key()
        );

        inboxService.register(
                record.topic(),
                record.value()
        );
    }
}
