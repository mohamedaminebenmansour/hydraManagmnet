package tn.hydra.cash.voucher;

import org.openpdf.text.Chunk;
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

import tn.hydra.common.AmountInWords;
import tn.hydra.common.PdfFonts;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** V1.9 (D150): the « bon pour paiement » on one page. It only draws what it receives; it reads nothing. */
final class VoucherPdf {

    /** status: DONE, PENDING, REJECTED, or null when the step has not started. */
    record Visa(String step, String status, String person, Instant at) {}

    record Invoice(String reference, BigDecimal paid, BigDecimal left) {}

    record Company(String name, String taxId, String address, byte[] logo) {}

    record Data(PaymentModes.Settings look, Company company, String number, String state, LocalDate date, BigDecimal amount,
                String project, String designation, String beneficiary, String mode, List<PaymentModes.Detail> details,
                String potName, String ribEnd, String lots, String note, List<Invoice> invoices, List<Visa> visas,
                boolean toSign, List<Reckoning.Said> reckoning) {
        Data(PaymentModes.Settings look, Company company, String number, String state, LocalDate date, BigDecimal amount, String project, String designation, String beneficiary, String mode, List<PaymentModes.Detail> details,
             String potName, String ribEnd, String lots, String note, List<Invoice> invoices, List<Visa> visas, boolean toSign) {
            this(look, company, number, state, date, amount, project, designation, beneficiary, mode, details, potName, ribEnd, lots, note, invoices, visas, toSign, List.of());
        }
    }

    private static final BaseFont REGULAR = PdfFonts.REGULAR;
    private static final BaseFont BOLD = PdfFonts.BOLD;
    private static final Color GREY = new Color(0x64, 0x74, 0x8B);
    private static final Color LINE = new Color(0xCB, 0xD5, 0xE1);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private VoucherPdf() {}

