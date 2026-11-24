package ru.storeops.core.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import ru.storeops.core.flow.application.DomainEventHandler;
import ru.storeops.core.flow.infrastructure.persistence.OutboxPoller;
import ru.storeops.core.flow.infrastructure.persistence.OutboxRecordRepository;
import ru.storeops.core.flow.infrastructure.persistence.SlaTimerPoller;
import ru.storeops.core.flow.domain.SlaTimerRepository;
import ru.storeops.core.identity.infrastructure.security.JwtTokenAdapter;
import ru.storeops.core.ops.application.port.WorkOrderPort;
import ru.storeops.core.shared.application.port.ClockPort;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;

/**
 * Кросс-контекстный E2E полного жизненного цикла наряда (API→service→DB, реальные
 * адаптеры всех контекстов — без фейков): инцидент → назначение (валидация договора
 * через настоящий ContractZoneLookupAdapter) → исполнение техником (чек-ин с гео по
 * настоящему StoreLookupAdapter, фото, чек-лист, запчасти, submit) → приёмка директором
 * → акт → подтверждение → закрытие (+ инцидент RESOLVED, уведомления через настоящий
 * outbox+handler). Ветки: reject→reopen→reassign; SLA breach→эскалация уровня 2.
 */
@AutoConfigureMockMvc
class LifecycleE2eTest extends AbstractIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenAdapter tokens;
    @Autowired OutboxRecordRepository outboxRepository;
    @Autowired List<DomainEventHandler> eventHandlers;
    @Autowired SlaTimerRepository slaTimers;
    @Autowired WorkOrderPort workOrderPort;
    @Autowired ClockPort clock;

    // фиксированные идентификаторы сценария
    private static final UUID NETWORK = UUID.fromString("e1000000-0000-0000-0000-000000000001");
    private static final UUID ZONE = UUID.fromString("e1000000-0000-0000-0000-000000000002");
    private static final UUID STORE = UUID.fromString("e1000000-0000-0000-0000-000000000003");
    private static final UUID CONTRACTOR = UUID.fromString("e1000000-0000-0000-0000-000000000004");
    private static final UUID CONTRACT = UUID.fromString("e1000000-0000-0000-0000-000000000005");
    private static final UUID SLA_POLICY = UUID.fromString("e1000000-0000-0000-0000-000000000006");
    private static final UUID DISPATCHER = UUID.fromString("e1000000-0000-0000-0000-000000000007");
    private static final UUID TECH = UUID.fromString("e1000000-0000-0000-0000-000000000008");
    private static final UUID DIRECTOR = UUID.fromString("e1000000-0000-0000-0000-000000000009");

    private static final byte[] PNG = new byte[] {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52 };

    @BeforeEach
    void seedScenarioData() {
        // скоупированная вставка демо-данных сценария (идемпотентно по фиксированным id)
        jdbc.update("""
                INSERT INTO service_zone (id, name) VALUES (?, 'Зона E2E') ON CONFLICT (id) DO NOTHING
                """, ZONE);
        jdbc.update("""
                INSERT INTO network (id, code, name) VALUES (?, 'NET-E2E', 'Сеть E2E') ON CONFLICT (id) DO NOTHING
                """, NETWORK);
        jdbc.update("""
                INSERT INTO store (id, network_id, service_zone_id, code, name, latitude, longitude)
                VALUES (?, ?, ?, 'E2E-001', 'Магазин E2E', 55.751244, 37.618423)
                ON CONFLICT (id) DO NOTHING
                """, STORE, NETWORK, ZONE);
        jdbc.update("""
                INSERT INTO contractor (id, name, inn) VALUES (?, 'Подрядчик E2E', '9700123456')
                ON CONFLICT (id) DO NOTHING
                """, CONTRACTOR);
        jdbc.update("""
                INSERT INTO sla_policy (id, code, name, priority, reaction_minutes, arrival_minutes, resolution_minutes)
                VALUES (?, 'E2E-MED', 'Политика E2E', 'MEDIUM', 60, 240, 1440)
                ON CONFLICT (id) DO NOTHING
                """, SLA_POLICY);
        jdbc.update("""
                INSERT INTO contract (id, contractor_id, network_id, number, valid_from, valid_until, status)
                VALUES (?, ?, ?, 'E2E-CT-1', CURRENT_DATE - 1, CURRENT_DATE + 365, 'ACTIVE')
                ON CONFLICT (id) DO NOTHING
                """, CONTRACT, CONTRACTOR, NETWORK);
        jdbc.update("INSERT INTO contract_zone (contract_id, service_zone_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                CONTRACT, ZONE);
        upsertUser(DISPATCHER, "e2e-dispatcher", "Диспетчер E2E", "DISPATCHER", NETWORK, null, null);
        upsertUser(TECH, "e2e-tech", "Техник E2E", "TECHNICIAN", null, null, CONTRACTOR);
        upsertUser(DIRECTOR, "e2e-director", "Директор E2E", "STORE_DIRECTOR", NETWORK, STORE, null);
        outboxRepository.deleteAll();
        TestClockConfiguration.CLOCK.set(Instant.parse("2026-11-09T10:00:00Z"));
    }

    @AfterEach
    void cleanupScenarioData() {
        // тест обязан убирать за собой: общая БД, чужие тесты считают строки без скоупа
        // (audit_log — append-only, не удаляется; outbox чистится целиком как в других базах тестов)
        jdbc.update("DELETE FROM outbox");
        jdbc.update("DELETE FROM notification WHERE recipient_id IN (?, ?, ?)", DISPATCHER, TECH, DIRECTOR);
        jdbc.update("DELETE FROM attachment WHERE visit_id IN (SELECT id FROM visit WHERE work_order_id IN (SELECT id FROM work_order WHERE network_id = ?))", NETWORK);
        jdbc.update("DELETE FROM part_consumption WHERE work_order_id IN (SELECT id FROM work_order WHERE network_id = ?)", NETWORK);
        jdbc.update("DELETE FROM acceptance WHERE work_order_id IN (SELECT id FROM work_order WHERE network_id = ?)", NETWORK);
        jdbc.update("DELETE FROM act WHERE work_order_id IN (SELECT id FROM work_order WHERE network_id = ?)", NETWORK);
        jdbc.update("DELETE FROM visit WHERE work_order_id IN (SELECT id FROM work_order WHERE network_id = ?)", NETWORK);
        jdbc.update("DELETE FROM sla_timer WHERE work_order_id IN (SELECT id FROM work_order WHERE network_id = ?)", NETWORK);
        jdbc.update("DELETE FROM wo_status_history WHERE work_order_id IN (SELECT id FROM work_order WHERE network_id = ?)", NETWORK);
        jdbc.update("DELETE FROM work_order WHERE network_id = ?", NETWORK);
        jdbc.update("DELETE FROM incident WHERE network_id = ?", NETWORK);
        jdbc.update("DELETE FROM app_user_role WHERE user_id IN (?, ?, ?)", DISPATCHER, TECH, DIRECTOR);
        jdbc.update("DELETE FROM app_user WHERE id IN (?, ?, ?)", DISPATCHER, TECH, DIRECTOR);
        jdbc.update("DELETE FROM contract_zone WHERE contract_id = ?", CONTRACT);
        jdbc.update("DELETE FROM contract WHERE id = ?", CONTRACT);
        jdbc.update("DELETE FROM contractor WHERE id = ?", CONTRACTOR);
        jdbc.update("DELETE FROM sla_policy WHERE id = ?", SLA_POLICY);
        jdbc.update("DELETE FROM store WHERE id = ?", STORE);
        jdbc.update("DELETE FROM network WHERE id = ?", NETWORK);
        jdbc.update("DELETE FROM service_zone WHERE id = ?", ZONE);
    }

    private void upsertUser(UUID id, String username, String fullName, String role,
                            UUID networkId, UUID storeId, UUID contractorId) {
        jdbc.update("""
                INSERT INTO app_user (id, username, password_hash, full_name, network_id, store_id, contractor_id, is_active)
                VALUES (?, ?, 'x', ?, ?, ?, ?, true)
                ON CONFLICT (id) DO UPDATE SET full_name = EXCLUDED.full_name,
                    network_id = EXCLUDED.network_id, store_id = EXCLUDED.store_id,
                    contractor_id = EXCLUDED.contractor_id
                """, id, username, fullName, networkId, storeId, contractorId);
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?) ON CONFLICT DO NOTHING", id, role);
    }

    private String token(UUID userId, String username, Role role, UUID networkId, UUID storeId, UUID contractorId) {
        return tokens.issue(new CurrentUser(userId, username, username,
                role == null ? java.util.Set.of() : java.util.Set.of(role), networkId, storeId, contractorId));
    }

    private String dispatcherToken() {
        return token(DISPATCHER, "e2e-dispatcher", Role.DISPATCHER, null, null, null);
    }

    private String techToken() {
        return token(TECH, "e2e-tech", Role.TECHNICIAN, null, null, CONTRACTOR);
    }

    private String directorToken() {
        return token(DIRECTOR, "e2e-director", Role.STORE_DIRECTOR, NETWORK, STORE, null);
    }

    private UUID createIncidentWorkOrder(String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/incidents")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"storeId": "%s", "category": "REFRIGERATION", "priority": "MEDIUM",
                                 "description": "%s"}
                                """.formatted(STORE, title)))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        return UUID.fromString(com.jayway.jsonpath.JsonPath.read(body, "$.workOrderId"));
    }

    private void assign(UUID woId) throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"contractorId": "%s", "technicianId": "%s"}
                                """.formatted(CONTRACTOR, TECH)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    private UUID checkInAndPrepare(UUID woId, String clientOperationId) throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/acknowledge", woId)
                        .header("Authorization", "Bearer " + techToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));
        mockMvc.perform(post("/api/work-orders/{id}/en-route", woId)
                        .header("Authorization", "Bearer " + techToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EN_ROUTE"));

        MvcResult checkin = mockMvc.perform(post("/api/work-orders/{id}/check-in", woId)
                        .header("Authorization", "Bearer " + techToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"latitude": 55.751300, "longitude": 37.618500, "source": "GPS", "clientOperationId": "%s"}
                                """.formatted(clientOperationId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.geofenceOk").value(true))
                .andReturn();
        return UUID.fromString(com.jayway.jsonpath.JsonPath.read(
                checkin.getResponse().getContentAsString(), "$.id"));
    }

    private void uploadPhotosAndChecklistAndParts(UUID woId, UUID visitId) throws Exception {
        mockMvc.perform(multipart("/api/visits/{visitId}/photos", visitId)
                        .file(new MockMultipartFile("file", "before.png", "image/png", PNG))
                        .param("kind", "PHOTO_BEFORE")
                        .header("Authorization", "Bearer " + techToken()))
                .andExpect(status().isCreated());
        mockMvc.perform(multipart("/api/visits/{visitId}/photos", visitId)
                        .file(new MockMultipartFile("file", "after.png", "image/png", PNG))
                        .param("kind", "PHOTO_AFTER")
                        .header("Authorization", "Bearer " + techToken()))
                .andExpect(status().isCreated());
        mockMvc.perform(put("/api/visits/{visitId}/checklist", visitId)
                        .header("Authorization", "Bearer " + techToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items": [{"label": "Проверка конденсатора", "answer": "OK"}, {"label": "Проверка уплотнителя двери", "answer": "FAIL", "comment": "потёк уплотнитель"}]}
                                """))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/visits/{visitId}/parts", visitId)
                        .header("Authorization", "Bearer " + techToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Хладагент R-404a", "quantity": 1.5, "unit": "кг", "unitPrice": 1200}
                                """))
                .andExpect(status().isCreated());
    }

    private void dispatchOutbox() {
        new OutboxPoller(outboxRepository, eventHandlers, clock).tick();
    }

    @Test
    void lifecycle_happyPathIncidentToActAndClose() throws Exception {
        UUID woId = createIncidentWorkOrder("Не морозит витрина №3");
        assertThat(woId).isNotNull();

        assign(woId);
        UUID visitId = checkInAndPrepare(woId, "e2e-op-1");
        uploadPhotosAndChecklistAndParts(woId, visitId);

        mockMvc.perform(post("/api/work-orders/{id}/submit", woId)
                        .header("Authorization", "Bearer " + techToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\": \"заменил уплотнитель\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        dispatchOutbox();
        // уведомление технику о назначении доставлено через настоящий outbox + notification-хендлер
        MvcResult notifications = mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + techToken()))
                .andExpect(status().isOk())
                .andReturn();
        String body = notifications.getResponse().getContentAsString();
        assertThat(body).contains("wo.assigned");

        // приёмка директором магазина → ACCEPTED + акт DRAFT
        mockMvc.perform(post("/api/work-orders/{id}/acceptance", woId)
                        .header("Authorization", "Bearer " + directorToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\": \"ACCEPTED\", \"comment\": \"принято\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        UUID actId = jdbc.queryForObject(
                "SELECT id FROM act WHERE work_order_id = ?", (rs, i) -> UUID.fromString(rs.getString("id")), woId);
        assertThat(actId).isNotNull();
        assertThat(jdbc.queryForObject(
                "SELECT status FROM act WHERE id = ?", String.class, actId)).isEqualTo("DRAFT");

        mockMvc.perform(post("/api/acts/{id}/confirm", actId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 1200}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        mockMvc.perform(post("/api/work-orders/{id}/close", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\": \"закрыто\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        // связанный инцидент разрешён
        UUID incidentId = jdbc.queryForObject(
                "SELECT incident_id FROM work_order WHERE id = ?",
                (rs, i) -> UUID.fromString(rs.getString("incident_id")), woId);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM incident WHERE id = ?", String.class, incidentId)).isEqualTo("RESOLVED");

        dispatchOutbox();
        assertThat(jdbc.queryForList(
                "SELECT action FROM audit_log WHERE action LIKE 'wo.%'", String.class))
                .contains("wo.closed", "wo.accepted", "wo.assigned");
    }

    @Test
    void lifecycle_rejectReopensAndReassignmentContinues() throws Exception {
        UUID woId = createIncidentWorkOrder("Протекает холодильный цех");
        assign(woId);
        UUID visitId = checkInAndPrepare(woId, "e2e-op-rej");
        uploadPhotosAndChecklistAndParts(woId, visitId);
        mockMvc.perform(post("/api/work-orders/{id}/submit", woId)
                        .header("Authorization", "Bearer " + techToken()))
                .andExpect(status().isOk());

        // приёмка отклонена → наряд REOPENED, акта нет
        mockMvc.perform(post("/api/work-orders/{id}/acceptance", woId)
                        .header("Authorization", "Bearer " + directorToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\": \"REJECTED\", \"comment\": \"не устранено\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REOPENED"));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM act WHERE work_order_id = ?", Long.class, woId)).isZero();

        // после REOPENED переход в исполнение — через assign (NEW|REOPENED→ASSIGNED)
        mockMvc.perform(post("/api/work-orders/{id}/assign", woId)
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contractorId\": \"%s\", \"technicianId\": \"%s\"}".formatted(CONTRACTOR, TECH)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));

        mockMvc.perform(post("/api/work-orders/{id}/acknowledge", woId)
                        .header("Authorization", "Bearer " + techToken()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/en-route", woId)
                        .header("Authorization", "Bearer " + techToken()))
                .andExpect(status().isOk());
        // новый чек-ин после reopen (новый визит) → IN_PROGRESS
        mockMvc.perform(post("/api/work-orders/{id}/check-in", woId)
                        .header("Authorization", "Bearer " + techToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\": 55.751300, \"longitude\": 37.618500, \"source\": \"GPS\", \"clientOperationId\": \"e2e-op-rej-2\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.geofenceOk").value(true));
    }

    @Test
    void lifecycle_slaBreachEscalatesThroughTwoLevels() throws Exception {
        UUID woId = createIncidentWorkOrder("SLA-сценарий");
        assign(woId);

        // назначенный техник не принял наряд — реакционный дедлайн истекает
        TestClockConfiguration.CLOCK.advance(Duration.ofMinutes(61));
        new SlaTimerPoller(slaTimers, workOrderPort, clock, Duration.ofHours(2)).tick();

        assertThat(jdbc.queryForObject(
                "SELECT reaction_breached FROM work_order WHERE id = ?", Boolean.class, woId)).isTrue();
        assertThat(jdbc.queryForList(
                "SELECT kind FROM sla_timer WHERE work_order_id = ? AND status = 'BREACHED'", String.class, woId))
                .containsExactly("REACTION");

        dispatchOutbox();
        // диспетчер получил уведомление о нарушении SLA
        Integer breachNotifications = jdbc.queryForObject("""
                SELECT count(*) FROM notification WHERE recipient_id = ? AND event_type = 'wo.sla_breached'
                """, Integer.class, DISPATCHER);
        assertThat(breachNotifications).isGreaterThanOrEqualTo(1);

        // через 2 часа после нарушения — эскалация уровня 2 (ровно один раз)
        TestClockConfiguration.CLOCK.advance(Duration.ofHours(3));
        new SlaTimerPoller(slaTimers, workOrderPort, clock, Duration.ofHours(2)).tick();
        Integer escalatedLevel = jdbc.queryForObject(
                "SELECT escalated_level FROM sla_timer WHERE work_order_id = ? AND kind = 'REACTION'",
                Integer.class, woId);
        assertThat(escalatedLevel).isEqualTo(2);

        // повторный тик не дублирует эскалацию
        new SlaTimerPoller(slaTimers, workOrderPort, clock, Duration.ofHours(2)).tick();
        assertThat(jdbc.queryForObject(
                "SELECT escalated_level FROM sla_timer WHERE work_order_id = ? AND kind = 'REACTION'",
                Integer.class, woId)).isEqualTo(2);
    }
}
