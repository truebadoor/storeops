package ru.storeops.core.contracting.application.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Представление договора с зонами обслуживания (ответ API). */
public record ContractView(
        UUID id,
        UUID contractorId,
        UUID networkId,
        String number,
        LocalDate validFrom,
        LocalDate validUntil,
        String status,
        List<UUID> zoneIds) {
}
