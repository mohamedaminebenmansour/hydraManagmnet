package tn.hydra.subcontract;

import tn.hydra.stock.holder.HandsQuery;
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
import tn.hydra.subcontract.AccountQuery.ChargeRow;
import tn.hydra.subcontract.AccountQuery.Line;
import tn.hydra.subcontract.AccountQuery.Payment;
import tn.hydra.subcontract.ContractDetail.AttachmentRow;
import tn.hydra.subcontract.ContractDetail.Detail;
import tn.hydra.subcontract.ContractDetail.Money;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * T24 (spec §9, CS-4): « Relevé du sous-traitant », the account he receives before his payment, with every deduction and its source.
 * It draws only what the page shows ({@link ContractDetail}), so the paper and the screen never disagree.
 */
final class StatementPdf {

    private static final BaseFont REGULAR = font("DejaVuSans.ttf");
    private static final BaseFont BOLD = font("DejaVuSans-Bold.ttf");
    private static final Color INK = new Color(0x0F, 0x17, 0x2A);
    private static final Color GREY = new Color(0x47, 0x55, 0x69);
    private static final Color LINE = new Color(0xCB, 0xD5, 0xE1);
    private static final Color SOFT = new Color(0xF1, 0xF5, 0xF9);
    private static final Color BAD = new Color(0xB9, 0x1C, 0x1C);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private StatementPdf() {}

