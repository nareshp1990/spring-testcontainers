package com.integration.test.concept4;

import tools.jackson.databind.ObjectMapper;
import com.integration.test.TestcontainersConfiguration;
import com.integration.test.dto.CreateOrderRequest;
import com.integration.test.dto.OrderResponse;
import com.integration.test.entity.Product;
import com.integration.test.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.*;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ============================================================
 * CONCEPT 4 — Full REST API Integration Test
 * ============================================================
 *
 * @SpringBootTest(webEnvironment = RANDOM_PORT)
 *   Loads the FULL ApplicationContext (all beans: controllers, services,
 *   repositories, Kafka consumers, etc.).
 *   Starts an embedded web server on a random free port.
 *   This is a TRUE integration test — it exercises the entire stack.
 *
 * @Import(TestcontainersConfiguration.class)
 *   Pulls in our shared container config (MySQL + Kafka via @ServiceConnection).
 *   Both containers start before the Spring context is refreshed.
 *
 * TestRestTemplate
 *   Spring Boot provides a TestRestTemplate bean automatically when
 *   webEnvironment = RANDOM_PORT. It auto-targets localhost:<random-port>.
 *   Use it instead of MockMvc when you want to make REAL HTTP calls.
 *
 * WHAT THIS TESTS
 * ───────────────
 *   POST /api/products   → creates product in MySQL
 *   POST /api/orders     → creates order, deducts stock, sends Kafka event
 *   GET  /api/orders/{id} → reads persisted order from MySQL
 *
 * TRADEOFFS vs @DataJpaTest
 * ─────────────────────────
 *   @DataJpaTest (Concepts 2/3) → fast, but only tests repository layer.
 *   @SpringBootTest (this)      → slower startup, but tests the whole stack.
 *   Use @DataJpaTest for exhaustive query tests, @SpringBootTest for
 *   end-to-end flows.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@AutoConfigureTestRestTemplate
class Concept4_RestApiIntegrationTest {

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    ObjectMapper objectMapper;

    @BeforeEach
    void cleanUp() {
        // Each test starts with a clean product table.
        // @Transactional does NOT work with RANDOM_PORT (separate thread),
        // so manual cleanup is required for REST-layer tests.
        productRepository.deleteAll();
    }

    // ────────────────────────────────────────────────────────
    // Test 1: Create a product via REST
    // ────────────────────────────────────────────────────────
    @Test
    void shouldCreateProductViaRestApi() {
        Product request = Product.builder()
                .name("Sony WH-1000XM5")
                .price(new BigDecimal("349.99"))
                .stockQuantity(50)
                .build();

        ResponseEntity<Product> response = restTemplate.postForEntity(
                "/api/products", request, Product.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getId()).isNotNull();
        assertThat(response.getBody().getName()).isEqualTo("Sony WH-1000XM5");
    }

    // ────────────────────────────────────────────────────────
    // Test 2: Get all products via REST
    // ────────────────────────────────────────────────────────
    @Test
    void shouldReturnAllProducts() {
        // Arrange: create product via API
        restTemplate.postForEntity("/api/products",
                Product.builder().name("iPad").price(BigDecimal.valueOf(799)).stockQuantity(30).build(),
                Product.class);
        restTemplate.postForEntity("/api/products",
                Product.builder().name("iPhone").price(BigDecimal.valueOf(999)).stockQuantity(20).build(),
                Product.class);

        // Act
        ResponseEntity<Product[]> response = restTemplate.getForEntity("/api/products", Product[].class);

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).hasSize(2);
    }

    // ────────────────────────────────────────────────────────
    // Test 3: Full order creation flow via REST
    // ────────────────────────────────────────────────────────
    @Test
    void shouldCreateOrderAndReturnOrderResponse() {
        // Arrange: create a product first
        ResponseEntity<Product> productResponse = restTemplate.postForEntity("/api/products",
                Product.builder().name("AirPods Pro")
                        .price(BigDecimal.valueOf(249)).stockQuantity(10).build(),
                Product.class);
        Long productId = productResponse.getBody().getId();

        // Act: place an order
        CreateOrderRequest orderRequest = new CreateOrderRequest(42L, productId, 2);
        ResponseEntity<OrderResponse> orderResponse = restTemplate.postForEntity(
                "/api/orders", orderRequest, OrderResponse.class);

        // Assert: HTTP 201 + valid body
        assertThat(orderResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(orderResponse.getBody()).isNotNull();
        assertThat(orderResponse.getBody().getId()).isNotNull();
        assertThat(orderResponse.getBody().getCustomerId()).isEqualTo(42L);
        assertThat(orderResponse.getBody().getQuantity()).isEqualTo(2);
        assertThat(orderResponse.getBody().getStatus()).isEqualTo("PENDING");
    }

    // ────────────────────────────────────────────────────────
    // Test 4: Get order by ID
    // ────────────────────────────────────────────────────────
    @Test
    void shouldRetrieveOrderById() {
        // Create product and order
        Product product = restTemplate.postForEntity("/api/products",
                Product.builder().name("Desk").price(BigDecimal.valueOf(599)).stockQuantity(5).build(),
                Product.class).getBody();

        OrderResponse created = restTemplate.postForEntity("/api/orders",
                new CreateOrderRequest(7L, product.getId(), 1),
                OrderResponse.class).getBody();

        // Retrieve by ID
        ResponseEntity<OrderResponse> fetched = restTemplate.getForEntity(
                "/api/orders/" + created.getId(), OrderResponse.class);

        assertThat(fetched.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fetched.getBody().getId()).isEqualTo(created.getId());
    }
}
