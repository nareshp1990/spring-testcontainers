package com.integration.test.concept3;

import com.integration.test.entity.Order;
import com.integration.test.entity.OrderStatus;
import com.integration.test.entity.Product;
import com.integration.test.repository.OrderRepository;
import com.integration.test.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.mysql.MySQLContainer;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ============================================================
 * CONCEPT 3 — Repository Layer Test using @ServiceConnection
 * ============================================================
 *
 * This is the MODERN (Spring Boot 3.1+) approach.
 * Compare with Concept 2 which used @DynamicPropertySource.
 *
 * KEY DIFFERENCE vs Concept 2
 * ────────────────────────────
 * Concept 2: manually extract URL/user/pass from container and register them.
 *   @DynamicPropertySource
 *   static void config(DynamicPropertyRegistry r) {
 *       r.add("spring.datasource.url", mysql::getJdbcUrl);
 *       ...
 *   }
 *
 * Concept 3: just annotate the @Bean with @ServiceConnection.
 *   @Bean @ServiceConnection
 *   MySQLContainer<?> mysql() { return new MySQLContainer<>("mysql:8.0"); }
 *
 * Spring Boot inspects the Container type at startup, detects it's a MySQLContainer,
 * and automatically extracts all required connection properties.
 * No @DynamicPropertySource, no manual property mapping needed.
 *
 * HOW @ServiceConnection WORKS INTERNALLY
 * ─────────────────────────────────────────
 * Spring Boot 3.1+ ships ContainerConnectionDetailsFactory implementations
 * for many containers (MySQL, Kafka, Redis, etc.).
 * When it finds a @Bean annotated with @ServiceConnection, it:
 *   1. Identifies the container type
 *   2. Instantiates the matching ConnectionDetails factory
 *   3. Registers auto-configuration properties before context refresh
 *
 * NESTED @TestConfiguration
 * ──────────────────────────
 * Using a static nested @TestConfiguration keeps the container scoped
 * to this test class. It's an alternative to a shared TestcontainersConfiguration.java.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(Concept3_ServiceConnectionTest.MySqlContainerConfig.class)
class Concept3_ServiceConnectionTest {

    // ── Nested test config provides the container via @ServiceConnection ──
    @TestConfiguration(proxyBeanMethods = false)
    static class MySqlContainerConfig {

        @Bean
        @ServiceConnection                    // ← no @DynamicPropertySource needed
        MySQLContainer mysqlContainer() {
            return new MySQLContainer("mysql:8.0")
                    .withDatabaseName("orderdb")
                    .withUsername("testuser")
                    .withPassword("testpassword");
        }
    }

    @Autowired
    ProductRepository productRepository;

    @Autowired
    OrderRepository orderRepository;

    @Test
    void shouldSaveAndRetrieveProduct() {
        Product laptop = productRepository.save(Product.builder()
                .name("ThinkPad X1")
                .price(new BigDecimal("1499.00"))
                .stockQuantity(20)
                .build());

        assertThat(laptop.getId()).isNotNull();
        assertThat(productRepository.findById(laptop.getId())).isPresent();
    }

    @Test
    void shouldFindOrdersByCustomerId() {
        // First persist a product so FK constraint is satisfied in a real DB
        Product product = productRepository.save(Product.builder()
                .name("Widget")
                .price(BigDecimal.TEN)
                .stockQuantity(100)
                .build());

        orderRepository.save(Order.builder()
                .customerId(1L)
                .productId(product.getId())
                .quantity(2)
                .status(OrderStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .build());

        orderRepository.save(Order.builder()
                .customerId(1L)
                .productId(product.getId())
                .quantity(3)
                .status(OrderStatus.COMPLETED)
                .createdAt(LocalDateTime.now())
                .build());

        List<Order> orders = orderRepository.findByCustomerId(1L);
        assertThat(orders).hasSize(2);
    }

    @Test
    void shouldCountOrdersByStatus() {
        Product p = productRepository.save(Product.builder()
                .name("Gadget").price(BigDecimal.ONE).stockQuantity(5).build());

        orderRepository.save(Order.builder().customerId(99L).productId(p.getId())
                .quantity(1).status(OrderStatus.PENDING).createdAt(LocalDateTime.now()).build());
        orderRepository.save(Order.builder().customerId(99L).productId(p.getId())
                .quantity(1).status(OrderStatus.PENDING).createdAt(LocalDateTime.now()).build());
        orderRepository.save(Order.builder().customerId(99L).productId(p.getId())
                .quantity(1).status(OrderStatus.COMPLETED).createdAt(LocalDateTime.now()).build());

        assertThat(orderRepository.countByStatus(OrderStatus.PENDING)).isEqualTo(2);
        assertThat(orderRepository.countByStatus(OrderStatus.COMPLETED)).isEqualTo(1);
    }
}
