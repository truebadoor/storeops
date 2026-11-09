package ru.storeops.core.ops.application.dto;

/** Тело POST /api/work-orders/{id}/close (comment опционален). */
public record CloseRequest(String comment) {
}
