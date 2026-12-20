package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.common.BusinessException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

/** Public local storage for legacy resources and attachments. Private editions use EditionFiles. */
public final class ResourceFiles {
    private ResourceFiles() {}
    public record StoredFile(String fileUrl, String fileName, Long fileSize, String mimeType) {}

    public static StoredFile store(String uploadDir, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "文件不能为空");
        }

        try {
            String originalFilename = file.getOriginalFilename();
            String extension = "";
            if (originalFilename != null && originalFilename.contains(".")) {
                extension = originalFilename.substring(originalFilename.lastIndexOf("."));
                if (!extension.matches("[.][a-zA-Z0-9]{1,16}")) throw new BusinessException(400, "文件扩展名无效");
                if (java.util.Set.of(".html", ".htm", ".xhtml", ".js", ".mjs", ".svg", ".xml", ".shtml")
                        .contains(extension.toLowerCase(java.util.Locale.ROOT)))
                    throw new BusinessException(400, "网页或脚本请压缩后作为附件上传");
            }
            String datePath = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy/MM"));
            String newFilename = UUID.randomUUID().toString().replace("-", "") + extension;

            Path uploadPath = Paths.get(uploadDir, datePath).toAbsolutePath();
            Files.createDirectories(uploadPath);
            Path filePath = uploadPath.resolve(newFilename);
            try (var input = file.getInputStream()) {
                Files.copy(input,filePath);
            }
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCompletion(int status) {
                            if (status == STATUS_ROLLED_BACK) {
                                try { Files.deleteIfExists(filePath); }
                                catch (IOException error) {
                                    org.slf4j.LoggerFactory.getLogger(ResourceFiles.class).warn("清理失败上传文件时出错", error);
                                }
                            }
                        }
                    });
            }

            String fileUrl = "/uploads/" + datePath + "/" + newFilename;
            return new StoredFile(
                    fileUrl,
                    originalFilename != null ? originalFilename : "",
                    file.getSize(),
                    file.getContentType() != null ? file.getContentType() : "application/octet-stream"
            );
        } catch (IOException e) {
            throw new BusinessException(500, "文件上传失败，请检查本机存储");
        }
    }
}
