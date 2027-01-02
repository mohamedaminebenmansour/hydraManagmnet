package tn.hydra.subcontract;

import tn.hydra.organization.PaperHead;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;
import tn.hydra.common.PdfFonts;
import tn.hydra.subcontract.ContractPlaces.Line;
import tn.hydra.subcontract.ContractTextService.Paper;
import tn.hydra.subcontract.ContractTextService.Prices;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;

/** T179 (CM6, CM7, CM9): the text of a contract on A4, in French, in Arabic, or one after the other. What a page must say, it says on every page. */
final class ContractPdf {

    private static final Color GREY = new Color(0x64, 0x74, 0x8B), LINE = new Color(0xCB, 0xD5, 0xE1), HEAD = new Color(0xF1, 0xF5, 0xF9), MARK = new Color(0xE2, 0xE8, 0xF0);

    static final String DRAFT = "Projet : ce papier n'est pas encore signé", COPY = "Copie : le papier signé fait foi",
            STARTING = "Texte de départ HYDRA, à faire lire par votre avocat", STARTING_AR = "نص أولي، يجب عرضه على محاميكم";

    private ContractPdf() {}

    static byte[] write(Paper p, PaperHead.Company company) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 56, 56, 56, 58);
        PdfWriter w = PdfWriter.getInstance(doc, out);
        w.setPageEvent(new EveryPage(p));
        doc.addTitle((p.draft() ? "Projet de contrat " : "Contrat ") + p.reference());
        doc.open();
        PaperHead.add(doc, company);
        boolean both = p.lang().equals("BOTH");
        if (!p.lang().equals("AR")) part(doc, p, false, p.title(), p.body(), both);
        if (both) doc.newPage();
        if (!p.lang().equals("FR")) part(doc, p, true, p.titleAr(), p.bodyAr(), both);
        doc.close();
        return out.toByteArray();
    }

    private static void part(Document doc, Paper p, boolean ar, String title, String body, boolean both) {
        PdfPTable head = table(ar, 0, 100);
        head.addCell(cell(ar, title, bold(14), Element.ALIGN_CENTER));
        if (both) head.addCell(cell(ar, counts(ar, p.counts().equals("AR")), bold(9.5f), Element.ALIGN_CENTER));
        head.setSpacingAfter(10);
        doc.add(head);
        for (String block : body.split("\n[ \t]*\n")) {
            PdfPTable t = table(ar, 6, 100);
            String[] lines = block.split("\n");
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].strip().equals(ContractPlaces.TABLE)) {
                    doc.add(t);
                    prices(doc, p.prices(), ar);
                    t = table(ar, 6, 100);
                } else if (!lines[i].isBlank()) {
                    boolean article = i == 0 && lines[i].matches("(Article|الفصل) \\d+\\..*");
                    PdfPCell c = cell(ar, lines[i], article ? bold(10.5f) : regular(10), Element.ALIGN_LEFT);
                    c.setLeading(0, 1.4f);
                    t.addCell(c);
                }
            }
            t.setKeepTogether(lines.length < 12);                                       // an article does not leave its title alone at the end of a page
            doc.add(t);
        }
        if (p.extra() != null) {
            PdfPTable t = table(ar, 10, 100);
            t.addCell(cell(ar, ar ? "شروط خاصة" : "Conditions particulières", bold(10.5f), Element.ALIGN_LEFT));
            for (String line : p.extra().split("\n")) t.addCell(cell(ar, line.isBlank() ? " " : line, regular(10), Element.ALIGN_LEFT));
            doc.add(t);
        }
        PdfPTable sign = table(ar, 22, 50, 50);
        for (String who : new String[] {(ar ? "المقاولة: " : "L'entreprise : ") + p.company(), (ar ? "المناول: " : "Le sous-traitant : ") + p.other()}) {
            PdfPTable box = table(ar, 0, 100);
            box.addCell(cell(ar, who, bold(10), Element.ALIGN_LEFT));
            box.addCell(cell(ar, ar ? "الاسم، التاريخ، الإمضاء والختم" : "Nom, date, signature et cachet", small(), Element.ALIGN_LEFT));
            PdfPCell c = new PdfPCell(box);
            c.setBorderColor(LINE);
            c.setPadding(8);
            c.setMinimumHeight(96);
            sign.addCell(c);
        }
        sign.setKeepTogether(true);
        doc.add(sign);
    }

    private static String counts(boolean ar, boolean arabicCounts) {
        if (ar) return arabicCounts ? "حرر هذا العقد بالفرنسية والعربية. عند الاختلاف، يعتمد النص العربي." : "حرر هذا العقد بالفرنسية والعربية. عند الاختلاف، يعتمد النص الفرنسي.";
        return "Ce contrat est écrit en français et en arabe. En cas de différence, le texte " + (arabicCounts ? "arabe" : "français") + " compte.";
    }

    private static void prices(Document doc, Prices p, boolean ar) {
        PdfPTable t = ar ? table(true, 6, 14, 14, 12, 10, 43, 7) : table(false, 6, 7, 43, 10, 12, 14, 14);      // the widths are always said from the left
        t.setHeaderRows(1);
        t.setSpacingAfter(6);
        String basis = ar ? "TTC".equals(p.basis()) ? "مع الأداءات" : "دون أداءات" : p.basis();
        for (String h : ar ? new String[] {"عدد", "البيان", "الوحدة", "الكمية", "الثمن " + basis, "المبلغ " + basis} : new String[] {"N°", "Désignation", "Unité", "Quantité", "Prix " + basis, "Montant " + basis}) {
            PdfPCell c = box(ar, h, bold(8), Element.ALIGN_LEFT);
            c.setBackgroundColor(HEAD);
            t.addCell(c);
        }
        for (Line l : p.lines()) {
            t.addCell(box(ar, l.code() == null || l.code().isBlank() ? String.valueOf(l.position()) : l.code(), regular(8), Element.ALIGN_LEFT));
            t.addCell(box(ar, l.designation(), regular(8), Element.ALIGN_LEFT));
            t.addCell(box(ar, l.unit() == null ? "" : l.unit(), regular(8), Element.ALIGN_LEFT));
            t.addCell(box(ar, quantity(l.quantity()), regular(8), Element.ALIGN_RIGHT));
            t.addCell(box(ar, money(l.price()), regular(8), Element.ALIGN_RIGHT));
            t.addCell(box(ar, money(l.amount()), regular(8), Element.ALIGN_RIGHT));
        }
        total(t, ar, ar ? "المجموع دون أداءات (TND)" : "Total HT (TND)", p.total().ht());
        total(t, ar, (ar ? "الأداء على القيمة المضافة " : "TVA ") + ContractProofs.rate(p.vat()) + " %", p.total().vat());
        total(t, ar, ar ? "المجموع مع الأداءات (TND)" : "Total TTC (TND)", p.total().ttc());
        doc.add(t);
    }

    private static void total(PdfPTable t, boolean ar, String label, BigDecimal v) {
        PdfPCell l = box(ar, label, bold(8), Element.ALIGN_RIGHT);
        if (ar) l.setHorizontalAlignment(PdfFonts.arabic(label) ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT);
        l.setColspan(5);
        t.addCell(l);
        t.addCell(box(ar, money(v), bold(8), Element.ALIGN_RIGHT));
    }

    static String money(BigDecimal v) { return SubcontractWords.tnd(v).replace(" TND", "").replace(' ', '\u00a0'); }

    private static String quantity(BigDecimal v) {
        java.text.DecimalFormat f = new java.text.DecimalFormat("#,##0.###", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE));
        return f.format(v).replace('\u202f', '\u00a0');
    }

    /** What the state of the paper is, the text that no lawyer read, and « page 2 », on every page. */
    private static final class EveryPage extends PdfPageEventHelper {
        private final Paper p;

        EveryPage(Paper p) { this.p = p; }

        @Override
        public void onStartPage(PdfWriter w, Document doc) {
            if (!p.draft()) return;
            Font f = bold(110);
            f.setColor(MARK);
            ColumnText.showTextAligned(w.getDirectContentUnder(), Element.ALIGN_CENTER, new Phrase("PROJET", f), PageSize.A4.getWidth() / 2, PageSize.A4.getHeight() / 2 - 40, 52);
        }

        @Override
        public void onEndPage(PdfWriter w, Document doc) {
            PdfContentByte c = w.getDirectContent();
            float left = doc.left(), right = doc.right();
            say(c, Element.ALIGN_LEFT, p.draft() ? DRAFT : COPY, boldSmall(), left, 812, false);
            say(c, Element.ALIGN_RIGHT, "Contrat " + p.reference() + ", texte n° " + p.number(), small(), right, 812, false);
            if (p.starting()) {
                say(c, Element.ALIGN_LEFT, STARTING, small(), left, 32, false);
                if (!p.lang().equals("FR")) say(c, Element.ALIGN_LEFT, STARTING_AR, small(), left, 20, true);
            }
            say(c, Element.ALIGN_RIGHT, "Page " + w.getPageNumber(), small(), right, 32, false);
        }

        private static void say(PdfContentByte c, int align, String s, Font f, float x, float y, boolean ar) {
            ColumnText.showTextAligned(c, align, new Phrase(s, f), x, y, 0, ar ? PdfWriter.RUN_DIRECTION_RTL : PdfWriter.RUN_DIRECTION_NO_BIDI, 0);
        }
    }

    private static PdfPTable table(boolean ar, float before, float... widths) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setSpacingBefore(before);
        t.setSplitLate(false);
        if (ar) t.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
        return t;
    }

    private static PdfPCell box(boolean ar, String s, Font font, int align) {
        PdfPCell c = cell(ar, s, font, align);
        c.setBorder(Rectangle.BOX);
        c.setBorderColor(LINE);
        c.setPadding(3.5f);
        return c;
    }

    private static PdfPCell cell(boolean ar, String s, Font font, int align) {
        PdfPCell c = new PdfPCell(new Phrase(s.replaceAll(" ([:;!?»%‰])", "\u00a0$1").replace("« ", "«\u00a0"), font));
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(1.5f);
        c.setHorizontalAlignment(align);
        if (PdfFonts.arabic(s)) c.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
        else if (ar) {
            c.setRunDirection(PdfWriter.RUN_DIRECTION_LTR);
            if (align == Element.ALIGN_LEFT) c.setHorizontalAlignment(Element.ALIGN_RIGHT);
        }
        return c;
    }

    private static Font regular(float size) { return new Font(PdfFonts.REGULAR, size); }

    private static Font bold(float size) { return new Font(PdfFonts.BOLD, size); }

    private static Font small() {
        Font f = regular(8);
        f.setColor(GREY);
        return f;
    }

    private static Font boldSmall() { return bold(8.5f); }
}
