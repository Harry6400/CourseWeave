package com.smartcourse.backend.teaching.extraction;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.smartcourse.backend.common.BusinessException;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Only source text crosses the notebook boundary. Never parse rendered output as a teaching assertion. */
public final class SourceBlocks {
    public record Block(String location, String text, boolean code, int number) {}

    private static final int MAX_CHARS = 240_000;
    private static final int MAX_CELLS = 2_000;
    private static final JsonFactory JSON = new JsonFactory().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    private SourceBlocks() {}

    public static List<Block> document(List<String> parts, String unit) {
        var result = new ArrayList<Block>();
        for (int i = 0; i < parts.size(); i++) {
            if (!parts.get(i).isBlank()) result.add(new Block("第" + (i + 1) + unit, parts.get(i), false, i + 1));
        }
        return List.copyOf(result);
    }

    public static List<Block> script(byte[] raw) throws IOException {
        if (raw.length > MAX_CHARS * 4L) throw tooLarge();
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString();
        if (text.length() > MAX_CHARS) throw tooLarge();
        if (text.indexOf(0) >= 0) throw invalid();
        return List.of(new Block("脚本", text.replaceFirst("^\uFEFF", ""), true, 1));
    }

    public static List<Block> notebook(byte[] bytes) throws IOException {
        try (JsonParser in = JSON.createParser(bytes)) {
            if (in.nextToken() != JsonToken.START_OBJECT) throw invalid();
            int version = -1;
            List<Block> blocks = new ArrayList<>();
            while (in.nextToken() == JsonToken.FIELD_NAME) {
                String field = in.currentName();
                JsonToken value = in.nextToken();
                if ("nbformat".equals(field) && value == JsonToken.VALUE_NUMBER_INT) {
                    version = in.getIntValue();
                } else if ("cells".equals(field) && value == JsonToken.START_ARRAY) {
                    cells(in, blocks);
                } else {
                    in.skipChildren();
                }
            }
            if (in.currentToken() != JsonToken.END_OBJECT || in.nextToken() != null) throw invalid();
            if (version != 4) throw new BusinessException(400, "请将笔记本另存为 Jupyter 已支持的 nbformat 4 格式");
            if (blocks.isEmpty()) throw new BusinessException(400, "笔记本没有可用的代码或 Markdown 单元格");
            return List.copyOf(blocks);
        }
    }

    private static void cells(JsonParser in, List<Block> blocks) throws IOException {
        int number = 0, remaining = MAX_CHARS;
        while (in.nextToken() != JsonToken.END_ARRAY) {
            if (in.currentToken() != JsonToken.START_OBJECT) throw invalid();
            if (++number > MAX_CELLS) throw tooLarge();
            String type = null;
            String source = null;
            while (in.nextToken() == JsonToken.FIELD_NAME) {
                String field = in.currentName();
                JsonToken value = in.nextToken();
                if ("cell_type".equals(field) && value == JsonToken.VALUE_STRING) {
                    type = in.getText();
                } else if ("source".equals(field)) {
                    source = source(in, remaining);
                    remaining -= source.length();
                } else {
                    in.skipChildren();
                }
            }
            if (in.currentToken() != JsonToken.END_OBJECT || type == null) throw invalid();
            boolean python = type.equals("code");
            if (!python && !type.equals("markdown")) continue;
            if (source == null) throw invalid();
            if (!source.isBlank()) blocks.add(new Block("第" + number + "个单元格", source, python, number));
        }
    }

    private static String source(JsonParser in, int remaining) throws IOException {
        if (in.currentToken() == JsonToken.VALUE_STRING) {
            if (in.getTextLength() > remaining) throw tooLarge();
            return in.getText();
        }
        if (in.currentToken() != JsonToken.START_ARRAY) throw invalid();
        var text = new StringBuilder();
        while (in.nextToken() != JsonToken.END_ARRAY) {
            if (in.currentToken() != JsonToken.VALUE_STRING) throw invalid();
            if (in.getTextLength() > remaining - text.length()) throw tooLarge();
            text.append(in.getText());
        }
        return text.toString();
    }

    private static BusinessException invalid() {
        return new BusinessException(400, "文件格式无效，请检查 Python 文件编码或笔记本单元格");
    }

    private static BusinessException tooLarge() {
        return new BusinessException(413, "请将材料拆分到 2000 个单元格和 24 万字符以内");
    }
}
