package com.getquer.paycore.transfer_service;


import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    @Bean
    public NewTopic paymentCommandsTopic(){
        return TopicBuilder.name("payment-commands")
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic paymentResultsTopic(){
        return TopicBuilder.name("payment-results")
                .partitions(3)
                .replicas(1)
                .build();
    }
}
