package ru.storeops.core.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecordRepository;
import ru.storeops.core.flow.infrastructure.persistence.SlaTimerPoller;
import ru.storeops.core.ops.application.WorkOrderService;
import ru.storeops.core.ops.application.dto.AssignRequest;
import ru.storeops.core.ops.application.dto.ReassignRequest;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.FixedClock;

/**
 * Сброс флагов SLA-нарушений при перезапуске таймеров (#287): нарушение вызывается
 * сдвигом тестовых часов за due_at и вызовом SlaTimerPoller.tick() (как в
 * LifecycleE2eTest). Первое нарушение — одно событие wo.sla_breached; после reassign
 * (и reject для RESOLUTION) повторное нарушение того же типа — второе событие
 * (до исправления событие терялось: флаг оставался true). Полный Spring-контекст,
 * реальные WorkOrderService/WorkOrderPort/SlaTimerAdapter, PostgreSQL Testcontainers.
 */
class SlaFlagsResetIntegrationTest extends AbstractIntegrationTest {

    @Autowired WorkOrderService workOrderService;
    @Autowired WorkOrderPort workOrderPort;
    @Autowired SlaTimerRepository slaTimers;
    @Autowired OutboxRecordRepository outboxRepository;
    @Autowired ClockPort clock;
    @Autowired JdbcTemplate jdbc;

    // фиксированные идентификаторы сценария (свой префикс e2 — вне e2e-сценария)
    private static final UUID NETWORK = UUID.fromString("e2000000-0000-0000-0000-000000000001");
    private static final UUID ZONE = UUID.fromString("e2000000-0000-0000-0000-000000000002");
    private static final UUID STORE = UUID.fromString("e2000000-0000-0000-0000-000000000003");
    private static final UUID CONTRACTOR = UUID.fromString("e2000000-0000-0000-0000-000000000004");
    private static final UUID CONTRACT = UUID.fromString("e2000000-0000-0000-0000-000000000005");
    private static final UUID SLA_POLICY = UUID.fromString("e2000000-0000-0000-0000-000000000006");
    private static final UUID DISPATCHER = UUID.fromString("e2000000-0000-0000-0000-000000000007");
    private static final UUID TECH = UUID.fromString("e2000000-0000-0000-0000-000000000008");
    private static final UUID TECH2 = UUID.fromString("e2000000-0000-0000-0000-000000000009");
    private static final UUID DIRECTOR = UUID.fromString("e2000000-0000-0000-0000-00000000000a");
    private static final UUID WORK_ORDER = UUID.fromString("e2000000-0000-0000-0000-00000000000b");

    /** Политика 60/240/1440 минут: сдвиг на 1441 минуту выводит за дедлайны все таймеры. */
    private static final Duration PAST_ALL_DEADLINES = Duration.ofMinutes(1441);
    private static final Instant BASE = Instant.parse("2026-11-09T10:00:00Z");

