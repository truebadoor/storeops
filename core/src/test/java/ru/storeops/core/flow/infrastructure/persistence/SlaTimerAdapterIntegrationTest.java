package ru.storeops.core.flow.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import ru.storeops.core.flow.application.port.SlaTimerPort;
import ru.storeops.core.flow.domain.SlaTimer;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.flow.domain.SlaTimerStatus;
import ru.storeops.core.flow.domain.TimerKind;
import ru.storeops.core.flow.support.FlowTestDataSeeder;
import ru.storeops.core.shared.domain.DomainRuleViolationException;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Интеграционный контракт SlaTimerAdapter (реализация порта ops): замена набора таймеров
 * при UNIQUE (work_order_id, kind), cancelAll, markMet — на реальной БД.
 */
class SlaTimerAdapterIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    SlaTimerPort slaTimerPort;

    @Autowired
    SlaTimerRepository timerRepository;

    @Autowired
    JdbcTemplate jdbc;

    UUID workOrderId;

    private static Instant in(long seconds) {
        return TestClockConfiguration.CLOCK.now().plusSeconds(seconds);
    }

    @BeforeEach
    void seedWorkOrder() {
        var data = FlowTestDataSeeder.seed(jdbc);
        workOrderId = data.workOrderId();
    }

    private Map<TimerKind, SlaTimer> timersByKind() {
        return timerRepository.findByWorkOrderId(workOrderId).stream()
                .collect(Collectors.toMap(SlaTimer::kind, t -> t));
    }

    @Test
    void schedule_newKindsAreInsertedActive() {
        slaTimerPort.schedule(workOrderId, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.REACTION, in(600)),
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.RESOLUTION, in(4800))));

        var timers = timerRepository.findByWorkOrderId(workOrderId);
        assertThat(timers).hasSize(2);
        assertThat(timers).allSatisfy(t -> {
            assertThat(t.status()).isEqualTo(SlaTimerStatus.ACTIVE);
            assertThat(t.escalatedLevel()).isZero();
        });
    }

    @Test
    void schedule_replacesSet_freshActiveStaleCancelled() {
        slaTimerPort.schedule(workOrderId, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.REACTION, in(600)),
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.RESOLUTION, in(4800))));

        slaTimerPort.schedule(workOrderId, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.ARRIVAL, in(1200))));

        var byKind = timersByKind();
        assertThat(byKind).hasSize(3);
        assertThat(byKind.get(TimerKind.REACTION).status()).isEqualTo(SlaTimerStatus.CANCELLED);
        assertThat(byKind.get(TimerKind.RESOLUTION).status()).isEqualTo(SlaTimerStatus.CANCELLED);
        assertThat(byKind.get(TimerKind.ARRIVAL).status()).isEqualTo(SlaTimerStatus.ACTIVE);
    }

    @Test
    void schedule_sameKindReusesRow_respectsUnique() {
        slaTimerPort.schedule(workOrderId, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.REACTION, in(600))));
        UUID firstId = timerRepository.findByWorkOrderId(workOrderId).getFirst().id();

        // повторное расписание того же kind (reassign) — та же строка, новый срок
        Instant newDue = in(1200);
        slaTimerPort.schedule(workOrderId, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.REACTION, newDue)));

        var timers = timerRepository.findByWorkOrderId(workOrderId);
        assertThat(timers).hasSize(1);
        assertThat(timers.getFirst().id()).isEqualTo(firstId);
        assertThat(timers.getFirst().status()).isEqualTo(SlaTimerStatus.ACTIVE);
        assertThat(timers.getFirst().dueAt()).isEqualTo(newDue);
    }

    @Test
    void schedule_breachedTimerResetsToActiveWithoutEscalation() {
        slaTimerPort.schedule(workOrderId, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.RESOLUTION, in(600))));
        SlaTimer timer = timerRepository.findByWorkOrderId(workOrderId).getFirst();
        timer.markBreached(TestClockConfiguration.CLOCK.now());
        timer.escalate(2);
        timerRepository.save(timer);

        slaTimerPort.schedule(workOrderId, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.RESOLUTION, in(6000))));

        SlaTimer reset = timerRepository.findByWorkOrderId(workOrderId).getFirst();
        assertThat(reset.status()).isEqualTo(SlaTimerStatus.ACTIVE);
        assertThat(reset.escalatedLevel()).isZero();
        assertThat(reset.breachedAt()).isNull();
    }

    @Test
    void schedule_duplicateKindsInOneCallConflicts() {
        assertThatThrownBy(() -> slaTimerPort.schedule(workOrderId, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.REACTION, in(600)),
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.REACTION, in(700)))))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThat(timerRepository.findByWorkOrderId(workOrderId)).isEmpty();
    }

    @Test
    void cancelAll_cancelsOnlyActive_keepsMet() {
        slaTimerPort.schedule(workOrderId, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.REACTION, in(600)),
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.ARRIVAL, in(1200))));
        slaTimerPort.markMet(workOrderId, SlaTimerPort.REACTION);

        slaTimerPort.cancelAll(workOrderId);

        var byKind = timersByKind();
        assertThat(byKind.get(TimerKind.REACTION).status()).isEqualTo(SlaTimerStatus.MET);
        assertThat(byKind.get(TimerKind.ARRIVAL).status()).isEqualTo(SlaTimerStatus.CANCELLED);
    }

    @Test
    void markMet_unknownTimerOrClosedTimerIsNoOp() {
        // таймера нет — no-op, исключения нет
        slaTimerPort.markMet(workOrderId, SlaTimerPort.REACTION);
        assertThat(timerRepository.findByWorkOrderId(workOrderId)).isEmpty();

        // BREACHED не поднимается до MET
        slaTimerPort.schedule(workOrderId, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.REACTION, in(-60))));
        SlaTimer breached = timerRepository.findByWorkOrderId(workOrderId).getFirst();
        breached.markBreached(TestClockConfiguration.CLOCK.now());
        timerRepository.save(breached);

        slaTimerPort.markMet(workOrderId, SlaTimerPort.REACTION);
        assertThat(timerRepository.findByWorkOrderId(workOrderId).getFirst().status())
                .isEqualTo(SlaTimerStatus.BREACHED);
    }

    @Test
    void schedule_timerRequiresExistingWorkOrder_fk() {
        UUID unknownWo = UUID.randomUUID();
        assertThatThrownBy(() -> slaTimerPort.schedule(unknownWo, List.of(
                new SlaTimerPort.SlaTimerSpec(SlaTimerPort.REACTION, in(600)))))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
}
