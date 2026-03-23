package com.integration.test.concept9;

import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.mysql.MySQLContainer;

/**
 * ============================================================
 * CONCEPT 9 — Singleton Container Pattern (Abstract Base Class)
 * ============================================================
 *
 * PROBLEM
 * ────────
 * You have 10 repository test classes. Each uses @Testcontainers + @Container.
 * Every time Maven runs a new test class, should a new MySQL container start?
 *
 * With the DEFAULT approach: YES — Spring's test context caching means
 * the container is often restarted between test classes.
 *
 * SINGLETON PATTERN SOLUTION
 * ───────────────────────────
 * Declare the container as a static field in an abstract base class.
 * Because it's STATIC, Java guarantees it's initialized ONCE per JVM.
 * All subclasses share the SAME container instance.
 *
 * The container is started when the class is first loaded (static initializer).
 * Ryuk (Testcontainers' resource cleanup daemon) automatically stops it
 * when the JVM exits.
 *
 * CONTAINER REUSE (Optional Enhancement)
 * ────────────────────────────────────────
 * Add .withReuse(true) to the container AND create ~/.testcontainers.properties:
 *   testcontainers.reuse.enable=true
 *
 * With reuse enabled, Testcontainers will NOT stop the container after tests.
 * The NEXT test run will reuse the running container (identified by a hash of
 * its configuration). This dramatically speeds up local development.
 * Reuse is automatically disabled in CI environments.
 *
 * HOW TO USE THIS BASE CLASS
 * ───────────────────────────
 * @DataJpaTest
 * class MyRepositoryTest extends AbstractMySQLContainerBase {
 *     // Automatically gets MySQL configured via @DynamicPropertySource
 * }
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
public abstract class AbstractMySQLContainerBase {

    // Static field = ONE instance per JVM, shared across ALL subclasses
    static final MySQLContainer MYSQL;

    static {
        MYSQL = new MySQLContainer("mysql:8.0")
                .withDatabaseName("shared_testdb")
                .withUsername("testuser")
                .withPassword("testpassword")
                // .withReuse(true)  // Uncomment + set testcontainers.reuse.enable=true in ~/.testcontainers.properties
                ;
        MYSQL.start();  // Start explicitly here (no @Testcontainers extension needed)
        // Ryuk will stop the container when the JVM exits
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",      MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }
}
