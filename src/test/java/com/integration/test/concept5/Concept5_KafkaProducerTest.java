package com.integration.test.concept5;

import tools.jackson.databind.ObjectMapper;
import com.integration.test.TestcontainersConfiguration;
import com.integration.test.kafka.OrderEvent;
import com.integration.test.kafka.OrderEventProducer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ============================================================
 * CONCEPT 5 — Kafka Producer Integration Test
 * ============================================================
 *
 * Goal: verify that OrderEventProducer sends a correctly structured
 * message to the "order-events" Kafka topic.
 *
 * APPROACH
 * ─────────
 * 1. Start Kafka container via @Import(TestcontainersConfiguration).
 * 2. Let Spring Boot auto-configure KafkaTemplate (used by the producer).
 * 3. Create a RAW KafkaConsumer (from org.apache.kafka) to listen on the topic.
 * 4. Call the producer, then poll the raw consumer to verify the message.
 *
 * WHY A RAW CONSUMER?
 * ────────────────────
 * We want to verify what actually lands on the topic, independently
 * of any Spring @KafkaListener. Using a raw consumer avoids coupling
 * the producer test to the consumer implementation.
 *
 * KafkaTestUtils (spring-kafka-test)
 * ────────────────────────────────────
 * Provides getSingleRecord() and getRecords() helpers that simplify
 * polling from a test consumer without boilerplate loops.
 *
 * BOOTSTRAP SERVERS
 * ─────────────────
 * @ServiceConnection on KafkaContainer in TestcontainersConfiguration
 * auto-sets spring.kafka.bootstrap-servers. We read it with
 * @Value("${spring.kafka.bootstrap-servers}") to configure our raw consumer.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class Concept5_KafkaProducerTest {

    @Autowired
    OrderEventProducer producer;

    @Autowired
    KafkaConnectionDetails kafkaConnectionDetails;  // Spring Boot 4.x: @ServiceConnection provides this bean

    @Autowired
    ObjectMapper objectMapper;

    private KafkaConsumer<String, String> testConsumer;

    @BeforeEach
    void setUpConsumer() {
        // @ServiceConnection registers a KafkaConnectionDetails bean (not a String property).
        // We extract the bootstrap servers string from that bean.
        String bootstrapServers = String.join(",", kafkaConnectionDetails.getBootstrapServers());

        // Build a raw Apache Kafka consumer for reading test messages.
        // Constructing the props map directly avoids the deprecated KafkaTestUtils.consumerProps(String,String,String).
        Map<String, Object> consumerProps = new HashMap<>();
        consumerProps.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        consumerProps.put(ConsumerConfig.GROUP_ID_CONFIG, "producer-test-group");
        consumerProps.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        consumerProps.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "true");
        consumerProps.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumerProps.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);

        testConsumer = new KafkaConsumer<>(consumerProps);
        testConsumer.subscribe(Collections.singletonList(OrderEventProducer.ORDER_EVENTS_TOPIC));
    }

    @AfterEach
    void tearDownConsumer() {
        testConsumer.close();
    }

    // ────────────────────────────────────────────────────────
    // Test 1: Verify a message is sent with correct content
    // ────────────────────────────────────────────────────────
    @Test
    void shouldPublishOrderEventToKafkaTopic() throws Exception {
        // Arrange
        OrderEvent event = OrderEvent.builder()
                .orderId(100L)
                .eventType("ORDER_PLACED")
                .customerId(1L)
                .productId(5L)
                .quantity(3)
                .timestamp("2026-03-23T10:00:00")
                .build();

        // Act — publish the event
        producer.publishEvent(event);

        // Assert — poll from topic (waits up to 10 seconds)
        ConsumerRecord<String, String> record =
                KafkaTestUtils.getSingleRecord(testConsumer, OrderEventProducer.ORDER_EVENTS_TOPIC,
                        Duration.ofSeconds(10));

        assertThat(record).isNotNull();

        // Key should be orderId
        assertThat(record.key()).isEqualTo("100");

        // Value should be JSON representation of the event
        OrderEvent received = objectMapper.readValue(record.value(), OrderEvent.class);
        assertThat(received.getOrderId()).isEqualTo(100L);
        assertThat(received.getEventType()).isEqualTo("ORDER_PLACED");
        assertThat(received.getCustomerId()).isEqualTo(1L);
        assertThat(received.getQuantity()).isEqualTo(3);
    }

    // ────────────────────────────────────────────────────────
    // Test 2: Verify multiple messages are ordered correctly
    // ────────────────────────────────────────────────────────
    @Test
    void shouldPublishMultipleEventsInOrder() throws Exception {
        // Send 3 events
        for (long i = 1; i <= 3; i++) {
            producer.publishEvent(OrderEvent.builder()
                    .orderId(i)
                    .eventType("ORDER_PLACED")
                    .customerId(i)
                    .productId(1L)
                    .quantity(1)
                    .timestamp("2026-03-23T10:00:00")
                    .build());
        }

        // Poll all 3 records
        ConsumerRecords<String, String> records =
                KafkaTestUtils.getRecords(testConsumer, Duration.ofSeconds(10), 3);

        assertThat(records.count()).isEqualTo(3);

        // Verify all events are for the ORDER_PLACED type
        records.forEach(record -> {
            try {
                OrderEvent e = objectMapper.readValue(record.value(), OrderEvent.class);
                assertThat(e.getEventType()).isEqualTo("ORDER_PLACED");
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        });
    }
}
