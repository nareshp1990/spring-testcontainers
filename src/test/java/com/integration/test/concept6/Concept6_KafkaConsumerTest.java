package com.integration.test.concept6;

import tools.jackson.databind.ObjectMapper;
import com.integration.test.TestcontainersConfiguration;
import com.integration.test.entity.Order;
import com.integration.test.entity.OrderStatus;
import com.integration.test.entity.Product;
import com.integration.test.kafka.OrderEvent;
import com.integration.test.kafka.OrderEventConsumer;
import com.integration.test.kafka.OrderEventProducer;
import com.integration.test.repository.OrderRepository;
import com.integration.test.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * ============================================================
 * CONCEPT 6 — Kafka Consumer Integration Test
 * ============================================================
 *
 * Goal: verify that OrderEventConsumer correctly processes a Kafka
 * message and updates the Order status in MySQL.
 *
 * THE ASYNC TESTING PROBLEM
 * ──────────────────────────
 * Kafka consumption is ASYNCHRONOUS. When we send a message, the
 * consumer processes it on a different thread. We cannot simply
 * assert immediately — the message may not have been processed yet.
 *
 * TWO SOLUTIONS DEMONSTRATED HERE
 * ─────────────────────────────────
 * 1. CountDownLatch (in OrderEventConsumer)
 *    The consumer calls latch.countDown() after each message.
 *    The test calls latch.await(timeout) to block until processing completes.
 *
 * 2. Awaitility
 *    A library for polling assertions. You define WHAT to assert and HOW LONG
 *    to keep trying. It retries the assertion every 100ms until it passes or
 *    times out. More idiomatic for complex async scenarios.
 *
 * IMPORTANT TEST SETUP
 * ─────────────────────
 * We reset the latch before each test with consumer.resetLatch(1).
 * Without this, a latch from a previous test (already at 0) would
 * cause await() to return immediately without waiting.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class Concept6_KafkaConsumerTest {

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    OrderEventConsumer orderEventConsumer;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        // Reset latch so each test gets a fresh countdown
        orderEventConsumer.resetLatch(1);
        // Clear the last event so test 3 (malformed message) can assert null state
        orderEventConsumer.clearLastReceivedEvent();
        orderRepository.deleteAll();
        productRepository.deleteAll();
    }

    // ────────────────────────────────────────────────────────
    // Test 1: Consumer receives message (CountDownLatch approach)
    // ────────────────────────────────────────────────────────
    @Test
    void shouldConsumeMessageUsingCountDownLatch() throws Exception {
        // Arrange: persist an order in PENDING state
        Product product = productRepository.save(Product.builder()
                .name("Keyboard").price(BigDecimal.valueOf(150)).stockQuantity(10).build());

        Order order = orderRepository.save(Order.builder()
                .customerId(1L)
                .productId(product.getId())
                .quantity(1)
                .status(OrderStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .build());

        // Build the event JSON
        OrderEvent event = OrderEvent.builder()
                .orderId(order.getId())
                .eventType("ORDER_PLACED")
                .customerId(1L)
                .productId(product.getId())
                .quantity(1)
                .timestamp(LocalDateTime.now().toString())
                .build();
        String json = objectMapper.writeValueAsString(event);

        // Act: send directly to Kafka topic (bypassing the producer bean)
        kafkaTemplate.send(OrderEventProducer.ORDER_EVENTS_TOPIC,
                String.valueOf(order.getId()), json);

        // Wait for consumer to process (CountDownLatch approach)
        boolean consumed = orderEventConsumer.getLatch().await(10, TimeUnit.SECONDS);
        assertThat(consumed).isTrue();

        // Assert: event was received
        assertThat(orderEventConsumer.getLastReceivedEvent()).isNotNull();
        assertThat(orderEventConsumer.getLastReceivedEvent().getOrderId()).isEqualTo(order.getId());
    }

    // ────────────────────────────────────────────────────────
    // Test 2: Consumer updates DB (Awaitility approach)
    // ────────────────────────────────────────────────────────
    @Test
    void shouldUpdateOrderStatusAfterConsumingEvent() throws Exception {
        // Arrange
        Product product = productRepository.save(Product.builder()
                .name("Mouse").price(BigDecimal.valueOf(60)).stockQuantity(20).build());

        Order order = orderRepository.save(Order.builder()
                .customerId(2L)
                .productId(product.getId())
                .quantity(2)
                .status(OrderStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .build());

        // Build the ORDER_PLACED event
        OrderEvent event = OrderEvent.builder()
                .orderId(order.getId())
                .eventType("ORDER_PLACED")
                .customerId(2L)
                .productId(product.getId())
                .quantity(2)
                .timestamp(LocalDateTime.now().toString())
                .build();

        // Act: publish to Kafka
        kafkaTemplate.send(OrderEventProducer.ORDER_EVENTS_TOPIC,
                String.valueOf(order.getId()), objectMapper.writeValueAsString(event));

        // Assert: use Awaitility to poll until the DB is updated
        // Retries every 500ms, fails if not satisfied within 10 seconds
        await()
                .atMost(10, TimeUnit.SECONDS)
                .pollInterval(500, TimeUnit.MILLISECONDS)
                .untilAsserted(() -> {
                    Order updated = orderRepository.findById(order.getId()).orElseThrow();
                    assertThat(updated.getStatus()).isEqualTo(OrderStatus.PROCESSING);
                });
    }

    // ────────────────────────────────────────────────────────
    // Test 3: Consumer handles malformed message gracefully
    // ────────────────────────────────────────────────────────
    @Test
    void shouldHandleMalformedMessageWithoutCrashing() throws Exception {
        // Send invalid JSON — consumer should log error but not throw
        kafkaTemplate.send(OrderEventProducer.ORDER_EVENTS_TOPIC, "99", "not-valid-json");

        // Latch still counts down (finally block in consumer)
        boolean consumed = orderEventConsumer.getLatch().await(10, TimeUnit.SECONDS);
        assertThat(consumed).isTrue();

        // lastReceivedEvent stays null (deserialization failed)
        assertThat(orderEventConsumer.getLastReceivedEvent()).isNull();
    }
}
