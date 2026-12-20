package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.teaching.dto.ProbeCitation;
import java.util.regex.Pattern;

/** Display format shared with flow/noteReference.ts. Markers alone never authorize access. */
public final class ProbeMarkers {
    private static final Pattern EDITION = Pattern.compile(" · 第 ([0-9]+) 版(?= · )");
    private static final String QUOTE = "引文 · ";

    private ProbeMarkers() {}

    public static boolean mentions(String probes, long id, int revision) {
        return matches(probes, id, revision, null);
    }

    public static boolean contains(String probes, ProbeCitation note) {
        return matches(probes, note.resourceId(), note.revision(), note.quote().replace("\r\n", "\n"));
    }

    private static boolean matches(String probes, long id, int revision, String quote) {
        String text = probes.replace("\r\n", "\n") + "\n";
        String suffix = " · 资料 #" + id;
        for (int start = 0, end; (end = text.indexOf('\n', start)) >= 0; start = end + 1) {
            String header = text.substring(start, end);
            if (!(header.startsWith("【本地追问 · ") || header.startsWith("【AI 拟稿 · "))
                    || !header.endsWith(suffix) || !text.startsWith(QUOTE, end + 1)) continue;
            int topicEnd = header.indexOf('】');
            if (topicEnd < 1) continue;
            int position = end + 1 + QUOTE.length();
            if (position >= text.length() || text.charAt(position) == '\n'
                    || quote != null && !text.startsWith(quote + "\n", position)) continue;
            var editions = EDITION.matcher(header);
            boolean matches = false;
            while (editions.find())
                matches = editions.start() > topicEnd + 1 && editions.group(1).equals(String.valueOf(revision));
            if (matches) return true;
        }
        return false;
    }
}
