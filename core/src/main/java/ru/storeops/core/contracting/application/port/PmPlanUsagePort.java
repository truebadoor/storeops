package ru.storeops.core.contracting.application.port;

import java.util.UUID;

/**
 * Consumer-side port (contracting) к ops: сколько АКТИВНЫХ ППР-планов ссылаются
 * на SLA-политику. Правило архивации политики (409, пока есть активные планы).
 * Реализацию даёт ops.infrastructure (ADR-1: JPA-связи между контекстами запрещены).
 */
public interface PmPlanUsagePort {

    /** Количество активных (isActive) ППР-планов со ссылкой на политику. */
    long countActiveBySlaPolicy(UUID slaPolicyId);
}