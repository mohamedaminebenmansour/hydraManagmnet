package tn.hydra.letter;

import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.PdfFonts;
import tn.hydra.document.service.FileStorage;
import tn.hydra.user.AppUser;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;

/** T95: our letter on A4: the head of the company, the number, the text, the signature, and an empty place for the stamp of the one who receives it. */
@Component
public class LetterPdf {

    record Company(String name, String taxId, String address, String city, byte[] logo) {}

    private static final Color GREY = new Color(0x64, 0x74, 0x8B);
    private static final Color LINE = new Color(0xCB, 0xD5, 0xE1);

    private final JdbcTemplate jdbc;
    private final FileStorage storage;
    private final LetterQuery letters;
    private final LetterSettings settings;

    public LetterPdf(JdbcTemplate jdbc, FileStorage storage, LetterQuery letters, LetterSettings settings) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.letters = letters;
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public byte[] of(AppUser me, UUID id) {
        return write(letters.one(me, id), company(me.getOrgId()), settings.of(me.getOrgId()).signatory());
    }

    private Company company(UUID org) {
        return jdbc.query("""
                select coalesce(c.raison_sociale, o.name), c.matricule_fiscal, nullif(concat_ws(', ', c.adresse, c.ville), ''), c.ville, c.logo_key
                  from organization o left join company_profile c on c.org_id = o.id where o.id = ?
                """, (rs, n) -> new Company(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), logo(rs.getString(5))), org).getFirst();
    }

    private byte[] logo(String key) {
        try {
            return key == null ? null : storage.load(key);
        } catch (RuntimeException e) {
            return null;                                            // the letter is still valid without its logo
        }
    }

    static byte[] write(LetterQuery.Row l, Company c, String signatory) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 56, 56, 40, 44);
        PdfWriter.getInstance(doc, out);
        doc.addTitle(l.number() == null ? "Projet de courrier" : "Courrier " + l.number());
        doc.open();

        PdfPTable head = table(0, 58, 42);
        PdfPCell left = new PdfPCell();
        left.setBorder(Rectangle.NO_BORDER);
        Image logo = image(c.logo());
        if (logo != null) {
            logo.scaleToFit(130, 48);
            left.addElement(new Chunk(logo, 0, 0, true));
        }
        PdfPTable who = table(0, 100);
        who.addCell(cell(c.name(), bold(12), Element.ALIGN_LEFT));
        if (c.address() != null) who.addCell(cell(c.address(), small(), Element.ALIGN_LEFT));
        if (c.taxId() != null) who.addCell(cell("MF : " + c.taxId(), small(), Element.ALIGN_LEFT));
        left.addElement(who);
        head.addCell(left);
        head.addCell(cell((c.city() == null ? "Le " : c.city() + ", le ") + LetterWords.day(l.datedOn()), regular(10), Element.ALIGN_RIGHT));
        doc.add(head);

        PdfPTable to = table(20, 50, 50);
        to.addCell(cell("", regular(10), Element.ALIGN_LEFT));
        PdfPTable box = table(0, 100);
        box.addCell(cell("À l'attention de", small(), Element.ALIGN_LEFT));
        box.addCell(cell(l.partyName(), bold(11), Element.ALIGN_LEFT));
        if (l.partyAddress() != null) box.addCell(cell(l.partyAddress(), regular(10), Element.ALIGN_LEFT));
        PdfPCell toCell = new PdfPCell(box);
        toCell.setBorder(Rectangle.NO_BORDER);
        to.addCell(toCell);
        doc.add(to);

        PdfPTable facts = table(18, 100);
        facts.addCell(cell(l.number() == null ? "PROJET, sans numéro : à ne pas envoyer" : "N° " + l.number(), bold(11), Element.ALIGN_LEFT));
        if (l.theirRef() != null) facts.addCell(cell("Votre référence : " + l.theirRef(), regular(10), Element.ALIGN_LEFT));
        facts.addCell(cell("Projet : " + l.projectName(), regular(10), Element.ALIGN_LEFT));
        facts.addCell(cell("Objet : " + l.subject(), bold(11), Element.ALIGN_LEFT));
        doc.add(facts);

        PdfPTable body = table(14, 100);
        body.setSplitLate(false);
        for (String line : (l.body() == null ? "" : l.body()).split("\n", -1)) {
            PdfPCell x = cell(line.isBlank() ? " " : line, regular(10.5f), Element.ALIGN_LEFT);
            x.setLeading(0, 1.45f);
            body.addCell(x);
        }
        doc.add(body);

        PdfPTable foot = table(26, 50, 50);
        PdfPCell stamp = cell("Cadre réservé au destinataire\nCachet, signature et date de réception :", small(), Element.ALIGN_LEFT);
        stamp.setBorder(Rectangle.BOX);
        stamp.setBorderColor(LINE);
        stamp.setPadding(8);
        stamp.setMinimumHeight(96);
        foot.addCell(stamp);
        foot.addCell(cell(signatory, bold(10.5f), Element.ALIGN_CENTER));
        foot.setKeepTogether(true);
        doc.add(foot);
        doc.close();
        return out.toByteArray();
    }

    private static PdfPTable table(float before, float... widths) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setSpacingBefore(before);
        return t;
    }

    private static PdfPCell cell(String s, Font font, int align) {
        PdfPCell c = new PdfPCell(new Phrase(s.replaceAll(" ([:;!?»])", "\u00a0$1").replace("« ", "«\u00a0"), font));   // « : » never starts a line
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(1.5f);
        c.setHorizontalAlignment(align);
        if (PdfFonts.arabic(s)) c.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
        return c;
    }

    private static Font regular(float size) { return new Font(PdfFonts.REGULAR, size); }

    private static Font bold(float size) { return new Font(PdfFonts.BOLD, size); }

    private static Font small() {
        Font f = regular(8);
        f.setColor(GREY);
        return f;
    }

    /** A logo the library cannot read (SVG…) must not stop a letter. */
    private static Image image(byte[] logo) {
        if (logo == null || logo.length == 0) return null;
        try {
            return Image.getInstance(logo);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
