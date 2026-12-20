package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.CourseResource;
import java.io.IOException;
import java.net.URI;
import java.nio.file.*;
import java.util.*;

/** Read the same logical pages as graph extraction, including blank slides. */
public final class OfficePreview {
    private OfficePreview() {}
    private static final int MAX = 20 * 1024 * 1024;

    public static Map<String,Object> read(String directory, CourseResource file) {
        return read(file, () -> resolve(directory, file.getFileUrl()));
    }

    @FunctionalInterface
    public interface Original {
        Path path() throws IOException;
    }

    public static Map<String,Object> read(CourseResource file, Original original) {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("resourceId",file.getId());
        result.put("title",file.getResourceTitle());
        result.put("fileName",file.getFileName());
        result.put("resourceType",file.getResourceType());
        try {
            var path = original.path();
            String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
            if (name.endsWith(".docx") || name.endsWith(".pptx")) {
                if (Files.size(path)>MAX) throw new BusinessException(413,"在线预览上限为 20 MB，请分段上传");
                try (var input=Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                    result.putAll(convert(name,input.readNBytes(MAX+1)));
                }
            } else if (name.endsWith(".doc") || name.endsWith(".ppt")) {
                result.put("previewType","LEGACY_OFFICE");
                result.put("message","请将原件另存为 DOCX 或 PPTX 后上传");
            } else {
                result.put("previewType","UNSUPPORTED");
                result.put("message","当前文件类型无需转换预览或暂不支持转换");
            }
        } catch (IOException | IllegalArgumentException ex) {
            result.put("previewType","UNAVAILABLE");
            result.put("message","未找到可预览的本地文件");
        } catch (BusinessException ex) {
            result.put("previewType","FAILED");
            result.put("message",ex.getMessage());
        }
        return result;
    }

    public static Path resolve(String directory, String url) throws IOException {
        if (url == null || !url.startsWith("/uploads/")) throw new IOException();
        String path = URI.create(Objects.toString(url,"").trim()).getPath();
        if (path==null || !path.startsWith("/uploads/")) throw new IOException();
        var root=Path.of(directory).toRealPath();
        var candidate=root.resolve(path.substring("/uploads/".length())).normalize();
        if (!candidate.startsWith(root) || !candidate.toRealPath().startsWith(root)
                || !Files.isRegularFile(candidate,LinkOption.NOFOLLOW_LINKS)) throw new IOException();
        return candidate;
    }

    static Map<String,Object> convert(String name, byte[] bytes) {
        var parts = MaterialText.parse(name,bytes,true).fragments();
        if (name.endsWith(".docx")) {
            return Map.of("previewType","DOCX","paragraphs",parts.stream().limit(300).toList());
        }
        List<Map<String,Object>> slides = new ArrayList<>();
        for (int i=0;i<Math.min(120,parts.size());i++) {
            var lines=parts.get(i).lines().limit(80).toList();
            slides.add(Map.of("number",i+1,"title",lines.isEmpty() ? "第 "+(i+1)+" 页" : lines.get(0),"lines",lines));
        }
        return Map.of("previewType","PPTX","slides",slides);
    }
}
