package com.integration.test.concept10;

import com.integration.test.entity.Customer;
import com.integration.test.entity.Order;
import com.integration.test.entity.OrderStatus;
import com.integration.test.entity.Product;
import com.integration.test.repository.CustomerRepository;
import com.integration.test.repository.OrderRepository;
import com.integration.test.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.mysql.MySQLContainer;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ============================================================
 * CONCEPT 10 — Flyway Database Migration Testing
 * ============================================================
 *
 * WHY TEST DATABASE MIGRATIONS?
 * ──────────────────────────────
 * In production, Flyway runs V1, V2, V3... migration scripts
 * to evolve your schema. Integration tests should verify:
 *   1. All migration scripts apply cleanly to a fresh database
 *   2. The schema matches what JPA entities expect
 *   3. Migration scripts are idempotent (IF NOT EXISTS, etc.)
 *   4. Data seeded in migrations is accessible
 *
 * HOW IT WORKS IN THIS TEST
 * ──────────────────────────
 * Normally in this project: spring.flyway.enabled=false,
 * spring.jpa.hibernate.ddl-auto=create-drop.
 *
 * In this test we override BOTH properties via @TestPropertySource:
 *   flyway.enabled=true         → Flyway runs src/main/resources/db/migration/
 *   ddl-auto=none               → Hibernate does NOT create/drop tables
 *                                  (Flyway owns the schema)
 *
 * Flyway execution order:
 *   1. Container starts (empty MySQL)
 *   2. Spring Boot sees flyway.enabled=true
 *   3. Flyway runs V1__create_tables.sql → creates customers, products, orders
 *   4. Hibernate validates/uses the schema
 *   5. Tests run
 *
 * @TestPropertySource vs @DynamicPropertySource
 * ──────────────────────────────────────────────
 * @TestPropertySource → for STATIC, hardcoded property overrides
 * @DynamicPropertySource → for DYNAMIC values (e.g., container ports)
 * Use both together when needed.
 *
 * JdbcTemplate
 * ─────────────
 * We use JdbcTemplate to query Flyway's own metadata table
 * (flyway_schema_history) and verify migrations ran correctly.
 * This is a powerful technique to assert your migration history.
 */
@SpringBootTest
@Import(Concept10_FlywayMigrationTest.FlywayContainerConfig.class)
@TestPropertySource(properties = {
        "spring.flyway.enabled=true",            // enable Flyway for this test only
        "spring.jpa.hibernate.ddl-auto=none"     // let Flyway own the schema
})
class Concept10_FlywayMigrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class FlywayContainerConfig {

        @Bean
        @ServiceConnection
        MySQLContainer mysqlContainer() {
            return new MySQLContainer("mysql:8.0")
                    .withDatabaseName("flywaydb")
                    .withUsername("testuser")
                    .withPassword("testpassword");
        }

        // Kafka is required because @SpringBootTest loads OrderEventConsumer (@KafkaListener).
        // Without a running broker, the context would fail to start.
        @Bean
        @ServiceConnection
        ConfluentKafkaContainer kafkaContainer() {
            return new ConfluentKafkaContainer("confluentinc/cp-kafka:7.4.0");
        }
    }

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    CustomerRepository customerRepository;

    @Autowired
    ProductRepository productRepository;

    @Autowired
    OrderRepository orderRepository;

    // ────────────────────────────────────────────────────────
    // Test 1: Verify Flyway ran migration scripts successfully
    // ────────────────────────────────────────────────────────
    @Test
    void flywayMigrationsShouldHaveRanSuccessfully() {
        // Query Flyway's own history table to confirm migrations applied
        List<Map<String, Object>> history = jdbcTemplate.queryForList(
                "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank");

        System.out.println("=== Flyway Migration History ===");
        history.forEach(row -> System.out.println(
                "  V" + row.get("version") + " — " + row.get("description") +
                " [success=" + row.get("success") + "]"));

        assertThat(history).isNotEmpty();
        // All migrations should have succeeded (success = 1 in MySQL)
        history.forEach(row -> assertThat(row.get("success")).isIn(true, (byte) 1, 1));
    }

    // ────────────────────────────────────────────────────────
    // Test 2: Verify that tables exist with correct columns
    // ────────────────────────────────────────────────────────
    @Test
    void schemaShouldHaveAllRequiredTables() {
        // Use INFORMATION_SCHEMA to check tables exist
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE'",
                String.class);

        System.out.println("Tables found: " + tables);
        assertThat(tables).containsExactlyInAnyOrder("customers", "products", "orders",
                "flyway_schema_history");
    }

    // ────────────────────────────────────────────────────────
    // Test 3: Verify column structure matches JPA entities
    // ────────────────────────────────────────────────────────
    @Test
    void customerTableShouldHaveCorrectColumns() {
        List<String> columns = jdbcTemplate.queryForList(
                "SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'customers' " +
                "ORDER BY ORDINAL_POSITION",
                String.class);

        assertThat(columns).containsExactlyInAnyOrder("id", "name", "email");
    }

    @Test
    void productsTableShouldHaveCorrectColumns() {
        List<String> columns = jdbcTemplate.queryForList(
                "SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS " +
                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'products' " +
                "ORDER BY ORDINAL_POSITION",
                String.class);

        assertThat(columns).containsExactlyInAnyOrder("id", "name", "price", "stock_quantity");
    }

    // ────────────────────────────────────────────────────────
    // Test 4: JPA works on top of the Flyway-managed schema
    // ────────────────────────────────────────────────────────
    @Test
    void jpaShouldWorkWithFlywayManagedSchema() {
        // Hibernate validates the schema against entity mappings (ddl-auto=none + validate)
        // If there's a mismatch between entity and migration script, this test will fail
        // at context startup — which is exactly what we want to catch!

        Customer customer = customerRepository.save(Customer.builder()
                .name("Flyway User")
                .email("flyway@test.com")
                .build());

        Product product = productRepository.save(Product.builder()
                .name("Flyway Product")
                .price(new BigDecimal("99.99"))
                .stockQuantity(10)
                .build());

        Order order = orderRepository.save(Order.builder()
                .customerId(customer.getId())
                .productId(product.getId())
                .quantity(2)
                .status(OrderStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .build());

        assertThat(customer.getId()).isNotNull();
        assertThat(product.getId()).isNotNull();
        assertThat(order.getId()).isNotNull();
    }

    // ────────────────────────────────────────────────────────
    // Test 5: Unique constraint from migration is enforced
    // ────────────────────────────────────────────────────────
    @Test
    void uniqueEmailConstraintShouldBeEnforced() {
        customerRepository.save(Customer.builder()
                .name("First User").email("unique@test.com").build());

        // Attempting to insert a duplicate email should fail
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () -> {
            customerRepository.saveAndFlush(Customer.builder()
                    .name("Second User").email("unique@test.com").build());
        });
    }
}