    @BeforeEach
    void seedScenarioData() {
        jdbc.update("""
                INSERT INTO service_zone (id, name) VALUES (?, 'Зона SLA-flags') ON CONFLICT (id) DO NOTHING
                """, ZONE);
        jdbc.update("""
                INSERT INTO network (id, code, name) VALUES (?, 'NET-FLAGS', 'Сеть SLA-flags') ON CONFLICT (id) DO NOTHING
                """, NETWORK);
        jdbc.update("""
                INSERT INTO store (id, network_id, service_zone_id, code, name, latitude, longitude)
                VALUES (?, ?, ?, 'FLG-001', 'Магазин SLA-flags', 55.751244, 37.618423)
                ON CONFLICT (id) DO NOTHING
                """, STORE, NETWORK, ZONE);
        jdbc.update("""
                INSERT INTO contractor (id, name) VALUES (?, 'Подрядчик SLA-flags') ON CONFLICT (id) DO NOTHING
                """, CONTRACTOR);
        jdbc.update("""
                INSERT INTO sla_policy (id, code, name, priority, reaction_minutes, arrival_minutes, resolution_minutes)
                VALUES (?, 'FLG-MED', 'Политика SLA-flags', 'MEDIUM', 60, 240, 1440)
                ON CONFLICT (id) DO NOTHING
                """, SLA_POLICY);
        jdbc.update("""
                INSERT INTO contract (id, contractor_id, network_id, number, valid_from, valid_until, status)
                VALUES (?, ?, ?, 'FLG-CT-1', CURRENT_DATE - 1, CURRENT_DATE + 365, 'ACTIVE')
                ON CONFLICT (id) DO NOTHING
                """, CONTRACT, CONTRACTOR, NETWORK);
        jdbc.update("INSERT INTO contract_zone (contract_id, service_zone_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                CONTRACT, ZONE);
        insertUser(DISPATCHER, "flags-dispatcher", "Диспетчер SLA-flags", "DISPATCHER", NETWORK, null, null);
        insertUser(TECH, "flags-tech-1", "Техник 1 SLA-flags", "TECHNICIAN", null, null, CONTRACTOR);
        insertUser(TECH2, "flags-tech-2", "Техник 2 SLA-flags", "TECHNICIAN", null, null, CONTRACTOR);
        insertUser(DIRECTOR, "flags-director", "Директор SLA-flags", "STORE_DIRECTOR", NETWORK, STORE, null);
        jdbc.update("""
                INSERT INTO work_order (id, number, network_id, store_id, origin, title, priority, status, sla_policy_id)
                VALUES (?, 'WO-FLAGS-0001', ?, ?, 'INCIDENT', 'Наряд для сброса SLA-флагов', 'HIGH', 'NEW', ?)
                """, WORK_ORDER, NETWORK, STORE, SLA_POLICY);
        outboxRepository.deleteAll();
        // герметичность: tick() поллера глобален — чужие ACTIVE-таймеры прежних тестов
        // с прошлым due_at нарушились бы моим тиком (как в SlaTimerPollerIntegrationTest)
        jdbc.update("DELETE FROM sla_timer");
        ((FixedClock) clock).set(BASE);
    }

    @AfterEach
    void cleanupScenarioData() {
        // тест обязан убирать за собой: общая БД, чужие тесты считают строки без скоупа
        SecurityContextHolder.clearContext();
        jdbc.update("DELETE FROM outbox");
        jdbc.update("DELETE FROM notification WHERE recipient_id IN (?, ?, ?, ?)",
                DISPATCHER, TECH, TECH2, DIRECTOR);
        jdbc.update("DELETE FROM sla_timer WHERE work_order_id = ?", WORK_ORDER);
        jdbc.update("DELETE FROM wo_status_history WHERE work_order_id = ?", WORK_ORDER);
        jdbc.update("DELETE FROM work_order WHERE id = ?", WORK_ORDER);
        jdbc.update("DELETE FROM app_user_role WHERE user_id IN (?, ?, ?, ?)",
                DISPATCHER, TECH, TECH2, DIRECTOR);
        jdbc.update("DELETE FROM app_user WHERE id IN (?, ?, ?, ?)", DISPATCHER, TECH, TECH2, DIRECTOR);
        jdbc.update("DELETE FROM contract_zone WHERE contract_id = ?", CONTRACT);
        jdbc.update("DELETE FROM contract WHERE id = ?", CONTRACT);
        jdbc.update("DELETE FROM contractor WHERE id = ?", CONTRACTOR);
        jdbc.update("DELETE FROM sla_policy WHERE id = ?", SLA_POLICY);
        jdbc.update("DELETE FROM store WHERE id = ?", STORE);
        jdbc.update("DELETE FROM network WHERE id = ?", NETWORK);
        jdbc.update("DELETE FROM service_zone WHERE id = ?", ZONE);
    }

    private void insertUser(UUID id, String username, String fullName, String role,
                            UUID networkId, UUID storeId, UUID contractorId) {
        jdbc.update("""
                INSERT INTO app_user (id, username, password_hash, full_name, network_id, store_id, contractor_id, is_active)
                VALUES (?, ?, 'x', ?, ?, ?, ?, true)
                """, id, username, fullName, networkId, storeId, contractorId);
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?) ON CONFLICT DO NOTHING", id, role);
    }

