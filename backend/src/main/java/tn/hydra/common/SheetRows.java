package tn.hydra.common;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import tn.hydra.exception.BadRequestException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The first sheet of an Excel file (.xlsx, .xls), or a CSV, as rows of text. Used by the bank statement (V1.2) and by the lists of T82. A number is written
 * without useless zeros (« 71000000 », « 12.5 »), a date yyyy-MM-dd.
 */
public final class SheetRows {

    private SheetRows() {}

    public static List<List<String>> read(byte[] data, String fileName, int max) {
        if (data == null || data.length == 0) {
            throw new BadRequestException("FILE_EMPTY", "Le fichier est vide.");
        }
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        boolean zip = data.length > 3 && data[0] == 'P' && data[1] == 'K';
        boolean ole = data.length > 3 && (data[0] & 0xFF) == 0xD0 && (data[1] & 0xFF) == 0xCF;
        if (zip || ole || name.endsWith(".xlsx") || name.endsWith(".xls")) return excel(data, max);
        return csv(text(data), max);
    }

    private static List<List<String>> excel(byte[] data, int max) {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(data))) {
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter(Locale.FRANCE);
            List<List<String>> out = new ArrayList<>();
            for (int r = 0; r <= sheet.getLastRowNum() && out.size() < max; r++) {
                Row row = sheet.getRow(r);
                List<String> cells = new ArrayList<>();
                if (row != null) {
                    for (int c = 0; c < Math.max(0, row.getLastCellNum()); c++) cells.add(cell(row.getCell(c), fmt));
                }
                out.add(cells);
            }
            return out;
        } catch (IOException | RuntimeException e) {
            throw new BadRequestException("FILE_UNREADABLE",
                    "Ce fichier Excel ne peut pas être lu. Enregistrez-le en .xlsx ou en CSV et réessayez.");
        }
    }

    private static String cell(Cell c, DataFormatter fmt) {
        if (c == null) return "";
        CellType t = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
        if (t == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(c)) return c.getLocalDateTimeCellValue().toLocalDate().toString();
            return BigDecimal.valueOf(c.getNumericCellValue()).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        }
        if (t == CellType.STRING) return c.getStringCellValue().trim();
        return fmt.formatCellValue(c).trim();
    }

    private static String text(byte[] data) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data)).toString().replace("\uFEFF", "");
        } catch (CharacterCodingException e) {
            return new String(data, Charset.forName("windows-1252"));
        }
    }

    public static List<List<String>> csv(String text, int max) {
        String[] lines = text.split("\r\n|\n|\r", -1);
        char sep = separator(lines);
        List<List<String>> out = new ArrayList<>();
        for (String line : lines) {
            if (out.size() >= max) break;
            out.add(split(line, sep));
        }
        while (!out.isEmpty() && out.get(out.size() - 1).stream().allMatch(String::isBlank)) out.remove(out.size() - 1);
        return out;
    }

    private static char separator(String[] lines) {
        int semi = 0, comma = 0, tab = 0;
        for (int i = 0; i < Math.min(lines.length, 30); i++) {
            for (char ch : lines[i].toCharArray()) {
                if (ch == ';') semi++;
                else if (ch == ',') comma++;
                else if (ch == '\t') tab++;
            }
        }
        if (tab > semi && tab > comma) return '\t';
        return semi >= comma ? ';' : ',';
    }

    private static List<String> split(String line, char sep) {
        List<String> cells = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                else if (ch == '"') quoted = false;
                else cur.append(ch);
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == sep) {
                cells.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        cells.add(cur.toString().trim());
        return cells;
    }
}
