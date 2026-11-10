package ru.storeops.core.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.TaskScheduler;

/**
 * No-op шедулинг для тестовых контекстов с {@code storeops.jobs.enabled=true}: бины
 * с @Scheduled регистрируются, но фоновых исполнений нет — шедулеры вызываются вручную
 * через прокси бина. Гонка теста с фоновым тиком невозможна в принципе (#9).
 *
 * <pre>{@code
 * @Import(NoopSchedulingConfiguration.class)   // рядом с AbstractIntegrationTest
 * }</pre>
 */
@TestConfiguration(proxyBeanMethods = false)
public class NoopSchedulingConfiguration {

    @Bean
    @Primary
    TaskScheduler neverSchedulingScheduler() {
        return new NeverSchedulingScheduler();
    }
}
