package tn.hydra.subcontract;

import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import tn.hydra.proof.ProofSheet;
import tn.hydra.subcontract.AttachmentPaper.Line;
import tn.hydra.subcontract.AttachmentPaper.Paper;
import tn.hydra.subcontract.ContractDetail.Money;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static tn.hydra.subcontract.StatementPdf.BOLD;
import static tn.hydra.subcontract.StatementPdf.DAY;
import static tn.hydra.subcontract.StatementPdf.GREY;
import static tn.hydra.subcontract.StatementPdf.INK;
import static tn.hydra.subcontract.StatementPdf.LINE;
import static tn.hydra.subcontract.StatementPdf.REGULAR;
import static tn.hydra.subcontract.StatementPdf.bare;
import static tn.hydra.subcontract.StatementPdf.font;
import static tn.hydra.subcontract.StatementPdf.header;
import static tn.hydra.subcontract.StatementPdf.number;
import static tn.hydra.subcontract.StatementPdf.right;
import static tn.hydra.subcontract.StatementPdf.span;
import static tn.hydra.subcontract.StatementPdf.table;
import static tn.hydra.subcontract.StatementPdf.text;
import static tn.hydra.subcontract.StatementPdf.title;

/** T366 (docs/modules/subcontract/attachement-papier.md): quantities, prices of his contract, the metres behind them, two signatures. Signed as it is, without another file. Pure. */
final class AttachmentPdf {

    private AttachmentPdf() {}

