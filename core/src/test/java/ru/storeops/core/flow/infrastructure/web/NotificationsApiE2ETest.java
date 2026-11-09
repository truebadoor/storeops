package ru.storeops.core.flow.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import ru.storeops.core.flow.support.FlowTestDataSeeder;
import ru.storeops.core.identity.infrastructure.security.JwtTokenAdapter;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;

/**
 * E2E API уведомлений: свой ящик, фильтр unreadOnly, unread-count, разметка своего
 * (204), чужого (403), read-all; без токена — 401.
 */
@AutoConfigureMockMvc
class NotificationsApiE2ETest extends AbstractIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtTokenAdapter jwtTokenAdapter;

    @Autowired
    JdbcTemplate jdbc;

    FlowTestDataSeeder.FlowData data;
    UUID notificationA1;
    UUID notificationA2;
    UUID notificationB;

    @BeforeEach
    void seed() {
        data = FlowTestDataSeeder.seed(jdbc);
        jdbc.update("DELETE FROM notification");
        notificationA1 = insertNotification(data.dispatcherId(), "wo.assigned", "Назначен наряд",
                Instant.parse("2026-11-01T10:00:00Z"), null);
        notificationA2 = insertNotification(data.dispatcherId(), "wo.closed", "Наряд закрыт",
                Instant.parse("2026-11-02T10:00:00Z"), Instant.parse("2026-11-03T10:00:00Z"));
        notificationB = insertNotification(data.directorId(), "wo.assigned", "Назначен наряд",
                Instant.parse("2026-11-01T10:00:00Z"), null);
    }

    private UUID insertNotification(UUID recipient, String eventType, String title,
                                    Instant createdAt, Instant readAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification (id, recipient_id, event_type, title, body, entity_type, entity_id, channel, read_at, created_at)
                VALUES (?, ?, ?, ?, 'тело уведомления', 'work_order', ?, 'IN_APP', ?, ?)
                """, id, recipient, eventType, title, id.toString(),
                readAt == null ? null : java.sql.Timestamp.from(readAt),
                java.sql.Timestamp.from(createdAt));
        return id;
    }

    private String tokenFor(UUID userId, String username) {
        return jwtTokenAdapter.issue(new CurrentUser(userId, username, "Тестовый пользователь",
                java.util.Set.of(Role.DISPATCHER), data.networkId(), null, null));
    }

    @Test
    void list_returnsOnlyOwnNotifications_newestFirst() throws Exception {
        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + tokenFor(data.dispatcherId(), "disp")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(notificationA2.toString()))
                .andExpect(jsonPath("$.content[1].id").value(notificationA1.toString()))
                .andExpect(jsonPath("$.content[0].eventType").value("wo.closed"))
                .andExpect(jsonPath("$.content[0].channel").value("IN_APP"));
    }

    @Test
    void list_unreadOnlyFilters() throws Exception {
        mockMvc.perform(get("/api/notifications")
                        .queryParam("unreadOnly", "true")
                        .header("Authorization", "Bearer " + tokenFor(data.dispatcherId(), "disp")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(notificationA1.toString()));
    }

    @Test
    void unreadCount_countsOnlyOwnUnread() throws Exception {
        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + tokenFor(data.dispatcherId(), "disp")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + tokenFor(data.directorId(), "dir")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));
    }

    @Test
    void markRead_ownNotification_setsReadAt() throws Exception {
        mockMvc.perform(post("/api/notifications/{id}/read", notificationA1)
                        .header("Authorization", "Bearer " + tokenFor(data.dispatcherId(), "disp")))
                .andExpect(status().isNoContent());

        var readAt = jdbc.queryForObject(
                "SELECT read_at FROM notification WHERE id = ?", Instant.class, notificationA1);
        assertThat(readAt).isNotNull();
    }

    @Test
    void markRead_foreignNotification_forbidden() throws Exception {
        mockMvc.perform(post("/api/notifications/{id}/read", notificationB)
                        .header("Authorization", "Bearer " + tokenFor(data.dispatcherId(), "disp")))
                .andExpect(status().isForbidden());

        var readAt = jdbc.queryForObject(
                "SELECT read_at FROM notification WHERE id = ?", Instant.class, notificationB);
        assertThat(readAt).isNull();
    }

    @Test
    void markRead_unknownNotification_notFound() throws Exception {
        mockMvc.perform(post("/api/notifications/{id}/read", UUID.randomUUID())
                        .header("Authorization", "Bearer " + tokenFor(data.dispatcherId(), "disp")))
                .andExpect(status().isNotFound());
    }

    @Test
    void markAllRead_clearsOwnUnread() throws Exception {
        mockMvc.perform(post("/api/notifications/read-all")
                        .header("Authorization", "Bearer " + tokenFor(data.dispatcherId(), "disp")))
                .andExpect(status().isNoContent());

        var unread = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE recipient_id = ? AND read_at IS NULL",
                Integer.class, data.dispatcherId());
        assertThat(unread).isZero();
        // чужие не затронуты
        var foreignUnread = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE recipient_id = ? AND read_at IS NULL",
                Integer.class, data.directorId());
        assertThat(foreignUnread).isEqualTo(1);
    }

    @Test
    void unauthenticatedRequest_unauthorized() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/notifications/read-all"))
                .andExpect(status().isUnauthorized());
    }
}
