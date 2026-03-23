package com.integration.test;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * ============================================================
 * SHARED TEST CONFIGURATION  (Concept 3 / 4 / 5 / 6 / 7)
 * ============================================================
 *
 * @TestConfiguration — a @Configuration class that only applies in tests.
 * proxyBeanMethods = false → Spring does NOT proxy @Bean methods (faster startup).
 * @ServiceConnection — Spring Boot 3.1+ annotation.
 * It reads container metadata (URL, port, credentials) and automatically
 * registers Spring datasource / kafka properties so you do NOT need
 * @DynamicPropertySource. This is the modern, preferred approach.
 * <p>
 * How it works internally:
 * Spring Boot's ServiceConnectionContextCustomizer calls container.getJdbcUrl(),
 * getUsername(), getPassword() and registers them as spring.datasource.* properties
 * before the ApplicationContext is refreshed.
 * <p>
 * Usage in tests:
 * @Import(TestcontainersConfiguration.class)
 * @SpringBootTest class MyTest { ... }
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    /**
     * Starts a real MySQL 8.0 container.
     *
     * @ServiceConnection auto-configures:
     * spring.datasource.url, username, password, driver-class-name
     */
    @Bean
    @ServiceConnection
    MySQLContainer mysqlContainer() {
        return new MySQLContainer(DockerImageName.parse("mysql:8.0"))
                .withDatabaseName("orderdb")
                .withUsername("testuser")
                .withPassword("testpassword");
    }

    /**
     * Starts a real Apache Kafka (native) container.
     *
     * @ServiceConnection auto-configures:
     * spring.kafka.bootstrap-servers
     */
    @Bean
    @ServiceConnection
    ConfluentKafkaContainer confluentKafkaContainer() {
        return new ConfluentKafkaContainer("confluentinc/cp-kafka:7.4.0");
    }
}
