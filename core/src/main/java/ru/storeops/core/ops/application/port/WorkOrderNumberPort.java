package ru.storeops.core.ops.application.port;

/** Номера нарядов WO-YYYY-NNNNNN из sequence wo_number_seq (адаптер: nextval). */
public interface WorkOrderNumberPort {

    /** Резервирует следующий номер последовательности. */
    String next();
}
