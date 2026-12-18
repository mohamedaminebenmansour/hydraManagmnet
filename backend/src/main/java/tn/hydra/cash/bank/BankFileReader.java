package tn.hydra.cash.bank;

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
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * V1.2 (D140): reads a bank statement export (Excel .xlsx / .xls or CSV) into rows of text, guesses the columns from
 * the header words, and turns rows into bank lines with a profile chosen once per bank account. Pure Java: no
 * database, tested alone. French numbers (« 1 234,567 », « 1.234,567 »), dates dd/MM/yyyy, dd-MM-yyyy, dd.MM.yyyy,
 * dd/MM/yy and yyyy-MM-dd. Lines whose date cannot be read (title, totals, blank) are skipped.
 */
public final class BankFileReader {

    public static final int MAX_ROWS = 20_000;

    /** Columns of a bank's file (0-based). Either {@code amount} (signed) or {@code debit} + {@code credit}. */
    public record Profile(int headerRow, Integer date, Integer valueDate, Integer label,
                          Integer debit, Integer credit, Integer amount, Integer balance) {
        public boolean usable() {
            return date != null && label != null && (amount != null || (debit != null && credit != null));
        }
    }

    /** One line of the bank: + money in, − money out. {@code lineNo} is the 1-based row of the file. */
    public record Line(int lineNo, LocalDate opDate, LocalDate valueDate, String label,
                       BigDecimal amount, BigDecimal balance) {}

    private BankFileReader() {}

    // ── Rows ────────────────────────────────────────────────────────────────────────────────────────────────────

    public static List<List<String>> rows(byte[] data, String fileName) {
        if (data == null || data.length == 0) {
            throw new BadRequestException("BANK_FILE_EMPTY", "Le fichier est vide.");
        }
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        boolean zip = data.length > 3 && data[0] == 'P' && data[1] == 'K';
        boolean ole = data.length > 3 && (data[0] & 0xFF) == 0xD0 && (data[1] & 0xFF) == 0xCF;
        if (zip || ole || name.endsWith(".xlsx") || name.endsWith(".xls")) return excel(data);
        return csv(text(data));
    }

