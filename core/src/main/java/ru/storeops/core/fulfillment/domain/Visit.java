package ru.storeops.core.fulfillment.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import ru.storeops.core.shared.domain.AggregateRoot;
import ru.storeops.core.shared.domain.DomainRuleViolationException;

/**
 * Visit of a technician at a store: check-in with geofence verification, photos,
 * checklist result, part consumption; completed on work order submit.
 */
public class Visit extends AggregateRoot {

    private final UUID id;
    private final UUID workOrderId;
    private final UUID technicianId;
    private final String clientOperationId;
    private final CoordinateSource coordinateSource;
    private final Instant checkinAt;
    private final double latitude;
    private final double longitude;
    private final boolean geofenceOk;
    private final Integer distanceM;
    private Instant checkoutAt;
    private List<ChecklistEntry> checklistResult;
    private VisitStatus status;

    private Visit(UUID id, UUID workOrderId, UUID technicianId, String clientOperationId,
                  CoordinateSource coordinateSource, Instant checkinAt, Instant checkoutAt,
                  double latitude, double longitude, boolean geofenceOk, Integer distanceM,
                  List<ChecklistEntry> checklistResult, VisitStatus status) {
        this.id = id;
        this.workOrderId = workOrderId;
        this.technicianId = technicianId;
        this.clientOperationId = clientOperationId;
        this.coordinateSource = coordinateSource;
        this.checkinAt = checkinAt;
        this.checkoutAt = checkoutAt;
        this.latitude = latitude;
        this.longitude = longitude;
        this.geofenceOk = geofenceOk;
        this.distanceM = distanceM;
        this.checklistResult = checklistResult;
        this.status = status;
    }

    /**
     * Check-in factory: computes geofence against the store coordinates (radius from config).
     * Outside the radius the visit is still created with geofenceOk=false — не блокирует.
     */
    public static Visit checkIn(UUID id, UUID workOrderId, UUID technicianId, String clientOperationId,
                                CoordinateSource coordinateSource, double latitude, double longitude,
                                GeoPoint storeCoordinates, int checkinRadiusM, Instant now) {
        if (latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("Широта должна быть в диапазоне [-90; 90]");
        }
        if (longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Долгота должна быть в диапазоне [-180; 180]");
        }
        if (checkinRadiusM <= 0) {
            throw new IllegalArgumentException("Радиус геозоны должен быть положительным");
        }
        GeoCheck.Geofence geofence = storeCoordinates == null
                ? new GeoCheck.Geofence(false, null)
                : GeoCheck.evaluate(latitude, longitude,
                        storeCoordinates.latitude(), storeCoordinates.longitude(), checkinRadiusM);
        return new Visit(id, workOrderId, technicianId, clientOperationId, coordinateSource, now, null,
                latitude, longitude, geofence.ok(), geofence.distanceM(), null, VisitStatus.IN_PROGRESS);
    }

    /** Rehydration from persistence (no invariants re-checked). */
    public static Visit rehydrate(UUID id, UUID workOrderId, UUID technicianId, String clientOperationId,
                                  CoordinateSource coordinateSource, Instant checkinAt, Instant checkoutAt,
                                  double latitude, double longitude, boolean geofenceOk, Integer distanceM,
                                  List<ChecklistEntry> checklistResult, VisitStatus status) {
        return new Visit(id, workOrderId, technicianId, clientOperationId, coordinateSource, checkinAt,
                checkoutAt, latitude, longitude, geofenceOk, distanceM, checklistResult, status);
    }

