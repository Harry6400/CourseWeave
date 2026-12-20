package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.CourseResource;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** Teaching originals never enter the public /uploads tree. Only the edition owns the disk key. */
@Component
public class EditionFiles {
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy/MM");
    private final Path root;
    private final Path uploads;
    private final MaterialEditionRepository editions;

    public EditionFiles(@Value("${file.upload-dir:uploads}") String directory,
                        @Value("${teaching.material-private-dir:}") String configured,
                        MaterialEditionRepository editions) {
        this.editions = editions;
        uploads = Path.of(directory).toAbsolutePath().normalize();
        root = configured.isBlank()
                ? uploads.resolveSibling("data").resolve("teaching-originals").resolve(uploads.getFileName())
                : Path.of(configured).toAbsolutePath().normalize();
    }

    public static String url(long id) {
        return "/api/resources/v1/editions/" + id + "/content";
    }

    public static boolean managed(CourseResource file) {
        return file.getId() != null && url(file.getId()).equals(file.getFileUrl());
    }

    private Path directory(boolean create) throws IOException {
        if (root.startsWith(uploads) || uploads.startsWith(root)) throw unavailable();
        if (create) Files.createDirectories(root);
        Path actual = root.toRealPath();
        // Both locations may have been configured through symlinks.
        Path outside = Files.exists(uploads) ? uploads.toRealPath() : uploads;
        if (actual.startsWith(outside) || outside.startsWith(actual)) throw unavailable();
        return actual;
    }

    /** Written before acquiring the course lock. On rollback only this request's new file is removed. */
    public static final class Staged implements AutoCloseable {
        private final Path file;
        private final String key;
        private boolean retained;

        private Staged(Path file, String key) {
            this.file = file;
            this.key = key;
        }

        public String key() { return key; }
        public void retain() { retained = true; }

        @Override
        public void close() {
            if (retained) return;
            try { Files.deleteIfExists(file); }
            catch (IOException ex) {
                System.getLogger(EditionFiles.class.getName()).log(System.Logger.Level.WARNING,
                        "An uncommitted teaching original needs cleanup: " + key);
            }
        }
    }

    public static String fileName(MultipartFile file) {
        String name = Objects.toString(file.getOriginalFilename(), "").replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).strip();
        if (name.isEmpty() || name.length() > 220 || name.codePoints().anyMatch(Character::isISOControl)
                || name.lastIndexOf('.') >= 0 && !name.substring(name.lastIndexOf('.')).matches("[.][a-zA-Z0-9]{1,16}"))
            throw new BusinessException(400, "请检查文件名与扩展名");
        return name;
    }

    public Staged stage(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BusinessException(400, "文件不能为空");
        String name = fileName(file);
        String extension = name.lastIndexOf('.') < 0 ? "" : name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        String key = MONTH.format(LocalDate.now()) + "/" + UUID.randomUUID().toString().replace("-", "") + extension;
        try {
            Path base = directory(true);
            Path target = base.resolve(key);
            Files.createDirectories(target.getParent());
            if (!target.getParent().toRealPath().equals(target.getParent())) throw unavailable();
            Staged staged = new Staged(target, key);
            OutputStream stream = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            try (stream; var in = file.getInputStream()) {
                if (in.transferTo(stream) != file.getSize()) throw new IOException("incomplete upload");
            } catch (IOException | RuntimeException ex) {
                staged.close();
                throw ex;
            }
            return staged;
        } catch (IOException ex) {
            throw unavailable();
        }
    }

    public Path resolve(CourseResource file) throws IOException {
        if (!managed(file)) throw new IOException("Unmanaged file");
        String key = editions.diskKey(file.getId(), file.getClassId());
        if (key == null || !key.matches("[0-9]{4}/[0-9]{2}/[a-f0-9]{32}([.][a-z0-9]{1,16})?"))
            throw new IOException("Missing edition original");
        Path path = directory(false).resolve(key);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || !path.toRealPath().equals(path)
                || !Objects.equals(Files.size(path), file.getFileSize()))
            throw new IOException("Invalid edition original");
        return path;
    }

    private static BusinessException unavailable() {
        return new BusinessException(503, "教学原件目录不可用，请核对存储配置");
    }
}
