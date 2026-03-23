package com.integration.test.kafka;

import tools.jackson.databind.ObjectMapper;
import com.integration.test.entity.OrderStatus;
import com.integration.test.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.util.concurrent.CountDownLatch;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderEventConsumer {

    private final OrderRepository orderRepository;
    private final ObjectMapper objectMapper;

    // -----------------------------------------------------------------
    // Test-support fields.
    // In production code you'd use proper metrics/tracing instead.
    // Here they let integration tests wait for async consumption.
    // -----------------------------------------------------------------
    private CountDownLatch latch = new CountDownLatch(1);
    private volatile OrderEvent lastReceivedEvent;

    @KafkaListener(topics = OrderEventProducer.ORDER_EVENTS_TOPIC, groupId = "order-service")
    public void consume(String message) {
        try {
            log.info("Received Kafka message: {}", message);
            OrderEvent event = objectMapper.readValue(message, OrderEvent.class);
            this.lastReceivedEvent = event;
            processEvent(event);
        } catch (Exception e) {
            log.error("Error processing Kafka message", e);
        } finally {
            latch.countDown();   // always count down so tests don't hang on error
        }
    }

    private void processEvent(OrderEvent event) {
        if ("ORDER_PLACED".equals(event.getEventType())) {
            orderRepository.findById(event.getOrderId()).ifPresent(order -> {
                order.setStatus(OrderStatus.PROCESSING);
                orderRepository.save(order);
                log.info("Order {} status updated to PROCESSING", order.getId());
            });
        }
    }

    // ----- test helpers -----
    public CountDownLatch getLatch() { return latch; }

    /** Call before each test that expects N messages. */
    public void resetLatch(int count) { latch = new CountDownLatch(count); }

    public OrderEvent getLastReceivedEvent() { return lastReceivedEvent; }

    /** Clears the last event so tests can assert on a clean-slate state. */
    public void clearLastReceivedEvent() { this.lastReceivedEvent = null; }
}
