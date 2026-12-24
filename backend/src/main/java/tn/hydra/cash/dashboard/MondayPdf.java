package tn.hydra.cash.dashboard;

import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import tn.hydra.cash.dashboard.CompanyDashboardQuery.Company;
import tn.hydra.cash.dashboard.CompanyDashboardQuery.Decision;
import tn.hydra.cash.dashboard.CompanyDashboardQuery.Site;
import tn.hydra.cash.forecast.ForecastQuery;
import tn.hydra.cash.forecast.ForecastWords;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * T30, rule TB9: the Monday summary, one A4 page, the same layout every week. It draws only what it receives (the figures of the
 * dashboard page), so the paper and the screen never disagree. Readable on a phone: one column, large figures.
 */
final class MondayPdf {

    static final int SITES = 10;
    static final int DECISIONS = 3;

    private static final BaseFont REGULAR = font("DejaVuSans.ttf");
    private static final BaseFont BOLD = font("DejaVuSans-Bold.ttf");
    private static final Color INK = new Color(0x0F, 0x17, 0x2A);
    private static final Color GREY = new Color(0x47, 0x55, 0x69);
    private static final Color LINE = new Color(0xCB, 0xD5, 0xE1);
    private static final Color SOFT = new Color(0xF1, 0xF5, 0xF9);
    private static final Color BAD = new Color(0xB9, 0x1C, 0x1C);
    private static final Map<String, String> KINDS = Map.of("CASH_MOVEMENT", "Paiement", "PURCHASE_ORDER", "Commande", "BANK_APPROVAL", "Ligne de banque", "MONEY_CHECK", "Argent à valider",
            "PARTY_RIB", "RIB", "CASH_GAP", "Écart de caisse");

    private MondayPdf() {}

