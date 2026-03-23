package com.integration.test.concept7;

import com.integration.test.TestcontainersConfiguration;
import com.integration.test.dto.CreateOrderRequest;
import com.integration.test.dto.OrderResponse;
import com.integration.test.entity.OrderStatus;
import com.integration.test.entity.Product;
import com.integration.test.kafka.OrderEventConsumer;
import com.integration.test.repository.OrderRepository;
import com.integration.test.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * ============================================================
 * CONCEPT 7 — Full End-to-End Test (MySQL + Kafka)
 * ============================================================
 *
 * This is the crown jewel of integration testing with Testcontainers.
 * Both MySQL and Kafka containers run simultaneously, and we test
 * the COMPLETE user journey:
 *
 *   [HTTP POST /api/orders]
 *       → OrderController
 *       → OrderService (deducts stock in MySQL)
 *       → OrderEventProducer (sends "ORDER_PLACED" to Kafka)
 *       → OrderEventConsumer (reads from Kafka, updates status in MySQL)
 *   [HTTP GET /api/orders/{id}]
 *       → Returns order with status = PROCESSING (updated by consumer)
 *
 * Both containers are started ONCE for the test class (shared @Bean lifecycle
 * in TestcontainersConfiguration). This is efficient because starting
 * two containers per test would be prohibitively slow.
 *
 * PATTERN: Arrange → Act → Async-Assert
 * ──────────────────────────────────────
 * Because the status change is driven by an async Kafka consumer,
 * we use Awaitility to poll the database until the status changes.
 * This is the standard pattern for testing async side effects.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@AutoConfigureTestRestTemplate
class Concept7_FullEndToEndTest {

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    OrderEventConsumer orderEventConsumer;

    @BeforeEach
    void setUp() {
        orderEventConsumer.resetLatch(1);
        orderRepository.deleteAll();
        productRepository.deleteAll();
    }

    /**
     * Full happy-path:
     * 1. Product created
     * 2. Order placed via HTTP
     * 3. Kafka consumer processes the event (async)
     * 4. Order status changes to PROCESSING in MySQL
     * 5. GET /orders/{id} returns PROCESSING status
     */
    @Test
    void fullOrderPlacementFlow_shouldUpdateStatusViaKafka() throws Exception {
        // ── ARRANGE: create a product ─────────────────────────────────
        ResponseEntity<Product> productResp = restTemplate.postForEntity(
                "/api/products",
                Product.builder()
                        .name("Mechanical Keyboard")
                        .price(new BigDecimal("199.99"))
                        .stockQuantity(25)
                        .build(),
                Product.class);

        assertThat(productResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Long productId = productResp.getBody().getId();

        // ── ACT: place an order via HTTP ──────────────────────────────
        ResponseEntity<OrderResponse> orderResp = restTemplate.postForEntity(
                "/api/orders",
                new CreateOrderRequest(10L, productId, 3),
                OrderResponse.class);

        assertThat(orderResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Long orderId = orderResp.getBody().getId();

        // Order is initially PENDING (set synchronously by OrderService)
        assertThat(orderResp.getBody().getStatus()).isEqualTo("PENDING");

        // ── ASYNC ASSERT: wait for Kafka consumer to update status ────
        // The consumer listens on "order-events" and changes status to PROCESSING.
        // We poll the DB every 500ms, giving it up to 15 seconds.
        await()
                .atMost(15, TimeUnit.SECONDS)
                .pollInterval(500, TimeUnit.MILLISECONDS)
                .untilAsserted(() -> {
                    ResponseEntity<OrderResponse> updated = restTemplate.getForEntity(
                            "/api/orders/" + orderId, OrderResponse.class);
                    assertThat(updated.getBody().getStatus()).isEqualTo("PROCESSING");
                });
    }

    /**
     * Verify stock is reduced atomically when an order is placed.
     * This purely tests the DB-side of OrderService without Kafka involvement.
     */
    @Test
    void shouldReduceProductStockWhenOrderIsPlaced() {
        // Create product with 10 items in stock
        Product product = restTemplate.postForEntity("/api/products",
                Product.builder().name("USB Hub").price(BigDecimal.valueOf(49)).stockQuantity(10).build(),
                Product.class).getBody();

        // Place order for 4 items
        restTemplate.postForEntity("/api/orders",
                new CreateOrderRequest(20L, product.getId(), 4),
                OrderResponse.class);

        // Stock should now be 6
        Product updated = restTemplate.getForEntity(
                "/api/products/" + product.getId(), Product.class).getBody();
        assertThat(updated.getStockQuantity()).isEqualTo(6);
    }

    /**
     * Verify that OrderService rejects orders when stock is insufficient.
     */
    @Test
    void shouldRejectOrderWhenInsufficientStock() {
        Product product = restTemplate.postForEntity("/api/products",
                Product.builder().name("Rare Item").price(BigDecimal.valueOf(999)).stockQuantity(1).build(),
                Product.class).getBody();

        // Try to order 5 when only 1 is in stock
        ResponseEntity<String> response = restTemplate.postForEntity("/api/orders",
                new CreateOrderRequest(30L, product.getId(), 5),
                String.class);

        // Spring Boot returns 500 for unhandled RuntimeException by default
        assertThat(response.getStatusCode().is5xxServerError()).isTrue();

        // Stock should remain unchanged
        Product unchanged = restTemplate.getForEntity(
                "/api/products/" + product.getId(), Product.class).getBody();
        assertThat(unchanged.getStockQuantity()).isEqualTo(1);
    }

    /**
     * Test customer's order history — multiple orders for same customer.
     */
    @Test
    void shouldReturnAllOrdersForCustomer() {
        Product p1 = restTemplate.postForEntity("/api/products",
                Product.builder().name("Monitor").price(BigDecimal.valueOf(399)).stockQuantity(5).build(),
                Product.class).getBody();
        Product p2 = restTemplate.postForEntity("/api/products",
                Product.builder().name("Webcam").price(BigDecimal.valueOf(89)).stockQuantity(8).build(),
                Product.class).getBody();

        Long customerId = 99L;
        restTemplate.postForEntity("/api/orders", new CreateOrderRequest(customerId, p1.getId(), 1), OrderResponse.class);
        restTemplate.postForEntity("/api/orders", new CreateOrderRequest(customerId, p2.getId(), 2), OrderResponse.class);

        ResponseEntity<OrderResponse[]> orders = restTemplate.getForEntity(
                "/api/orders/customer/" + customerId, OrderResponse[].class);

        assertThat(orders.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(orders.getBody()).hasSize(2);
    }
}
