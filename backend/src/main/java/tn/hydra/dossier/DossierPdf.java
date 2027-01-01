package tn.hydra.dossier;

import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import tn.hydra.cash.voucher.Reckoning;
import tn.hydra.document.service.DownloadFile;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/** T159 (DO7) « Dossier de paiement »: the story of the page, then each paper once. It draws only what the page shows. */
final class DossierPdf {

    private static final int MOST = 80;
    private static final BaseFont REGULAR = font("DejaVuSans.ttf"), BOLD = font("DejaVuSans-Bold.ttf");
    private static final Color INK = new Color(0x0F, 0x17, 0x2A), GREY = new Color(0x47, 0x55, 0x69), LINE = new Color(0xCB, 0xD5, 0xE1), SOFT = new Color(0xF1, 0xF5, 0xF9);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy"), HOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private DossierPdf() {}

    static byte[] write(String company, DossierQuery.Page p, Function<UUID, DownloadFile> open, LocalDateTime madeAt) {
        Map<UUID, String> papers = new LinkedHashMap<>();
        Map<UUID, Integer> numbers = new LinkedHashMap<>();
        Map<UUID, String> types = new LinkedHashMap<>();
        for (DossierQuery.Step s : p.steps()) for (DossierQuery.Paper x : s.papers()) {
            if (papers.putIfAbsent(x.id(), title(s)) == null) numbers.put(x.id(), numbers.size() + 1);
            types.put(x.id(), x.type());
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 30, 28);
        PdfWriter writer = PdfWriter.getInstance(doc, out);
        doc.addTitle("Dossier de paiement " + p.title());
        doc.open();
        doc.add(text(company == null ? "" : company, 10, GREY, false, 0));
        doc.add(text("Dossier de paiement", 17, INK, true, 2));
        doc.add(text(String.join(" · ", java.util.stream.Stream.of(p.title(), p.party(), p.project(), p.amount() == null ? null : tnd(p.amount())).filter(java.util.Objects::nonNull).toList()), 11, INK, false, 2));
        doc.add(text("Fait par HYDRA le " + madeAt.format(HOUR) + ". " + p.steps().size() + (p.steps().size() > 1 ? " étapes, " : " étape, ") + papers.size() + (papers.size() > 1 ? " papiers joints." : " papier joint.")
                + (p.hidden() ? " Certaines étapes ne sont pas visibles pour la personne qui a fait ce fichier." : ""), 8.5f, GREY, false, 10));
        for (DossierQuery.Step s : p.steps()) doc.add(step(s, numbers));
        List<String> notPrinted = new ArrayList<>();
        for (Map.Entry<UUID, String> e : papers.entrySet()) {
            int n = numbers.get(e.getKey());
            String name = "Papier " + n + " — " + e.getValue();
            if (n > MOST || !paper(doc, writer, name, types.get(e.getKey()), e.getKey(), open)) notPrinted.add(name);
        }
        if (!notPrinted.isEmpty()) {
            doc.newPage();
            doc.add(text("Papiers à ouvrir dans HYDRA", 13, INK, true, 4));
            doc.add(text("Ces fichiers existent, mais ils ne peuvent pas être imprimés ici.", 9, GREY, false, 6));
            for (String n : notPrinted) doc.add(text(n, 10, INK, false, 2));
        }
        doc.close();
        return out.toByteArray();
    }

