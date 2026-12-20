package com.smartcourse.backend.teaching.inspection;

import java.io.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

public final class PrivacyScan {
    private PrivacyScan() {}

    private static final Pattern FIELD = Pattern.compile(
            "学号|姓名|手机号?|电话|身份证|邮箱|邮件地址|住址|家庭地址|出生日期|成绩|密码|"
            + "\\b(student[ _-]?(id|no|name|number)|full[ _-]?name|name|phone|mobile|e[ _-]?mail|"
            + "address|id[ _-]?card|score|password|api[ _-]?key|secret|pii|canary)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern VALUE = Pattern.compile(
            "@[\\w.-]{1,200}\\.[a-zA-Z]{2}|(?:\\d[ -]?){8}|sk-[\\w-]{12}");

    public static boolean sensitive(String text) {
        if (text == null) return false;
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).replaceAll("\\p{Cf}", "");
        return FIELD.matcher(normalized).find() || VALUE.matcher(normalized).find();
    }

    public record SheetReport(boolean hidden, int rows, Set<String> flags, List<String> preview) {}

    public static List<SheetReport> workbook(byte[] bytes) throws IOException {
        // Bound the expanded archive before POI allocates its workbook.
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            int count = 0, remaining = 4_000_000;
            byte[] buffer = new byte[8192];
            while (zip.getNextEntry() != null) {
                if (++count > 200) throw new IOException();
                int n;
                while ((n = zip.read(buffer)) != -1)
                    if ((remaining -= n) < 0) throw new IOException();
            }
        }
        var reports = new ArrayList<SheetReport>();
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            if (book.getNumberOfSheets() < 1 || book.getNumberOfSheets() > 16) throw new IOException();
            int cells = 0;
            for (int i = 0; i < book.getNumberOfSheets(); i++) {
                var sheet = book.getSheetAt(i);
                var preview = new ArrayList<String>();
                var flags = new LinkedHashSet<String>();
                for (var row : sheet) {
                    if (row.getLastCellNum() > 128) throw new IOException();
                    var masks = new String[Math.max(0, Math.min(8, row.getLastCellNum()))];
                    Arrays.fill(masks, "—");
                    for (var cell : row) {
                        if (++cells > 50000) throw new IOException();
                        int col = cell.getColumnIndex();
                        String label = (col + 1) + " 列 · ";
                        if (cell.getCellType() == CellType.FORMULA) flags.add(label + "公式");
                        else {
                            String value = cell.getCellType() == CellType.NUMERIC
                                    ? java.math.BigDecimal.valueOf(cell.getNumericCellValue()).toPlainString()
                                    : cell.toString();
                            if (sensitive(value))
                                flags.add(label + (FIELD.matcher(value).find() ? "字段" : "样本"));
                        }
                        if (col < masks.length && cell.getCellType() != CellType.BLANK) masks[col] = "•••";
                    }
                    if (preview.size() < 5) preview.add((row.getRowNum()+1) + " 行　" + String.join("　", masks));
                }
                reports.add(new SheetReport(book.isSheetHidden(i) || book.isSheetVeryHidden(i),
                        sheet.getPhysicalNumberOfRows(), flags, preview));
            }
        }
        return reports;
    }
}
