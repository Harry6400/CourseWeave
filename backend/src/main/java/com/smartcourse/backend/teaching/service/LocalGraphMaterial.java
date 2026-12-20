package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.extraction.PythonExtractor;
import com.smartcourse.backend.teaching.extraction.SourceBlocks;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.Locale;

/** Nothing in this path can invoke the configured model. */
final class LocalGraphMaterial {
    private LocalGraphMaterial() {}

    static PythonExtractor.Extraction read(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BusinessException(400, "请选择非空材料");
        if (file.getSize() > 20L * 1024 * 1024) throw new BusinessException(413, "请上传不超过 20 MB 的材料");
        String name = String.valueOf(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".ipynb")) return PythonExtractor.extract(SourceBlocks.notebook(file.getBytes()));
            if (name.endsWith(".py")) return PythonExtractor.extract(SourceBlocks.script(file.getBytes()));
            var document = MaterialText.read(file);
            return PythonExtractor.extract(SourceBlocks.document(document.fragments(), document.unit()));
        } catch (IOException ex) {
            throw new BusinessException(400, "无法读取材料，请检查笔记本结构或 UTF-8 编码");
        }
    }
}
