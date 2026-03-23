package com.integration.test.concept9;

import com.integration.test.entity.Product;
import com.integration.test.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Subclass A — shares the SAME MySQL container as Concept9b_OrderRepositoryTest.
 *
 * Notice: no @Testcontainers, no @Container, no @DynamicPropertySource here.
 * All of that is inherited from AbstractMySQLContainerBase.
 * The static container is started exactly ONCE for the entire JVM run.
 */
class Concept9a_ProductRepositoryTest extends AbstractMySQLContainerBase {

    @Autowired
    ProductRepository productRepository;

    @BeforeEach
    void cleanUp() {
        productRepository.deleteAll();
    }

    @Test
    void shouldSaveProduct() {
        Product p = productRepository.save(Product.builder()
                .name("Dell Monitor")
                .price(new BigDecimal("450.00"))
                .stockQuantity(15)
                .build());

        assertThat(p.getId()).isNotNull();
        assertThat(productRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldSearchByNameCaseInsensitive() {
        productRepository.save(Product.builder()
                .name("Apple MacBook Air").price(BigDecimal.valueOf(1199)).stockQuantity(7).build());
        productRepository.save(Product.builder()
                .name("Apple MacBook Pro").price(BigDecimal.valueOf(1999)).stockQuantity(3).build());
        productRepository.save(Product.builder()
                .name("Dell XPS 15").price(BigDecimal.valueOf(1399)).stockQuantity(5).build());

        List<Product> appleProducts = productRepository.findByNameContainingIgnoreCase("apple");
        assertThat(appleProducts).hasSize(2);
    }

    @Test
    void shouldFindInStockProducts() {
        productRepository.save(Product.builder()
                .name("In Stock").price(BigDecimal.TEN).stockQuantity(3).build());
        productRepository.save(Product.builder()
                .name("Out of Stock").price(BigDecimal.ONE).stockQuantity(0).build());

        List<Product> inStock = productRepository.findByStockQuantityGreaterThan(0);
        assertThat(inStock).hasSize(1);
        assertThat(inStock.get(0).getName()).isEqualTo("In Stock");
    }
}
