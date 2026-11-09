package ru.storeops.core.directory.application.dto;

import java.time.Instant;
import java.util.UUID;

/** Представление торговой сети (ответ API). */
public record NetworkView(
        UUID id,
        String code,
        String name,
        String status,
        Instant createdAt) {
}
