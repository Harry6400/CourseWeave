package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.teaching.repository.KnowledgeNodeRepository;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** A mention is a review candidate, not evidence that a point was taught or understood. */
@Service
public class ResourceEvidenceService {
    private final KnowledgeNodeRepository nodes;
    public ResourceEvidenceService(KnowledgeNodeRepository nodes) { this.nodes = nodes; }

    public record Mention(Long nodeId, String name, String location, String quote, int fragmentCount) {}

    public List<Mention> find(Long courseId, MultipartFile file) {
        var text = MaterialText.read(file);
        var result = new ArrayList<Mention>();
        for (var node : nodes.findByCourseIdAndDeletedFalse(courseId)) {
            if (!"CONFIRMED".equals(node.getStatus())) continue;
            var name = MaterialText.normalize(node.getNodeName());
            if (name.isBlank()) continue;
            var pattern = Pattern.compile("(?<![a-zA-Z0-9_])" + Pattern.quote(name) + "(?![a-zA-Z0-9_])", Pattern.CASE_INSENSITIVE);
            String quote = null, location = null;
            int hits = 0;
            for (int i = 0; i < text.fragments().size(); i++) {
                var part = text.fragments().get(i);
                var match = pattern.matcher(part);
                if (!match.find()) continue;
                hits++;
                if (quote == null) {
                    int from = Math.max(0, match.start() - 32);
                    quote = part.substring(from, Math.min(part.length(), match.end() + 54));
                    location = "第" + (i + 1) + text.unit();
                }
            }
            if (hits > 0) result.add(new Mention(node.getId(), name, location, quote, hits));
        }
        result.sort(Comparator.comparingInt(Mention::fragmentCount).reversed().thenComparing(Mention::nodeId));
        return result;
    }
}
