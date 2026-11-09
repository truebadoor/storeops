package ru.storeops.core.flow.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * Домен SLA-таймера: жизненный цикл ACTIVE → MET|BREACHED|CANCELLED, повторное
 * расписание, эскалация уровня 2 ровно один раз.
 */
class SlaTimerTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");
    private static final UUID WORK_ORDER = UUID.randomUUID();

    private SlaTimer activeTimer() {
        return SlaTimer.schedule(WORK_ORDER, TimerKind.REACTION, NOW.plusSeconds(600), NOW);
    }

    @Test
    void schedule_newTimerIsActiveWithZeroEscalation() {
        SlaTimer timer = activeTimer();

        assertThat(timer.status()).isEqualTo(SlaTimerStatus.ACTIVE);
        assertThat(timer.escalatedLevel()).isZero();
        assertThat(timer.breachedAt()).isNull();
        assertThat(timer.workOrderId()).isEqualTo(WORK_ORDER);
        assertThat(timer.kind()).isEqualTo(TimerKind.REACTION);
    }

    @Test
    void schedule_missingDueAtOrWorkOrderRejected() {
        assertThatThrownBy(() -> SlaTimer.schedule(WORK_ORDER, TimerKind.REACTION, null, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThatThrownBy(() -> SlaTimer.schedule(null, TimerKind.REACTION, NOW, NOW))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void markBreached_setsBreachedLevelOneAndTimestamp() {
        SlaTimer timer = activeTimer();

        timer.markBreached(NOW.plusSeconds(700));

        assertThat(timer.status()).isEqualTo(SlaTimerStatus.BREACHED);
        assertThat(timer.breachedAt()).isEqualTo(NOW.plusSeconds(700));
        assertThat(timer.escalatedLevel()).isEqualTo(1);
    }

    @Test
    void markBreached_twiceConflicts() {
        SlaTimer timer = activeTimer();
        timer.markBreached(NOW);

        assertThatThrownBy(() -> timer.markBreached(NOW))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void markBreached_onCancelledOrMetTimerConflicts() {
        SlaTimer met = activeTimer();
        met.markMet();
        assertThatThrownBy(() -> met.markBreached(NOW))
                .isInstanceOf(DomainRuleViolationException.class);

        SlaTimer cancelled = activeTimer();
        cancelled.cancel();
        assertThatThrownBy(() -> cancelled.markBreached(NOW))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void markMet_onlyFromActive() {
        SlaTimer timer = activeTimer();
        timer.markMet();
        assertThat(timer.status()).isEqualTo(SlaTimerStatus.MET);

        assertThatThrownBy(() -> timer.markMet())
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void cancel_onlyFromActive() {
        SlaTimer timer = activeTimer();
        timer.cancel();
        assertThat(timer.status()).isEqualTo(SlaTimerStatus.CANCELLED);

        assertThatThrownBy(() -> timer.cancel())
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void reschedule_fromBreachedReactivatesAndResetsEscalation() {
        SlaTimer timer = activeTimer();
        timer.markBreached(NOW);

        Instant newDue = NOW.plusSeconds(3600);
        timer.reschedule(newDue, NOW);

        assertThat(timer.status()).isEqualTo(SlaTimerStatus.ACTIVE);
        assertThat(timer.dueAt()).isEqualTo(newDue);
        assertThat(timer.escalatedLevel()).isZero();
        assertThat(timer.breachedAt()).isNull();
    }

    @Test
    void reschedule_fromMetOrCancelledReactivates() {
        SlaTimer met = activeTimer();
        met.markMet();
        met.reschedule(NOW.plusSeconds(60), NOW);
        assertThat(met.status()).isEqualTo(SlaTimerStatus.ACTIVE);

        SlaTimer cancelled = activeTimer();
        cancelled.cancel();
        cancelled.reschedule(NOW.plusSeconds(60), NOW);
        assertThat(cancelled.status()).isEqualTo(SlaTimerStatus.ACTIVE);
    }

    @Test
    void escalate_toLevelTwoExactlyOnce() {
        SlaTimer timer = activeTimer();
        timer.markBreached(NOW);

        timer.escalate(2);
        assertThat(timer.escalatedLevel()).isEqualTo(2);

        assertThatThrownBy(() -> timer.escalate(2))
                .isInstanceOf(DomainRuleViolationException.class);
        assertThat(timer.escalatedLevel()).isEqualTo(2);
    }

    @Test
    void escalate_onActiveTimerOrWrongLevelConflicts() {
        SlaTimer active = activeTimer();
        assertThatThrownBy(() -> active.escalate(2))
                .isInstanceOf(DomainRuleViolationException.class);

        SlaTimer breached = activeTimer();
        breached.markBreached(NOW);
        assertThatThrownBy(() -> breached.escalate(3))
                .isInstanceOf(DomainRuleViolationException.class);
    }

    @Test
    void isDue_trueOnlyForActiveTimersAtOrPastDeadline() {
        Instant due = NOW.plusSeconds(600);
        SlaTimer timer = SlaTimer.schedule(WORK_ORDER, TimerKind.RESOLUTION, due, NOW);

        assertThat(timer.isDue(NOW.minusSeconds(1))).isFalse();
        assertThat(timer.isDue(due)).isTrue();
        assertThat(timer.isDue(due.plusSeconds(1))).isTrue();

        timer.markMet();
        assertThat(timer.isDue(due)).isFalse();
    }
}
