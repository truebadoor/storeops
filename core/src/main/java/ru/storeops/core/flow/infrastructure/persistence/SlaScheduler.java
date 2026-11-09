package ru.storeops.core.flow.infrastructure.persistence;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

/**
 * Drives {@link SlaTimerPoller} in production; active only when {@code storeops.jobs.enabled=true}.
 * Транзакция на @Scheduled-методе (вызов через прокси бина): блокировки FOR UPDATE SKIP LOCKED
 * удерживаются на весь цикл, изменения таймеров атомарны с событиями ops.
 */
public class SlaScheduler {

    private final SlaTimerPoller poller;

    public SlaScheduler(SlaTimerPoller poller) {
        this.poller = poller;
    }

    @Scheduled(fixedDelay = 30_000)
    @Transactional
    public void check() {
        poller.tick();
    }
}
