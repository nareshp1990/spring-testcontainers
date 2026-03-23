package com.integration.test.kafka;

import lombok.*;

/**
 * Kafka message payload for order lifecycle events.
 * Serialized as JSON string via ObjectMapper in OrderEventProducer.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderEvent {
    private Long orderId;
    private String eventType;   // ORDER_PLACED, ORDER_PROCESSING, ORDER_COMPLETED
    private Long customerId;
    private Long productId;
    private Integer quantity;
    private String timestamp;
}
