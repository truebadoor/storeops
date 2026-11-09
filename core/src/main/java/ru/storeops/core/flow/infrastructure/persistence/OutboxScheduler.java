package ru.storeops.core.flow.infrastructure.persistence;

import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.flow.application.DomainEventHandler;
import ru.storeops.core.shared.application.port.ClockPort;

/**
 * Drives {@link OutboxPoller} in production; active only when {@code storeops.jobs.enabled=true}.
 * Транзакция открывается на @Scheduled-методе (вызове через прокси бина): poller создан
 * как raw-инстанс, его собственный @Transactional без прокси не действует — без внешней
 * транзакции блокировки FOR UPDATE отпускаются мгновенно, а markProcessed/markRetry
 * теряются на detached-сущностях.
 */
public class OutboxScheduler {

    private final OutboxPoller poller;

    public OutboxScheduler(OutboxRecordRepository repository, List<DomainEventHandler> handlers, ClockPort clock) {
        this.poller = new OutboxPoller(repository, handlers, clock);
    }

    @Scheduled(fixedDelay = 2000)
    @Transactional
    public void poll() {
        poller.tick();
    }
}
