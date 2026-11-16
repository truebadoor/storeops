package ru.storeops.core.directory.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import ru.storeops.core.identity.infrastructure.security.JwtTokenAdapter;
import ru.storeops.core.shared.application.port.CurrentUser;
import ru.storeops.core.shared.domain.Role;
import ru.storeops.core.testsupport.AbstractIntegrationTest;
import tools.jackson.databind.ObjectMapper;

/**
 * E2E directory: API → service → DB. RBAC (ADMIN/NETWORK_MANAGER/DISPATCHER/CONTRACTOR_MANAGER),
 * дубликаты (409), архивация (правило сети с активными магазинами, идемпотентность,
 * каскад на оборудование), фильтры и пустые страницы.
 */
@AutoConfigureMockMvc
class DirectoryApiTest extends AbstractIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtTokenAdapter tokenAdapter;
    @Autowired ObjectMapper objectMapper;

    // ---------- helpers ----------

    private String adminToken() {
        return token(Set.of(Role.ADMIN), null, null);
    }

    private String networkManagerToken(UUID networkId) {
        return token(Set.of(Role.NETWORK_MANAGER), networkId, null);
    }

    private String dispatcherToken() {
        return token(Set.of(Role.DISPATCHER), null, null);
    }

    private String contractorManagerToken(UUID contractorId) {
        return token(Set.of(Role.CONTRACTOR_MANAGER), null, contractorId);
    }

    private String token(Set<Role> roles, UUID networkId, UUID contractorId) {
        return tokenAdapter.issue(new CurrentUser(UUID.randomUUID(), "user-" + UUID.randomUUID().toString().substring(0, 8),
                "Тестовый пользователь", roles, networkId, null, contractorId));
    }

    private String uniq(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private String postJson(String url, String token, String body) throws Exception {
        MvcResult result = mockMvc.perform(post(url)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn();
        return result.getResponse().getContentAsString();
    }

    private int statusOf(String url, String method, String token, String body) throws Exception {
        var requestBuilder = switch (method) {
            case "post" -> post(url);
            case "patch" -> patch(url);
            default -> get(url);
        };
        if (token != null) {
            requestBuilder = requestBuilder.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            requestBuilder = requestBuilder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(requestBuilder).andReturn().getResponse().getStatus();
    }

    private UUID createNetwork(String token, String code) throws Exception {
        return createNetwork(token, code, "Сеть " + code);
    }

    private UUID createNetwork(String token, String code, String name) throws Exception {
        String response = postJson("/api/networks", token,
                "{\"code\":\"%s\",\"name\":\"%s\"}".formatted(code, name));
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    private UUID createStore(String token, UUID networkId, UUID zoneId, String code) throws Exception {
        String zoneJson = zoneId == null ? "null" : "\"%s\"".formatted(zoneId);
        String response = postJson("/api/stores", token,
                "{\"networkId\":\"%s\",\"serviceZoneId\":%s,\"code\":\"%s\",\"name\":\"Магазин %s\","
                        .formatted(networkId, zoneJson, code, code)
                        + "\"address\":\"ул. Тестовая, 1\",\"latitude\":55.75,\"longitude\":37.61}");
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    private UUID createEquipment(String token, UUID storeId, String code, String qr) throws Exception {
        String qrJson = qr == null ? "null" : "\"%s\"".formatted(qr);
        String response = postJson("/api/equipment", token,
                "{\"storeId\":\"%s\",\"code\":\"%s\",\"name\":\"Ларь %s\",\"kind\":\"REFRIGERATION\",\"qrCode\":%s}"
                        .formatted(storeId, code, code, qrJson));
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    private UUID createZone(String token, String name) throws Exception {
        String response = postJson("/api/service-zones", token,
                "{\"name\":\"%s\",\"description\":\"Тестовая зона\"}".formatted(name));
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    private UUID createSensor(String token, UUID equipmentId, UUID storeId, String code) throws Exception {
        String response = postJson("/api/sensors", token,
                "{\"equipmentId\":\"%s\",\"storeId\":\"%s\",\"code\":\"%s\",\"kind\":\"TEMPERATURE\","
                        .formatted(equipmentId, storeId, code)
                        + "\"unit\":\"°C\",\"minValue\":-30,\"maxValue\":10}");
        return UUID.fromString(objectMapper.readTree(response).get("id").asString());
    }

    // ---------- tests ----------

    @Test
    void createNetwork_adminCreatesAndDuplicateCodeConflicts() throws Exception {
        String token = adminToken();
        String code = uniq("net");

        mockMvc.perform(post("/api/networks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\",\"name\":\"Сеть %s\"}".formatted(code, code)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.code").value(code));

        // дубликат кода → 409
        mockMvc.perform(post("/api/networks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\",\"name\":\"Другая сеть\"}".formatted(code)))
                .andExpect(status().isConflict());
    }

    @Test
    void createNetwork_networkManagerForbidden() throws Exception {
        String token = networkManagerToken(UUID.randomUUID());
        assertThat(statusOf("/api/networks", "post", token,
                "{\"code\":\"%s\",\"name\":\"Сеть\"}".formatted(uniq("net")))).isEqualTo(403);
    }

    @Test
    void networkWrite_requiresAuthentication() throws Exception {
        assertThat(statusOf("/api/networks", "post", null,
                "{\"code\":\"x\",\"name\":\"Сеть\"}")).isEqualTo(401);
    }

    @Test
    void getNetwork_dispatcherCanRead() throws Exception {
        String admin = adminToken();
        UUID id = createNetwork(admin, uniq("net"));

        mockMvc.perform(get("/api/networks/{id}", id)
                        .header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @Test
    void getNetwork_missingReturns404() throws Exception {
        mockMvc.perform(get("/api/networks/{id}", UUID.randomUUID())
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void patchNetwork_adminUpdatesCode() throws Exception {
        String admin = adminToken();
        UUID id = createNetwork(admin, uniq("net"));

        mockMvc.perform(patch("/api/networks/{id}", id)
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\",\"name\":\"Сеть переименованная\"}".formatted(uniq("net2"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Сеть переименованная"));
    }

    @Test
    void listNetworks_filterStatusAndPagination() throws Exception {
        String admin = adminToken();
        // две сети гарантированно в БД для страницы size=2
        createNetwork(admin, uniq("net"));
        createNetwork(admin, uniq("net"));

        mockMvc.perform(get("/api/networks")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("status", "ACTIVE").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").isNumber())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2));

        // пустая страница: ARCHIVED-сети с таким именем нет
        MvcResult result = mockMvc.perform(get("/api/networks")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("status", "ARCHIVED")
                        .param("q", "нет-такой-сети-XYZ"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString()).get("totalElements").asLong())
                .isZero();
    }

    @Test
    void listNetworks_qFiltersByCodeAndNameCaseInsensitively() throws Exception {
        String admin = adminToken();
        String codeMarker = uniq("qnet");
        String nameMarker = uniq("qname");
        UUID byCode = createNetwork(admin, codeMarker);
        UUID byName = createNetwork(admin, uniq("net"), "Сеть " + nameMarker);

        // q по коду, без учёта регистра
        MvcResult result = mockMvc.perform(get("/api/networks")
                        .header("Authorization", "Bearer " + admin)
                        .param("q", codeMarker.toUpperCase())
                        .param("size", "200"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andReturn();
        assertThat(firstId(result)).isEqualTo(byCode);

        // q по части имени
        result = mockMvc.perform(get("/api/networks")
                        .header("Authorization", "Bearer " + admin)
                        .param("q", nameMarker)
                        .param("size", "200"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andReturn();
        assertThat(firstId(result)).isEqualTo(byName);

        // q без совпадений → пустая страница
        mockMvc.perform(get("/api/networks")
                        .header("Authorization", "Bearer " + admin)
                        .param("q", "нет-такой-сети-XYZ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    private UUID firstId(MvcResult result) throws Exception {
        var content = objectMapper.readTree(result.getResponse().getContentAsString()).get("content");
        assertThat(content.size()).isEqualTo(1);
        return UUID.fromString(content.get(0).get("id").asString());
    }

    @Test
    void listNetworks_networkManagerScopedToOwnNetwork_dispatcherSeesAll() throws Exception {
        String admin = adminToken();
        UUID ownNetwork = createNetwork(admin, uniq("net"));
        UUID otherNetwork = createNetwork(admin, uniq("net"));

        // NETWORK_MANAGER с claim network_id → только своя сеть (#86),
        // остальные сети из БД не попадают в ответ
        mockMvc.perform(get("/api/networks")
                        .header("Authorization", "Bearer " + networkManagerToken(ownNetwork))
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(ownNetwork.toString()));

        // DISPATCHER без network_id → без скоупинга: все ACTIVE, включая чужие сети
        // (size с запасом — в общей БД тестов сетей больше одной страницы)
        MvcResult result = mockMvc.perform(get("/api/networks")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("status", "ACTIVE")
                        .param("size", "200"))
                .andExpect(status().isOk())
                .andReturn();
        Set<UUID> ids = new HashSet<>();
        var content = objectMapper.readTree(result.getResponse().getContentAsString()).get("content");
        for (int i = 0; i < content.size(); i++) {
            ids.add(UUID.fromString(content.get(i).get("id").asString()));
        }
        assertThat(ids).contains(ownNetwork, otherNetwork);
    }

    @Test
    void archiveNetwork_withActiveStoresConflicts_thenWithoutStoresSucceedsIdempotently() throws Exception {
        String admin = adminToken();
        UUID netWithStores = createNetwork(admin, uniq("net"));
        createStore(admin, netWithStores, null, uniq("st"));

        // сеть с активными магазинами → 409
        mockMvc.perform(post("/api/networks/{id}/archive", netWithStores)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());

        // сеть без магазинов → 200
        UUID netEmpty = createNetwork(admin, uniq("net"));
        mockMvc.perform(post("/api/networks/{id}/archive", netEmpty)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // повторная архивация — идемпотентна (решение зафиксировано)
        mockMvc.perform(post("/api/networks/{id}/archive", netEmpty)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // архивированную сеть нельзя использовать для нового магазина? — само правило:
        // создание магазина в архивной сети не запрещено контрактом явно, поэтому не проверяем.
    }

    @Test
    void createStore_networkManagerOwnNetworkAllowed() throws Exception {
        UUID networkId = createNetwork(adminToken(), uniq("net"));
        String manager = networkManagerToken(networkId);

        mockMvc.perform(post("/api/stores")
                        .header("Authorization", "Bearer " + manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"networkId\":\"%s\",\"code\":\"%s\",\"name\":\"Магазин\"}"
                                .formatted(networkId, uniq("st"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.timezone").value("Europe/Moscow"));
    }

    @Test
    void createStore_networkManagerForeignNetworkForbidden403() throws Exception {
        UUID foreignNetwork = createNetwork(adminToken(), uniq("net"));
        String manager = networkManagerToken(UUID.randomUUID()); // его «своя» сеть — случайная

        mockMvc.perform(post("/api/stores")
                        .header("Authorization", "Bearer " + manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"networkId\":\"%s\",\"code\":\"%s\",\"name\":\"Магазин\"}"
                                .formatted(foreignNetwork, uniq("st"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void createStore_duplicateNetworkCodeConflicts409() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        String code = uniq("st");
        createStore(admin, networkId, null, code);

        mockMvc.perform(post("/api/stores")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"networkId\":\"%s\",\"code\":\"%s\",\"name\":\"Другой магазин\"}"
                                .formatted(networkId, code)))
                .andExpect(status().isConflict());
    }

    @Test
    void createStore_missingNetworkReturns404() throws Exception {
        mockMvc.perform(post("/api/stores")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"networkId\":\"%s\",\"code\":\"%s\",\"name\":\"Магазин\"}"
                                .formatted(UUID.randomUUID(), uniq("st"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void listStores_filtersAndEmptyPage() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        UUID otherNetwork = createNetwork(admin, uniq("net"));
        String code = uniq("AAA");
        UUID storeId = createStore(admin, networkId, null, code);
        createStore(admin, otherNetwork, null, uniq("BBB"));

        // фильтр по сети
        mockMvc.perform(get("/api/stores")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("networkId", networkId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(storeId.toString()));

        // поиск по подстроке кода (регистронезависимый)
        mockMvc.perform(get("/api/stores")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("q", code.toLowerCase().substring(4)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // пустая страница
        mockMvc.perform(get("/api/stores")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("networkId", otherNetwork.toString())
                        .param("q", "нет-такого-XYZ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void listStores_networkManagerScopedToOwnNetwork_filterIntersectionEmpty() throws Exception {
        String admin = adminToken();
        UUID ownNetwork = createNetwork(admin, uniq("net"));
        UUID otherNetwork = createNetwork(admin, uniq("net"));
        UUID ownStore = createStore(admin, ownNetwork, null, uniq("AAA"));
        createStore(admin, otherNetwork, null, uniq("BBB"));
        String manager = networkManagerToken(ownNetwork);

        // NETWORK_MANAGER с claim network_id → только магазины своей сети (#148),
        // чужие сети из БД не попадают в ответ
        mockMvc.perform(get("/api/stores")
                        .header("Authorization", "Bearer " + manager)
                        .param("size", "200"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(ownStore.toString()));

        // фильтр по своей сети — свой магазин
        mockMvc.perform(get("/api/stores")
                        .header("Authorization", "Bearer " + manager)
                        .param("networkId", ownNetwork.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(ownStore.toString()));

        // пересечение скоупа и фильтра (чужая сеть) → честная пустая страница,
        // не подмена данными своей сети (#80)
        mockMvc.perform(get("/api/stores")
                        .header("Authorization", "Bearer " + manager)
                        .param("networkId", otherNetwork.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));

        // DISPATCHER без network_id → без скоупинга: чужой магазин виден
        mockMvc.perform(get("/api/stores")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("networkId", otherNetwork.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void listEquipment_networkManagerScopedToOwnNetwork_filterIntersectionEmpty() throws Exception {
        String admin = adminToken();
        UUID ownNetwork = createNetwork(admin, uniq("net"));
        UUID otherNetwork = createNetwork(admin, uniq("net"));
        UUID ownStore = createStore(admin, ownNetwork, null, uniq("AAA"));
        UUID otherStore = createStore(admin, otherNetwork, null, uniq("BBB"));
        UUID ownEquip = createEquipment(admin, ownStore, uniq("EQ"), null);
        createEquipment(admin, otherStore, uniq("EQ"), null);
        String manager = networkManagerToken(ownNetwork);

        // NETWORK_MANAGER с claim network_id → только оборудование магазинов своей сети
        // (#151), оборудование чужих сетей из БД не попадает в ответ
        mockMvc.perform(get("/api/equipment")
                        .header("Authorization", "Bearer " + manager)
                        .param("size", "200"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(ownEquip.toString()));

        // фильтр по своему магазину — своё оборудование
        mockMvc.perform(get("/api/equipment")
                        .header("Authorization", "Bearer " + manager)
                        .param("storeId", ownStore.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // пересечение скоупа и фильтра (чужой магазин) → честная пустая страница,
        // не подмена данными своей сети (#80)
        mockMvc.perform(get("/api/equipment")
                        .header("Authorization", "Bearer " + manager)
                        .param("storeId", otherStore.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));

        // DISPATCHER без network_id → без скоупинга: чужое оборудование видно
        mockMvc.perform(get("/api/equipment")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("storeId", otherStore.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void listSensors_networkManagerScopedToOwnNetwork_filterIntersectionEmpty() throws Exception {
        String admin = adminToken();
        UUID ownNetwork = createNetwork(admin, uniq("net"));
        UUID otherNetwork = createNetwork(admin, uniq("net"));
        UUID ownStore = createStore(admin, ownNetwork, null, uniq("AAA"));
        UUID otherStore = createStore(admin, otherNetwork, null, uniq("BBB"));
        UUID ownEquip = createEquipment(admin, ownStore, uniq("EQ"), null);
        UUID otherEquip = createEquipment(admin, otherStore, uniq("EQ"), null);
        UUID ownSensor = createSensor(admin, ownEquip, ownStore, uniq("SNS"));
        createSensor(admin, otherEquip, otherStore, uniq("SNS"));
        String manager = networkManagerToken(ownNetwork);

        // NETWORK_MANAGER с claim network_id → только датчики магазинов своей сети (#151)
        mockMvc.perform(get("/api/sensors")
                        .header("Authorization", "Bearer " + manager)
                        .param("size", "200"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(ownSensor.toString()));

        // пересечение скоупа и фильтра (чужой магазин) → честная пустая страница (#80)
        mockMvc.perform(get("/api/sensors")
                        .header("Authorization", "Bearer " + manager)
                        .param("storeId", otherStore.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));

        // DISPATCHER без network_id → без скоупинга: чужой датчик видно
        mockMvc.perform(get("/api/sensors")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("storeId", otherStore.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void equipment_duplicateCodeAndQrConflict409() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        UUID storeId = createStore(admin, networkId, null, uniq("st"));
        String code = uniq("eq");
        String qr = "QR-" + UUID.randomUUID().toString().substring(0, 8);
        createEquipment(admin, storeId, code, qr);

        // дубликат qr (даже в другом магазине/с другим кодом)
        mockMvc.perform(post("/api/equipment")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeId\":\"%s\",\"code\":\"%s\",\"name\":\"Ещё ларь\",\"kind\":\"REFRIGERATION\",\"qrCode\":\"%s\"}"
                                .formatted(storeId, uniq("eq"), qr)))
                .andExpect(status().isConflict());

        // дубликат (storeId, code)
        mockMvc.perform(post("/api/equipment")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeId\":\"%s\",\"code\":\"%s\",\"name\":\"Дубль кода\",\"kind\":\"REFRIGERATION\"}"
                                .formatted(storeId, code)))
                .andExpect(status().isConflict());
    }

    @Test
    void equipment_networkManagerForeignStoreForbidden() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        UUID storeId = createStore(admin, networkId, null, uniq("st"));

        mockMvc.perform(post("/api/equipment")
                        .header("Authorization", "Bearer " + networkManagerToken(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeId\":\"%s\",\"code\":\"%s\",\"name\":\"Ларь\",\"kind\":\"HVAC\"}"
                                .formatted(storeId, uniq("eq"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void archiveStore_cascadesEquipmentArchive() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        UUID storeId = createStore(admin, networkId, null, uniq("st"));
        UUID equipmentId = createEquipment(admin, storeId, uniq("eq"), null);

        // архивируем магазин: решение — каскадная архивация оборудования
        mockMvc.perform(post("/api/stores/{id}/archive", storeId)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // оборудование магазина уходит в ARCHIVED
        mockMvc.perform(get("/api/equipment/{id}", equipmentId)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // повторная архивация магазина идемпотентна
        mockMvc.perform(post("/api/stores/{id}/archive", storeId)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // создание оборудования в архивированном магазине → 409
        mockMvc.perform(post("/api/equipment")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeId\":\"%s\",\"code\":\"%s\",\"name\":\"Ларь\",\"kind\":\"OTHER\"}"
                                .formatted(storeId, uniq("eq"))))
                .andExpect(status().isConflict());
    }

    @Test
    void createSensor_storeMustMatchEquipmentStore409() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        UUID storeId = createStore(admin, networkId, null, uniq("st"));
        UUID otherStore = createStore(admin, networkId, null, uniq("st"));
        UUID equipmentId = createEquipment(admin, storeId, uniq("eq"), null);

        mockMvc.perform(post("/api/sensors")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"equipmentId\":\"%s\",\"storeId\":\"%s\",\"code\":\"T-1\",\"kind\":\"TEMPERATURE\"}"
                                .formatted(equipmentId, otherStore)))
                .andExpect(status().isConflict());
    }

    @Test
    void createSensor_duplicateCodeConflicts409() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        UUID storeId = createStore(admin, networkId, null, uniq("st"));
        UUID equipmentId = createEquipment(admin, storeId, uniq("eq"), null);
        String body = "{\"equipmentId\":\"%s\",\"storeId\":\"%s\",\"code\":\"T-DUP\",\"kind\":\"TEMPERATURE\",\"unit\":\"°C\",\"minValue\":-30,\"maxValue\":10}"
                .formatted(equipmentId, storeId);

        mockMvc.perform(post("/api/sensors")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/sensors")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void sensorsList_filterByEquipment() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        UUID storeId = createStore(admin, networkId, null, uniq("st"));
        UUID equipmentId = createEquipment(admin, storeId, uniq("eq"), null);

        mockMvc.perform(post("/api/sensors")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"equipmentId\":\"%s\",\"storeId\":\"%s\",\"code\":\"%s\",\"kind\":\"TEMPERATURE\"}"
                                .formatted(equipmentId, storeId, uniq("T")))
                )
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/sensors")
                        .header("Authorization", "Bearer " + dispatcherToken())
                        .param("equipmentId", equipmentId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void directoriesRead_isOpenToAllAuthenticatedRoles() throws Exception {
        // DISPATCHER / CONTRACTOR_MANAGER читают справочники (нужно для нарядов)
        mockMvc.perform(get("/api/stores").header("Authorization", "Bearer " + dispatcherToken()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/service-zones")
                        .header("Authorization", "Bearer " + contractorManagerToken(UUID.randomUUID())))
                .andExpect(status().isOk());
    }

    @Test
    void serviceZones_adminWritesDispatcherReads() throws Exception {
        String admin = adminToken();

        mockMvc.perform(post("/api/service-zones")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"%s\",\"description\":\"Москва и МО\"}".formatted(uniq("Зона"))))
                .andExpect(status().isCreated());

        // NETWORK_MANAGER не может создавать зоны (ADMIN-only)
        assertThat(statusOf("/api/service-zones", "post", networkManagerToken(UUID.randomUUID()),
                "{\"name\":\"Зона\"}")).isEqualTo(403);
    }

    @Test
    void storeUpsert_validationBlankCodeReturns400() throws Exception {
        UUID networkId = createNetwork(adminToken(), uniq("net"));

        mockMvc.perform(post("/api/stores")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"networkId\":\"%s\",\"code\":\"\",\"name\":\"Магазин\"}"
                                .formatted(networkId)))
                .andExpect(status().isBadRequest());
    }

    // ---------- W3-1: архивация зон и датчиков ----------

    @Test
    void archiveServiceZone_withActiveStoreConflicts_thenEmptyZoneSucceedsIdempotently() throws Exception {
        String admin = adminToken();

        // зона с активным магазином → 409 (правило сети, применённое к зоне)
        UUID zoneWithStore = createZone(admin, uniq("Зона"));
        createStore(admin, createNetwork(admin, uniq("net")), zoneWithStore, uniq("st"));
        mockMvc.perform(post("/api/service-zones/{id}/archive", zoneWithStore)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());

        // зона без магазинов → 200 ARCHIVED
        UUID emptyZone = createZone(admin, uniq("Зона"));
        mockMvc.perform(post("/api/service-zones/{id}/archive", emptyZone)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // #141: статус сохранён в БД, а не только в ответе archive (GET по id)
        mockMvc.perform(get("/api/service-zones/{id}", emptyZone)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // повторная архивация идемпотентна
        mockMvc.perform(post("/api/service-zones/{id}/archive", emptyZone)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
    }

    @Test
    void archiveServiceZone_missingReturns404() throws Exception {
        assertThat(statusOf("/api/service-zones/%s/archive".formatted(UUID.randomUUID()),
                "post", adminToken(), null)).isEqualTo(404);
    }

    @Test
    void archiveServiceZone_writeRequiresAdmin() throws Exception {
        String url = "/api/service-zones/%s/archive".formatted(createZone(adminToken(), uniq("Зона")));

        assertThat(statusOf(url, "post", dispatcherToken(), null)).isEqualTo(403);
        assertThat(statusOf(url, "post", networkManagerToken(UUID.randomUUID()), null)).isEqualTo(403);
    }

    @Test
    void archiveSensor_adminArchivesIdempotently() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        UUID storeId = createStore(admin, networkId, null, uniq("st"));
        UUID sensorId = createSensor(admin, createEquipment(admin, storeId, uniq("eq"), null),
                storeId, uniq("SN"));

        mockMvc.perform(post("/api/sensors/{id}/archive", sensorId)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // повторная архивация идемпотентна
        mockMvc.perform(post("/api/sensors/{id}/archive", sensorId)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
    }

    @Test
    void archiveSensor_networkManagerOwnNetworkAllowedForeignForbidden() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        UUID storeId = createStore(admin, networkId, null, uniq("st"));
        UUID sensorId = createSensor(admin, createEquipment(admin, storeId, uniq("eq"), null),
                storeId, uniq("SN"));
        String url = "/api/sensors/%s/archive".formatted(sensorId);

        // менеджер другой сети → 403
        assertThat(statusOf(url, "post", networkManagerToken(UUID.randomUUID()), null)).isEqualTo(403);

        // менеджер сети магазина → 200 (право записи датчика — как у create/update)
        mockMvc.perform(post("/api/sensors/{id}/archive", sensorId)
                        .header("Authorization", "Bearer " + networkManagerToken(networkId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
    }

    @Test
    void archiveSensor_missingReturns404() throws Exception {
        assertThat(statusOf("/api/sensors/%s/archive".formatted(UUID.randomUUID()),
                "post", adminToken(), null)).isEqualTo(404);
    }

    @Test
    void archiveSensor_dispatcherForbidden() throws Exception {
        String admin = adminToken();
        UUID networkId = createNetwork(admin, uniq("net"));
        UUID storeId = createStore(admin, networkId, null, uniq("st"));
        UUID sensorId = createSensor(admin, createEquipment(admin, storeId, uniq("eq"), null),
                storeId, uniq("SN"));

        // диспетчер не пишет справочники → 403
        assertThat(statusOf("/api/sensors/%s/archive".formatted(sensorId), "post",
                dispatcherToken(), null)).isEqualTo(403);
    }
}
