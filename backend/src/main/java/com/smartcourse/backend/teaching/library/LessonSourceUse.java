package com.smartcourse.backend.teaching.library;

import com.fasterxml.jackson.databind.JsonNode;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.service.ProbeMarkers;

/** A historical reference is a review hint. It does not establish permission to view the source. */
final class LessonSourceUse {
    private LessonSourceUse() {}

    enum Kind { ATTACHMENT, CITATION, MARKER }

    static Kind find(String document, long id, int revision) {
        var draft = LessonContents.decode(document, JsonNode.class).path("draft");
        var files = draft.path("resourceIds");
        if (!files.isArray() || !draft.path("probes").isTextual()) throw damaged();
        boolean attached = false;
        for (var file : files) {
            if (!positive(file)) throw damaged();
            if (file.longValue() == id) attached = true;
        }
        if (attached) return Kind.ATTACHMENT;
        if (draft.has("citations")) {
            if (!draft.get("citations").isArray()) throw damaged();
            for (var row : draft.get("citations")) {
                if (!positive(row.path("resourceId")) || !positive(row.path("revision"))) throw damaged();
                if (row.get("resourceId").longValue() == id && row.get("revision").longValue() == revision)
                    return Kind.CITATION;
            }
        }
        return ProbeMarkers.mentions(draft.get("probes").textValue(), id, revision) ? Kind.MARKER : null;
    }

    private static boolean positive(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToLong() && value.longValue() > 0;
    }

    private static BusinessException damaged() {
        return new BusinessException(409, "有历史教案记录不完整，请核对原稿");
    }

}
