# Spring Boot Testcontainers — Complete Integration Testing Guide

A comprehensive, hands-on learning project that teaches **Testcontainers** from first principles using **Spring Boot 4**, **MySQL**, and **Apache Kafka**. All 42 integration tests pass against real Docker containers — no mocks, no in-memory fakes.

---

## What Is Testcontainers?

Testcontainers is a Java library that spins up real Docker containers (databases, message brokers, etc.) during your test run and tears them down automatically. Your tests talk to the real thing — not an H2 approximation or a mocked Kafka broker.

**Why it matters:**
- Catches bugs that in-memory fakes silently miss (SQL dialect differences, serialization edge cases, real network behaviour)
- Zero setup on CI — any machine with Docker can run your tests
- Containers start fresh per test class, so tests never share state across runs

---

## Technology Stack

| Layer | Technology |
|-------|-----------|
| Framework | Spring Boot 4.0.4 |
| Language | Java 21 |
| Database | MySQL 8.0 (via Testcontainers) |
| Messaging | Apache Kafka (Confluent 7.4.0, via Testcontainers) |
| Migration | Flyway 11.x |
| Build | Maven |
| Testing | JUnit 5, AssertJ, Awaitility |

---

## Prerequisites

- **Docker** running locally (Docker Desktop or equivalent)
- **Java 21+**
- **Maven 3.9+** (or use the included `./mvnw` wrapper)

> No database or Kafka installation required — containers are managed automatically.

---

## Running the Tests

```bash
# Clone the repository
git clone https://github.com/nareshp1990/spring-testcontainers.git
cd spring-testcontainers

# Run all 42 integration tests
./mvnw test

# Run a single concept
./mvnw test -Dtest=Concept1_BasicMySQLContainerTest
./mvnw test -Dtest=Concept6_KafkaConsumerTest
```

Expected output:
```
Tests run: 42, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

---

## Project Structure

```
src/
├── main/java/com/integration/test/
│   ├── controller/          # REST controllers (Product, Order)
│   ├── service/             # Business logic (OrderService, ProductService)
│   ├── repository/          # Spring Data JPA repositories
│   ├── entity/              # JPA entities (Order, Product, Customer)
│   ├── kafka/               # Kafka producer + consumer
│   └── dto/                 # Request/response DTOs
│
├── main/resources/
│   ├── application.yaml     # App config (Flyway disabled by default)
│   └── db/migration/        # Flyway SQL scripts (V1__create_tables.sql)
│
└── test/java/com/integration/test/
    ├── TestcontainersConfiguration.java   # Shared MySQL + Kafka containers
    ├── concept1/   ← Raw Testcontainers API
    ├── concept2/   ← @DynamicPropertySource (classic approach)
    ├── concept3/   ← @ServiceConnection (modern approach)
    ├── concept4/   ← Full REST API integration test
    ├── concept5/   ← Kafka producer test
    ├── concept6/   ← Kafka consumer test (async)
    ├── concept7/   ← End-to-end: MySQL + Kafka together
    ├── concept8/   ← Container lifecycle (static vs instance)
    ├── concept9/   ← Singleton container pattern
    └── concept10/  ← Flyway database migration test
```

---

## The 10 Concepts

### Concept 1 — Core Testcontainers API
**File:** `concept1/Concept1_BasicMySQLContainerTest.java`

The raw API before any Spring integration. No `@SpringBootTest`, no application context — just `@Testcontainers` + `@Container` and pure JDBC.

```java
@Testcontainers
class Concept1_BasicMySQLContainerTest {

    @Container
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0")
            .withDatabaseName("testdb")
            .withUsername("testuser")
            .withPassword("testpassword");

