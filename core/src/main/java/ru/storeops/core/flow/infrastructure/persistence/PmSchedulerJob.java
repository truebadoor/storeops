package ru.storeops.core.flow.infrastructure.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import ru.storeops.core.ops.application.port.PmGenerationPort;

/**
 * Шедулер генерации нарядов ППР: cron storeops.pm.cron (по умолчанию — 05:00).
 * Бин создаётся только при storeops.pm.enabled=true (в пилоте выключен);
 * генерацию выполняет ops ({@link PmGenerationPort}).
 */
public class PmSchedulerJob {

    private static final Logger log = LoggerFactory.getLogger(PmSchedulerJob.class);

    private final ObjectProvider<PmGenerationPort> generationPort;

    public PmSchedulerJob(ObjectProvider<PmGenerationPort> generationPort) {
        this.generationPort = generationPort;
    }

    @Scheduled(cron = "${storeops.pm.cron:0 0 5 * * *}")
    public void run() {
        PmGenerationPort port = generationPort.getIfAvailable();
        if (port == null) {
            log.warn("PmGenerationPort недоступен — генерация нарядов ППР пропущена");
            return;
        }
        int created = port.generateDue();
        log.info("Генерация нарядов ППР: создано {}", created);
    }
}
