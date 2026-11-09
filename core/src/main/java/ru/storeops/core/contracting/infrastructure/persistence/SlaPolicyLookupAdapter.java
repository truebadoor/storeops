package ru.storeops.core.contracting.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.application.dto.SlaPolicySnapshot;
import ru.storeops.core.contracting.application.port.SlaPolicyLookupPort;

/**
 * Реализация published-language порта {@link SlaPolicyLookupPort} для ops:
 * выборка политики по id или по приоритету (правило маршрутизации пилота).
 */
@Component
public class SlaPolicyLookupAdapter implements SlaPolicyLookupPort {

    private final SlaPolicyJpaRepository jpa;

    public SlaPolicyLookupAdapter(SlaPolicyJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<SlaPolicySnapshot> findById(UUID slaPolicyId) {
        return jpa.findById(slaPolicyId).map(SlaPolicyLookupAdapter::toSnapshot);
    }

    @Override
    public Optional<SlaPolicySnapshot> findByPriority(String priority) {
        if (priority == null || priority.isBlank()) {
            return Optional.empty();
        }
        try {
            // проверка валидности значения приоритета (enum словарь контракта)
            ru.storeops.core.contracting.domain.Priority.valueOf(priority.trim());
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
        return jpa.findFirstByPriorityOrderByCreatedAtAscIdAsc(priority.trim()).map(SlaPolicyLookupAdapter::toSnapshot);
    }

    static SlaPolicySnapshot toSnapshot(SlaPolicyEntity entity) {
        return new SlaPolicySnapshot(entity.id(), entity.code(), entity.name(), entity.priority(),
                entity.reactionMinutes(), entity.arrivalMinutes(), entity.resolutionMinutes());
    }
}
