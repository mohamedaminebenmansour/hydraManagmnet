package tn.hydra.report;

import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.core.io.Resource;
import tn.hydra.common.PdfFonts;
import tn.hydra.field.ReportPeriod;
import tn.hydra.field.SheetDays;
import tn.hydra.field.SiteMonth.Hours;
import tn.hydra.field.SiteMonth.Page;
import tn.hydra.field.SiteMonth.Photo;
import tn.hydra.field.SiteMonth.Piece;
import tn.hydra.report.ReportColumns.Shown;
import tn.hydra.report.SiteReport.Report;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Collectors;

/** T376: the report on A4, with its photos. No amount. What waits for its check is on the paper too, apart and said not counted. */
final class SiteReportPdf {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy"), LONG = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH), MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH);
    private static final Color INK = new Color(0x12, 0x22, 0x2D), GREY = new Color(0x51, 0x64, 0x72), LINE = new Color(0xCB, 0xD5, 0xE1), HEAD = new Color(0xEE, 0xF2, 0xF5);
    /** A photo is made small before it goes in the paper: forty photos of a phone would weigh 30 MB. */
    private static final int WIDE = 900;
    private static final long TOO_BIG = 80_000_000L;

    private SiteReportPdf() {}

    static String title(ReportPeriod p) { return ReportPeriod.DAY.equals(p.kind()) ? "Rapport du " + LONG.format(p.from()) : ReportPeriod.WEEK.equals(p.kind()) ? "Rapport de la semaine du " + DAY.format(p.from()) + " au " + DAY.format(p.to()) : "Rapport de " + MONTH.format(p.from()); }

