package ru.storeops.core.flow.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.flow.domain.SlaTimer;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.flow.domain.TimerKind;

/** Реализация доменного порта репозитория SLA-таймеров на Spring Data + нативных запросах. */
@Component
@Transactional
public class SlaTimerRepositoryAdapter implements SlaTimerRepository {

    private final SlaTimerRecordRepository data;

    public SlaTimerRepositoryAdapter(SlaTimerRecordRepository data) {
        this.data = data;
    }

    @Override
    public SlaTimer save(SlaTimer timer) {
        return data.save(SlaTimerRecord.fromDomain(timer)).toDomain();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SlaTimer> findByWorkOrderId(UUID workOrderId) {
        return data.findByWorkOrderId(workOrderId).stream().map(SlaTimerRecord::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SlaTimer> findByWorkOrderIdAndKind(UUID workOrderId, TimerKind kind) {
        return data.findByWorkOrderIdAndKind(workOrderId, kind.name()).map(SlaTimerRecord::toDomain);
    }

    @Override
    public List<SlaTimer> lockDueBatch(Instant now, int limit) {
        return data.lockDueBatch(now, limit).stream().map(SlaTimerRecord::toDomain).toList();
    }

    @Override
    public List<SlaTimer> lockEscalatableBatch(Instant breachedBefore, int limit) {
        return data.lockEscalatableBatch(breachedBefore, limit).stream().map(SlaTimerRecord::toDomain).toList();
    }
}
