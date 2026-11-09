package ru.storeops.core.flow.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Port to the flow context: SLA timer scheduling for work order deadlines. */
public interface SlaTimerPort {

    /** Timer kinds. */
    String REACTION = "REACTION";
    String ARRIVAL = "ARRIVAL";
    String RESOLUTION = "RESOLUTION";

    record SlaTimerSpec(String kind, Instant dueAt) {
    }

    /** Replaces the timer set of the work order (schedules fresh, cancels stale). */
    void schedule(UUID workOrderId, List<SlaTimerSpec> specs);

    /** Cancels all timers (terminal status of the work order). */
    void cancelAll(UUID workOrderId);

    /** Marks a kind as met (acknowledged / checked-in / submitted). */
    void markMet(UUID workOrderId, String kind);
}
