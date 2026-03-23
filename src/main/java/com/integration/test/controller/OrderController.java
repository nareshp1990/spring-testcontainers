package com.integration.test.controller;

import com.integration.test.dto.CreateOrderRequest;
import com.integration.test.dto.OrderResponse;
import com.integration.test.entity.Order;
import com.integration.test.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse create(@RequestBody CreateOrderRequest request) {
        Order order = orderService.createOrder(
                request.getCustomerId(), request.getProductId(), request.getQuantity());
        return OrderResponse.from(order);
    }

    @GetMapping("/{id}")
    public OrderResponse getById(@PathVariable Long id) {
        return OrderResponse.from(orderService.getById(id));
    }

    @GetMapping("/customer/{customerId}")
    public List<OrderResponse> getByCustomer(@PathVariable Long customerId) {
        return orderService.getByCustomer(customerId).stream()
                .map(OrderResponse::from)
                .toList();
    }
}
