package ru.storeops.core.ops.application.port;

/** Port to the ops context: PM work order generation (driven by the flow scheduler in phase 2 mode). */
public interface PmGenerationPort {

    /** Generates due PM work orders for plans with next_due_at <= now; returns created count. */
    int generateDue();
}