    private static PdfPTable step(DossierQuery.Step s, Map<UUID, Integer> numbers) {
        PdfPTable t = new PdfPTable(new float[] {30, 70});
        t.setWidthPercentage(100);
        t.setKeepTogether(true);
        t.setSpacingAfter(6);
        PdfPCell left = cell(SOFT), right = cell(null);
        left.addElement(text(title(s), 10, INK, true, 1));
        if (s.party() != null) left.addElement(text(s.party(), 9, INK, false, 1));
        if (s.date() != null) left.addElement(text("Du " + s.date().format(DAY), 8.5f, GREY, false, 1));
        if (s.amount() != null) left.addElement(text(tnd(s.amount()), 10, INK, true, 1));
        left.addElement(text(state(s), 8.5f, GREY, false, 0));
        for (Reckoning.Said r : s.sum()) right.addElement(text(r.label() + " : " + (r.sign() < 0 ? "− " : "") + tnd(r.amount()), 9, INK, r.sign() == 0, 0));
        for (DossierQuery.Act a : s.acts()) {
            right.addElement(text(a.at().format(HOUR) + " — " + a.what() + (a.who() == null ? "" : " : " + a.who()), 9, INK, false, 0));
            if (a.note() != null) right.addElement(text(a.note(), 8.5f, GREY, false, 0));
        }
        right.addElement(text(!s.sounds().isEmpty() && s.papers().isEmpty() ? "Message vocal : à écouter dans HYDRA" : s.papers().isEmpty() ? s.proofs() == null ? "Pas de papier" : "Pas de scan" : "Papier " + String.join(", ", s.papers().stream().map(x -> "" + numbers.get(x.id())).toList()), 8.5f, GREY, true, 0));
        if (s.proofs() != null) right.addElement(text("Preuves du chantier : " + s.proofs() + (s.proofs() > 1 ? " saisies acceptées, à ouvrir dans HYDRA" : " saisie acceptée, à ouvrir dans HYDRA"), 8.5f, GREY, false, 0));
        t.addCell(left);
        t.addCell(right);
        return t;
    }

    private static String state(DossierQuery.Step s) {
        return "WAIT".equals(s.state()) ? s.waited() == null ? "En attente" : "Attend depuis " + days(s.waited()) : "REFUSED".equals(s.state()) ? "Refusé ou annulé" : s.waited() == null ? "Fait" : "Fait en " + days(s.waited());
    }

    private static String days(int n) { return n + (n > 1 ? " jours" : " jour"); }

    static String title(DossierQuery.Step s) { return s.title() + (s.ref() == null ? "" : " " + s.ref()); }

    /** One page per photo, every page of a PDF. False = it cannot be printed: it is named at the end. */
    private static boolean paper(Document doc, PdfWriter writer, String name, String type, UUID id, Function<UUID, DownloadFile> open) {
        byte[] data;
        try (InputStream in = open.apply(id).resource().getInputStream()) {
            data = in.readAllBytes();
        } catch (IOException | RuntimeException e) {
            return false;
        }
        try {
            if ("application/pdf".equals(type)) {
                PdfReader reader = new PdfReader(data);
                int pages = reader.getNumberOfPages();
                List<Image> all = new ArrayList<>();
                for (int i = 1; i <= pages; i++) {
                    Image one = Image.getInstance(writer.getImportedPage(reader, i));
                    one.setRotationDegrees(-reader.getPageRotation(i));
                    all.add(one);
                }
                for (int i = 0; i < pages; i++) sheet(doc, name + (pages > 1 ? ", page " + (i + 1) + " sur " + pages : ""), all.get(i));
                return pages > 0;
            }
            if (!DossierQuery.IMAGES.contains(type)) return false;
            sheet(doc, name, Image.getInstance(data));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;                                                                  // a damaged file never stops the dossier
        }
    }

    private static void sheet(Document doc, String name, Image image) {
        doc.newPage();
        doc.add(text(name, 9, GREY, true, 4));
        image.scaleToFit(PageSize.A4.getWidth() - 72, PageSize.A4.getHeight() - 90);
        image.setAlignment(Element.ALIGN_CENTER);
        doc.add(image);
    }

    private static PdfPCell cell(Color back) {
        PdfPCell c = new PdfPCell(new Phrase());
        c.setBorderColor(LINE);
        c.setPadding(6);
        if (back != null) c.setBackgroundColor(back);
        return c;
    }

    private static Paragraph text(String s, float size, Color color, boolean bold, float after) {
        Paragraph p = new Paragraph(s, new Font(bold ? BOLD : REGULAR, size, Font.NORMAL, color));
        p.setSpacingAfter(after);
        return p;
    }

    private static String tnd(BigDecimal v) { return new DecimalFormat("#,##0.000", DecimalFormatSymbols.getInstance(Locale.FRANCE)).format(v).replace('\u202f', '\u00a0') + " TND"; }

    private static BaseFont font(String file) {
        try (InputStream in = DossierPdf.class.getResourceAsStream("/fonts/" + file)) {
            return BaseFont.createFont(file, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