    private void loginDispatcher() {
        CurrentUser user = new CurrentUser(DISPATCHER, "flags-dispatcher", "Диспетчер SLA-flags",
                Set.of(Role.DISPATCHER), NETWORK, null, null);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    private void advancePastDeadlines() {
        ((FixedClock) clock).advance(PAST_ALL_DEADLINES);
    }

    private void tickPoller() {
        new SlaTimerPoller(slaTimers, workOrderPort, clock, Duration.ofHours(2)).tick();
    }

    private Boolean flag(String column) {
        return jdbc.queryForObject(
                "SELECT " + column + " FROM work_order WHERE id = ?", Boolean.class, WORK_ORDER);
    }

    /** Число событий wo.sla_breached данного типа таймера у наряда сценария. */
    @SuppressWarnings("unchecked")
    private long breachEvents(String timerKind) {
        return outboxRepository.findAll().stream()
                .filter(r -> r.eventType().equals("wo.sla_breached"))
                .filter(r -> r.aggregateId().equals(WORK_ORDER.toString()))
                // payload outbox-записи — конверт; данные события — во вложенном "payload"
                .filter(r -> timerKind.equals(
                        ((Map<String, Object>) r.payload().get("payload")).get("timerKind")))
                .count();
    }

    @Test
    void reassign_resetsFlagsAndSecondBreachEmitsEventsAgain() {
        loginDispatcher();
        workOrderService.assign(WORK_ORDER, new AssignRequest(CONTRACTOR, TECH, null, null, null));

        // первая попытка SLA: часы за все три дедлайна → по событию на каждый тип
        advancePastDeadlines();
        tickPoller();
        assertThat(flag("reaction_breached")).isTrue();
        assertThat(flag("arrival_breached")).isTrue();
        assertThat(flag("resolution_breached")).isTrue();
        assertThat(breachEvents("REACTION")).isEqualTo(1);
        assertThat(breachEvents("ARRIVAL")).isEqualTo(1);
        assertThat(breachEvents("RESOLUTION")).isEqualTo(1);

        // переназначение: таймеры перезапускаются — флаги нарушений сбрасываются
        workOrderService.reassign(WORK_ORDER, new ReassignRequest(CONTRACTOR, TECH2, null, null, null));
        assertThat(flag("reaction_breached")).isFalse();
        assertThat(flag("arrival_breached")).isFalse();
        assertThat(flag("resolution_breached")).isFalse();

        // вторая попытка: повторное нарушение каждого типа → второе событие каждого типа
        advancePastDeadlines();
        tickPoller();
        assertThat(breachEvents("REACTION")).isEqualTo(2);
        assertThat(breachEvents("ARRIVAL")).isEqualTo(2);
        assertThat(breachEvents("RESOLUTION")).isEqualTo(2);
        assertThat(flag("reaction_breached")).isTrue();
    }

    @Test
    void reject_resetsResolutionFlagAndSecondBreachEmitsEventAgain() {
        loginDispatcher();
        workOrderService.assign(WORK_ORDER, new AssignRequest(CONTRACTOR, TECH, null, null, null));

        // первая попытка SLA: часы за все дедлайны → REACTION и RESOLUTION нарушены
        advancePastDeadlines();
        tickPoller();
        assertThat(flag("resolution_breached")).isTrue();
        assertThat(breachEvents("RESOLUTION")).isEqualTo(1);

        // перевод в SUBMITTED прямой правкой (путь техника вне скоупа проверки), затем reject:
        // SUBMITTED → REOPENED с перезапуском RESOLUTION-дедлайна и сбросом его флага
        jdbc.update("UPDATE work_order SET status = 'SUBMITTED' WHERE id = ?", WORK_ORDER);
        workOrderPort.reject(WORK_ORDER, DIRECTOR, "не устранено");
        assertThat(jdbc.queryForObject(
                "SELECT status FROM work_order WHERE id = ?", String.class, WORK_ORDER)).isEqualTo("REOPENED");
        assertThat(flag("resolution_breached")).isFalse();
        // reject сбрасывает только resolutionBreached
        assertThat(flag("reaction_breached")).isTrue();

        // вторая попытка RESOLUTION: повторное нарушение → второе событие
        advancePastDeadlines();
        tickPoller();
        assertThat(breachEvents("RESOLUTION")).isEqualTo(2);
        // REACTION-таймер после reject не входит в новый набор и остаётся BREACHED — без нового события
        assertThat(breachEvents("REACTION")).isEqualTo(1);
    }
}
