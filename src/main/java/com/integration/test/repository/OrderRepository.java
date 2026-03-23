package com.integration.test.repository;

import com.integration.test.entity.Order;
import com.integration.test.entity.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {
    List<Order> findByCustomerId(Long customerId);
    List<Order> findByStatus(OrderStatus status);
    List<Order> findByProductId(Long productId);
    long countByStatus(OrderStatus status);
}
