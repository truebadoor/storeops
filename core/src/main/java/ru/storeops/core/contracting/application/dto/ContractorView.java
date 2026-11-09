package ru.storeops.core.contracting.application.dto;

import java.util.UUID;

/** Представление подрядчика (ответ API). */
public record ContractorView(
        UUID id,
        String name,
        String inn,
        String phone,
        String email,
        String contactPerson,
        String status) {
}