    static byte[] write(Paper p, LocalDateTime madeAt) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 30, 28);
        PdfWriter.getInstance(doc, out);
        doc.addTitle("Attachement n°" + p.number() + " " + p.head().reference());
        doc.open();
        doc.add(head(p, madeAt));
        doc.add(title("Quantités"));
        doc.add(quantities(p));
        if (p.note() != null && !p.note().isBlank()) doc.add(new Paragraph("Note : " + p.note(), font(REGULAR, 9, INK)));
        doc.add(title("Métrés"));
        metres(doc, p.sheet());
        doc.add(signatures(p));
        doc.close();
        return out.toByteArray();
    }

    private static PdfPTable head(Paper p, LocalDateTime madeAt) {
        PdfPTable t = table(new float[] {62, 38});
        PdfPCell left = bare();
        left.addElement(new Paragraph("Attachement n°" + p.number(), font(BOLD, 17, INK)));
        left.addElement(new Paragraph(p.head().partyName() + " · " + p.head().projectName(), font(BOLD, 10, INK)));
        left.addElement(new Paragraph("Contrat " + p.head().reference() + " — " + p.head().title(), font(REGULAR, 9, GREY)));
        t.addCell(left);
        PdfPCell right = bare();
        right.addElement(right(p.company() == null ? "" : p.company(), font(BOLD, 10, INK)));
        right.addElement(right("Travaux jusqu'au " + DAY.format(p.end()), font(BOLD, 9, INK)));
        right.addElement(right(p.checkedBy() == null ? "En attente de validation" : "Validé le " + DAY.format(p.checkedOn()) + (p.checkedBy().isEmpty() ? "" : " par " + p.checkedBy()), font(REGULAR, 8, GREY)));
        right.addElement(right("Imprimé le " + madeAt.format(DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm")), font(REGULAR, 8, GREY)));
        t.addCell(right);
        t.setSpacingAfter(8);
        return t;
    }

    private static PdfPTable quantities(Paper p) {
        PdfPTable t = table(new float[] {7, 31, 7, 11, 10, 11, 10, 13});
        for (String h : List.of("N°", "Désignation", "Unité", "Avant", "Période", "Cumul", "Prix", "Montant")) t.addCell(header(h));
        BigDecimal sum = BigDecimal.ZERO;
        int others = 0;
        for (Line l : p.lines()) {
            if (l.period().signum() == 0 && l.before().signum() == 0) { others++; continue; }
            t.addCell(text(l.code()));
            t.addCell(text(l.designation()));
            t.addCell(text(l.unit()));
            t.addCell(number(AttachmentService.qty(l.before())));
            t.addCell(number(AttachmentService.qty(l.period())));
            t.addCell(number(AttachmentService.qty(l.after()) + " / " + AttachmentService.qty(l.contract())));
            t.addCell(number(Money.number(l.price())));
            t.addCell(number(Money.number(l.amount())));
            sum = sum.add(l.amount());
        }
        PdfPCell total = span("Travaux de la période, prix " + p.head().priceBasis() + " du contrat", 7);
        t.addCell(total);
        t.addCell(number(Money.number(sum)));
        if (others > 0) t.addCell(span(others == 1 ? "1 ligne du contrat n'a pas encore commencé." : others + " lignes du contrat n'ont pas encore commencé.", 8));
        return t;
    }

    private static void metres(Document doc, ProofSheet.Sheet s) {
        if (s.lines().isEmpty()) {
            doc.add(new Paragraph("OPENING".equals(s.state()) ? "Situation de départ : le travail d'avant HYDRA n'a pas de métré ici."
                    : "BEFORE".equals(s.state()) ? "Validé avant que HYDRA garde les métrés." : "Aucune saisie du chantier pour ces quantités.", font(REGULAR, 9, GREY)));
            return;
        }
        for (ProofSheet.Line l : s.lines()) {
            Paragraph name = new Paragraph(l.label() + " : " + AttachmentService.qty(l.proved()) + " " + l.unit() + " relevés sur le chantier", font(BOLD, 9, INK));
            name.setSpacingBefore(6);
            name.setSpacingAfter(3);
            doc.add(name);
            PdfPTable t = table(new float[] {12, 42, 13, 24, 9});
            t.setHeaderRows(1);
            for (String h : List.of("Jour", "Où", "Quantité", "Relevé, puis vérifié par", "Photos")) t.addCell(header(h));
            for (ProofSheet.Proof x : l.proofs()) {
                t.addCell(text(DAY.format(x.day())));
                t.addCell(text((x.place() == null ? "Endroit non dit" : x.place()) + (x.back() ? "\nSaisie corrigée : sa quantité est retirée" : "")));
                t.addCell(number(AttachmentService.qty(x.quantity()).replace('-', '\u2212') + " " + l.unit()));
                t.addCell(text(x.who() + (x.accepted() == null ? "" : ", " + x.accepted())));
                t.addCell(number(x.photos().isEmpty() ? "—" : String.valueOf(x.photos().size())));
            }
            if (l.proofs().isEmpty()) t.addCell(span("Aucune saisie acceptée pour cette ligne.", 5));
            if (l.without() != null) t.addCell(span(AttachmentService.qty(l.without()) + " " + l.unit() + " sans saisie du chantier, au total.", 5));
            doc.add(t);
        }
        if (s.more() > 0) doc.add(new Paragraph(s.more() + " saisies de plus ne sont pas écrites ici. Les totaux les comptent.", font(REGULAR, 8.5f, GREY)));
    }

    private static PdfPTable signatures(Paper p) {
        PdfPTable t = table(new float[] {50, 50});
        t.setSpacingBefore(14);
        t.setKeepTogether(true);
        for (String who : List.of("Pour " + p.head().partyName(), "Pour " + (p.company() == null ? "l'entreprise" : p.company()))) {
            PdfPCell c = new PdfPCell();
            c.setBorderColor(LINE);
            c.setPadding(8);
            c.addElement(new Paragraph(who, font(BOLD, 9, INK)));
            c.addElement(new Paragraph("Mesuré ensemble, d'accord sur les quantités.\nNom et date :\n\nSignature :\n\n\n", font(REGULAR, 8.5f, GREY)));
            t.addCell(c);
        }
        return t;
    }
}
