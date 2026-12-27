package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import java.io.ByteArrayOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import static org.assertj.core.api.Assertions.*;

class MaterialTextTest {
    private MaterialText read(String name, byte[] bytes) {
        return MaterialText.read(new MockMultipartFile("file", name, null, bytes));
    }

    @Test
    void widerContextKeepsPhysicalPositionsAndWholeUnicodeCharacters() {
        var pages = new MaterialText(java.util.List.of("甲".repeat(30000), "", "乙".repeat(30000), "末".repeat(5200)), "页");
        var batches = pages.batches(64000);
        assertThat(batches).hasSize(2).allMatch(b -> b.context().length() <= 64000);
        assertThat(batches.get(0).verify(3, "乙乙")).isEqualTo("第3页");
        assertThat(batches.get(1).verify(1, "末末")).isEqualTo("第4页");
        var body = "a".repeat(63979) + "📗".repeat(135);
        var parts = new MaterialText(java.util.List.of(body), "段").batches(64000);
        assertThat(parts).hasSize(2);
        assertThat(parts.get(0).fragments().get(0)).hasSize(63979);
        assertThat(parts.get(1).verify(1, "📗")).isEqualTo("第1段");
        assertThatThrownBy(() -> pages.batches(64001)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void readsOfficeTextAndKeepsSlideNumbers() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var slides = new XMLSlideShow()) {
            slides.createSlide();
            slides.createSlide().createTextBox().setText("列表推导式");
            slides.write(bytes);
        }
        var ppt = read("x.pptx", bytes.toByteArray());
        var preview=OfficePreview.convert("x.pptx",bytes.toByteArray());
        assertThat(preview.get("slides")).isEqualTo(java.util.List.of(
            java.util.Map.of("number",1,"title","第 1 页","lines",java.util.List.of()),
            java.util.Map.of("number",2,"title","列表推导式","lines",java.util.List.of("列表推导式"))));
        assertThat(ppt.context()).contains("[第2页] 列表推导式");
        assertThatThrownBy(() -> ppt.verify(1, "推导式")).isInstanceOf(BusinessException.class);
        bytes.reset();
        try (var doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("循环");
            doc.write(bytes);
        }
        assertThat(OfficePreview.convert("x.docx",bytes.toByteArray()).get("paragraphs"))
            .isEqualTo(java.util.List.of("循环"));
        assertThat(read("x.docx", bytes.toByteArray()).context()).contains("[第1段] 循环");
    }

    @Test
    void readsPdfWithBlankPageAndRejectsEmptyOrWrongFormats() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var document = new PDDocument()) {
            document.addPage(new PDPage());
            document.save(bytes);
            assertThatThrownBy(() -> read("scan.pdf", bytes.toByteArray())).hasMessageContaining("扫描件");
            bytes.reset();
            var page = new PDPage();
            document.addPage(page);
            try (var out = new PDPageContentStream(document, page)) {
                out.beginText();
                out.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 14);
                out.newLineAtOffset(60, 500);
                out.showText("Python");
                out.endText();
            }
            document.save(bytes);
        }
        assertThat(read("x.pdf", bytes.toByteArray()).context()).contains("[第2页] Python");
        assertThatThrownBy(() -> read("x.doc", bytes.toByteArray())).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> read("x.txt", new byte[]{-1})).isInstanceOf(BusinessException.class);
        var batches = read("x.txt", "x".repeat(24001).getBytes()).batches();
        assertThat(batches).hasSize(2).allMatch(b -> b.context().length() <= MaterialText.MAX_CHARS);
        assertThat(batches.get(1).verify(1, "xxx")).isEqualTo("第1段");
        assertThatThrownBy(() -> read("x.txt", "x".repeat(240001).getBytes())).hasMessageContaining("拆分");
    }
}
