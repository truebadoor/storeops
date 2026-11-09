package ru.storeops.core.shared.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AggregateRootTest {

    private static final class StubAggregate extends AggregateRoot {
        private final UUID id = UUID.randomUUID();

        @Override
        public UUID id() {
            return id;
        }

        void doSomething() {
            registerEvent(new DomainEvent(
                    UUID.randomUUID(), Instant.now(), "stub", id, "stub.something", Map.of("k", "v")));
        }
    }

    @Test
    void registersDomainEventsInOrder() {
        var aggregate = new StubAggregate();
        aggregate.doSomething();
        aggregate.doSomething();

        var events = aggregate.pullDomainEvents();
        assertThat(events).hasSize(2);
        assertThat(events.get(0).type()).isEqualTo("stub.something");
        assertThat(events.get(1).type()).isEqualTo("stub.something");
    }

    @Test
    void pullDomainEventsReturnsAndClearsPendingEvents() {
        var aggregate = new StubAggregate();
        aggregate.doSomething();

        assertThat(aggregate.pullDomainEvents()).hasSize(1);
        assertThat(aggregate.pullDomainEvents()).isEmpty();
    }
}
