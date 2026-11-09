package ru.storeops.core.flow.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import ru.storeops.core.ops.application.port.PmGenerationPort;

/**
 * PmSchedulerJob: вызывает generateDue() (реализация ops), молча пропускает,
 * если порт недоступен.
 */
class PmSchedulerJobTest {

    @Test
    void run_callsGenerateDue() {
        AtomicInteger calls = new AtomicInteger();
        PmGenerationPort generation = () -> calls.incrementAndGet();
        ObjectProvider<PmGenerationPort> provider = provider(() -> generation);

        new PmSchedulerJob(provider).run();

        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void run_portAbsentDoesNotThrow() {
        ObjectProvider<PmGenerationPort> provider = provider(() -> null);

        assertThatCode(() -> new PmSchedulerJob(provider).run())
                .doesNotThrowAnyException();
    }

    private ObjectProvider<PmGenerationPort> provider(Supplier<PmGenerationPort> supplier) {
        return new ObjectProvider<>() {
            @Override
            public PmGenerationPort getObject(Object... args) {
                return supplier.get();
            }

            @Override
            public PmGenerationPort getObject() {
                return supplier.get();
            }

            @Override
            public PmGenerationPort getIfAvailable() {
                return supplier.get();
            }

            @Override
            public PmGenerationPort getIfUnique() {
                return supplier.get();
            }
        };
    }
}
