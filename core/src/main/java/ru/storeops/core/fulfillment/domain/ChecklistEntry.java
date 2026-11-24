package ru.storeops.core.fulfillment.domain;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One answered item of the visit checklist ({@code visit.checklist_result} jsonb item):
 * a template item ({@code id}; the label lives in the work order template) or a free item
 * ({@code label}, no id) — exactly one of the two, enforced by {@link Visit#checklistProblems}.
 */
public record ChecklistEntry(String id, String label, ChecklistAnswer answer, String comment) {

    /** jsonb representation: {"id" | "label", "answer", "comment"} (absent id/label and blank comment omitted). */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        if (id != null) {
            map.put("id", id);
        }
        if (label != null && !label.isBlank()) {
            map.put("label", label);
        }
        map.put("answer", answer == null ? null : answer.name());
        if (comment != null && !comment.isBlank()) {
            map.put("comment", comment);
        }
        return map;
    }

    /** Rehydrates an entry from the jsonb map (lenient: null answer allowed until validation). */
    public static ChecklistEntry fromMap(Map<String, Object> map) {
        Object id = map.get("id");
        Object label = map.get("label");
        Object answer = map.get("answer");
        Object comment = map.get("comment");
        return new ChecklistEntry(
                id == null ? null : String.valueOf(id),
                label == null ? null : String.valueOf(label),
                answer == null ? null : ChecklistAnswer.parse(String.valueOf(answer)),
                comment == null ? null : String.valueOf(comment));
    }
}
