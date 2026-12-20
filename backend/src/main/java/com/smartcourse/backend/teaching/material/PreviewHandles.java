package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.common.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.springframework.web.util.WebUtils;

/** A media URL is useful only within the browser session that requested it. */
public final class PreviewHandles implements Serializable {
    public record Grant(long viewer, long file, long version, Instant expires) implements Serializable {}
    private static final String ATTRIBUTE = PreviewHandles.class.getName();
    private static final Duration TTL = Duration.ofMinutes(15);
    private static final int CAPACITY = 12;
    private final LinkedHashMap<String, Grant> entries = new LinkedHashMap<>();

    public static PreviewHandles in(HttpServletRequest request, boolean create) {
        if (request.isRequestedSessionIdFromURL()) throw expired();
        HttpSession session = request.getSession(create);
        if (session == null) throw expired();
        synchronized (WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(ATTRIBUTE) instanceof PreviewHandles existing) return existing;
            if (!create) throw expired();
            var handles = new PreviewHandles();
            session.setAttribute(ATTRIBUTE, handles);
            return handles;
        }
    }

    public synchronized String issue(long viewer, long file, long version, Instant now) {
        entries.values().removeIf(grant -> !grant.expires().isAfter(now));
        while (entries.size() >= CAPACITY) entries.remove(entries.keySet().iterator().next());
        String slot = UUID.randomUUID().toString().replace("-", "");
        entries.put(slot, new Grant(viewer, file, version, now.plus(TTL)));
        return slot;
    }

    public synchronized Grant require(long file, String slot, Instant now) {
        Grant grant = entries.get(slot);
        if (grant == null || grant.file() != file || !grant.expires().isAfter(now)) throw expired();
        // Seeking remains available for a long class while the session is in use.
        entries.put(slot, new Grant(grant.viewer(), file, grant.version(), now.plus(TTL)));
        return grant;
    }

    public synchronized void close(long viewer, long file, String slot) {
        Grant grant = entries.get(slot);
        if (grant != null && grant.viewer() == viewer && grant.file() == file) entries.remove(slot);
    }

    private static BusinessException expired() {
        return new BusinessException(404, "预览已失效，请重新打开原件");
    }
}
