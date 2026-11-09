package ru.storeops.core.fulfillment.domain.port;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import ru.storeops.core.fulfillment.domain.Act;
import ru.storeops.core.fulfillment.domain.ActStatus;

/** Repository port for acts. */
public interface ActRepository {

    Act save(Act act);

    Optional<Act> findById(UUID id);

    /** Next value of act_number_seq (number = ACT-YYYY-NNNNNN). */
    long nextNumberValue();

    /** Scoped search by denormalized scope columns (V130) and period. */
    Page<Act> search(ActFilter filter, Pageable pageable);

    /**
     * @param status       optional status filter
     * @param contractorId optional contractor scope
     * @param networkId    optional network scope
     * @param storeId      optional store scope
     * @param createdFrom  optional lower bound on created_at (inclusive)
     * @param createdTo    optional upper bound on created_at (inclusive)
     */
    record ActFilter(ActStatus status, UUID contractorId, UUID networkId, UUID storeId,
                     Instant createdFrom, Instant createdTo) {
    }
}
