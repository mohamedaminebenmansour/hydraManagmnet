package tn.hydra.takeout;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.UnaryOperator;

/** T201 (PA4, PA10): one Excel workbook written line by line, so that a large list never stands in the memory. */
class TakeoutBook implements AutoCloseable {

    /** What Excel accepts in a sheet and in a cell. */
    static final int LINES = 1_048_575, SIGNS = 32_767;

    private final SXSSFWorkbook book = new SXSSFWorkbook(100);
    private final CellStyle head = book.createCellStyle(), day = book.createCellStyle(), moment = book.createCellStyle(), amount = book.createCellStyle();
    private final UnaryOperator<String> tooLong;
    private SXSSFSheet sheet;
    private String name;
    private List<String> titles;
    private int part, line;

    /** tooLong: keeps a text that no cell can hold, and answers what the cell says instead. */
    TakeoutBook(UnaryOperator<String> tooLong) {
        this.tooLong = tooLong;
        book.setCompressTempFiles(true);
        Font bold = book.createFont();
        bold.setBold(true);
        head.setFont(bold);
        day.setDataFormat(book.createDataFormat().getFormat("dd/mm/yyyy"));
        moment.setDataFormat(book.createDataFormat().getFormat("dd/mm/yyyy hh:mm"));
        amount.setDataFormat(book.createDataFormat().getFormat("#,##0.000"));
    }

    void sheet(String name, List<String> titles) {
        this.name = name;
        this.titles = titles;
        part = 1;
        open(name);
    }

    private void open(String title) {
        sheet = book.createSheet(title);
        sheet.setDefaultColumnWidth(20);
        sheet.createFreezePane(0, 1);
        Row row = sheet.createRow(0);
        for (int i = 0; i < titles.size(); i++) {
            Cell c = row.createCell(i);
            c.setCellValue(titles.get(i));
            c.setCellStyle(head);
        }
        line = 0;
    }

    void add(List<Object> values) {
        if (line == LINES) {
            String more = " " + ++part;
            open(name.substring(0, Math.min(name.length(), 31 - more.length())) + more);
        }
        Row row = sheet.createRow(++line);
        for (int i = 0; i < values.size(); i++) if (values.get(i) != null) write(row.createCell(i), values.get(i));
    }

    private void write(Cell cell, Object value) {
        switch (value) {
            case BigDecimal n when n.precision() > 15 -> cell.setCellValue(n.toPlainString());      // Excel would round it
            case BigDecimal n -> { cell.setCellValue(n.doubleValue()); if (n.scale() == 3) cell.setCellStyle(amount); }
            case Number n -> cell.setCellValue(n.doubleValue());
            case LocalDate d when d.getYear() >= 1900 -> { cell.setCellValue(d); cell.setCellStyle(day); }
            case LocalDateTime d when d.getYear() >= 1900 -> { cell.setCellValue(d); cell.setCellStyle(moment); }
            default -> cell.setCellValue(value.toString().length() > SIGNS ? tooLong.apply(value.toString()) : value.toString());
        }
    }

    /** The stream stays open: a ZIP has other entries. */
    void write(OutputStream out) throws IOException {
        book.write(new FilterOutputStream(out) {
            @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); }
            @Override public void close() throws IOException { flush(); }
        });
    }

    @Override
    public void close() throws IOException { book.close(); }
}
