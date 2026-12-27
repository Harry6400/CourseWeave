package com.smartcourse.backend.teaching.controller;

import com.smartcourse.backend.common.ApiResponse;
import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.material.EditionReader;
import com.smartcourse.backend.teaching.material.PdfPageImage;
import com.smartcourse.backend.teaching.material.PreviewHandles;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/resources/v1/editions/{id}/content")
public class EditionContentController {
    private final EditionReader reader;

    public EditionContentController(EditionReader reader) {
        this.reader = reader;
    }

    @GetMapping
    public ResponseEntity<Resource> content(@PathVariable long id, HttpServletRequest request,
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(defaultValue = "false") boolean download) {
        return serve(request, download, () -> reader.open(TeacherCourseAccess.userId(auth), id, download, null));
    }

    @PostMapping("/preview")
    public ApiResponse<Map<String, String>> preview(@PathVariable long id, HttpServletRequest request,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        long viewer = TeacherCourseAccess.userId(auth);
        var source = reader.open(viewer, id, false, null);
        source.previewType();
        String slot = PreviewHandles.in(request, true).issue(viewer, id, source.version(), Instant.now());
        return ApiResponse.success(Map.of("id", slot));
    }

    @GetMapping("/preview/{slot}")
    public ResponseEntity<Resource> previewContent(@PathVariable long id, @PathVariable String slot,
            HttpServletRequest request) {
        return serve(request, false, () -> {
            var grant = PreviewHandles.in(request, false).require(id, slot, Instant.now());
            return reader.open(grant.viewer(), id, false, grant.version());
        });
    }

    @GetMapping("/preview/{slot}/pages/{page}")
    public ResponseEntity<byte[]> page(@PathVariable long id, @PathVariable String slot,
            @PathVariable int page, HttpServletRequest request) {
        try {
            var grant = PreviewHandles.in(request, false).require(id, slot, Instant.now());
            var source = reader.open(grant.viewer(), id, false, grant.version());
            byte[] png = PdfPageImage.render(source, page);
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG)
                    .cacheControl(CacheControl.noStore().cachePrivate())
                    .header("X-Content-Type-Options", "nosniff")
                    .header("Cross-Origin-Resource-Policy", "same-origin")
                    .header("Referrer-Policy", "no-referrer")
                    .body(png);
        } catch (BusinessException ex) {
            return ResponseEntity.status(ex.getCode()).cacheControl(CacheControl.noStore()).build();
        }
    }

    @DeleteMapping("/preview/{slot}")
    public ApiResponse<Void> close(@PathVariable long id, @PathVariable String slot, HttpServletRequest request,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        long viewer = TeacherCourseAccess.userId(auth);
        if (request.getSession(false) != null) PreviewHandles.in(request, false).close(viewer, id, slot);
        return ApiResponse.success();
    }

    /** Let Spring handle single byte ranges on the underlying file. Never buffer a video in the JVM. */
    private ResponseEntity<Resource> serve(HttpServletRequest request, boolean download,
                                            Supplier<EditionReader.Original> source) {
        try {
            String range = request.getHeader(HttpHeaders.RANGE);
            if (range != null && (range.length() > 80 || range.contains(",")))
                return ResponseEntity.status(416).cacheControl(CacheControl.noStore()).build();
            var file = source.get();
            var type = download ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(file.previewType());
            var disposition = download ? ContentDisposition.attachment().filename(file.name(), StandardCharsets.UTF_8)
                    : ContentDisposition.inline();
            var response = ResponseEntity.ok().contentType(type)
                    .cacheControl(CacheControl.noStore().cachePrivate())
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.build().toString())
                    .header("X-Content-Type-Options", "nosniff")
                    .header("Cross-Origin-Resource-Policy", "same-origin")
                    .header("Referrer-Policy", "no-referrer");
            if (MediaType.TEXT_PLAIN.isCompatibleWith(type))
                response.header("Content-Security-Policy", "default-src 'none'; frame-ancestors 'self'; sandbox");
            return response.body(new FileSystemResource(file.path()));
        } catch (BusinessException ex) {
            return ResponseEntity.status(ex.getCode()).cacheControl(CacheControl.noStore()).build();
        }
    }
}
