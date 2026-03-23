package com.integration.test.kafka;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import com.integration.test.entity.Order;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderEventProducer {

    public static final String ORDER_EVENTS_TOPIC = "order-events";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public void publishOrderPlaced(Order order) {
        OrderEvent event = OrderEvent.builder()
                .orderId(order.getId())
                .eventType("ORDER_PLACED")
                .customerId(order.getCustomerId())
                .productId(order.getProductId())
                .quantity(order.getQuantity())
                .timestamp(LocalDateTime.now().toString())
                .build();
        publishEvent(event);
    }

    public void publishEvent(OrderEvent event) {
        try {
            String json = objectMapper.writeValueAsString(event);
            log.info("Publishing Kafka event to topic [{}]: {}", ORDER_EVENTS_TOPIC, json);
            kafkaTemplate.send(ORDER_EVENTS_TOPIC, String.valueOf(event.getOrderId()), json);
        } catch (JacksonException e) {
            throw new RuntimeException("Failed to serialize OrderEvent", e);
        }
    }
}