    static byte[] write(Data d) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        boolean a4 = "A4".equals(d.look().paper());
        float f = a4 ? 1.2f : 1f;
        Document doc = new Document(a4 ? PageSize.A4 : PageSize.A5, 28 * f, 28 * f, 24 * f, 20 * f);
        PdfWriter.getInstance(doc, out);
        doc.addTitle(d.look().title() + " " + d.number());
        doc.open();
        doc.add(head(d, f));
        doc.add(money(d, f));
        doc.add(facts(d, f));
        if (!d.reckoning().isEmpty()) doc.add(reckoning(d, f));
        if (!d.visas().isEmpty()) doc.add(visas(d, f));
        if (d.toSign()) doc.add(signature(f));
        if (d.look().footer() != null) {
            Paragraph p = new Paragraph(d.look().footer(), small(f));
            p.setSpacingBefore(6 * f);
            doc.add(p);
        }
        doc.close();
        return out.toByteArray();
    }

    private static PdfPTable head(Data d, float f) {
        PdfPTable t = table(f, 0, 55, 45);
        PdfPCell left = bare();
        Company c = d.company();
        if (c != null && !hidden(d, "COMPANY")) {
            Image logo = image(c.logo());
            if (logo != null) {
                logo.scaleToFit(110 * f, 36 * f);
                left.addElement(new Chunk(logo, 0, 0, true));
            }
            left.addElement(name(text(c.name()), bold(9 * f)));
            if (c.taxId() != null) left.addElement(new Paragraph("MF : " + c.taxId(), small(f)));
            if (c.address() != null) left.addElement(name(c.address(), small(f)));
        }
        t.addCell(left);
        PdfPCell right = bare();
        right.addElement(right(d.look().title(), bold(11 * f)));
        right.addElement(right("N° " + d.number(), bold(11 * f)));
        right.addElement(right("Date : " + DAY.format(d.date()), regular(9 * f)));
        Font mark = bold(9 * f);
        mark.setColor(stateColor(d.state()));
        right.addElement(right(stateLabel(d.state()), mark));
        t.addCell(right);
        return t;
    }

    private static PdfPTable money(Data d, float f) {
        PdfPTable t = table(f, 8, 100);
        PdfPCell c = boxed(7 * f);
        c.setBackgroundColor(new Color(0xF8, 0xFA, 0xFC));
        c.addElement(new Paragraph("Montant : " + tnd(d.amount()) + " TND", bold(13 * f)));
        if (!hidden(d, "WORDS")) {
            c.addElement(new Paragraph("Arrêté à la somme de : " + AmountInWords.of(d.amount()) + ".", regular(8.5f * f)));
        }
        t.addCell(c);
        return t;
    }

    private static PdfPTable facts(Data d, float f) {
        PdfPTable t = table(f, 8, 32, 68);
        fact(t, "Bénéficiaire", d.beneficiary(), f, true);
        fact(t, "Projet", d.project(), f, false);
        fact(t, "Désignation", d.designation(), f, false);
        if (!hidden(d, "LOT")) fact(t, "Lot / imputation", d.lots(), f, false);
        if (!hidden(d, "INVOICE")) {
            for (Invoice i : d.invoices()) {
                fact(t, "Facture", text(i.reference()) + " — payé ici " + tnd(i.paid()) + ", reste " + tnd(i.left()) + " TND", f, false);
            }
        }
        fact(t, "Mode de paiement", d.mode(), f, false);
        for (PaymentModes.Detail x : d.details()) fact(t, x.label(), x.value(), f, false);
        fact(t, "Payé depuis", d.potName(), f, false);
        if (!hidden(d, "RIB") && d.ribEnd() != null) fact(t, "RIB du bénéficiaire", "se termine par " + d.ribEnd(), f, false);
        if (!hidden(d, "NOTE")) fact(t, "Remarque", d.note(), f, false);
        return t;
    }

    private static void fact(PdfPTable t, String label, String value, float f, boolean strong) {
        if (value == null || value.isBlank()) return;
        t.addCell(cell(label, small(f), f));
        t.addCell(cell(value, strong ? bold(9 * f) : regular(9 * f), f));
    }

    /** FF15: from his work to this amount, line by line. */
    private static PdfPTable reckoning(Data d, float f) {
        PdfPTable t = table(f, 7, 72, 28);
        t.setKeepTogether(true);
        PdfPCell title = cell("Comment ce montant est calculé (TND)", bold(8.5f * f), f);
        title.setColspan(2);
        t.addCell(title);
        for (Reckoning.Said r : d.reckoning()) {
            Font font = r.sign() == 0 ? bold(8 * f) : regular(8 * f);
            t.addCell(tight(r.label(), font, Element.ALIGN_LEFT, f));
            t.addCell(tight((r.sign() < 0 ? "− " : "") + tnd(r.amount()), font, Element.ALIGN_RIGHT, f));
        }
        return t;
    }

    private static PdfPCell tight(String s, Font font, int align, float f) {
        PdfPCell c = new PdfPCell(new Phrase(s, font));
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(1.3f * f);
        c.setHorizontalAlignment(align);
        return c;
    }

    private static PdfPTable visas(Data d, float f) {
        PdfPTable t = new PdfPTable(Math.min(4, d.visas().size()));
        t.setWidthPercentage(100);
        t.setSpacingBefore(9 * f);
        t.setKeepTogether(true);
        for (Visa v : d.visas()) {
            PdfPCell c = boxed(5 * f);
            c.setMinimumHeight(46 * f);
            c.addElement(new Paragraph(text(v.step()), small(f)));
            c.addElement(new Paragraph(switch (String.valueOf(v.status())) {
                case "DONE" -> "Validé";
                case "REJECTED" -> "Refusé";
                case "SKIPPED" -> "Passé";
                default -> "En attente";
            }, bold(8 * f)));
            if (v.person() != null && v.at() != null) {
                c.addElement(name(v.person(), regular(8 * f)));
                c.addElement(new Paragraph(DAY.format(v.at().atZone(TUNIS)), small(f)));
            }
            t.addCell(c);
        }
        for (int i = d.visas().size(); i > 4 && i % 4 != 0; i++) t.addCell(bare());     // last row complete
        return t;
    }

    private static PdfPTable signature(float f) {
        PdfPTable t = table(f, 8, 100);
        PdfPCell c = boxed(6 * f);
        c.setMinimumHeight(58 * f);
        c.addElement(new Paragraph("Reçu par le bénéficiaire", bold(8 * f)));
        c.addElement(new Paragraph("Nom, date et signature :", small(f)));
        t.addCell(c);
        t.setKeepTogether(true);
        return t;
    }

    // ---- small helpers ----

    static String stateLabel(String state) {
        return switch (state) {
            case "PAID" -> "PAYÉ";
            case "REFUSED" -> "REFUSÉ";
            case "CANCELLED" -> "ANNULÉ";
            case "SAMPLE" -> "EXEMPLE";
            default -> "À VALIDER";
        };
    }

    private static Color stateColor(String state) {
        return switch (state) {
            case "PAID" -> new Color(0x15, 0x80, 0x3D);
            case "REFUSED", "CANCELLED" -> new Color(0xB9, 0x1C, 0x1C);
            default -> new Color(0xB4, 0x53, 0x09);
        };
    }

    static String tnd(BigDecimal a) {
        if (a == null) return "à compléter";      // an invoice whose amount nobody typed yet (T188)
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.FRANCE);
        s.setGroupingSeparator(' ');
        s.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.000", s).format(a.setScale(3, RoundingMode.HALF_UP));
    }

    private static boolean hidden(Data d, String block) {
        return d.look().hidden() != null && d.look().hidden().contains(block);
    }

    private static boolean arabic(String s) {
        return s.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.ARABIC);
    }

    /** A name inside a composed cell: Arabic needs its own right-to-left cell. */
    private static Element name(String s, Font font) {
        if (!arabic(s)) return new Paragraph(s, font);
        PdfPTable t = new PdfPTable(1);
        t.setWidthPercentage(100);
        PdfPCell c = new PdfPCell(new Phrase(s, font));
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(0);
        c.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
        t.addCell(c);
        return t;
    }

    private static PdfPTable table(float f, float before, float... widths) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setSpacingBefore(before * f);
        return t;
    }

    private static PdfPCell cell(String s, Font font, float f) {
        PdfPCell c = new PdfPCell(new Phrase(s, font));
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(LINE);
        c.setPaddingTop(3 * f);
        c.setPaddingBottom(4 * f);
        if (arabic(s)) c.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
        return c;
    }

    private static PdfPCell boxed(float padding) {
        PdfPCell c = new PdfPCell();
        c.setBorderColor(LINE);
        c.setPadding(padding);
        return c;
    }

    private static PdfPCell bare() {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(0);
        return c;
    }

    private static Paragraph right(String s, Font font) {
        Paragraph p = new Paragraph(s, font);
        p.setAlignment(Element.ALIGN_RIGHT);
        return p;
    }

    private static String text(String s) {
        return s == null ? "" : s;
    }

    private static Font regular(float size) {
        return new Font(REGULAR, size);
    }

    private static Font bold(float size) {
        return new Font(BOLD, size);
    }

    private static Font small(float f) {
        Font x = regular(7.5f * f);
        x.setColor(GREY);
        return x;
    }

    /** A logo the library cannot read (SVG…) must not stop a bon. */
    private static Image image(byte[] logo) {
        if (logo == null || logo.length == 0) return null;
        try {
            return Image.getInstance(logo);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