    static byte[] write(String companyName, Detail d, StatementAnswers.Page answer, HandsQuery.Summary hands, LocalDateTime madeAt) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 30, 28);
        PdfWriter.getInstance(doc, out);
        doc.addTitle("Relevé du sous-traitant " + d.contract().reference());
        doc.open();
        doc.add(head(companyName, d, madeAt));
        doc.add(sentence(d.sentence()));
        doc.add(title("Compte"));
        doc.add(account(d));
        doc.add(title("Travaux (cumul des attachements validés)"));
        doc.add(works(d.lines()));
        if (!d.amendments().isEmpty()) {
            doc.add(title("Avenants"));
            doc.add(amendments(d.amendments(), d.contract().priceBasis()));
        }
        doc.add(title("Attachements"));
        doc.add(attachments(d.attachments(), d.opening()));
        doc.add(title("Fourni par nous et payé à sa place"));
        doc.add(charges(d.charges(), d.opening()));
        doc.add(title("Paiements"));
        doc.add(payments(d.payments()));
        if (!hands.open().isEmpty()) {
            doc.add(title("Notre matériel entre ses mains, à expliquer"));
            doc.add(hands(hands));
        }
        if (!answer.disputes().isEmpty()) {
            doc.add(title("Lignes contestées"));
            doc.add(disputes(answer.disputes()));
        }
        doc.add(signature());
        Paragraph foot = new Paragraph("Chaque ligne vient d'un document de " + (companyName == null ? "l'entreprise" : companyName)
                + " : attachement validé, sortie de stock, paiement. Une déduction se conteste avant le paiement, avec son motif. "
                + "Un paiement compte avec la retenue à la source gardée dessus, versée à l'État pour le sous-traitant.", font(REGULAR, 7.5f, GREY));
        foot.setSpacingBefore(10);
        doc.add(foot);
        doc.close();
        return out.toByteArray();
    }

    private static PdfPTable head(String companyName, Detail d, LocalDateTime madeAt) {
        PdfPTable t = table(new float[] {60, 40});
        PdfPCell left = bare();
        left.addElement(new Paragraph("Relevé du sous-traitant", font(BOLD, 17, INK)));
        left.addElement(new Paragraph(d.contract().partyName() + " · " + d.contract().projectName(), font(BOLD, 10, INK)));
        left.addElement(new Paragraph("Contrat " + d.contract().reference() + " — " + d.contract().title(), font(REGULAR, 9, GREY)));
        t.addCell(left);
        PdfPCell right = bare();
        right.addElement(right(companyName == null ? "" : companyName, font(BOLD, 10, INK)));
        right.addElement(right("Prix " + d.contract().priceBasis() + ", retenue de garantie " + rate(d.contract().retentionRate()) + " %", font(REGULAR, 8, GREY)));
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
        return t;
    }

    private static PdfPTable account(Detail d) {
        Account.Lines a = d.account();
        boolean ht = "HT".equals(d.contract().priceBasis());
        PdfPTable t = table(new float[] {70, 30});
        row(t, "Travaux validés" + (ht ? " HT" : ""), a.works(), false, false);
        if (ht) {
            row(t, "TVA " + vat(d), a.vat(), false, false);
            row(t, "Travaux TTC", a.worksTtc(), true, false);
        }
        row(t, d.contract().receivedOn() == null ? "− Retenue de garantie " + rate(d.contract().retentionRate()) + " %"
                : "− Retenue de garantie " + SubcontractWords.released(d.contract().receivedOn(), d.contract().releaseBasis(), d.contract().releaseRef()), a.retention().negate(), false, false);
        row(t, "− Fourni par nous", a.supplied().negate(), false, false);
        row(t, "− Payé à sa place", a.paidForHim().negate(), false, false);
        if (a.late().signum() != 0) row(t, "− Retard", a.late().negate(), false, false);
        row(t, "= Dû au sous-traitant", a.due(), true, false);
        row(t, "− Déjà payé" + (a.advanceGiven().signum() == 0 ? "" : " (dont " + Money.number(a.advanceGiven()) + " d'avance)"), a.paid().negate(), false, false);
        if (a.inCircuit().signum() != 0) row(t, "− Bons en circuit", a.inCircuit().negate(), false, false);
        if (a.advanceOpen().signum() != 0) {
            row(t, "+ Avance encore ouverte, " + SubcontractWords.way(d.contract().advanceWay(), d.contract().advanceShare(), d.contract().advanceFixed()), a.advanceOpen(), false, false);
        }
        row(t, "= Reste à payer", a.left(), true, a.left().signum() < 0);
        if (a.toDecideCount() > 0) {
            t.addCell(span("Non déduit, à décider : " + Money.text(a.toDecide()) + " (" + a.toDecideCount() + (a.toDecideCount() == 1 ? " ligne)." : " lignes)."), 2));
        }
        return t;
    }

    /** « 19 % », then each rate that came later (T85): « 19 %, 20 % dès le 01/01/2027 ». */
    private static String vat(Detail d) {
        StringBuilder out = new StringBuilder(rate(d.contract().vatRate()) + " %");
        d.rates().forEach(c -> out.append(", ").append(rate(c.rate())).append(" % dès le ").append(DAY.format(c.from())));
        return out.toString();
    }

    private static PdfPTable works(List<Line> lines) {
        PdfPTable t = table(new float[] {8, 40, 8, 14, 14, 16});
        for (String h : List.of("N°", "Désignation", "Unité", "Prix", "Cumul", "Montant")) t.addCell(header(h));
        for (Line l : lines) {
            t.addCell(text(l.code() == null ? String.valueOf(l.position()) : l.code()));
            t.addCell(text(l.designation() + (l.addedBy() == null ? "" : " (avenant n°" + l.addedBy() + ")")));
            t.addCell(text(l.unit()));
            t.addCell(number(Money.number(l.unitPrice())));
            t.addCell(number(AttachmentService.qty(l.done()) + " / " + AttachmentService.qty(l.quantity())
                    + (l.amended().signum() != 0 ? " (avenant " + (l.amended().signum() > 0 ? "+" : "−") + AttachmentService.qty(l.amended().abs()) + ")" : "")));
            t.addCell(number(Money.number(l.doneAmount())));
        }
        return t;
    }

    private static PdfPTable amendments(List<AmendmentService.AmendmentRow> rows, String basis) {
        PdfPTable t = table(new float[] {8, 14, 58, 20});
        for (String h : List.of("N°", "Signé le", "Objet et changements", "Montant " + basis)) t.addCell(header(h));
        for (AmendmentService.AmendmentRow r : rows) {
            t.addCell(text(String.valueOf(r.number())));
            t.addCell(text(DAY.format(r.signedOn())));
            t.addCell(text(r.object() + (r.changes().isEmpty() ? "" : "\n" + String.join("\n", r.changes()))));
            t.addCell(number(Money.number(r.amount())));
        }
        return t;
    }

    private static PdfPTable attachments(List<AttachmentRow> rows, OpeningQuery.Opening opening) {
        PdfPTable t = table(new float[] {12, 22, 22, 22, 22});
        for (String h : List.of("N°", "Fin de période", "État", "De la période", "Cumul")) t.addCell(header(h));
        for (AttachmentRow r : rows) {
            t.addCell(text("S" + r.number()));
            t.addCell(text(DAY.format(r.periodEnd())));
            t.addCell(text(opening != null && r.id().equals(opening.id()) ? "Situation de départ" : "VALIDATED".equals(r.status()) ? "Validé" : "Brouillon (ne compte pas)"));
            t.addCell(number(Money.number(r.periodAmount())));
            t.addCell(number(Money.number(r.cumulAmount())));
        }
        if (rows.isEmpty()) t.addCell(span("Aucun attachement.", 5));
        return t;
    }

    private static PdfPTable charges(List<ChargeRow> rows, OpeningQuery.Opening opening) {
        PdfPTable t = table(new float[] {7, 13, 17, 34, 13, 16});
        for (String h : List.of("N°", "Date", "Source", "Document", "Décision", "Montant")) t.addCell(header(h));
        for (ChargeRow c : rows) {
            t.addCell(text(StatementAnswers.code('D', rows.indexOf(c))));
            t.addCell(text(c.date() == null ? "" : DAY.format(c.date())));
            t.addCell(text(SubcontractWords.source(c.source())));
            String what = "LATE".equals(c.source()) ? c.label() : !"PAYMENT".equals(c.source())
                    ? c.label() + " : " + AttachmentService.qty(c.quantity()) + " " + c.unit() + (c.unitPrice() == null ? "" : " × " + Money.number(c.unitPrice()))
                    : c.label() + (c.who() == null ? "" : " · " + c.who());
            t.addCell(text(what + (c.cancelled() ? " (paiement annulé)" : "")));
            t.addCell(text(c.cancelled() ? "Ne compte pas" : SubcontractWords.decision(c.decision())));
            t.addCell(number(Money.number(c.amount())));
        }
        boolean before = opening != null && opening.supplied().add(opening.paidFor()).signum() > 0;
        if (before) {
            before(t, opening, "STOCK", opening.supplied());
            before(t, opening, "PAYMENT", opening.paidFor());
        }
        if (rows.isEmpty() && !before) t.addCell(span("Rien.", 6));
        return t;
    }

    /** T55: what was already deducted before HYDRA, one line per source. */
    private static void before(PdfPTable t, OpeningQuery.Opening o, String source, BigDecimal amount) {
        if (amount.signum() == 0) return;
        t.addCell(text(""));
        t.addCell(text(DAY.format(o.asOf())));
        t.addCell(text(SubcontractWords.source(source)));
        t.addCell(text("Avant HYDRA, situation de départ"));
        t.addCell(text(SubcontractWords.decision("DEDUCT")));
        t.addCell(number(Money.number(amount)));
    }

    private static PdfPTable payments(List<Payment> rows) {
        PdfPTable t = table(new float[] {7, 14, 18, 41, 20});
        for (String h : List.of("N°", "Date", "Pièce", "Libellé", "Montant")) t.addCell(header(h));
        for (Payment p : rows) {
            t.addCell(text(StatementAnswers.code('P', rows.indexOf(p))));
            t.addCell(text(DAY.format(p.date())));
            t.addCell(text(p.number() != null ? p.number() : "IN_PROGRESS".equals(p.state()) ? "En circuit" : "—"));
            t.addCell(text(p.label() + ("IN_PROGRESS".equals(p.state()) ? " (en attente de visa)" : "COVERED".equals(p.state()) ? " (déjà compris dans la situation de départ)" : "GIVEN_BACK".equals(p.state()) ? " (rendu par le sous-traitant)" : "")));
            t.addCell(number(Money.number(p.amount())));
        }
        if (rows.isEmpty()) t.addCell(span("Aucun paiement.", 5));
        return t;
    }

    private static PdfPTable hands(HandsQuery.Summary h) {
        PdfPTable t = table(new float[] {40, 12, 12, 12, 12, 12});
        for (String s : List.of("Matériel", "Reçu", "Rendu", "Posé", "Expliqué", "À expliquer")) t.addCell(header(s));
        for (HandsQuery.Row r : h.open()) {
            t.addCell(text(r.item() + " (" + r.unit() + ")"));
            for (BigDecimal q : List.of(r.received(), r.returned(), r.laid(), r.explained(), r.toExplain())) t.addCell(number(AttachmentService.qty(q)));
        }
        return t;
    }

    private static PdfPTable disputes(List<StatementAnswers.Dispute> rows) {
        PdfPTable t = table(new float[] {14, 30, 32, 24});
        for (String s : List.of("Date", "Ligne", "Ce qu'il dit", "Réponse")) t.addCell(header(s));
        for (StatementAnswers.Dispute r : rows) {
            t.addCell(text(DAY.format(r.at().atZoneSameInstant(SubcontractAccess.TUNIS))));
            t.addCell(text(r.text() + (r.amount() == null ? "" : " (" + Money.number(r.amount()) + ")")));
            t.addCell(text(r.reason()));
            t.addCell(text("OPEN".equals(r.status()) ? "À décider" : ("KEPT".equals(r.status()) ? "Ligne gardée. " : "Il a raison. ") + r.answer()));
        }
        return t;
    }

    /** RL2: what he fills in by hand. Its photo is the proof of his yes. */
    private static PdfPTable signature() {
        PdfPTable t = table(new float[] {50, 50});
        t.setSpacingBefore(14);
        t.setKeepTogether(true);
        PdfPCell yes = new PdfPCell();
        yes.setBorderColor(LINE);
        yes.setPadding(8);
        yes.addElement(new Paragraph("Je suis d'accord avec ce relevé.", font(BOLD, 9, INK)));
        yes.addElement(new Paragraph("Nom et date :\n\nSignature :\n\n\n", font(REGULAR, 8.5f, GREY)));
        t.addCell(yes);
        PdfPCell no = new PdfPCell();
        no.setBorderColor(LINE);
        no.setPadding(8);
        no.addElement(new Paragraph("Je conteste les lignes n° :", font(BOLD, 9, INK)));
        no.addElement(new Paragraph("(S : travaux, D : déductions, P : paiements)\n\nMotif :\n\n\n", font(REGULAR, 8.5f, GREY)));
        t.addCell(no);
        return t;
    }

    private static void row(PdfPTable t, String label, BigDecimal amount, boolean strong, boolean bad) {
        Font f = font(strong ? BOLD : REGULAR, 9.5f, bad ? BAD : INK);
        t.addCell(cell(label, f, Element.ALIGN_LEFT));
        t.addCell(cell(Money.text(amount).replace('-', '\u2212'), f, Element.ALIGN_RIGHT));
    }

    private static String rate(BigDecimal r) {
        return r.stripTrailingZeros().toPlainString().replace('.', ',');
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

    private static PdfPCell text(String s) {
        return cell(s, font(REGULAR, 8.5f, INK), Element.ALIGN_LEFT);
    }

    private static PdfPCell number(String s) {
        return cell(s, font(REGULAR, 8.5f, INK), Element.ALIGN_RIGHT);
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

    private static Font font(BaseFont base, float size, Color color) {
        Font f = new Font(base, size);
        f.setColor(color);
        return f;
    }

    /** DejaVu Sans (free), embedded, as for the bon de paiement. */
    private static BaseFont font(String file) {
        try (InputStream in = StatementPdf.class.getResourceAsStream("/fonts/" + file)) {
            return BaseFont.createFont(file, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String fileName(String reference, LocalDate day) {
        return "releve-" + reference.replaceAll("[^A-Za-z0-9-]+", "-") + "-" + day + ".pdf";
    }
}
