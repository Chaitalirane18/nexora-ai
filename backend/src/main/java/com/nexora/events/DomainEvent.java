package com.nexora.events;

import java.util.Map;
import java.util.UUID;

/** Published inside a business transaction and handled after it commits. */
public record DomainEvent(Type type, UUID orgId, Map<String, Object> context) {
    public enum Type { STOCK_CHANGED, SALES_ORDER_CONFIRMED, PURCHASE_ORDER_SUBMITTED, INVOICE_CREATED, MANUAL }
}
