package ru.storeops.core.contracting.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Тело POST/PATCH /api/contracts. */
public record ContractUpsert(
        @NotNull UUID contractorId,
        @NotNull UUID networkId,
        @NotBlank @jakarta.validation.constraints.Size(max = 64) String number,
        @NotNull LocalDate validFrom,
        @NotNull LocalDate validUntil,
        List<UUID> zoneIds) {
}
