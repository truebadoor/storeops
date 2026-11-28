package ru.storeops.core.fulfillment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import ru.storeops.core.identity.infrastructure.security.JwtTokenAdapter;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import ru.storeops.core.testsupport.TestClockConfiguration;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * E2E (#285): переназначение и отмена наряда из IN_PROGRESS прерывают активный визит
 * прежнего техника (INTERRUPTED, checkout_at заполнен), после чего новый техник проходит
 * свой цикл до CLOSED, мутации прерванного визита дают 409, каскадная отмена инцидента
 * прерывает визит так же. Реальные сервисы ops и fulfillment (чек-ин/сдача — HTTP,
 * переходы наряда — реальные); справочники — прямыми INSERT'ами.
 */
@AutoConfigureMockMvc
class VisitInterruptionE2ETest extends AbstractIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtTokenAdapter tokens;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper objectMapper;

    private UUID storeId;
    private UUID contractorId;
    private String dispatcherToken;
    private String tech1Token;
    private String tech2Token;
    private String directorToken;
    private UUID tech1Id;
    private UUID tech2Id;

    @BeforeEach
    void setUp() {
        TestClockConfiguration.CLOCK.set(NOW);
        cleanup();
        seed();
    }

    @Test
    void reassign_fromInProgress_interruptsVisit_newTechnicianDrivesWorkOrderToClosed() throws Exception {
        UUID workOrderId = createIncidentWorkOrder().workOrderId();
        assignTo(workOrderId, tech1Id);
        acknowledgeAndEnRoute(workOrderId, tech1Token);
        UUID visit1 = checkIn(workOrderId, tech1Token);

        mockMvc.perform(post("/api/work-orders/{id}/reassign", workOrderId)
                        .header("Authorization", dispatcherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", contractorId.toString(),
                                "technicianId", tech2Id.toString(),
                                "comment", "техник 1 заболел"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.technicianId").value(tech2Id.toString()));

        // визит прежнего техника прерван с checkout_at (регресс: раньше оставался IN_PROGRESS)
        var interrupted = jdbc.queryForMap("SELECT status, checkout_at FROM visit WHERE id = ?", visit1);
        assertThat(interrupted.get("status")).isEqualTo("INTERRUPTED");
        assertThat(interrupted.get("checkout_at")).isNotNull();

        // новый техник проходит свой цикл: чек-ин создаёт НОВЫЙ визит (раньше — 409 «Повторный чек-ин»)
        acknowledgeAndEnRoute(workOrderId, tech2Token);
        UUID visit2 = checkIn(workOrderId, tech2Token);
        assertThat(visit2).isNotEqualTo(visit1);

        uploadPhoto(visit2, "PHOTO_BEFORE", tech2Token);
        uploadPhoto(visit2, "PHOTO_AFTER", tech2Token);
        saveChecklist(visit2, tech2Token);
        mockMvc.perform(post("/api/work-orders/{id}/submit", workOrderId)
                        .header("Authorization", tech2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\": \"Работы выполнены\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        mockMvc.perform(post("/api/work-orders/{id}/acceptance", workOrderId)
                        .header("Authorization", directorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\": \"ACCEPTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        mockMvc.perform(post("/api/work-orders/{id}/close", workOrderId)
                        .header("Authorization", dispatcherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        assertThat(jdbc.queryForObject("SELECT status FROM work_order WHERE id = ?", String.class, workOrderId))
                .isEqualTo("CLOSED");
        assertThat(jdbc.queryForObject("SELECT status FROM visit WHERE id = ?", String.class, visit1))
                .isEqualTo("INTERRUPTED");
        assertThat(jdbc.queryForObject("SELECT status FROM visit WHERE id = ?", String.class, visit2))
                .isEqualTo("COMPLETED");
    }

    @Test
    void cancel_fromInProgress_interruptsVisit_mutationsReturn409() throws Exception {
        UUID workOrderId = createIncidentWorkOrder().workOrderId();
        assignTo(workOrderId, tech1Id);
        acknowledgeAndEnRoute(workOrderId, tech1Token);
        UUID visitId = checkIn(workOrderId, tech1Token);

        mockMvc.perform(post("/api/work-orders/{id}/cancel", workOrderId)
                        .header("Authorization", dispatcherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"клиент отозвал заявку\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        var interrupted = jdbc.queryForMap("SELECT status, checkout_at FROM visit WHERE id = ?", visitId);
        assertThat(interrupted.get("status")).isEqualTo("INTERRUPTED");
        assertThat(interrupted.get("checkout_at")).isNotNull();

        // фото к прерванному визиту
        mockMvc.perform(multipart("/api/visits/{visitId}/photos", visitId)
                        .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1}))
                        .param("kind", "PHOTO_BEFORE")
                        .header("Authorization", tech1Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Визит прерван — загрузка фото невозможна"));

        // чек-лист прерванного визита
        mockMvc.perform(put("/api/visits/{visitId}/checklist", visitId)
                        .header("Authorization", tech1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [{\"label\": \"Замена фильтра\", \"answer\": \"OK\"}]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Визит прерван — чек-лист изменить нельзя"));

        // запчасти прерванного визита
        mockMvc.perform(post("/api/visits/{visitId}/parts", visitId)
                        .header("Authorization", tech1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Масло\", \"quantity\": 1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Визит прерван — добавление запчастей невозможно"));
    }

    @Test
    void incidentCancel_cascadeInterruptsVisit() throws Exception {
        IncidentWorkOrder wo = createIncidentWorkOrder();
        UUID incidentId = wo.incidentId();
        UUID workOrderId = wo.workOrderId();
        assignTo(workOrderId, tech1Id);
        acknowledgeAndEnRoute(workOrderId, tech1Token);
        UUID visitId = checkIn(workOrderId, tech1Token);

        // инцидентная отмена каскадит наряд только из NEW|ASSIGNED (IN_PROGRESS → 409),
        // а активный визит живёт лишь при IN_PROGRESS — состояние «наряд уже вернули в
        // ASSIGNED, визит ещё не прерван» смоделировано прямым UPDATE, как в ops-тестах
        jdbc.update("UPDATE work_order SET status = 'ASSIGNED' WHERE id = ?", workOrderId);

        mockMvc.perform(post("/api/incidents/{id}/cancel", incidentId)
                        .header("Authorization", dispatcherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"ложная тревога\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        var interrupted = jdbc.queryForMap("SELECT status, checkout_at FROM visit WHERE id = ?", visitId);
        assertThat(interrupted.get("status")).isEqualTo("INTERRUPTED");
        assertThat(interrupted.get("checkout_at")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT status FROM work_order WHERE id = ?", String.class, workOrderId))
                .isEqualTo("CANCELLED");
    }

    // ============================ helpers ============================

    private void cleanup() {
        // порядок учитывает FK; audit_log не трогаем (append-only)
        for (String table : new String[]{
                "attachment", "part_consumption", "acceptance", "act", "visit", "wo_status_history",
                "sla_timer", "work_order", "incident", "outbox", "notification", "pm_plan",
                "sensor", "equipment", "app_user_role", "app_user", "contract_zone", "contract",
                "store", "service_zone", "contractor", "network"}) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    private void seed() {
        UUID networkId = UUID.randomUUID();
        UUID serviceZoneId = UUID.randomUUID();
        storeId = UUID.randomUUID();
        contractorId = UUID.randomUUID();
        UUID dispatcherId = UUID.randomUUID();
        tech1Id = UUID.randomUUID();
        tech2Id = UUID.randomUUID();
        UUID directorId = UUID.randomUUID();

        jdbc.update("INSERT INTO network (id, code, name) VALUES (?, ?, ?)", networkId, "NET-VI", "Сеть прерываний");
        jdbc.update("INSERT INTO service_zone (id, name) VALUES (?, ?)", serviceZoneId, "Зона прерываний");
        jdbc.update("""
                INSERT INTO store (id, network_id, service_zone_id, code, name, latitude, longitude, status)
                VALUES (?, ?, ?, 'S-VI', 'Магазин прерываний', 55.751000, 37.618000, 'ACTIVE')
                """, storeId, networkId, serviceZoneId);
        jdbc.update("""
                INSERT INTO sla_policy (id, code, name, priority, reaction_minutes, arrival_minutes, resolution_minutes)
                VALUES (?, ?, 'SLA VI', 'MEDIUM', 60, 120, 480)
                """, UUID.randomUUID(), "sla-vi-" + UUID.randomUUID().toString().substring(0, 8));
        jdbc.update("INSERT INTO contractor (id, name) VALUES (?, ?)", contractorId, "Подрядчик прерываний");
        jdbc.update("""
                INSERT INTO contract (id, contractor_id, network_id, number, valid_from, valid_until, status)
                VALUES (?, ?, ?, 'D-VI', DATE '2026-01-01', DATE '2027-12-31', 'ACTIVE')
                """, UUID.randomUUID(), contractorId, networkId);
        jdbc.update("INSERT INTO contract_zone (contract_id, service_zone_id) VALUES (?, ?)",
                jdbc.queryForObject("SELECT id FROM contract WHERE contractor_id = ?", UUID.class, contractorId),
                serviceZoneId);

        insertUser(dispatcherId, "vi-disp", Set.of(Role.DISPATCHER), null, null, null);
        insertUser(tech1Id, "vi-tech1", Set.of(Role.TECHNICIAN), null, null, contractorId);
        insertUser(tech2Id, "vi-tech2", Set.of(Role.TECHNICIAN), null, null, contractorId);
        insertUser(directorId, "vi-dir", Set.of(Role.STORE_DIRECTOR), networkId, storeId, null);

        dispatcherToken = bearer(dispatcherId, "vi-disp", Set.of(Role.DISPATCHER), null, null, null);
        tech1Token = bearer(tech1Id, "vi-tech1", Set.of(Role.TECHNICIAN), null, null, contractorId);
        tech2Token = bearer(tech2Id, "vi-tech2", Set.of(Role.TECHNICIAN), null, null, contractorId);
        directorToken = bearer(directorId, "vi-dir", Set.of(Role.STORE_DIRECTOR), networkId, storeId, null);
    }

    private void insertUser(UUID id, String username, Set<Role> roles, UUID networkId, UUID storeId, UUID contractorId) {
        jdbc.update("""
                INSERT INTO app_user (id, username, password_hash, full_name, network_id, store_id, contractor_id, is_active)
                VALUES (?, ?, 'test-hash', ?, ?, ?, ?, true)
                """, id, username, "Пользователь " + username, networkId, storeId, contractorId);
        for (Role role : roles) {
            jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?)", id, role.name());
        }
    }

    private String bearer(UUID userId, String username, Set<Role> roles, UUID networkId, UUID storeId, UUID contractorId) {
        return "Bearer " + tokens.issue(
                new CurrentUser(userId, username, username, roles, networkId, storeId, contractorId));
    }

    private CurrentUser tech1() {
        return new CurrentUser(tech1Id, "vi-tech1", "vi-tech1", Set.of(Role.TECHNICIAN), null, null, contractorId);
    }

    /** Инцидент с авто-созданным нарядом origin=INCIDENT (ровно один наряд на инцидент). */
    private record IncidentWorkOrder(UUID incidentId, UUID workOrderId) {
    }

    private IncidentWorkOrder createIncidentWorkOrder() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/incidents")
                        .header("Authorization", dispatcherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "storeId", storeId.toString(),
                                "category", "поломка",
                                "priority", "MEDIUM",
                                "description", "Не работает дверь"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.workOrderId").isNotEmpty())
                .andReturn();
        Map<String, Object> body = json(result);
        return new IncidentWorkOrder(uuid(String.valueOf(body.get("id"))),
                uuid(String.valueOf(body.get("workOrderId"))));
    }

    private void assignTo(UUID workOrderId, UUID technicianId) throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/assign", workOrderId)
                        .header("Authorization", dispatcherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "contractorId", contractorId.toString(),
                                "technicianId", technicianId.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    private void acknowledgeAndEnRoute(UUID workOrderId, String bearerToken) throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/acknowledge", workOrderId)
                        .header("Authorization", bearerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));
        mockMvc.perform(post("/api/work-orders/{id}/en-route", workOrderId)
                        .header("Authorization", bearerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EN_ROUTE"));
    }

    private UUID checkIn(UUID workOrderId, String bearerToken) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/work-orders/{id}/check-in", workOrderId)
                        .header("Authorization", bearerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\": 55.7511, \"longitude\": 37.6181, \"source\": \"GPS\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andReturn();
        return uuid(jsonField(result, "id"));
    }

    private void uploadPhoto(UUID visitId, String kind, String bearerToken) throws Exception {
        mockMvc.perform(multipart("/api/visits/{visitId}/photos", visitId)
                        .file(new MockMultipartFile("file", kind + ".jpg", "image/jpeg",
                                "photo".getBytes(StandardCharsets.UTF_8)))
                        .param("kind", kind)
                        .header("Authorization", bearerToken))
                .andExpect(status().isCreated());
    }

    private void saveChecklist(UUID visitId, String bearerToken) throws Exception {
        mockMvc.perform(put("/api/visits/{visitId}/checklist", visitId)
                        .header("Authorization", bearerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [{\"label\": \"Замена фильтра\", \"answer\": \"OK\"}]}"))
                .andExpect(status().isOk());
    }

    private Map<String, Object> json(MvcResult result) {
        try {
            return objectMapper.readValue(result.getResponse().getContentAsString(),
                    new TypeReference<Map<String, Object>>() {
                    });
        } catch (java.io.UnsupportedEncodingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String jsonField(MvcResult result, String field) {
        Object value = json(result).get(field);
        return value == null ? null : String.valueOf(value);
    }

    private UUID uuid(String value) {
        return UUID.fromString(value);
    }
}
