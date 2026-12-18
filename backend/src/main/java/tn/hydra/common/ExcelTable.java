package tn.hydra.common;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** « Exporter Excel » of a simple list: one header row, then one row per line (text, amount or date). */
public final class ExcelTable {

    private ExcelTable() {}

    public static byte[] write(String sheetName, String[] head, List<Object[]> rows) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(sheetName);
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("dd/mm/yyyy"));
            CellStyle money = wb.createCellStyle();
            money.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("#,##0.000"));
            Row h = sheet.createRow(0);
            for (int i = 0; i < head.length; i++) {
                h.createCell(i).setCellValue(head[i]);
                sheet.setColumnWidth(i, 20 * 256);
            }
            int n = 1;
            for (Object[] values : rows) {
                Row r = sheet.createRow(n++);
                for (int i = 0; i < values.length; i++) {
                    Cell c = r.createCell(i);
                    switch (values[i]) {
                        case null -> c.setCellValue("");
                        case BigDecimal b -> { c.setCellValue(b.doubleValue()); c.setCellStyle(money); }
                        case LocalDate d -> { c.setCellValue(d); c.setCellStyle(date); }
                        default -> c.setCellValue(values[i].toString());
                    }
                }
            }
            sheet.createFreezePane(0, 1);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
