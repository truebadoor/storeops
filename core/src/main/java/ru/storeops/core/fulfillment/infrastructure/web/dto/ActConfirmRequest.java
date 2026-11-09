package ru.storeops.core.fulfillment.infrastructure.web.dto;

import java.math.BigDecimal;

/** POST /api/acts/{id}/confirm request (amount optional). */
public record ActConfirmRequest(BigDecimal amount) {
}
