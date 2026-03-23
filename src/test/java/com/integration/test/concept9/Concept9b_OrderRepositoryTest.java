package com.integration.test.concept9;

import com.integration.test.entity.Order;
import com.integration.test.entity.OrderStatus;
import com.integration.test.entity.Product;
import com.integration.test.repository.OrderRepository;
import com.integration.test.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Subclass B — shares the SAME MySQL container as Concept9a_ProductRepositoryTest.
 *
 * KEY POINT:
 * When Maven runs both Concept9a and Concept9b in the same JVM,
 * AbstractMySQLContainerBase.MYSQL is initialized only ONCE (static block
 * runs only on first class load). Both test classes reuse the same container.
 *
 * You can verify this by printing MYSQL.getContainerId() in both classes
 * — it will be identical.
 */
class Concept9b_OrderRepositoryTest extends AbstractMySQLContainerBase {

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    ProductRepository productRepository;

    @BeforeEach
    void cleanUp() {
        orderRepository.deleteAll();
        productRepository.deleteAll();
    }

    @Test
    void shouldSaveAndRetrieveOrder() {
        Product product = productRepository.save(Product.builder()
                .name("Chair").price(BigDecimal.valueOf(299)).stockQuantity(5).build());

        Order order = orderRepository.save(Order.builder()
                .customerId(1L)
                .productId(product.getId())
                .quantity(1)
                .status(OrderStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .build());

        assertThat(order.getId()).isNotNull();
        assertThat(orderRepository.findById(order.getId())).isPresent();
    }

    @Test
    void shouldFindOrdersByStatus() {
        Product p = productRepository.save(Product.builder()
                .name("Lamp").price(BigDecimal.valueOf(40)).stockQuantity(20).build());

        orderRepository.save(Order.builder().customerId(1L).productId(p.getId())
                .quantity(1).status(OrderStatus.PENDING).createdAt(LocalDateTime.now()).build());
        orderRepository.save(Order.builder().customerId(2L).productId(p.getId())
                .quantity(2).status(OrderStatus.PROCESSING).createdAt(LocalDateTime.now()).build());
        orderRepository.save(Order.builder().customerId(3L).productId(p.getId())
                .quantity(1).status(OrderStatus.PENDING).createdAt(LocalDateTime.now()).build());

        List<Order> pending = orderRepository.findByStatus(OrderStatus.PENDING);
        List<Order> processing = orderRepository.findByStatus(OrderStatus.PROCESSING);

        assertThat(pending).hasSize(2);
        assertThat(processing).hasSize(1);
    }

    @Test
    void shouldUpdateOrderStatus() {
        Product p = productRepository.save(Product.builder()
                .name("Bag").price(BigDecimal.valueOf(80)).stockQuantity(10).build());

        Order order = orderRepository.save(Order.builder()
                .customerId(5L).productId(p.getId()).quantity(1)
                .status(OrderStatus.PENDING).createdAt(LocalDateTime.now()).build());

        order.setStatus(OrderStatus.COMPLETED);
        Order updated = orderRepository.save(order);

        assertThat(updated.getStatus()).isEqualTo(OrderStatus.COMPLETED);
    }

    @Test
    void sharedContainerProof() {
        // Print the container ID — running this alongside Concept9a_ProductRepositoryTest
        // will show the SAME container ID, proving the container is truly shared.
        System.out.println("Container ID in Concept9b: " + MYSQL.getContainerId());
        assertThat(MYSQL.isRunning()).isTrue();
    }
}
