package com.integration.test;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Smoke test — verifies the full ApplicationContext loads successfully
 * with both MySQL and Kafka containers running via @ServiceConnection.
 *
 * If this test passes, all beans (JPA, Kafka, REST) are wired correctly.
 * Run this first before diving into the concept-specific tests.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SpringTestcontainersApplicationTests {

    @Test
    void contextLoads() {
        // If the application context starts without errors, the test passes.
        // This catches: missing beans, bad configurations, schema errors, etc.
    }
}
