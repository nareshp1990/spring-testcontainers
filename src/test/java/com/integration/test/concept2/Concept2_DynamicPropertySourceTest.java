package com.integration.test.concept2;

import com.integration.test.entity.Customer;
import com.integration.test.entity.Product;
import com.integration.test.repository.CustomerRepository;
import com.integration.test.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ============================================================
 * CONCEPT 2 — Repository Layer Test using @DynamicPropertySource
 * ============================================================
 * <p>
 * This is the CLASSIC (pre-Spring Boot 3.1) approach for connecting
 * a Testcontainers container to the Spring ApplicationContext.
 * <p>
 * KEY ANNOTATIONS
 * ──────────────
 *
 * @DataJpaTest A Spring Boot test slice that loads ONLY JPA-related beans:
 * - EntityManager, DataSource, JPA repositories
 * - Does NOT load @Service, @Controller, Kafka beans etc.
 * By default it replaces the datasource with an embedded H2 database.
 * @AutoConfigureTestDatabase(replace = NONE)
 * Tells Spring Boot NOT to replace our datasource.
 * Without this, @DataJpaTest would ignore our MySQL container
 * and use H2 instead.
 * @DynamicPropertySource A STATIC method that runs BEFORE the ApplicationContext is created.
 * We use the DynamicPropertyRegistry to tell Spring Boot:
 * "use mysqlContainer.getJdbcUrl() as spring.datasource.url"
 * This bridges the container (which picks a random port) to
 * Spring's property system.
 * @Testcontainers + @Container
 * Same as Concept 1 — extension manages the container lifecycle.
 * <p>
 * FLOW
 * ────
 * 1. @Testcontainers starts mysql container
 * 2. @DynamicPropertySource reads container's URL, username, password
 * and registers them into Spring's Environment
 * 3. @DataJpaTest creates ApplicationContext with THOSE properties
 * 4. Test methods run against real MySQL
 * 5. Container is stopped after all tests
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)  // (1) don't use H2
@Testcontainers
class Concept2_DynamicPropertySourceTest {

    @Container
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0")
            .withDatabaseName("testdb")
            .withUsername("testuser")
            .withPassword("testpassword");

    /**
     * (2) Bridge container → Spring properties.
     * <p>
     * This method is called ONCE before Spring's context is created.
     * The lambda is evaluated lazily at property resolution time,
     * which is why the container is already started when it runs.
     */
    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", mysql::getJdbcUrl);
        registry.add("spring.datasource.username", mysql::getUsername);
        registry.add("spring.datasource.password", mysql::getPassword);
        // spring.datasource.driver-class-name is inferred from the JDBC URL prefix
    }

    @Autowired
    CustomerRepository customerRepository;

    @Autowired
    ProductRepository productRepository;

    // ─── Customer repository tests ────────────────────────────────────

    @Test
    void shouldSaveAndFindCustomer() {
        Customer customer = Customer.builder()
                .name("Alice Smith")
                .email("alice@example.com")
                .build();

        Customer saved = customerRepository.save(customer);

        assertThat(saved.getId()).isNotNull();
        Optional<Customer> found = customerRepository.findById(saved.getId());
        assertThat(found).isPresent();
        assertThat(found.get().getName()).isEqualTo("Alice Smith");
    }

    @Test
    void shouldFindCustomerByEmail() {
        customerRepository.save(Customer.builder()
                .name("Bob Jones")
                .email("bob@example.com")
                .build());

        Optional<Customer> found = customerRepository.findByEmail("bob@example.com");
        assertThat(found).isPresent();
        assertThat(found.get().getName()).isEqualTo("Bob Jones");
    }

    @Test
    void shouldReturnEmptyForNonexistentEmail() {
        Optional<Customer> found = customerRepository.findByEmail("ghost@example.com");
        assertThat(found).isEmpty();
    }

    // ─── Product repository tests ────────────────────────────────────

    @Test
    void shouldSaveAndFindProduct() {
        Product product = Product.builder()
                .name("MacBook Pro")
                .price(new BigDecimal("2499.99"))
                .stockQuantity(10)
                .build();

        Product saved = productRepository.save(product);
        assertThat(saved.getId()).isNotNull();

        Optional<Product> found = productRepository.findById(saved.getId());
        assertThat(found).isPresent();
        assertThat(found.get().getPrice()).isEqualByComparingTo(new BigDecimal("2499.99"));
    }

    @Test
    void shouldFindOnlyProductsInStock() {
        productRepository.save(Product.builder().name("In Stock Item")
                .price(BigDecimal.TEN).stockQuantity(5).build());
        productRepository.save(Product.builder().name("Out of Stock Item")
                .price(BigDecimal.ONE).stockQuantity(0).build());

        List<Product> inStock = productRepository.findByStockQuantityGreaterThan(0);

        assertThat(inStock).hasSize(1);
        assertThat(inStock.get(0).getName()).isEqualTo("In Stock Item");
    }
}
