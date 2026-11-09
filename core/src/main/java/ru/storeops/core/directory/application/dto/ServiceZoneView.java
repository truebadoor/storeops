package ru.storeops.core.directory.application.dto;

import java.util.UUID;

/** Представление сервисной зоны (ответ API). */
public record ServiceZoneView(
        UUID id,
        String name,
        String description,
        String status) {
}
