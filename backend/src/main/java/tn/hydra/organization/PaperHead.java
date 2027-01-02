package tn.hydra.organization;

import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.PdfFonts;
import tn.hydra.document.service.FileStorage;

import java.util.UUID;

/** T456 (docs/modules/platform/deux-entreprises.md DE4): the company on its papers: its logo, its name, its matricule and its address, from « Entreprise » only. */
@Component
public class PaperHead {

    /** about: matricule and address on one line; null when the company wrote nothing. logo null: no image. */
    public record Company(String name, String about, byte[] logo) {}

    private final JdbcTemplate jdbc;
    private final FileStorage storage;

    public PaperHead(JdbcTemplate jdbc, FileStorage storage) {
        this.jdbc = jdbc;
        this.storage = storage;
    }

    public Company of(UUID org) {
        return jdbc.queryForObject("""
                select coalesce(nullif(trim(c.raison_sociale), ''), o.name),
                       nullif(concat_ws(' · ', 'MF ' || nullif(trim(c.matricule_fiscal), ''), nullif(concat_ws(', ', nullif(trim(c.adresse), ''), nullif(trim(c.ville), '')), ''), 'Tél. ' || nullif(trim(c.telephone), '')), ''),
                       c.logo_key
                  from organization o left join company_profile c on c.org_id = o.id where o.id = ?
                """, (rs, n) -> new Company(rs.getString(1), rs.getString(2), logo(rs.getString(3))), org);
    }

    private byte[] logo(String key) {
        try {
            return key == null ? null : storage.load(key);
        } catch (RuntimeException e) {
            return null;                                            // the paper is still valid without its logo
        }
    }

    /** One band at the top of the first page. */
    public static void add(Document doc, Company c) {
        Image logo = image(c.logo());
        PdfPTable t = new PdfPTable(logo == null ? new float[] {100} : new float[] {24, 76});
        t.setWidthPercentage(100);
        t.setSpacingAfter(8);
        if (logo != null) {
            logo.scaleToFit(110, 36);
            PdfPCell left = bare();
            left.addElement(new Chunk(logo, 0, 0, true));
            t.addCell(left);
        }
        PdfPCell who = bare();
        who.setVerticalAlignment(Element.ALIGN_MIDDLE);
        who.addElement(new Paragraph(c.name(), new Font(PdfFonts.BOLD, 11)));
        if (c.about() != null) who.addElement(new Paragraph(c.about(), new Font(PdfFonts.REGULAR, 8)));
        t.addCell(who);
        doc.add(t);
    }

    private static PdfPCell bare() {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(new java.awt.Color(0xCB, 0xD5, 0xE1));
        c.setPaddingBottom(6);
        return c;
    }

    /** A logo the library cannot read (SVG…) must not stop a paper. */
    private static Image image(byte[] logo) {
        if (logo == null || logo.length == 0) return null;
        try {
            return Image.getInstance(logo);
        } catch (Exception e) {
            return null;
        }
    }
}
