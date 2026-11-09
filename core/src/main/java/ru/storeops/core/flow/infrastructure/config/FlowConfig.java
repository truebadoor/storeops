package ru.storeops.core.flow.infrastructure.config;

import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import ru.storeops.core.flow.application.DomainEventHandler;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecordRepository;
import ru.storeops.core.flow.infrastructure.persistence.OutboxScheduler;
import ru.storeops.core.flow.infrastructure.persistence.PmSchedulerJob;
import ru.storeops.core.flow.infrastructure.persistence.SlaScheduler;
import ru.storeops.core.flow.infrastructure.persistence.SlaTimerPoller;
import ru.storeops.core.ops.application.port.PmGenerationPort;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.application.port.ClockPort;

/** Wiring of the flow context: background jobs (outbox polling, SLA checks, PM generation). */
@Configuration
@EnableScheduling
public class FlowConfig {

    @Bean
    @ConditionalOnProperty(prefix = "storeops.jobs", name = "enabled", havingValue = "true")
    public OutboxScheduler outboxScheduler(
            OutboxRecordRepository repository, List<DomainEventHandler> handlers, ClockPort clock) {
        return new OutboxScheduler(repository, handlers, clock);
    }

    @Bean
    @ConditionalOnProperty(prefix = "storeops.jobs", name = "enabled", havingValue = "true")
    public SlaScheduler slaScheduler(SlaTimerRepository timers, WorkOrderPort workOrderPort, ClockPort clock,
                                     @Value("${storeops.sla.escalation-after-hours:2}") long escalationAfterHours) {
        return new SlaScheduler(
                new SlaTimerPoller(timers, workOrderPort, clock, Duration.ofHours(escalationAfterHours)));
    }

    /** Наряды ППР по расписанию; в пилоте выключен (storeops.pm.enabled=false). */
    @Bean
    @ConditionalOnProperty(prefix = "storeops.pm", name = "enabled", havingValue = "true")
    public PmSchedulerJob pmSchedulerJob(ObjectProvider<PmGenerationPort> generationPort) {
        return new PmSchedulerJob(generationPort);
    }
}
