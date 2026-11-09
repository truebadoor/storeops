package ru.storeops.core.ops.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Порт репозитория ППР-планов; адаптер — infrastructure.persistence. */
public interface PmPlanRepository {

    Optional<PmPlan> findById(UUID id);

    PmPlan save(PmPlan plan);

    Page<PmPlan> search(PmPlanFilter filter, Pageable pageable);

    /** Активные планы с наступившим окном генерации (для flow-шедулера). */
    List<PmPlan> findDue(Instant now);
}
