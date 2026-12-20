package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.StudioRequests.Trial;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Compare identical input under two sets of teaching preferences, without mutating any graph. */
@Service
public class GraphTrial {
    private final AiChatService chat;

    public GraphTrial(AiChatService chat) {
        this.chat = chat;
    }

    public record Pair(String before, String after) {}

    public Pair compare(String course, Trial trial) {
        String text = Objects.toString(trial.text(), "").strip();
        String before = Objects.toString(trial.before(), "").strip();
        String after = Objects.toString(trial.after(), "").strip();
        if (text.isEmpty() || text.length() > 4000 || before.length() > 500 || after.length() > 500 || before.equals(after)) {
            throw new BusinessException(400,"需要 1 到 4000 字样例与两组不同的教学侧重，每组最多 500 字");
        }
        var rows = text.lines().filter(line -> !line.isBlank()).map(MaterialText::normalize).toList();
        String context = "课程主题：" + course + "\n材料正文：\n" + new MaterialText(rows, "段").context();
        // Preflight the entire pair before making the first call.
        for (String value : new String[]{context,before,after}) AiChatService.requireSafe(value);
        return new Pair(chat.generateKnowledgeGraphDraft(context, before),
                        chat.generateKnowledgeGraphDraft(context, after));
    }
}
