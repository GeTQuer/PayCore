package com.getquer.paycore.payment_service;

import com.getquer.paycore.payment_service.testing.AccountFixtures;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
@Import(AccountFixtures.class)
public class TestcontainersConfiguration {

    @Bean
    DynamicPropertyRegistrar disableExternalKafkaListener() {
        return registry -> registry.add("spring.kafka.listener.auto-startup", () -> false);
    }

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:17")).withDatabaseName("paycore_test");
    }
}
