package ru.storeops.core.contracting.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Тело POST/PATCH /api/contractors. */
public record ContractorUpsert(
        @NotBlank String name,
        @Pattern(regexp = "^[0-9]{10,12}$", message = "ИНН должен состоять из 10 или 12 цифр") String inn,
        @Size(max = 32) String phone,
        @Size(max = 255) String email,
        @Size(max = 255) String contactPerson) {
}
