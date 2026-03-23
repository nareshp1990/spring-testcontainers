package com.integration.test.concept1;

import org.junit.jupiter.api.Test;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ============================================================
 * CONCEPT 1 — Core Testcontainers API (No Spring Context)
 * ============================================================
 *
 * This test teaches you the raw Testcontainers API before mixing in Spring Boot.
 * There is NO @SpringBootTest — just pure JUnit 5 + Testcontainers.
 *
 * KEY ANNOTATIONS
 * ──────────────
 * @Testcontainers
 *   Activates the JUnit 5 Testcontainers extension.
 *   The extension scans for @Container fields and manages their lifecycle.
 *
 * @Container
 *   Marks a container field for the extension to manage.
 *   - STATIC field  → container is shared across ALL test methods (started once,
 *                      stopped once). Faster but tests share state.
 *   - Instance field → container is started/stopped for EACH test method.
 *                      Slower but fully isolated.
 *
 * CONTAINER LIFECYCLE (static field)
 * ───────────────────────────────────
 *   @BeforeAll  → extension starts the container
 *   @Test 1     → runs against the container
 *   @Test 2     → runs against the SAME container (not restarted)
 *   @AfterAll   → extension stops & removes the container
 *
 * WHY NO APPLICATION.YAML NEEDED?
 * ────────────────────────────────
 *   We connect via raw JDBC using mysqlContainer.getJdbcUrl().
 *   The container chooses a RANDOM ephemeral host port (e.g. 49213)
 *   mapped to MySQL's fixed port 3306 inside the container.
 *   This avoids port conflicts when multiple tests run in parallel.
 */
@Testcontainers                         // (1) activate extension
class Concept1_BasicMySQLContainerTest {

    @Container                          // (2) mark for lifecycle management
    static MySQLContainer mysql =    // (3) static = shared across tests
            new MySQLContainer("mysql:8.0")
                    .withDatabaseName("testdb")
                    .withUsername("testuser")
                    .withPassword("testpassword");
    //  ↑ No explicit start()/stop() needed — extension handles it.

    // ────────────────────────────────────────────────────────
    // Test 1: Verify the container started successfully
    // ────────────────────────────────────────────────────────
    @Test
    void containerShouldBeRunning() {
        assertThat(mysql.isRunning()).isTrue();
    }

    // ────────────────────────────────────────────────────────
    // Test 2: Inspect container metadata exposed by Testcontainers
    // ────────────────────────────────────────────────────────
    @Test
    void containerShouldExposeCorrectMetadata() {
        System.out.println("=== Container Metadata ===");
        System.out.println("JDBC URL    : " + mysql.getJdbcUrl());
        System.out.println("Host        : " + mysql.getHost());
        System.out.println("Mapped port : " + mysql.getMappedPort(3306));  // random ephemeral port
        System.out.println("Database    : " + mysql.getDatabaseName());
        System.out.println("Username    : " + mysql.getUsername());

        assertThat(mysql.getJdbcUrl()).contains("testdb");
        assertThat(mysql.getMappedPort(3306)).isGreaterThan(0);
        assertThat(mysql.getDatabaseName()).isEqualTo("testdb");
    }

    // ────────────────────────────────────────────────────────
    // Test 3: Connect with raw JDBC and execute SQL
    // ────────────────────────────────────────────────────────
    @Test
    void shouldConnectAndExecuteSQL() throws Exception {
        // Testcontainers provides exact JDBC URL with the random mapped port baked in
        try (Connection conn = DriverManager.getConnection(
                mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())) {

            assertThat(conn.isValid(2)).isTrue();

            try (Statement stmt = conn.createStatement()) {
                // Create a table
                stmt.execute("""
                        CREATE TABLE IF NOT EXISTS demo (
                            id   INT PRIMARY KEY AUTO_INCREMENT,
                            name VARCHAR(100)
                        )
                        """);

                // Insert data
                stmt.execute("INSERT INTO demo (name) VALUES ('Testcontainers rocks!')");

                // Query and assert
                ResultSet rs = stmt.executeQuery("SELECT name FROM demo WHERE id = 1");
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString("name")).isEqualTo("Testcontainers rocks!");
            }
        }
    }

    // ────────────────────────────────────────────────────────
    // Test 4: Container configuration options
    // ────────────────────────────────────────────────────────
    @Test
    void demonstrateContainerConfigurationOptions() {
        // You can configure a container with a fluent API:
        //
        //   new MySQLContainer<>("mysql:8.0")
        //       .withDatabaseName("mydb")          → sets MYSQL_DATABASE env var
        //       .withUsername("user")               → sets MYSQL_USER env var
        //       .withPassword("pass")               → sets MYSQL_PASSWORD env var
        //       .withInitScript("init.sql")         → runs an SQL file at startup
        //       .withEnv("MYSQL_ROOT_PASSWORD","x") → raw env var override
        //       .waitingFor(Wait.forHealthcheck())  → custom readiness check
        //       .withStartupTimeout(Duration.ofMinutes(2))
        //
        // The default wait strategy for MySQLContainer is a JDBC connection check.
        // The container is only returned to the test AFTER MySQL accepts connections.

        assertThat(mysql.getDatabaseName()).isEqualTo("testdb");
        // This verifies .withDatabaseName() was applied.
    }
}
