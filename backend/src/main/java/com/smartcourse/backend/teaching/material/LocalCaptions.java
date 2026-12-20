package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.common.BusinessException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** Optional local Whisper CLI. Never route a teacher's recording to a remote service. */
@Service
public class LocalCaptions {
    @Value("${teaching.whisper.executable:}") String executable;
    @Value("${teaching.whisper.model:}") String model;
    public boolean available() {
        return !executable.isBlank() && !model.isBlank() && Files.isRegularFile(Path.of(executable)) && Files.isRegularFile(Path.of(model));
    }
    public String transcribe(MultipartFile video) {
        if (!available()) throw new BusinessException(503, "未配置本地语音识别，请附上 SRT 或 VTT 字幕");
        Process process = null;
        Path dir = null;
        try {
            dir = Files.createTempDirectory("cw-speech-");
            Path input = dir.resolve("lesson.mp4");
            try (var stream = video.getInputStream()) { Files.copy(stream, input); }
            process = new ProcessBuilder(executable, input.toString(), "--model", model, "--output_dir", dir.toString(),
                    "--language", "zh", "--output_format", "srt", "--fp16", "False")
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (!process.waitFor(150, TimeUnit.SECONDS)) throw new BusinessException(504, "转写超时，请分段或导入字幕");
            if (process.exitValue() != 0) throw new BusinessException(422, "转写失败，请检查本地模型及 ffmpeg");
            return Files.readString(dir.resolve("lesson.srt"));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(503, "转写已中断");
        } catch (IOException ex) {
            throw new BusinessException(422, "无法读取本地转写结果");
        } finally {
            if (process != null && process.isAlive()) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
            if (dir != null) try {
                Files.deleteIfExists(dir.resolve("lesson.mp4"));
                Files.deleteIfExists(dir.resolve("lesson.srt"));
                Files.deleteIfExists(dir);
            } catch (IOException ignored) { /* temporary files may still be in use */ }
        }
    }
}
