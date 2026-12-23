package com.getquer.paycore.notification_service.notification.consumer;

import com.getquer.paycore.contracts.PaymentResult;
import com.getquer.paycore.notification_service.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentResultListener {
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    @KafkaListener(
            topics = "${paycore.kafka.topics.payment-results:payment-results}",
            groupId = "${spring.kafka.consumer.group-id:notification-service}"
    )
    public void consume(ConsumerRecord<String, String> record){
        PaymentResult result = objectMapper.readValue(
                record.value(), PaymentResult.class
        );
        if (result == null) {
            throw new IllegalArgumentException("Пустой результат платежа");
        }
        log.debug("Получен результат платежа: eventId={}", result.eventId());
        notificationService.execute(result);
    }
}
