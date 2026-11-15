package ru.storeops.core.directory.domain;

import java.util.UUID;

/**
 * Фильтры списка торговых сетей.
 *
 * @param scopedNetworkId скоуп пользователя (claim {@code network_id}); {@code null} — без скоупа
 * @param q               поиск по {@code code}/{@code name} без учёта регистра; {@code null}/пусто — без фильтра
 */
public record NetworkCriteria(
        EntityStatus status,
        UUID scopedNetworkId,
        String q) {
}
