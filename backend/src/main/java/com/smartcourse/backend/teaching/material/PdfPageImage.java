package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.common.BusinessException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.Semaphore;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;

/** A single physical page for narrow preview panels. Never persist a second public copy. */
public final class PdfPageImage {
    private static final Semaphore SLOTS = new Semaphore(2);
    private PdfPageImage() {}

    public static byte[] render(EditionReader.Original file, int page) {
        if (!"application/pdf".equals(file.previewType())) throw new BusinessException(415, "需要 PDF 原件");
        if (page < 1) throw missing();
        if (!SLOTS.tryAcquire()) throw new BusinessException(503, "单页预览繁忙，请打开原件");
        try {
            if (Files.size(file.path()) > 20L * 1024 * 1024) throw new BusinessException(413, "请直接打开大文件");
            try (var pdf = Loader.loadPDF(file.path().toFile())) {
                if (page > pdf.getNumberOfPages()) throw missing();
                var rect = pdf.getPage(page - 1).getCropBox();
                float width = rect.getWidth(), height = rect.getHeight();
                if (!(width > 0 && height > 0 && width <= 14400 && height <= 14400)) throw missing();
                float scale = Math.min(3f, 1600f / Math.max(width, height));
                var renderer = new PDFRenderer(pdf);
                renderer.setSubsamplingAllowed(true);
                var image = renderer.renderImage(page - 1, scale);
                try (var bytes = new ByteArrayOutputStream();
                        var memory = new MemoryCacheImageOutputStream(bytes)) {
                    if (!ImageIO.write(image, "png", memory)) throw new IOException();
                    memory.flush();
                    return bytes.toByteArray();
                } finally {
                    image.flush();
                }
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new BusinessException(422, "该页无法绘制，请查看 PDF 原件");
        } finally {
            SLOTS.release();
        }
    }

    private static BusinessException missing() {
        return new BusinessException(404, "原件中没有这一页");
    }
}