    /**
     * Saves the checklist result. The work order template picks the mode: with a template every
     * template id must be answered (unknown ids rejected); without one — свободные пункты с текстом
     * (label) и ответом, без id.
     *
     * @throws DomainRuleViolationException visit already completed
     * @throws IllegalArgumentException     checklist does not satisfy the rule (maps to 400)
     */
    public void saveChecklist(List<ChecklistEntry> entries, List<Map<String, Object>> checklistTemplate) {
        if (status != VisitStatus.IN_PROGRESS) {
            throw new DomainRuleViolationException("Визит уже завершён — чек-лист изменить нельзя");
        }
        List<String> problems = checklistProblems(entries, checklistTemplate);
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", problems));
        }
        this.checklistResult = List.copyOf(entries);
    }

    /**
     * Validation rule shared by checklist save and submit gate. Returns human-readable
     * problems (empty list = valid). Режим задаёт шаблон наряда: с шаблоном отвечают его пункты
     * ({@code id}, подпись — из шаблона), без шаблона — свободные пункты ({@code label}, без id).
     */
    public static List<String> checklistProblems(List<ChecklistEntry> entries,
                                                 List<Map<String, Object>> checklistTemplate) {
        List<String> problems = new ArrayList<>();
        if (entries == null || entries.isEmpty()) {
            problems.add("Чек-лист не может быть пустым");
            return problems;
        }
        boolean byTemplate = checklistTemplate != null && !checklistTemplate.isEmpty();
        Set<String> seenIds = new HashSet<>();
        for (ChecklistEntry entry : entries) {
            if (byTemplate) {
                if (entry.id() == null || entry.id().isBlank()) {
                    problems.add("Каждый пункт чек-листа должен иметь id");
                } else if (!seenIds.add(entry.id())) {
                    problems.add("Дублирующийся пункт чек-листа: " + entry.id());
                }
                if (entry.label() != null) {
                    problems.add("Пункт шаблона чек-листа не должен иметь label — подпись берётся из шаблона");
                }
            } else {
                if (entry.label() == null || entry.label().isBlank()) {
                    problems.add("Свободный пункт чек-листа должен иметь текст");
                }
                if (entry.id() != null) {
                    problems.add("Свободный пункт чек-листа не должен иметь id: " + entry.id());
                }
            }
            if (entry.answer() == null) {
                problems.add("Не указан ответ для пункта чек-листа: "
                        + (byTemplate ? entry.id() : entry.label()));
            }
        }
        if (byTemplate) {
            Set<String> templateIds = new LinkedHashSet<>();
            for (Map<String, Object> item : checklistTemplate) {
                Object templateId = item.get("id");
                if (templateId != null) {
                    templateIds.add(String.valueOf(templateId));
                }
            }
            Set<String> answeredIds = new HashSet<>();
            for (ChecklistEntry entry : entries) {
                if (entry.id() != null) {
                    answeredIds.add(entry.id());
                }
            }
            Set<String> unknown = new LinkedHashSet<>(answeredIds);
            unknown.removeAll(templateIds);
            if (!unknown.isEmpty()) {
                problems.add("Пункты чек-листа вне шаблона: " + String.join(", ", unknown));
            }
            Set<String> missing = new LinkedHashSet<>(templateIds);
            missing.removeAll(answeredIds);
            if (!missing.isEmpty()) {
                problems.add("Чек-лист заполнен не полностью, отсутствуют пункты: " + String.join(", ", missing));
            }
        }
        return problems;
    }

    /** Completes the visit on submit (sets checkout time). Idempotency guard: single completion. */
    public void complete(Instant checkoutAt) {
        if (status != VisitStatus.IN_PROGRESS) {
            throw new DomainRuleViolationException("Визит уже завершён");
        }
        this.status = VisitStatus.COMPLETED;
        this.checkoutAt = checkoutAt;
    }

    /**
     * Interrupts the visit when the work order is reassigned or cancelled before submit (#285):
     * статус {@code INTERRUPTED}, checkout — момент прерывания.
     *
     * @throws DomainRuleViolationException visit already completed
     */
    public void interrupt(Instant now) {
        if (status != VisitStatus.IN_PROGRESS) {
            throw new DomainRuleViolationException("Визит уже завершён");
        }
        this.status = VisitStatus.INTERRUPTED;
        this.checkoutAt = now;
    }

    public UUID id() {
        return id;
    }

    public UUID workOrderId() {
        return workOrderId;
    }

    public UUID technicianId() {
        return technicianId;
    }

    public String clientOperationId() {
        return clientOperationId;
    }

    /** #180: GPS-фикс или введённые техником вручную — честный маркер отчётности. */
    public CoordinateSource coordinateSource() {
        return coordinateSource;
    }

    public Instant checkinAt() {
        return checkinAt;
    }

    public Instant checkoutAt() {
        return checkoutAt;
    }

    public double latitude() {
        return latitude;
    }

    public double longitude() {
        return longitude;
    }

    public boolean geofenceOk() {
        return geofenceOk;
    }

    public Integer distanceM() {
        return distanceM;
    }

    /** @return saved checklist entries or {@code null} if not filled yet. */
    public List<ChecklistEntry> checklistResult() {
        return checklistResult;
    }

    public VisitStatus status() {
        return status;
    }

    /** Store coordinates as received from the directory context (nullable components). */
    public record GeoPoint(Double latitude, Double longitude) {
    }
}
