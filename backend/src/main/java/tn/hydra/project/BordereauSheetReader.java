package tn.hydra.project;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import tn.hydra.common.ExcelFile;
import tn.hydra.project.BordereauImportService.ParsedRow;
import tn.hydra.project.BordereauImportService.ParsedSheet;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads the sheets of a price list: where the header is, then one row per article or two.
 * T323: a title above the table is not a header, and an article can be written on two rows: number and designation, then the price in
 * words, the unit, the quantity and the price. No database here.
 */
final class BordereauSheetReader {

    /** A header is looked for in the first rows only. */
    private static final int HEADER_ROWS = 50;
    /** The price said in words, as the client asks: « Le mètre linéaire : douze dinars ». */
    private static final Pattern PRICE_IN_WORDS = Pattern.compile("(?iu).*\\b(dinars?|millimes?|en (toutes )?lettres)\\b.*"
            + "|(le |la |l['’]|au )(m[èe]tre( lin[ée]aire| carr[ée]| cube)?|ml|m2|m3|unit[ée]|kilo(gramme)?|kg|ensemble|forfait|lot|jour|heure)\\s*([:.…].*)?|[\\s.…:_-]+");

    private BordereauSheetReader() {}

    static List<ParsedSheet> read(byte[] bytes) throws IOException {
        List<ParsedSheet> sheets = new ArrayList<>();
        try (Workbook wb = ExcelFile.open(bytes)) {
            FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sheet = wb.getSheetAt(s);
                Header header = header(sheet, evaluator);
                if (header == null) continue; // skip sheets without a header row
                List<ParsedRow> rows = rows(sheet.getSheetName(), raws(sheet, header, evaluator));
                if (!rows.isEmpty()) sheets.add(new ParsedSheet(sheet.getSheetName(), rows));
            }
        }
        return sheets;
    }

    // ══════════════ The header ══════════════

    /** The column of each thing, -1 when it is not there. */
    private record Header(int row, int no, int designation, int unit, int quantity, int price) {

        private long columns() { return Arrays.stream(new int[] {no, designation, unit, quantity, price}).filter(c -> c >= 0).distinct().count(); }

        /** At least two columns, and one says which article: « Résultat attendu » and its like are not price lists. */
        boolean possible() { return columns() >= 2 && (designation >= 0 || no >= 0); }

        /** The designation and the quantity make a price list; a title that speaks of « N° » and « prix » does not. */
        long score() { return columns() + (designation >= 0 ? 2 : 0) + (quantity >= 0 ? 2 : 0); }
    }

    /** The best of the first rows; the first one when two are as good. */
    private static Header header(Sheet sheet, FormulaEvaluator evaluator) {
        Header best = null;
        for (int r = 0; r < Math.min(sheet.getLastRowNum() + 1, HEADER_ROWS); r++) {
            Row row = sheet.getRow(r);
            Header h = row == null ? null : headerOf(row, evaluator);
            if (h != null && h.possible() && (best == null || h.score() > best.score())) best = h;
        }
        return best;
    }

    private static Header headerOf(Row row, FormulaEvaluator evaluator) {
        int no = -1, designation = -1, unit = -1, quantity = -1, price = -1;
        for (int c = 0; c < row.getLastCellNum(); c++) {
            String val = text(row.getCell(c), evaluator);
            if (val == null) continue;
            String t = val.toLowerCase().trim();
            if (no < 0 && (t.contains("n°") || t.contains("numéro") || t.contains("article") || List.of("n", "no", "art.").contains(t))) no = c;
            if (designation < 0 && (t.contains("désignation") || t.contains("designation") || t.contains("libellé") || t.contains("description"))) designation = c;
            if (unit < 0 && (t.contains("unité") || t.contains("unite") || List.of("unit", "u", "u.m.", "u.").contains(t))) unit = c;
            if (quantity < 0 && (t.contains("quantité") || t.contains("quantite") || t.contains("qty") || t.contains("qte") || t.contains("qté") || t.equals("q"))) quantity = c;
            if (price < 0 && isPrice(t)) price = c;
        }
        // « N° Prix » and « Désignation et prix en lettres » speak of a price too: the price is in another column.
        if (price >= 0 && (price == no || price == designation)) price = priceBeside(row, evaluator, no, designation, unit, quantity);
        return new Header(row.getRowNum(), no, designation, unit, quantity, price);
    }

    private static int priceBeside(Row row, FormulaEvaluator evaluator, int... taken) {
        for (int c = 0; c < row.getLastCellNum(); c++) {
            int column = c;
            String val = Arrays.stream(taken).anyMatch(x -> x == column) ? null : text(row.getCell(c), evaluator);
            if (val != null && isPrice(val.toLowerCase().trim())) return c;
        }
        return -1;
    }

    private static boolean isPrice(String t) { return t.contains("prix") || t.contains("unitaire") || t.contains("p.u") || t.equals("pu"); }

    // ══════════════ The rows ══════════════

    /** The cells of one row, as written. */
    private record Raw(String no, String designation, String unit, String quantity, String price) {
        boolean empty() { return blank(no) && blank(designation) && blank(unit) && blank(quantity); }
        /** « 101 | Tube DN 200 » and nothing else: the first row of an article, or the title of a section. */
        boolean named() { return !blank(no) && !blank(designation) && blank(unit) && blank(quantity) && blank(price); }
        /** « … | ML | 120 | 35,500 » without a number: the second row of an article, or an article without a number. */
        boolean figures() { return blank(no) && !blank(unit) && (!blank(quantity) || !blank(price)); }
        boolean inWords() { return blank(designation) || PRICE_IN_WORDS.matcher(designation.trim()).matches(); }
        Raw with(Raw second, String name) { return new Raw(no, name, second.unit, second.quantity, second.price); }
    }

    private static List<Raw> raws(Sheet sheet, Header h, FormulaEvaluator evaluator) {
        List<Raw> found = new ArrayList<>();
        for (int r = h.row() + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            Raw raw = new Raw(cell(row, h.no(), evaluator), cell(row, h.designation(), evaluator), cell(row, h.unit(), evaluator),
                    cell(row, h.quantity(), evaluator), cell(row, h.price(), evaluator));
            if (!raw.empty()) found.add(raw);
        }
        return joined(found);
    }

    /** An article on two rows becomes one row. The price in words is not a name: it stays in the file kept with the version. */
    private static List<Raw> joined(List<Raw> raws) {
        boolean twoRows = everyArticleHasTwoRows(raws);
        List<Raw> out = new ArrayList<>();
        for (int i = 0; i < raws.size(); i++) {
            Raw first = raws.get(i), second = i + 1 < raws.size() ? raws.get(i + 1) : null;
            boolean pair = second != null && first.named() && second.figures() && !BordereauImportService.isTotalRow(first.designation());
            if (pair && (second.inWords() || twoRows)) {
                out.add(first.with(second, second.inWords() ? first.designation() : first.designation().trim() + " " + second.designation().trim()));
                i++;
            } else out.add(first);
        }
        return out;
    }

    /** No article has its number and its figures on the same row, and each row of figures follows a numbered one: the whole sheet is written so. */
    private static boolean everyArticleHasTwoRows(List<Raw> raws) {
        int pairs = 0;
        for (int i = 0; i < raws.size(); i++) {
            Raw r = raws.get(i);
            if (!blank(r.no()) && !blank(r.unit()) && !blank(r.quantity())) return false;
            if (!r.figures()) continue;
            if (i == 0 || !raws.get(i - 1).named()) return false;
            pairs++;
        }
        return pairs >= 3;
    }

    private static List<ParsedRow> rows(String sheetName, List<Raw> raws) {
        List<ParsedRow> rows = new ArrayList<>();
        List<String> section = new ArrayList<>(List.of(sheetName)); // sheet name = first element of section_path
        for (Raw raw : raws) {
            // §6 rule 8: skip TOTAL/SOUS-TOTAL/TVA/MONTANT/ARRÊTÉ rows.
            if (BordereauImportService.isTotalRow(raw.designation())) continue;

            // §6 rules 2 and 7: a title has words, no unit, no quantity, no price. Merged cells put it in the first column.
            String title = !blank(raw.designation()) ? raw.designation().trim() : !blank(raw.no()) ? raw.no().trim() : null;
            if (title != null && blank(raw.unit()) && blank(raw.quantity()) && blank(raw.price())) {
                // Roman numerals are level 1 under the sheet, numbered sections level 2: they replace what is at their level.
                int level = isRomanNumeralSection(title) ? 1 : isNumberedSection(title) ? 2 : section.size();
                while (section.size() > level) section.removeLast();
                section.add(title);
                rows.add(new ParsedRow(new ArrayList<>(section), null, title, null, null, null, null, false));
                continue;
            }

            BigDecimal quantity = number(raw.quantity());
            rows.add(new ParsedRow(new ArrayList<>(section), trimmed(raw.no()), trimmed(raw.designation()), trimmed(raw.unit()),
                    raw.quantity(), quantity, number(raw.price()), !blank(raw.quantity()) && quantity == null));
        }
        return rows;
    }

    private static BigDecimal number(String s) {
        if (blank(s)) return null;
        try { return BordereauImportService.parseDecimal(s); }
        catch (NumberFormatException e) { return null; }
    }

    // ══════════════ The cells ══════════════

    private static String cell(Row row, int column, FormulaEvaluator evaluator) { return column >= 0 ? text(row.getCell(column), evaluator) : null; }

    private static String text(Cell cell, FormulaEvaluator evaluator) {
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                double d = cell.getNumericCellValue();
                if (d == Math.floor(d) && !Double.isInfinite(d)) yield String.valueOf((long) d);
                yield BigDecimal.valueOf(d).toPlainString();
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                // Use cached value if available, otherwise evaluate.
                try {
                    CellValue cv = evaluator.evaluate(cell);
                    if (cv == null) yield null;
                    yield switch (cv.getCellType()) {
                        case STRING -> cv.getStringValue().trim();
                        case NUMERIC -> {
                            double d = cv.getNumberValue();
                            if (d == Math.floor(d) && !Double.isInfinite(d)) yield String.valueOf((long) d);
                            yield BigDecimal.valueOf(d).toPlainString();
                        }
                        case BOOLEAN -> String.valueOf(cv.getBooleanValue());
                        default -> null;
                    };
                } catch (Exception e) {
                    try { yield cell.getStringCellValue().trim(); }
                    catch (Exception e2) {
                        try { yield BigDecimal.valueOf(cell.getNumericCellValue()).toPlainString(); }
                        catch (Exception e3) { yield null; }
                    }
                }
            }
            default -> null;
        };
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static String trimmed(String s) { return blank(s) ? null : s.trim(); }

    /** True when the title starts with a roman numeral (I, II, III, IV, V...). */
    private static boolean isRomanNumeralSection(String title) {
        String upper = title.toUpperCase().trim();
        return upper.matches("^(I{1,3}|IV|V|VI{0,3}|IX|X)[\\s\\-—].*");
    }

    /** True when the title starts with a number followed by a dot (41., 42., 1., 2.). */
    private static boolean isNumberedSection(String title) {
        return title.trim().matches("^\\d+\\..*");
    }
}
