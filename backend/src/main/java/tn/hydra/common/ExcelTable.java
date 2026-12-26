package tn.hydra.common;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** « Exporter Excel » of a simple list: one header row, then one row per line (text, amount or date). */
public final class ExcelTable {

    /** One sheet of a workbook. */
    public record Table(String[] head, List<Object[]> rows) {}

    private ExcelTable() {}

    public static byte[] write(String sheetName, String[] head, List<Object[]> rows) {
        return write(Map.of(sheetName, new Table(head, rows)));
    }

    /** The file as a download. */
    public static ResponseEntity<byte[]> file(String name, byte[] body) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(body);
    }

    /** Sheets in the order of the map. */
    public static byte[] write(Map<String, Table> sheets) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("dd/mm/yyyy"));
            CellStyle money = wb.createCellStyle();
            money.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("#,##0.000"));
            sheets.forEach((name, t) -> fill(wb.createSheet(name), t.head(), t.rows(), date, money));
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void fill(Sheet sheet, String[] head, List<Object[]> rows, CellStyle date, CellStyle money) {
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
    }
}
