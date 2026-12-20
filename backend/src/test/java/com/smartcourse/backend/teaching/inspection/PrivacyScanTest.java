package com.smartcourse.backend.teaching.inspection;

import java.io.ByteArrayOutputStream;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class PrivacyScanTest {
    @Test void masksHiddenSheetsAndValues() throws Exception {
        try (var book = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            book.createSheet();
            var sheet = book.createSheet("CANARY");
            book.setSheetVisibility(1, SheetVisibility.VERY_HIDDEN);
            sheet.createRow(0).createCell(0).setCellValue("学号");
            var row = sheet.createRow(1);
            row.createCell(0).setCellValue("CANARY");
            row.createCell(1).setCellValue("demo@example.test");
            book.write(bytes);
            var reports = PrivacyScan.workbook(bytes.toByteArray());
            assertThat(reports.get(1).hidden()).isTrue();
            assertThat(reports.get(1).flags()).contains("1 列 · 字段","2 列 · 样本");
            assertThat(reports.toString()).doesNotContain("CANARY","demo");
        }
    }

    @Test void blocksCommonIdentifiers() {
        for (String marker : new String[]{"Student_ID", "学号", "demo@example.test", "138 0000 0000", "身份证"})
            assertThat(PrivacyScan.sensitive(marker)).isTrue();
        assertThat(PrivacyScan.sensitive("介绍 pandas.merge")).isFalse();
    }
}
