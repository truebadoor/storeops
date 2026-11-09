package ru.storeops.core.fulfillment.domain;

import java.util.LinkedHashMap;
import java.util.Map;

/** One answered item of the visit checklist ({@code visit.checklist_result} jsonb item). */
public record ChecklistEntry(String id, ChecklistAnswer answer, String comment) {

    /** jsonb representation: {"id": ..., "answer": ..., "comment": ...} (comment omitted when blank). */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("answer", answer == null ? null : answer.name());
        if (comment != null && !comment.isBlank()) {
            map.put("comment", comment);
        }
        return map;
    }

    /** Rehydrates an entry from the jsonb map (lenient: null answer allowed until validation). */
    public static ChecklistEntry fromMap(Map<String, Object> map) {
        Object id = map.get("id");
        Object answer = map.get("answer");
        Object comment = map.get("comment");
        return new ChecklistEntry(
                id == null ? null : String.valueOf(id),
                answer == null ? null : ChecklistAnswer.parse(String.valueOf(answer)),
                comment == null ? null : String.valueOf(comment));
    }
}
