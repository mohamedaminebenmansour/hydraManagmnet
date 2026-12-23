package tn.hydra.project.article;

import tn.hydra.project.BordereauLineWriter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * T91 (docs/modules/project/articles-a-la-main.md AM3): lines copied from Excel, read as text. One line = one article; the columns are N°, désignation, unité,
 * quantité, prix unitaire. Without a N° the name comes first. Pure calculation: the person sees the result and corrects it before anything is saved.
 */
final class ArticlePaste {

    /** problem: null when the line can be used as it is. */
    record Row(String articleNo, String designation, String unit, BigDecimal quantity, BigDecimal unitPrice, String problem) {}

    static final int MAX = 200;

    private ArticlePaste() {}

    static List<Row> read(String text) {
        List<Row> out = new ArrayList<>();
        for (String line : text == null ? new String[0] : text.split("\\R")) {
            if (line.isBlank() || out.size() == MAX) continue;
            List<String> cells = Arrays.stream(line.split(line.contains("\t") ? "\t" : ";", -1)).map(c -> c.replace('\u00a0', ' ').trim()).toList();
            Row row = row(cells);
            if (row != null) out.add(row);
        }
        return out;
    }

    private static Row row(List<String> cells) {
        List<String> c = new ArrayList<>(cells);
        if (c.size() == 4) c.addFirst("");                              // no column « N° »
        while (c.size() < 5) c.add("");
        String no = blank(c.get(0)), name = c.get(1), unit = blank(c.get(2));
        if (name.isEmpty() && no != null) { name = no; no = null; }
        if (heading(name) || BordereauLineWriter.totalRow(name)) return null;
        BigDecimal quantity = c.get(3).isEmpty() ? null : BordereauLineWriter.number(c.get(3)), price = c.get(4).isEmpty() ? null : BordereauLineWriter.number(c.get(4));
        String problem = name.isEmpty() ? "Il manque le nom." : quantity == null ? c.get(3).isEmpty() ? "Il manque la quantité." : "La quantité « " + c.get(3) + " » n'est pas un nombre."
                : price == null ? c.get(4).isEmpty() ? "Il manque le prix." : "Le prix « " + c.get(4) + " » n'est pas un nombre." : null;
        return new Row(no, name, unit, quantity, price, problem);
    }

    private static boolean heading(String name) { return name.toLowerCase(java.util.Locale.ROOT).startsWith("désignation") || name.toLowerCase(java.util.Locale.ROOT).startsWith("designation"); }

    private static String blank(String s) { return s.isEmpty() ? null : s; }
}
