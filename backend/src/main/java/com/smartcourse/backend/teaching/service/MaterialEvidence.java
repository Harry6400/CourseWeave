package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.extraction.SourceBlocks;
import com.smartcourse.backend.entity.KnowledgeNode;
import java.util.*;
import java.util.regex.Pattern;

/** Local extraction. The original fragment, not the file title, is the evidence. */
public final class MaterialEvidence {
    private MaterialEvidence() {}
    public record Fragment(int number, String location, Integer second, String text) {}
    public record Hit(Long nodeId, String name, String term, int number, String location,
                      Integer second, String quote, String context) {}
    public record Change(Hit old, String state, List<Fragment> candidates) {}
    private static final Pattern CUE = Pattern.compile(
        "(?m)^\\s*((?:\\d+:)?\\d{2}:\\d{2})[.,]\\d{3}\\s*-->\\s*[^\\n]+\\n([\\s\\S]*?)(?=\\n\\s*\\n|\\z)");
    public static List<Fragment> captions(String text) {
        if (text.length() > 500000) throw new BusinessException(413, "字幕超过 50 万字符");
        var result = new ArrayList<Fragment>();
        var matcher = CUE.matcher(text.replace("\r","").replace("\uFEFF",""));
        while (matcher.find()) {
            long time = 0;
            for (var unit : matcher.group(1).split(":")) {
                if (unit.length() > 4) throw new BusinessException(400, "字幕时间超出范围");
                time = time * 60 + Integer.parseInt(unit);
            }
            String line = MaterialText.normalize(matcher.group(2).replaceAll("<[^>]+>", ""));
            if (!line.isBlank()) result.add(new Fragment(result.size()+1, matcher.group(1), (int) time, line));
        }
        if (result.isEmpty()) throw new BusinessException(400, "未识别到 SRT / WebVTT 时间码和字幕");
        return result;
    }

    public static List<Fragment> parse(String name, byte[] bytes) {
        if (name.toLowerCase(Locale.ROOT).endsWith(".ipynb")) {
            // Keep original physical cell numbers. Outputs and metadata do not participate in matching.
            try {
                var fragments = new ArrayList<Fragment>();
                for (var cell : SourceBlocks.notebook(bytes)) {
                    fragments.add(new Fragment(cell.number(), cell.location(), null, cell.text()));
                }
                return fragments;
            } catch (java.io.IOException ex) {
                throw new BusinessException(400, "笔记本格式不正确，请使用 ipynb 第 4 版");
            }
        }
        var material = MaterialText.parse(name, bytes);
        var result = new ArrayList<Fragment>();
        for (int i = 0; i < material.fragments().size(); i++) {
            String text = material.fragments().get(i);
            if (!text.isBlank()) result.add(new Fragment(i+1, "第" + (i+1) + material.unit(), null, text));
        }
        return result;
    }

    public static List<Hit> match(List<Fragment> parts, List<KnowledgeNode> nodes) {
        return PythonEvidenceRanker.match(parts, nodes);
    }

    static String excerpt(String s, int at, int length, int around) {
        int start = Math.max(0, at - around);
        int end = Math.min(s.length(), at + length + around);
        if (start > 0 && Character.isLowSurrogate(s.charAt(start))) start--;
        if (end < s.length() && Character.isLowSurrogate(s.charAt(end))) end++;
        return s.substring(start, end);
    }

    public static Change compare(Hit old, List<Fragment> parts) {
        var candidates = new ArrayList<Fragment>();
        boolean exact = false;
        for (var part : parts) {
            int pos = part.text().indexOf(old.quote());
            while (pos >= 0 && candidates.size() < 5) {
                candidates.add(new Fragment(part.number(), part.location(), part.second(),
                        excerpt(part.text(), pos, old.quote().length(), 55)));
                exact = part.text().contains(old.context());
                pos = part.text().indexOf(old.quote(), pos + Math.max(1, old.quote().length()));
            }
        }
        String state = candidates.isEmpty() ? "未找到原文" : candidates.size() > 1 ? "多处匹配"
                : !exact ? "上下文变化" : old.location().equals(candidates.get(0).location()) ? "原位保留" : "位置变化";
        return new Change(old, state, candidates);
    }
}