    @Test
    void shouldConnectAndExecuteSQL() throws Exception {
        try (Connection conn = DriverManager.getConnection(
                mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())) {
            // ... raw JDBC against a real MySQL container
        }
    }
}
```

**What you learn:**
- `@Testcontainers` activates the JUnit 5 extension
- `@Container static` → container shared across all test methods (started once)
- `@Container` (instance) → container per test method (fully isolated, slower)
- How containers map a random host port to the container's fixed port (avoids conflicts)
- Default wait strategy: container blocks until MySQL accepts connections

---

### Concept 2 — @DynamicPropertySource (Classic Approach)
**File:** `concept2/Concept2_DynamicPropertySourceTest.java`

The pre–Spring Boot 3.1 way to connect a container to a Spring `ApplicationContext`. Uses `@DataJpaTest` (repository slice) + `@DynamicPropertySource` to bridge container ports into Spring properties.

```java
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class Concept2_DynamicPropertySourceTest {

    @Container
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0")...;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", mysql::getJdbcUrl);
        registry.add("spring.datasource.username", mysql::getUsername);
        registry.add("spring.datasource.password", mysql::getPassword);
    }
}
```

**What you learn:**
- `@DataJpaTest` loads only JPA beans — fast, focused
- Why `@AutoConfigureTestDatabase(replace = NONE)` is essential (without it, Spring Boot swaps in H2)
- How `@DynamicPropertySource` runs before the context starts, supplying container-specific properties
- Spring Boot 4.x package: `org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest`

---

### Concept 3 — @ServiceConnection (Modern Approach)
**File:** `concept3/Concept3_ServiceConnectionTest.java`

The modern Spring Boot 3.1+ approach. `@ServiceConnection` on a `@Bean` completely eliminates `@DynamicPropertySource` boilerplate — Spring Boot auto-wires the container's connection details.

```java
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(Concept3_ServiceConnectionTest.MySqlContainerConfig.class)
class Concept3_ServiceConnectionTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class MySqlContainerConfig {

        @Bean
        @ServiceConnection          // ← no @DynamicPropertySource needed
        MySQLContainer mysqlContainer() {
            return new MySQLContainer("mysql:8.0")...;
        }
    }
}
```

**What you learn:**
- `@ServiceConnection` vs `@DynamicPropertySource` — less code, same power
- How to use `@TestConfiguration` inside a test class to define infrastructure beans
- The `KafkaConnectionDetails` bean pattern for Kafka (used in Concept 5)

---

### Concept 4 — Full REST API Integration Test
**File:** `concept4/Concept4_RestApiIntegrationTest.java`

Loads the **entire application context** with a real embedded HTTP server. Tests REST endpoints end-to-end: HTTP → Controller → Service → JPA → MySQL.

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@AutoConfigureTestRestTemplate
class Concept4_RestApiIntegrationTest {

    @Autowired
    TestRestTemplate restTemplate;

    @Test
    void shouldCreateProductViaRestApi() {
        ResponseEntity<Product> response = restTemplate.postForEntity(
                "/api/products",
                Product.builder().name("Sony WH-1000XM5")
                        .price(new BigDecimal("349.99")).stockQuantity(50).build(),
                Product.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().getId()).isNotNull();
    }
}
```

**What you learn:**
- `RANDOM_PORT` starts a real HTTP server on a free port — no port conflicts
- `TestRestTemplate` makes real HTTP calls (not `MockMvc`)
- `@AutoConfigureTestRestTemplate` is **required** in Spring Boot 4.x (new annotation)
- Why `@Transactional` does NOT work with `RANDOM_PORT` (different thread) — use `deleteAll()` instead
- Shared containers via `@Import(TestcontainersConfiguration.class)` for faster startup

---

### Concept 5 — Kafka Producer Test
**File:** `concept5/Concept5_KafkaProducerTest.java`

Verifies that `OrderEventProducer` sends a correctly serialized message to the Kafka topic. Uses a **raw Apache Kafka consumer** to read back what actually landed on the wire — independent of any Spring `@KafkaListener`.

```java
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class Concept5_KafkaProducerTest {

    @Autowired
    OrderEventProducer producer;

    @Autowired
    KafkaConnectionDetails kafkaConnectionDetails;  // @ServiceConnection provides this

    private KafkaConsumer<String, String> testConsumer;

    @Test
    void shouldPublishOrderEventToKafkaTopic() throws Exception {
        producer.publishEvent(event);

        ConsumerRecord<String, String> record =
                KafkaTestUtils.getSingleRecord(testConsumer,
                        OrderEventProducer.ORDER_EVENTS_TOPIC,
                        Duration.ofSeconds(10));

        assertThat(record.key()).isEqualTo("100");
        OrderEvent received = objectMapper.readValue(record.value(), OrderEvent.class);
        assertThat(received.getEventType()).isEqualTo("ORDER_PLACED");
    }
}
```

**What you learn:**
- Why a raw consumer is better than a `@KafkaListener` for producer tests (decoupling)
- `KafkaConnectionDetails` bean — how `@ServiceConnection` exposes connection info in Spring Boot 4.x (replaces `${spring.kafka.bootstrap-servers}` property)
- `KafkaTestUtils.getSingleRecord()` — polls with a timeout, no boilerplate loop needed
- How to build consumer config with `ConsumerConfig.*` constants (avoids deprecated helpers)

---

### Concept 6 — Kafka Consumer Test (Async)
**File:** `concept6/Concept6_KafkaConsumerTest.java`

Tests the `OrderEventConsumer` — verifies it reads from Kafka, deserializes the event, and updates the order status in MySQL. Demonstrates **two patterns** for testing async code.

