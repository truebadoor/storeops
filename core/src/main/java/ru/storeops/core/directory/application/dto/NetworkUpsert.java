package ru.storeops.core.directory.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Тело POST/PATCH /api/networks. */
public record NetworkUpsert(
        @NotBlank @Size(max = 32) String code,
        @NotBlank String name) {
}