    private static List<List<String>> excel(byte[] data) {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(data))) {
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter(Locale.FRANCE);
            List<List<String>> out = new ArrayList<>();
            for (int r = 0; r <= sheet.getLastRowNum() && out.size() < MAX_ROWS; r++) {
                Row row = sheet.getRow(r);
                List<String> cells = new ArrayList<>();
                if (row != null) {
                    for (int c = 0; c < Math.max(0, row.getLastCellNum()); c++) cells.add(cell(row.getCell(c), fmt));
                }
                out.add(cells);
            }
            return out;
        } catch (IOException | RuntimeException e) {
            throw new BadRequestException("BANK_FILE_UNREADABLE",
                    "Ce fichier Excel ne peut pas être lu. Enregistrez-le en .xlsx ou en CSV et réessayez.");
        }
    }

    private static String cell(Cell c, DataFormatter fmt) {
        if (c == null) return "";
        CellType t = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
        if (t == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(c)) return c.getLocalDateTimeCellValue().toLocalDate().toString();
            return BigDecimal.valueOf(c.getNumericCellValue()).setScale(3, RoundingMode.HALF_UP).toPlainString();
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

    static List<List<String>> csv(String text) {
        String[] lines = text.split("\r\n|\n|\r", -1);
        char sep = separator(lines);
        List<List<String>> out = new ArrayList<>();
        for (String line : lines) {
            if (out.size() >= MAX_ROWS) break;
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

    // ── Column guess ────────────────────────────────────────────────────────────────────────────────────────────

    /** The header row (first 30 rows) and the columns its words name; null when no header is found. */
    public static Profile guess(List<List<String>> rows) {
        for (int r = 0; r < Math.min(rows.size(), 30); r++) {
            List<String> row = rows.get(r);
            Integer date = null, value = null, label = null, debit = null, credit = null, amount = null, balance = null;
            for (int c = 0; c < row.size(); c++) {
                String w = word(row.get(c));
                if (w.isEmpty()) continue;
                if (w.contains("valeur")) { if (value == null) value = c; }
                else if (w.contains("date")) { if (date == null) date = c; }
                else if (w.contains("debit")) { if (debit == null) debit = c; }
                else if (w.contains("credit")) { if (credit == null) credit = c; }
                else if (w.contains("solde")) { if (balance == null) balance = c; }
                else if (w.contains("montant")) { if (amount == null) amount = c; }
                else if (w.contains("libelle") || w.contains("designation") || w.contains("operation")
                        || w.contains("description") || w.contains("motif")) { if (label == null) label = c; }
            }
            if (date == null && value != null) { date = value; value = null; }
            Profile p = new Profile(r, date, value, label, debit, credit,
                    debit != null && credit != null ? null : amount, balance);
            if (p.usable()) return p;
        }
        return null;
    }

    private static String word(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).trim();
    }

    // ── Lines ───────────────────────────────────────────────────────────────────────────────────────────────────

    /** The bank lines in date order (a file sorted newest first is turned around). */
    public static List<Line> lines(List<List<String>> rows, Profile p) {
        if (p == null || !p.usable()) {
            throw new BadRequestException("BANK_COLUMNS_REQUIRED",
                    "Indiquez les colonnes Date, Libellé et Montant (ou Débit et Crédit).");
        }
        List<Line> out = new ArrayList<>();
        for (int r = p.headerRow() + 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            LocalDate d = date(at(row, p.date()));
            if (d == null) continue;
            BigDecimal amount;
            if (p.amount() != null) {
                amount = amount(at(row, p.amount()));
            } else {
                BigDecimal debit = amount(at(row, p.debit()));
                BigDecimal credit = amount(at(row, p.credit()));
                amount = (credit == null ? BigDecimal.ZERO : credit.abs()).subtract(debit == null ? BigDecimal.ZERO : debit.abs());
            }
            if (amount == null || amount.signum() == 0) continue;
            out.add(new Line(r + 1, d, p.valueDate() == null ? null : date(at(row, p.valueDate())),
                    at(row, p.label()).replaceAll("\\s+", " ").trim(), amount.setScale(3, RoundingMode.HALF_UP),
                    p.balance() == null ? null : scale(amount(at(row, p.balance())))));
        }
        if (out.size() > 1 && out.get(0).opDate().isAfter(out.get(out.size() - 1).opDate())) Collections.reverse(out);
        return out;
    }

    private static BigDecimal scale(BigDecimal b) {
        return b == null ? null : b.setScale(3, RoundingMode.HALF_UP);
    }

    private static String at(List<String> row, Integer c) {
        return c == null || c < 0 || c >= row.size() || row.get(c) == null ? "" : row.get(c);
    }

    private static final DateTimeFormatter[] DATES = {
            DateTimeFormatter.ofPattern("d/M/uuuu"), DateTimeFormatter.ofPattern("d-M-uuuu"),
            DateTimeFormatter.ofPattern("d.M.uuuu"), DateTimeFormatter.ofPattern("uuuu-M-d"),
            DateTimeFormatter.ofPattern("d/M/uu")};

    static LocalDate date(String s) {
        if (s == null) return null;
        String t = s.trim();
        if (t.length() > 10 && t.charAt(10) == ' ') t = t.substring(0, 10);      // « 05/01/2026 00:00 »
        if (t.isEmpty()) return null;
        for (DateTimeFormatter f : DATES) {
            try {
                return LocalDate.parse(t, f);
            } catch (DateTimeParseException ignored) {
                // next format
            }
        }
        return null;
    }

    /** « 1 234,567 », « 1.234,567 », « 1,234.567 », « -12,5 », « (12,5) », « 12,5- », « 12,5 TND » → number. */
    static BigDecimal amount(String s) {
        if (s == null) return null;
        String t = s.replace('\u00A0', ' ').replace('\u202F', ' ').replaceAll("(?i)tnd|dt", "").replace(" ", "").trim();
        if (t.isEmpty() || t.equals("-")) return null;
        boolean neg = false;
        if (t.startsWith("(") && t.endsWith(")")) { neg = true; t = t.substring(1, t.length() - 1); }
        if (t.endsWith("-")) { neg = true; t = t.substring(0, t.length() - 1); }
        if (t.startsWith("-")) { neg = !neg; t = t.substring(1); }
        else if (t.startsWith("+")) t = t.substring(1);
        int dot = t.lastIndexOf('.'), comma = t.lastIndexOf(',');
        if (dot >= 0 && comma >= 0) {
            if (comma > dot) t = t.replace(".", "").replace(',', '.');
            else t = t.replace(",", "");
        } else if (comma >= 0) {
            t = t.indexOf(',') == comma ? t.replace(',', '.') : t.replace(",", "");
        } else if (dot >= 0 && t.indexOf('.') != dot) {
            t = t.replace(".", "");                                                 // 1.234.567 = thousands
        }
        if (!t.matches("\\d+(\\.\\d+)?")) return null;
        BigDecimal b = new BigDecimal(t);
        return neg ? b.negate() : b;
    }
}
