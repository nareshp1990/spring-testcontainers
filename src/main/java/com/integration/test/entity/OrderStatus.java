package com.integration.test.entity;

/**
 * Represents the lifecycle of an order.
 * PENDING      → order created, awaiting processing
 * PROCESSING   → Kafka consumer picked up the ORDER_PLACED event
 * COMPLETED    → order fulfilled
 * CANCELLED    → order cancelled
 */
public enum OrderStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    CANCELLED
}
