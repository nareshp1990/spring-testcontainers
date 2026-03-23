package com.integration.test.repository;

import com.integration.test.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ProductRepository extends JpaRepository<Product, Long> {
    List<Product> findByStockQuantityGreaterThan(Integer threshold);
    List<Product> findByNameContainingIgnoreCase(String name);
}