    static byte[] write(Report report, ReportPeriod period, Function<String, Resource> photos) {
        Page p = report.page();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 32, 30);
        PdfWriter.getInstance(doc, out);
        doc.addTitle(title(period));
        doc.open();
        doc.add(line(title(period), PdfFonts.BOLD, 16, INK, 0));
        doc.add(line(p.project() + (p.client() == null || p.client().isBlank() ? "" : ". Client : " + p.client()), PdfFonts.BOLD, 11, INK, 0));
        doc.add(line(p.company() + ". Imprimé le " + LocalDateTime.now(ZoneId.of("Africa/Tunis")).format(DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm")), PdfFonts.REGULAR, 8.5f, GREY, 2));
        if (period.oneDay()) doc.add(line(p.closed().isEmpty() ? "Personne n'a encore dit que la journée est finie." : "Journée finie, dit par " + p.closed().getFirst().by() + " à " + p.closed().getFirst().at() + ".", PdfFonts.REGULAR, 8.5f, GREY, 2));
        works(doc, p, period, report.columns());
        if (!p.waits().isEmpty()) {
            head(doc, "À vérifier au bureau : pas compté dans ce rapport");
            doc.add(pieces(p.waits(), !period.oneDay()));
        }
        hours(doc, p, period);
        said(doc, report.said(), period);
        stops(doc, p);
        others(doc, p);
        photos(doc, p.photos(), photos);
        doc.close();
        return out.toByteArray();
    }

    private static void works(Document doc, Page p, ReportPeriod period, List<Shown> columns) {
        head(doc, "Travaux faits");
        if (p.works().isEmpty()) {
            doc.add(none("Aucune quantité acceptée."));
            return;
        }
        float[] widths = new float[columns.size()];
        for (int i = 0; i < widths.length; i++) widths[i] = columns.get(i).key() == ReportColumn.ARTICLE ? 34 : columns.get(i).key() == ReportColumn.UNIT ? 7 : 11;
        PdfPTable t = table(widths, columns.stream().map(Shown::label).toArray(String[]::new));
        p.works().forEach(w -> columns.forEach(c -> t.addCell(cell(said(c.key().of(w)), c.number() ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT))));
        doc.add(t);
        if (p.pieces().stream().anyMatch(x -> x.where() != null)) {
            head(doc, period.oneDay() ? "Où" : "Jour par jour");
            doc.add(pieces(p.pieces(), !period.oneDay()));
        }
    }

    private static PdfPTable pieces(List<Piece> all, boolean days) {
        PdfPTable t = days ? table(new float[] {14, 36, 34, 16}, "Jour", "Article", "Où", "Quantité") : table(new float[] {42, 40, 18}, "Article", "Où", "Quantité");
        for (Piece x : all) {
            if (days) t.addCell(cell(DAY.format(x.day()), Element.ALIGN_LEFT));
            t.addCell(cell((x.number() == null ? "" : x.number() + " · ") + x.article(), Element.ALIGN_LEFT));
            t.addCell(cell(x.where() == null ? "—" : x.where(), Element.ALIGN_LEFT));
            t.addCell(cell(x.quantity() == null ? "photo ou note" : said(x.quantity()) + " " + (x.unit() == null ? "" : x.unit()), Element.ALIGN_RIGHT));
        }
        return t;
    }

    private static void hours(Document doc, Page p, ReportPeriod period) {
        head(doc, "Personnes et engins");
        if (p.sheets() == 0) {
            doc.add(none(period.oneDay() ? "Pas de fiche ce jour." : "Aucune fiche du jour."));
            return;
        }
        doc.add(line((period.oneDay() ? "" : p.sheets() + (p.sheets() > 1 ? " jours" : " jour") + " avec une fiche. ") + "Travail : " + said(p.peopleHours()) + " h. Engins : " + said(p.machineHours()) + " h.", PdfFonts.REGULAR, 9.5f, INK, 4));
        if (p.hours().isEmpty()) return;
        PdfPTable t = table(new float[] {20, 60, 20}, "Type", "Métier ou engin", "Heures");
        for (Hours h : p.hours()) {
            t.addCell(cell("PEOPLE".equals(h.kind()) ? "Personnes" : "Engins", Element.ALIGN_LEFT));
            t.addCell(cell(h.name(), Element.ALIGN_LEFT));
            t.addCell(cell(said(h.hours()), Element.ALIGN_RIGHT));
        }
        doc.add(t);
    }

    /** The rain and the breakdowns are said by the sheets of the day: who reads the month sees why a day gave less. */
    private static void said(Document doc, SheetDays.Said said, ReportPeriod period) {
        if (said.conditions().isEmpty() && said.idle().isEmpty()) return;
        head(doc, "Pluie, pannes et conditions");
        PdfPTable t = period.oneDay() ? table(new float[] {60, 40}, "Qui ou quoi", "Ce qui est dit") : table(new float[] {34, 22, 32, 12}, "Qui ou quoi", "Ce qui est dit", "Quand", "Jours");
        said.conditions().forEach(c -> row(t, "Le chantier", c.label(), c.days(), period));
        said.idle().forEach(x -> row(t, x.name(), x.reason(), x.days(), period));
        doc.add(t);
    }

    private static void row(PdfPTable t, String who, String what, List<LocalDate> days, ReportPeriod period) {
        t.addCell(cell(who, Element.ALIGN_LEFT));
        t.addCell(cell(what, Element.ALIGN_LEFT));
        if (period.oneDay()) return;
        t.addCell(cell(days.stream().map(d -> DAY.format(d).substring(0, 5)).collect(Collectors.joining(", ")), Element.ALIGN_LEFT));
        t.addCell(cell(String.valueOf(days.size()), Element.ALIGN_RIGHT));
    }

    private static void stops(Document doc, Page p) {
        head(doc, "Arrêts");
        if (p.stops().isEmpty()) {
            doc.add(none("Aucun arrêt."));
            return;
        }
        PdfPTable t = table(new float[] {36, 26, 24, 14}, "Cause", "Où", "Quand", "Jours");
        p.stops().forEach(s -> {
            t.addCell(cell(s.cause(), Element.ALIGN_LEFT));
            t.addCell(cell(s.place() == null ? "—" : s.place(), Element.ALIGN_LEFT));
            t.addCell(cell(s.to() == null ? "depuis le " + DAY.format(s.from()) : "du " + DAY.format(s.from()) + "\nau " + DAY.format(s.to()), Element.ALIGN_LEFT));
            t.addCell(cell(String.valueOf(s.days()), Element.ALIGN_RIGHT));
        });
        doc.add(t);
    }

    private static void others(Document doc, Page p) {
        if (p.tests() != null && !p.tests().isEmpty()) {
            head(doc, "Essais");
            PdfPTable t = table(new float[] {16, 30, 36, 18}, "Jour", "Essai", "Article", "Résultat");
            p.tests().forEach(x -> {
                for (String s : List.of(DAY.format(x.day()), x.name(), x.article(), x.conform() ? "Conforme" : "Non conforme")) t.addCell(cell(s, Element.ALIGN_LEFT));
            });
            doc.add(t);
        }
        if (p.materials() != null && !p.materials().isEmpty()) {
            head(doc, "Matériel reçu");
            PdfPTable t = table(new float[] {70, 30}, "Article", "Quantité");
            p.materials().forEach(m -> {
                t.addCell(cell(m.item(), Element.ALIGN_LEFT));
                t.addCell(cell(said(m.quantity()) + " " + m.unit(), Element.ALIGN_RIGHT));
            });
            doc.add(t);
        }
    }

    private static void photos(Document doc, List<Photo> all, Function<String, Resource> read) {
        if (all.isEmpty()) return;
        PdfPTable t = table(new float[] {50, 50});
        PdfPCell title = new PdfPCell(new Phrase("Photos", new Font(PdfFonts.BOLD, 12, Font.NORMAL, INK)));
        title.setColspan(2);
        title.setBorder(Rectangle.NO_BORDER);
        t.addCell(title);
        t.setHeaderRows(1);                                   // never the title alone at the foot of a page
        for (Photo photo : all) {
            PdfPCell c = new PdfPCell();
            c.setBorder(Rectangle.NO_BORDER);
            c.setPadding(4);
            Image image = image(read, photo.url());
            if (image == null) c.addElement(none("Photo non imprimable ici : elle se voit dans HYDRA."));
            else {
                image.scaleToFit(245, 190);
                c.addElement(image);
            }
            c.addElement(words(DAY.format(photo.day()) + (photo.title().isBlank() ? "" : " · " + photo.title()), PdfFonts.BOLD, 8));
            c.addElement(words(photo.proof(), PdfFonts.REGULAR, 7));
            t.addCell(c);
        }
        t.completeRow();
        doc.add(t);
    }

    /** Null when Java cannot read it (HEIC…): one photo never stops a report. */
    private static Image image(Function<String, Resource> read, String url) {
        try (InputStream in = read.apply(url).getInputStream(); ImageInputStream data = ImageIO.createImageInputStream(in)) {
            Iterator<ImageReader> found = ImageIO.getImageReaders(data);
            if (!found.hasNext()) return null;
            ImageReader reader = found.next();
            try {
                reader.setInput(data, true, true);
                int wide = reader.getWidth(0), high = reader.getHeight(0);
                if ((long) wide * high > TOO_BIG) return null;
                ImageReadParam small = reader.getDefaultReadParam();
                int step = Math.max(1, Math.max(wide, high) / WIDE);
                small.setSourceSubsampling(step, step, 0, 0);
                BufferedImage seen = reader.read(0, small), plain = new BufferedImage(seen.getWidth(), seen.getHeight(), BufferedImage.TYPE_INT_RGB);
                plain.createGraphics().drawImage(seen, 0, 0, Color.WHITE, null);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(plain, "jpg", out);
                return Image.getInstance(out.toByteArray());
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void head(Document doc, String text) {
        Paragraph p = line(text, PdfFonts.BOLD, 12, INK, 0);
        p.setSpacingBefore(4);
        p.setKeepTogether(true);
        doc.add(p);
    }

    private static PdfPTable table(float[] widths, String... heads) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setSpacingBefore(6);
        t.setSpacingAfter(2);
        for (String h : heads) {
            PdfPCell c = cell(h, Element.ALIGN_LEFT);
            c.setBackgroundColor(HEAD);
            t.addCell(c);
        }
        if (heads.length > 0) t.setHeaderRows(1);
        return t;
    }

    /** Arabic names are written from right to left. */
    private static PdfPCell cell(String text, int side) {
        PdfPCell c = new PdfPCell(new Phrase(text, new Font(PdfFonts.REGULAR, 8.5f, Font.NORMAL, INK)));
        c.setHorizontalAlignment(side);
        c.setBorderColor(LINE);
        c.setPadding(4);
        if (PdfFonts.arabic(text)) c.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
        return c;
    }

    private static Paragraph none(String text) { return line(text, PdfFonts.REGULAR, 9, GREY, 4); }

    /** A paragraph cannot be written from right to left: words of a photo are a small table. */
    private static PdfPTable words(String text, BaseFont font, float size) {
        PdfPTable t = new PdfPTable(1);
        t.setWidthPercentage(100);
        PdfPCell c = cell(text, Element.ALIGN_LEFT);
        c.setPhrase(new Phrase(text, new Font(font, size, Font.NORMAL, INK)));
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(1);
        t.addCell(c);
        return t;
    }

    private static Paragraph line(String text, BaseFont font, float size, Color color, float after) {
        Paragraph p = new Paragraph(text, new Font(font, size, Font.NORMAL, color));
        p.setSpacingAfter(after);
        return p;
    }

    private static String said(Object value) {
        return switch (value) {
            case null -> "—";
            case BigDecimal b -> (b.signum() == 0 ? "0" : b.stripTrailingZeros().toPlainString()).replace('.', ',');
            case LocalDate d -> DAY.format(d);
            default -> value.toString();
        };
    }
}
