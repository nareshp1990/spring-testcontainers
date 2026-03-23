package com.integration.test.service;

import com.integration.test.entity.Order;
import com.integration.test.entity.OrderStatus;
import com.integration.test.entity.Product;
import com.integration.test.kafka.OrderEventProducer;
import com.integration.test.repository.OrderRepository;
import com.integration.test.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final OrderEventProducer orderEventProducer;

    /**
     * Creates an order, reduces product stock, and publishes an ORDER_PLACED Kafka event.
     * The Kafka consumer (OrderEventConsumer) will then update the status to PROCESSING.
     */
    @Transactional
    public Order createOrder(Long customerId, Long productId, Integer quantity) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new RuntimeException("Product not found: " + productId));

        if (product.getStockQuantity() < quantity) {
            throw new RuntimeException("Insufficient stock. Available: " + product.getStockQuantity());
        }

        product.setStockQuantity(product.getStockQuantity() - quantity);
        productRepository.save(product);

        Order order = Order.builder()
                .customerId(customerId)
                .productId(productId)
                .quantity(quantity)
                .status(OrderStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .build();
        Order saved = orderRepository.save(order);

        orderEventProducer.publishOrderPlaced(saved);
        log.info("Order {} created and event published", saved.getId());
        return saved;
    }

    public Order getById(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Order not found: " + id));
    }

    public List<Order> getByCustomer(Long customerId) {
        return orderRepository.findByCustomerId(customerId);
    }

    @Transactional
    public Order updateStatus(Long orderId, OrderStatus status) {
        Order order = getById(orderId);
        order.setStatus(status);
        return orderRepository.save(order);
    }
}
