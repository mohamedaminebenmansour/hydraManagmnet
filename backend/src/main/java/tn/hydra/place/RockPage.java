package tn.hydra.place;

import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.PdfFonts;
import tn.hydra.place.RockPieces.Piece;
import tn.hydra.user.AppUser;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

/**
 * T400 (docs/modules/place/rocher.md RC13): the rock of one week on A4, for the agent of the client: what waits for the signature, from this week and from before, then what was answered this week. One
 * name and one signature. No amount: a person of the client reads it on the edge of the trench.
 */
@Service
public class RockPage {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Color INK = new Color(0x12, 0x22, 0x2D), GREY = new Color(0x51, 0x64, 0x72), LINE = new Color(0xCB, 0xD5, 0xE1), HEAD = new Color(0xEE, 0xF2, 0xF5);

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final Lines lines;
    private final RockPieces rocks;

    public RockPage(JdbcTemplate jdbc, PlaceAccess access, Lines lines, RockPieces rocks) {
        this.jdbc = jdbc;
        this.access = access;
        this.lines = lines;
        this.rocks = rocks;
    }

    /** day: any day of the week; null = this week. */
    @Transactional(readOnly = true)
    public byte[] of(AppUser me, UUID projectId, LocalDate day) {
        UUID site = access.site(me, projectId);
        LocalDate from = (day == null ? PlaceAccess.today() : day).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), to = from.plusDays(6);
        String company = jdbc.queryForObject("select coalesce(nullif(trim(c.raison_sociale), ''), o.name) from organization o left join company_profile c on c.org_id = o.id where o.id = ?", String.class, me.getOrgId()),
                name = jdbc.queryForObject("select name from project where id = ? and org_id = ?", String.class, site, me.getOrgId());
        return write(company, name, from, to, rocks.of(me, site, lines.of(me, site)), LocalDateTime.now(PlaceAccess.TUNIS));
    }

    private static byte[] write(String company, String project, LocalDate from, LocalDate to, List<Piece> all, LocalDateTime madeAt) {
        List<Piece> sign = all.stream().filter(p -> p.state().equals(RockPieces.MEASURED) && !p.measuredOn().isAfter(to)).toList(), said = all.stream().filter(p -> p.state().equals(RockPieces.SAID) && !p.saidOn().isAfter(to)).toList(),
                answered = all.stream().filter(p -> p.answeredOn() != null && !p.answeredOn().isBefore(from) && !p.answeredOn().isAfter(to)).toList();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 32, 30);
        PdfWriter.getInstance(doc, out);
        doc.addTitle("Rocher de la semaine du " + DAY.format(from));
        doc.open();
        doc.add(line("Rocher de la semaine du " + DAY.format(from) + " au " + DAY.format(to), PdfFonts.BOLD, 16, INK, 0));
        doc.add(line(project, PdfFonts.BOLD, 11, INK, 0));
        doc.add(line(company + ". Imprimé le " + madeAt.format(DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm")), PdfFonts.REGULAR, 8.5f, GREY, 8));
        doc.add(line("À constater et à signer", PdfFonts.BOLD, 12, INK, 4));
        if (sign.isEmpty()) doc.add(line("Aucun rocher mesuré n'attend une signature.", PdfFonts.REGULAR, 9.5f, GREY, 4));
        else doc.add(pieces(sign, true));
        doc.add(signature());
        if (!said.isEmpty()) {
            doc.add(line("Dit par le chantier, pas encore mesuré : rien à signer ici", PdfFonts.BOLD, 11, INK, 4));
            doc.add(pieces(said, false));
        }
        if (!answered.isEmpty()) {
            doc.add(line("Déjà répondu cette semaine", PdfFonts.BOLD, 11, INK, 4));
            doc.add(answers(answered));
        }
        doc.close();
        return out.toByteArray();
    }

    private static PdfPTable pieces(List<Piece> all, boolean measured) {
        PdfPTable t = table(measured ? new float[] {5, 47, 12, 10, 26} : new float[] {5, 47, 12, 10, 26}, "N°", "Où", "Rocher", "Photos", measured ? "Mesuré par" : "Dit par");
        int n = 1;
        for (Piece p : all) {
            t.addCell(cell(String.valueOf(n++), Element.ALIGN_LEFT));
            t.addCell(cell(p.line() + "\n" + p.where() + (p.covered() ? "\nDéjà couvert" + (p.why() == null ? "" : " : " + p.why()) : ""), Element.ALIGN_LEFT));
            t.addCell(cell(metres(p.metres()), Element.ALIGN_RIGHT));
            t.addCell(cell(p.photos().isEmpty() ? "—" : String.valueOf(p.photos().size()), Element.ALIGN_RIGHT));
            t.addCell(cell(measured ? p.measuredBy() + ", le " + DAY.format(p.measuredOn()) : p.saidBy() + ", le " + DAY.format(p.saidOn()), Element.ALIGN_LEFT));
        }
        t.addCell(cell("", Element.ALIGN_LEFT));
        t.addCell(cell("Total", Element.ALIGN_LEFT));
        t.addCell(cell(metres(all.stream().map(Piece::metres).reduce(BigDecimal.ZERO, BigDecimal::add)), Element.ALIGN_RIGHT));
        t.addCell(cell("", Element.ALIGN_LEFT));
        t.addCell(cell("", Element.ALIGN_LEFT));
        return t;
    }

    private static PdfPTable answers(List<Piece> all) {
        PdfPTable t = table(new float[] {40, 12, 48}, "Où", "Rocher", "Réponse");
        for (Piece p : all) {
            t.addCell(cell(p.line() + "\n" + p.where(), Element.ALIGN_LEFT));
            t.addCell(cell(metres(p.metres()), Element.ALIGN_RIGHT));
            t.addCell(cell((p.state().equals(RockPieces.ACCEPTED) ? "Accepté" : "Refusé") + " par " + p.agent() + ", le " + DAY.format(p.answeredOn()) + (p.reason() == null ? "" : "\n" + p.reason()), Element.ALIGN_LEFT));
        }
        return t;
    }

    /** R13-3: one name, one signature. */
    private static PdfPTable signature() {
        PdfPTable t = table(new float[] {100});
        t.setSpacingBefore(12);
        t.setKeepTogether(true);
        PdfPCell c = new PdfPCell();
        c.setBorderColor(LINE);
        c.setPadding(10);
        c.addElement(line("Pour le client", PdfFonts.BOLD, 10, INK, 4));
        c.addElement(line("Réponse :   ☐ Accepté      ☐ Refusé, pourquoi : ........................................................................", PdfFonts.REGULAR, 9.5f, INK, 8));
        c.addElement(line("Nom : ................................................................      Date : ............................", PdfFonts.REGULAR, 9.5f, INK, 8));
        c.addElement(line("Signature :\n\n\n", PdfFonts.REGULAR, 9.5f, INK, 0));
        t.addCell(c);
        return t;
    }

    private static PdfPTable table(float[] widths, String... heads) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setSpacingAfter(8);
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
        PdfPCell c = new PdfPCell(new Phrase(text, new Font(PdfFonts.REGULAR, 9, Font.NORMAL, INK)));
        c.setHorizontalAlignment(side);
        c.setBorderColor(LINE);
        c.setPadding(5);
        if (PdfFonts.arabic(text)) c.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
        return c;
    }

    private static Paragraph line(String text, BaseFont font, float size, Color color, float after) {
        Paragraph p = new Paragraph(text, new Font(font, size, Font.NORMAL, color));
        p.setSpacingAfter(after);
        return p;
    }

    private static String metres(BigDecimal m) { return m.stripTrailingZeros().toPlainString().replace('.', ',') + " m"; }
}