    static byte[] write(String companyName, Company c, LocalDateTime madeAt) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 30, 28);
        PdfWriter.getInstance(doc, out);
        doc.addTitle("Récap de la semaine");
        doc.open();
        doc.add(head(companyName, c, madeAt));
        doc.add(sentence(c.sentence()));
        doc.add(figures(c));
        doc.add(title("Les 13 semaines (fin de semaine, TND)"));
        doc.add(weeks(c));
        doc.add(title("Chantiers en cours"));
        doc.add(sites(c.sites()));
        doc.add(title("Ce qui demande votre décision"));
        doc.add(decisions(c.decisions()));
        Paragraph foot = new Paragraph("Coût HT et argent TTC ne se soustraient pas : « encaissé − payé » n'est pas un bénéfice. La marge HT (travaux décomptés − coûts) est sur la page de chaque chantier."
                + (c.part() ? " Vous voyez une partie de l'argent seulement : ces chiffres sont ceux de votre partie." : ""), font(REGULAR, 7.5f, GREY));
        foot.setSpacingBefore(10);
        doc.add(foot);
        doc.close();
        return out.toByteArray();
    }

    private static PdfPTable head(String companyName, Company c, LocalDateTime madeAt) {
        PdfPTable t = table(new float[] {60, 40});
        PdfPCell left = bare();
        left.addElement(new Paragraph("Récap de la semaine", font(BOLD, 18, INK)));
        left.addElement(new Paragraph(companyName == null ? "" : companyName, font(REGULAR, 10, GREY)));
        t.addCell(left);
        PdfPCell right = bare();
        right.addElement(right("Semaine du " + DashboardWords.day(c.today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))), font(BOLD, 10, INK)));
        right.addElement(right("Calculé le " + madeAt.format(DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm")), font(REGULAR, 8, GREY)));
        t.addCell(right);
        t.setSpacingAfter(8);
        return t;
    }

    private static PdfPTable sentence(List<String> words) {
        PdfPTable t = table(new float[] {100});
        PdfPCell box = new PdfPCell();
        box.setBackgroundColor(SOFT);
        box.setBorderColor(LINE);
        box.setPadding(8);
        for (String w : words) box.addElement(new Paragraph(w, font(REGULAR, 10, INK)));
        t.addCell(box);
        t.setSpacingAfter(8);
        return t;
    }

    private static PdfPTable figures(Company c) {
        PdfPTable t = table(new float[] {1, 1, 1});
        CompanyDashboardQuery.Money m = c.money();
        t.addCell(figure("Argent disponible", m.countFirst() ? "Comptez d'abord" : tnd(m.available()),
                m.oldestStatement() == null ? (m.oldestBank() == null ? "" : m.oldestBank() + " : aucun relevé")
                        : "Relevé le plus ancien : " + DashboardWords.day(m.oldestStatement())));
        CompanyDashboardQuery.Month month = c.month();
        String days = "du " + DashboardWords.day(month.beforeFrom()) + " au " + DashboardWords.day(month.beforeTo());
        t.addCell(figure("Encaissé ce mois", tnd(month.in()), "Mois d'avant, " + days + " : " + tnd(month.inBefore())));
        t.addCell(figure("Payé ce mois", tnd(month.out()), "Mois d'avant, " + days + " : " + tnd(month.outBefore())
                + (c.sources().percent() == null ? "" : "\nAvec un document : " + c.sources().percent() + " %")));
        t.addCell(figure("Banques", tnd(m.banks()), "Caisses : " + (m.countFirst() ? "comptez d'abord" : tnd(m.boxes())) + " · en route : " + tnd(m.road())));
        t.addCell(figure("À payer sous 7 jours", c.toPay() == null ? "—" : tnd(c.toPay().amount()), c.toPay() == null ? "" : invoices(c.toPay())));
        t.addCell(figure("À surveiller", watch(c.watch()), "Détail : État des comptes"));
        t.setSpacingAfter(4);
        return t;
    }

    /** T31: the 13 ends of week of « Prévision », without millimes to fit; the point bas in bold, red under the minimum. */
    private static PdfPTable weeks(Company c) {
        List<ForecastQuery.Week> weeks = c.weeks() == null ? List.of() : c.weeks();
        float[] widths = new float[Math.max(1, weeks.size())];
        Arrays.fill(widths, 1);
        PdfPTable t = table(widths);
        if (c.low() == null || weeks.isEmpty()) {
            t.addCell(span("Comptez d'abord votre caisse : sans elle, la prévision n'a pas de point de départ.", widths.length));
            return t;
        }
        for (ForecastQuery.Week w : weeks) t.addCell(header(DashboardWords.day(w.from()).substring(0, 5)));
        for (ForecastQuery.Week w : weeks) {
            boolean low = w.n() == c.low().week();
            String text = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.FRANCE))
                    .format(w.end().setScale(0, RoundingMode.HALF_UP)).replace('\u202f', '\u00a0').replace('-', '\u2212');
            t.addCell(cell(text, font(low ? BOLD : REGULAR, 7, low && "BELOW".equals(c.low().state()) ? BAD : INK), Element.ALIGN_RIGHT));
        }
        t.addCell(span(ForecastWords.low(c.low()), widths.length));
        return t;
    }

    private static PdfPTable sites(List<Site> sites) {
        PdfPTable t = table(new float[] {34, 18, 18, 18, 12});
        for (String h : List.of("Chantier", "Encaissé TTC", "Payé TTC", "Encaissé − payé", "État")) t.addCell(header(h));
        for (Site s : sites.subList(0, Math.min(SITES, sites.size()))) {
            t.addCell(cell(s.name(), font(REGULAR, 8.5f, INK), Element.ALIGN_LEFT));
            t.addCell(cell(tnd(s.in()), font(REGULAR, 8.5f, INK), Element.ALIGN_RIGHT));
            t.addCell(cell(tnd(s.out()), font(REGULAR, 8.5f, INK), Element.ALIGN_RIGHT));
            t.addCell(cell(DashboardWords.signed(s.balance()), font(BOLD, 8.5f, s.balance().signum() < 0 ? BAD : INK), Element.ALIGN_RIGHT));
            t.addCell(cell(s.alert() ? "À voir" : "En ordre", font(REGULAR, 8.5f, s.alert() ? BAD : GREY), Element.ALIGN_LEFT));
        }
        if (sites.isEmpty()) t.addCell(span("Aucun chantier en cours.", 5));
        else if (sites.size() > SITES) t.addCell(span("Et " + (sites.size() - SITES) + " autre(s) chantier(s) : voir le tableau de bord.", 5));
        return t;
    }

    private static PdfPTable decisions(List<Decision> decisions) {
        PdfPTable t = table(new float[] {20, 44, 18, 18});
        for (String h : List.of("Quoi", "Objet", "Montant", "Depuis le")) t.addCell(header(h));
        for (Decision d : decisions.subList(0, Math.min(DECISIONS, decisions.size()))) {
            t.addCell(cell(KINDS.getOrDefault(d.type(), "Demande"), font(REGULAR, 8.5f, INK), Element.ALIGN_LEFT));
            t.addCell(cell((d.label() == null ? "" : d.label()) + (d.project() == null ? "" : " · " + d.project()), font(REGULAR, 8.5f, INK), Element.ALIGN_LEFT));
            t.addCell(cell(d.amount() == null ? "—" : tnd(d.amount()), font(BOLD, 8.5f, INK), Element.ALIGN_RIGHT));
            t.addCell(cell(d.since() == null ? "" : DashboardWords.day(d.since().atZone(CompanyDashboardQuery.TUNIS).toLocalDate()),
                    font(REGULAR, 8.5f, d.late() ? BAD : INK), Element.ALIGN_LEFT));
        }
        if (decisions.isEmpty()) t.addCell(span("Rien n'attend votre décision.", 4));
        return t;
    }

    static String invoices(CompanyDashboardQuery.ToPay p) {
        if (p.invoices() == 0) return "Aucune facture";
        String s = p.invoices() == 1 ? "1 facture" : p.invoices() + " factures";
        return p.late() == 0 ? s : s + ", dont " + p.late() + " en retard";
    }

    static String watch(CompanyDashboardQuery.Watch w) {
        if (w.red() == 0 && w.orange() == 0) return "Rien";
        String red = w.red() == 0 ? "" : w.red() == 1 ? "1 rouge" : w.red() + " rouges";
        String orange = w.orange() == 0 ? "" : w.orange() == 1 ? "1 orange" : w.orange() + " oranges";
        return red.isEmpty() ? orange : orange.isEmpty() ? red : red + ", " + orange;
    }

    // ── drawing ──────────────────────────────────────────────────────────────────────────────────────────────────

    private static PdfPCell figure(String label, String value, String note) {
        PdfPCell c = new PdfPCell();
        c.setBorderColor(LINE);
        c.setPadding(7);
        c.addElement(new Paragraph(label, font(REGULAR, 8, GREY)));
        c.addElement(new Paragraph(value, font(BOLD, 12, INK)));
        if (!note.isEmpty()) c.addElement(new Paragraph(note, font(REGULAR, 7.5f, GREY)));
        return c;
    }

    private static Paragraph title(String s) {
        Paragraph p = new Paragraph(s, font(BOLD, 11, INK));
        p.setSpacingBefore(10);
        p.setSpacingAfter(4);
        return p;
    }

    private static PdfPCell header(String s) {
        PdfPCell c = cell(s, font(BOLD, 8, GREY), Element.ALIGN_LEFT);
        c.setBackgroundColor(SOFT);
        return c;
    }

    private static PdfPCell span(String s, int columns) {
        PdfPCell c = cell(s, font(REGULAR, 8.5f, GREY), Element.ALIGN_LEFT);
        c.setColspan(columns);
        return c;
    }

    private static PdfPCell cell(String s, Font f, int align) {
        PdfPCell c = new PdfPCell(new Phrase(s == null ? "" : s, f));
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(LINE);
        c.setHorizontalAlignment(align);
        c.setPaddingTop(3);
        c.setPaddingBottom(4);
        return c;
    }

    private static PdfPCell bare() {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(0);
        return c;
    }

    private static Paragraph right(String s, Font f) {
        Paragraph p = new Paragraph(s, f);
        p.setAlignment(Element.ALIGN_RIGHT);
        return p;
    }

    private static PdfPTable table(float[] widths) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        return t;
    }

    private static String tnd(BigDecimal a) {
        return a == null ? "—" : DashboardWords.money(a);
    }

    private static Font font(BaseFont base, float size, Color color) {
        Font f = new Font(base, size);
        f.setColor(color);
        return f;
    }

    /** DejaVu Sans (free), embedded, as for the bon de paiement. */
    private static BaseFont font(String file) {
        try (InputStream in = MondayPdf.class.getResourceAsStream("/fonts/" + file)) {
            return BaseFont.createFont(file, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