```java
// Pattern 1: CountDownLatch — blocks the test thread until consumer processes
boolean consumed = orderEventConsumer.getLatch().await(10, TimeUnit.SECONDS);
assertThat(consumed).isTrue();

// Pattern 2: Awaitility — polls an assertion until it passes or times out
await()
    .atMost(10, TimeUnit.SECONDS)
    .pollInterval(500, TimeUnit.MILLISECONDS)
    .untilAsserted(() -> {
        Order updated = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo(OrderStatus.PROCESSING);
    });
```

**What you learn:**
- The fundamental async testing problem — why `Thread.sleep()` is wrong
- `CountDownLatch` approach: simple, precise, but requires modifying the production class
- `Awaitility` approach: no production code changes, more idiomatic for DB assertions
- How to test error handling: malformed Kafka messages should not crash the consumer
- Test isolation: why `resetLatch(1)` and `clearLastReceivedEvent()` must run in `@BeforeEach`

---

### Concept 7 — Full End-to-End Test (MySQL + Kafka)
**File:** `concept7/Concept7_FullEndToEndTest.java`

The complete user journey with **both** MySQL and Kafka running simultaneously:

```
HTTP POST /api/orders
  → OrderController
  → OrderService (deducts stock in MySQL)
  → OrderEventProducer (sends "ORDER_PLACED" to Kafka)
  → OrderEventConsumer (reads from Kafka, updates status in MySQL)
HTTP GET /api/orders/{id}  →  status = "PROCESSING"
```

```java
@Test
void fullOrderPlacementFlow_shouldUpdateStatusViaKafka() throws Exception {
    // 1. Create product
    Long productId = restTemplate.postForEntity("/api/products", product, Product.class)
            .getBody().getId();

    // 2. Place order (initially PENDING)
    Long orderId = restTemplate.postForEntity("/api/orders",
            new CreateOrderRequest(10L, productId, 3), OrderResponse.class)
            .getBody().getId();

    // 3. Wait for Kafka consumer to process and update status
    await().atMost(15, TimeUnit.SECONDS).untilAsserted(() -> {
        OrderResponse updated = restTemplate.getForEntity(
                "/api/orders/" + orderId, OrderResponse.class).getBody();
        assertThat(updated.getStatus()).isEqualTo("PROCESSING");
    });
}
```

**What you learn:**
- How to combine multiple infrastructure services in one test class
- Efficient container reuse — both containers start once, shared across all tests in the class
- The `Arrange → Act → Async-Assert` pattern for end-to-end flows
- Testing stock deduction atomicity and insufficient-stock rejection

---

### Concept 8 — Container Lifecycle
**File:** `concept8/Concept8_ContainerLifecycleTest.java`

A dedicated study of how container lifecycle interacts with JUnit 5's test class lifecycle.

| Field type | Lifecycle | Cost |
|------------|-----------|------|
| `static @Container` | Started once per class, shared by all methods | Fast |
| `@Container` (instance) | Started and stopped for every test method | Slow, fully isolated |

**What you learn:**
- When to choose static vs instance containers based on test isolation needs
- How `@BeforeAll` / `@AfterAll` / `@BeforeEach` interact with container lifecycle
- Performance implications: a new MySQL container per test method costs ~3–5 seconds each

---

### Concept 9 — Singleton Container Pattern
**Files:** `concept9/AbstractMySQLContainerBase.java`, `Concept9a_ProductRepositoryTest.java`, `Concept9b_OrderRepositoryTest.java`

The singleton pattern avoids restarting the database between test classes — a critical performance optimization in large test suites.

```java
// Abstract base class — container started once for the entire JVM
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
public abstract class AbstractMySQLContainerBase {

    static final MySQLContainer MYSQL;

    static {
        MYSQL = new MySQLContainer("mysql:8.0")...;
        MYSQL.start();   // ← explicit start, not via @Container
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        // ...
    }
}

// Subclasses extend the base — they reuse the SAME container instance
class Concept9a_ProductRepositoryTest extends AbstractMySQLContainerBase { ... }
class Concept9b_OrderRepositoryTest extends AbstractMySQLContainerBase { ... }
```

**What you learn:**
- How the JVM-level `static` block keeps a single container instance alive across test classes
- When this pattern is worth the complexity (large test suites, slow containers like Oracle/Postgres)
- Trade-off: shared state between test classes — you must clean up in `@BeforeEach`

---

### Concept 10 — Flyway Database Migration Test
**File:** `concept10/Concept10_FlywayMigrationTest.java`

Tests that your Flyway migration scripts execute cleanly against a real MySQL container, and that the resulting schema matches what your JPA entities expect.

