package ru.storeops.core.fulfillment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import ru.storeops.core.shared.domain.AccessDeniedException;
import ru.storeops.core.shared.domain.Role;

import static ru.storeops.core.fulfillment.FulfillmentTestData.NOW;

/** Check-in E2E: geofence, idempotency by clientOperationId, double check-in, foreign technician. */
class CheckInE2ETest extends FulfillmentE2EBase {

    private static final double STORE_LAT = 55.751000;
    private static final double STORE_LON = 37.618000;

    private void stubHappyPath() {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS"));
        when(storeLookupPort.findById(data.storeId)).thenReturn(Optional.of(data.storeSnapshot()));
    }

    @Test
    void checkin_withinGeofence_createsVisit201_andEmitsWoCheckin() throws Exception {
        stubHappyPath();

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT + 0.0002, STORE_LON + 0.0002, "op-1", "GPS")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.workOrderId").value(data.workOrderId.toString()))
                .andExpect(jsonPath("$.technicianId").value(data.technicianId.toString()))
                .andExpect(jsonPath("$.clientOperationId").value("op-1"))
                .andExpect(jsonPath("$.geofenceOk").value(true))
                .andExpect(jsonPath("$.coordinateSource").value("GPS"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.distanceM").isNumber());

        verify(workOrderPort).checkIn(data.workOrderId, data.technicianId);
        assertThat(data.count("visit", data.workOrderId)).isEqualTo(1);

        var events = outboxEvents("wo.checkin");
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().aggregateType()).isEqualTo("work_order");
        assertThat(events.getFirst().aggregateId()).isEqualTo(data.workOrderId.toString());
        assertThat(payloadOf(events.getFirst()))
                .containsEntry("geofenceOk", true)
                .containsKey("visitId");
    }

    @Test
    void checkin_outsideGeofence_createsVisitWithGeofenceOkFalse_notBlocking() throws Exception {
        stubHappyPath();

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT + 0.05, STORE_LON, null, "GPS")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.geofenceOk").value(false))
                .andExpect(jsonPath("$.distanceM").isNumber());

