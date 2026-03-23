package com.integration.test.concept8;

import org.junit.jupiter.api.*;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ============================================================
 * CONCEPT 8 — Container Lifecycle: Static vs Instance Fields
 * ============================================================
 *
 * This is one of the most important concepts to understand for
 * test performance and test isolation. The @Container annotation
 * behaves differently based on whether the field is static or not.
 *
 * ┌─────────────────┬──────────────────────────────────────────┐
 * │ Field type      │ Container lifecycle                       │
 * ├─────────────────┼──────────────────────────────────────────┤
 * │ static          │ Started ONCE before all tests in class,  │
 * │                 │ stopped ONCE after all tests. Tests share│
 * │                 │ the container and its state.             │
 * ├─────────────────┼──────────────────────────────────────────┤
 * │ instance (non-  │ Started before EACH test method,         │
 * │ static)         │ stopped after EACH test method.          │
 * │                 │ Full isolation, but very slow.           │
 * └─────────────────┴──────────────────────────────────────────┘
 *
 * RECOMMENDATION
 * ───────────────
 * Use STATIC containers in the vast majority of cases.
 * Use instance containers only when a test MUST start with a
 * completely fresh container (rare — cleanup in @BeforeEach is
 * usually sufficient and much faster).
 *
 * This class demonstrates STATIC lifecycle (Part A) and discusses
 * instance lifecycle (Part B).
 */
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)  // force order to show state sharing
class Concept8_ContainerLifecycleTest {

    // ── PART A: STATIC container — shared across all test methods ──────

    @Container
    static MySQLContainer sharedMysql = new MySQLContainer("mysql:8.0")
            .withDatabaseName("lifecycle_db")
            .withUsername("user")
            .withPassword("pass");

    // Tracks how many times the container was started (should be 1 for static)
    static int containerStartCount = 0;

    @BeforeAll
    static void recordStart() {
        // @BeforeAll runs after @Container starts the container
        containerStartCount++;
        System.out.println(">>> Container started. Total starts: " + containerStartCount);
        System.out.println(">>> Container ID: " + sharedMysql.getContainerId());
    }

    @Test
    @org.junit.jupiter.api.Order(1)
    void test1_containerIsShared_insertsARow() throws Exception {
        assertThat(sharedMysql.isRunning()).isTrue();

        try (Connection conn = DriverManager.getConnection(
                sharedMysql.getJdbcUrl(), sharedMysql.getUsername(), sharedMysql.getPassword())) {
            conn.createStatement().execute(
                    "CREATE TABLE IF NOT EXISTS shared_state (id INT AUTO_INCREMENT PRIMARY KEY, val VARCHAR(50))");
            conn.createStatement().execute("INSERT INTO shared_state (val) VALUES ('from-test-1')");
        }

        System.out.println("Test 1 used container: " + sharedMysql.getContainerId());
    }

    @Test
    @org.junit.jupiter.api.Order(2)
    void test2_sameContainer_canReadRowFromTest1() throws Exception {
        // Because the container is STATIC and shared, the row inserted in test1 is still there.
        // This demonstrates both the POWER (fast) and the RISK (test coupling) of static containers.

        try (Connection conn = DriverManager.getConnection(
                sharedMysql.getJdbcUrl(), sharedMysql.getUsername(), sharedMysql.getPassword())) {
            ResultSet rs = conn.createStatement()
                    .executeQuery("SELECT COUNT(*) FROM shared_state WHERE val = 'from-test-1'");
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(1);  // row from test1 still present!
        }

        System.out.println("Test 2 used SAME container: " + sharedMysql.getContainerId());
    }

    @Test
    @org.junit.jupiter.api.Order(3)
    void test3_containerShouldHaveStartedOnlyOnce() {
        // The container was started exactly once — in @BeforeAll
        assertThat(containerStartCount).isEqualTo(1);
        System.out.println("Container start count: " + containerStartCount + " (expected: 1)");
    }

    /*
     * ── PART B: INSTANCE container — started per test method ──────────
     *
     * Uncomment the block below to see instance lifecycle.
     * WARNING: This is SLOW — each test takes ~10-30 seconds to start MySQL.
     *
     * @Container    ← NO 'static' keyword = instance field
     * MySQLContainer<?> freshMysql = new MySQLContainer<>("mysql:8.0");
     *
     * @Test
     * void testA_freshContainerForEachTest() {
     *     // This container is brand new — no state from other tests
     *     assertThat(freshMysql.isRunning()).isTrue();
     * }
     *
     * @Test
     * void testB_anotherFreshContainer() {
     *     // freshMysql is a DIFFERENT container instance than in testA
     *     assertThat(freshMysql.isRunning()).isTrue();
     * }
     *
     * WHEN TO USE INSTANCE CONTAINERS:
     * - When you need to test container startup behavior itself
     * - When your test corrupts the container in a way that can't be cleaned up
     * - When different tests need fundamentally different container configurations
     * In practice: almost never. Use @BeforeEach cleanup instead.
     */
}