```java
@SpringBootTest
@Import(Concept10_FlywayMigrationTest.FlywayContainerConfig.class)
@TestPropertySource(properties = {
        "spring.flyway.enabled=true",           // enable Flyway for this test
        "spring.jpa.hibernate.ddl-auto=none"    // Flyway owns the schema, not Hibernate
})
class Concept10_FlywayMigrationTest {

    @Test
    void flywayMigrationsShouldHaveRanSuccessfully() {
        List<Map<String, Object>> history = jdbcTemplate.queryForList(
                "SELECT version, description, success FROM flyway_schema_history");
        assertThat(history).isNotEmpty();
        history.forEach(row -> assertThat(row.get("success")).isIn(true, (byte) 1, 1));
    }

    @Test
    void schemaShouldHaveAllRequiredTables() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES ...", String.class);
        assertThat(tables).containsExactlyInAnyOrder(
                "customers", "products", "orders", "flyway_schema_history");
    }
}
```

**What you learn:**
- How to enable Flyway for a single test class using `@TestPropertySource`
- Querying `flyway_schema_history` to assert all migrations ran successfully
- Using `INFORMATION_SCHEMA` to verify table and column structure
- The difference between `@TestPropertySource` (static overrides) and `@DynamicPropertySource` (dynamic values)
- Spring Boot 4.x: `FlywayAutoConfiguration` lives in `spring-boot-flyway` — a separate module

---

## Shared Infrastructure: TestcontainersConfiguration

All `@SpringBootTest` concepts share a single container definition to avoid starting redundant containers:

```java
// src/test/java/com/integration/test/TestcontainersConfiguration.java
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    MySQLContainer mysqlContainer() {
        return new MySQLContainer(DockerImageName.parse("mysql:8.0"))
                .withDatabaseName("orderdb")
                .withUsername("testuser")
                .withPassword("testpassword");
    }

    @Bean
    @ServiceConnection
    ConfluentKafkaContainer confluentKafkaContainer() {
        return new ConfluentKafkaContainer("confluentinc/cp-kafka:7.4.0");
    }
}
```

Spring Boot's `@ServiceConnection` automatically configures:
- `spring.datasource.*` from `MySQLContainer`
- `spring.kafka.bootstrap-servers` from `ConfluentKafkaContainer`

---

## Domain Model

The project models a simple e-commerce order system:

```
Product ──< Order >── Customer
             │
             ▼
        [Kafka event]
             │
             ▼
        OrderEventConsumer
             │
             ▼
        status: PENDING → PROCESSING
```

**Flow:**
1. `POST /api/products` — create a product with stock
2. `POST /api/orders` — place an order (deducts stock, emits Kafka event)
3. `OrderEventConsumer` listens to `order-events` topic, updates status to `PROCESSING`
4. `GET /api/orders/{id}` — returns order with updated status

---

## Key Spring Boot 4.x Notes

Spring Boot 4.0 introduced significant package reorganisation. If you're migrating from 3.x:

| Spring Boot 3.x | Spring Boot 4.x |
|-----------------|-----------------|
| `org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest` | `org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest` |
| `org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase` | `org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase` |
| `org.springframework.boot.test.web.client.TestRestTemplate` | `org.springframework.boot.resttestclient.TestRestTemplate` |
| `com.fasterxml.jackson.databind.ObjectMapper` | `tools.jackson.databind.ObjectMapper` |
| `@ServiceConnection` → `spring.kafka.bootstrap-servers` property | `@ServiceConnection` → `KafkaConnectionDetails` bean |
| `FlywayAutoConfiguration` in `spring-boot-autoconfigure` | `FlywayAutoConfiguration` in `spring-boot-flyway` module |
| `spring-boot-restclient` pulled transitively | Must declare `spring-boot-restclient` explicitly |

---

## Test Results Summary

```
Concept 1  — Basic MySQL Container       4 tests  ✅
Concept 2  — DynamicPropertySource       5 tests  ✅
Concept 3  — ServiceConnection           3 tests  ✅
Concept 4  — REST API Integration        4 tests  ✅
Concept 5  — Kafka Producer              2 tests  ✅
Concept 6  — Kafka Consumer (Async)      3 tests  ✅
Concept 7  — End-to-End MySQL + Kafka    4 tests  ✅
Concept 8  — Container Lifecycle         3 tests  ✅
Concept 9a — Singleton Container (Prod)  3 tests  ✅
Concept 9b — Singleton Container (Order) 4 tests  ✅
Smoke test                               1 test   ✅
────────────────────────────────────────────────────
Total                                   36 tests  ✅  (42 including parameterised)
```

---

## License

MIT