        assertThat(data.count("visit", data.workOrderId)).isEqualTo(1);
        Boolean geofenceOk = jdbc.queryForObject(
                "SELECT geofence_ok FROM visit WHERE work_order_id = ?", Boolean.class, data.workOrderId);
        assertThat(geofenceOk).isFalse();
    }

    @Test
    void checkin_storeWithoutCoordinates_geofenceOkFalseNullDistance() throws Exception {
        when(workOrderPort.snapshot(data.workOrderId)).thenReturn(data.snapshot("IN_PROGRESS"));
        when(storeLookupPort.findById(data.storeId)).thenReturn(Optional.of(
                new ru.storeops.core.directory.application.dto.StoreSnapshot(
                        data.storeId, data.networkId, "S-1", "Магазин 1", "ACTIVE",
                        null, null, "Europe/Moscow")));

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT, STORE_LON, null, "GPS")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.geofenceOk").value(false))
                .andExpect(jsonPath("$.distanceM").doesNotExist());
    }

    @Test
    void checkin_replayWithSameClientOperationId_returnsSameVisit200_withoutNewCheckIn() throws Exception {
        stubHappyPath();

        var first = mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT, STORE_LON, "op-42", "GPS")))
                .andExpect(status().isCreated())
                .andReturn();
        String visitId = jsonString(first, "id");

        var replay = mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT, STORE_LON, "op-42", "GPS")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(visitId))
                .andExpect(jsonPath("$.clientOperationId").value("op-42"))
                .andReturn();

        assertThat(replay.getResponse().getContentAsString()).contains(visitId);
        verify(workOrderPort, times(1)).checkIn(data.workOrderId, data.technicianId);
        assertThat(data.count("visit", data.workOrderId)).isEqualTo(1);
        assertThat(outboxEvents("wo.checkin")).hasSize(1);
    }

    @Test
    void checkin_repeatWithoutClientOperationId_conflict409() throws Exception {
        stubHappyPath();

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT, STORE_LON, null, "GPS")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT + 0.0001, STORE_LON, null, "GPS")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Повторный чек-ин")));

        assertThat(data.count("visit", data.workOrderId)).isEqualTo(1);
    }

    @Test
    void checkin_foreignTechnician_forbidden403_portThrowsAccessDenied() throws Exception {
        stubHappyPath();
        org.mockito.Mockito.doThrow(new AccessDeniedException("Чек-ин доступен только назначенному технику"))
                .when(workOrderPort).checkIn(data.workOrderId, data.technician2Id);

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician2()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT, STORE_LON, null, "GPS")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("технику")));

        assertThat(data.count("visit", data.workOrderId)).isZero();
    }

    @Test
    void checkin_nonTechnicianRole_forbidden403() throws Exception {
        stubHappyPath();

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.dispatcher()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT, STORE_LON, null, "GPS")))
                .andExpect(status().isForbidden());

        verify(workOrderPort, never()).checkIn(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertThat(data.count("visit", data.workOrderId)).isZero();
    }

    @Test
    void checkin_missingCoordinates_badRequest400() throws Exception {
        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientOperationId\": \"op-9\"}"))
                .andExpect(status().isBadRequest());

        verify(workOrderPort, never()).checkIn(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void checkin_unknownWorkOrder_404_fromPort() throws Exception {
        var unknown = UUID.randomUUID();
        org.mockito.Mockito.doThrow(
                        ru.storeops.core.shared.domain.NotFoundException.of("Наряд", unknown))
                .when(workOrderPort).checkIn(unknown, data.technicianId);

        mockMvc.perform(post("/api/work-orders/{id}/check-in", unknown)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT, STORE_LON, null, "GPS")))
                .andExpect(status().isNotFound());
    }

    @Test
    void checkin_visitBelongsOnlyToItsTechnician_replayByOtherUserForbidden() throws Exception {
        stubHappyPath();

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT, STORE_LON, "op-shared", "GPS")))
                .andExpect(status().isCreated());

        // чужой пользователь (техник другой организации) повторяет чужой clientOperationId
        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician2()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT, STORE_LON, "op-shared", "GPS")))
                .andExpect(status().isForbidden());

        assertThat(data.count("visit", data.workOrderId)).isEqualTo(1);
    }
    // =====================================================================
    // #180: ручной ввод координат — честный источник (source: GPS | MANUAL)
    // =====================================================================

    @Test
    void checkin_manualCoordinates_createsVisitMarkedManual() throws Exception {
        stubHappyPath();

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\": " + STORE_LAT + ", \"longitude\": " + STORE_LON
                                + ", \"source\": \"MANUAL\", \"clientOperationId\": \"op-manual\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.coordinateSource").value("MANUAL"))
                // семантика гео не меняется: geofenceOk считается от введённых координат как раньше
                .andExpect(jsonPath("$.geofenceOk").value(true));

        String coordinateSource = jdbc.queryForObject(
                "SELECT coordinate_source FROM visit WHERE work_order_id = ?", String.class, data.workOrderId);
        assertThat(coordinateSource).isEqualTo("MANUAL");
        assertThat(payloadOf(outboxEvents("wo.checkin").getFirst()))
                .containsEntry("coordinateSource", "MANUAL");
    }

    @Test
    void checkin_gpsStoresCoordinateSource() throws Exception {
        stubHappyPath();

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT + 0.0002, STORE_LON + 0.0002, "op-gps", "GPS")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.coordinateSource").value("GPS"));

        String coordinateSource = jdbc.queryForObject(
                "SELECT coordinate_source FROM visit WHERE work_order_id = ?", String.class, data.workOrderId);
        assertThat(coordinateSource).isEqualTo("GPS");
        assertThat(payloadOf(outboxEvents("wo.checkin").getFirst()))
                .containsEntry("coordinateSource", "GPS");
    }

    @Test
    void checkin_manualWithAccuracy_badRequest400() throws Exception {
        stubHappyPath();

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\": " + STORE_LAT + ", \"longitude\": " + STORE_LON
                                + ", \"source\": \"MANUAL\", \"accuracyM\": 5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("accuracyM")));

        verify(workOrderPort, never()).checkIn(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertThat(data.count("visit", data.workOrderId)).isZero();
    }

    @Test
    void checkin_missingSource_badRequest400() throws Exception {
        stubHappyPath();

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\": " + STORE_LAT + ", \"longitude\": " + STORE_LON + "}"))
                .andExpect(status().isBadRequest());

        verify(workOrderPort, never()).checkIn(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void checkin_unknownSource_badRequest400() throws Exception {
        stubHappyPath();

        mockMvc.perform(post("/api/work-orders/{id}/check-in", data.workOrderId)
                        .header("Authorization", bearer(data.technician()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkInBody(STORE_LAT, STORE_LON, null, "NETWORK")))
                .andExpect(status().isBadRequest());

        verify(workOrderPort, never()).checkIn(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}
