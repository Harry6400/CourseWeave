package com.smartcourse.backend.teaching.extraction;

import com.smartcourse.backend.common.BusinessException;
import java.util.ArrayList;
import java.util.List;

/** A lexical view with original offsets. Only direct assignments can produce advisory data-flow links. */
final class PythonLines {
    record Line(String location, String raw, String visible, boolean nested) {}

    private String delimiter;
    private int depth;
    private final StringBuilder raw = new StringBuilder();
    private final StringBuilder visible = new StringBuilder();

    static List<Line> read(SourceBlocks.Block block) {
        return new PythonLines().readBlock(block);
    }

    private List<Line> readBlock(SourceBlocks.Block block) {
        List<Line> lines = new ArrayList<>();
        String[] parts = block.text().split("\\R", -1);
        int start = 1;
        for (int i = 0; i < parts.length; i++) {
            if (raw.isEmpty()) start = i + 1;
            String part = parts[i];
            if (!raw.isEmpty()) {
                raw.append('\n');
                visible.append(' ');
            }
            raw.append(part);
            mask(part);
            if (raw.length() > 8_192)
                throw new BusinessException(413, "一条 Python 语句过长，请先拆分或移除内嵌数据");
            if ((delimiter == null && depth == 0) || i + 1 == parts.length) {
                if (!visible.toString().isBlank()) {
                    String where = block.location() + " · 第" + start + (i + 1 == start ? "" : "–" + (i+1)) + "行";
                    boolean nested = Character.isWhitespace(raw.charAt(0)) || visible.indexOf(";") >= 0;
                    lines.add(new Line(where, raw.toString(), visible.toString(), nested));
                }
                raw.setLength(0);
                visible.setLength(0);
            }
        }
        return lines;
    }

    // Preserve string delimiters to tell a two-element list from a single column called "line,day".
    private void mask(String line) {
        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            if (delimiter != null) {
                if (line.startsWith(delimiter, i)) {
                    visible.append(delimiter);
                    i += delimiter.length();
                    delimiter = null;
                } else if (c == '\\' && i + 1 < line.length()) {
                    visible.append("  ");
                    i += 2;
                } else {
                    visible.append(' ');
                    i++;
                }
            } else if (c == '#') {
                visible.append(" ".repeat(line.length() - i));
                break;
            } else if (c == '\'' || c == '"') {
                String triple = String.valueOf(c).repeat(3);
                delimiter = line.startsWith(triple, i) ? triple : String.valueOf(c);
                visible.append(delimiter);
                i += delimiter.length();
            } else {
                if ("([{".indexOf(c) >= 0) depth++;
                if (")]}".indexOf(c) >= 0) depth = Math.max(0, depth - 1);
                visible.append(c);
                i++;
            }
        }
        if (delimiter != null && delimiter.length() == 1 && !line.endsWith("\\")) delimiter = null;
    }
}
