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
import org.springframework.web.multipart.MultipartFile;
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

    /** The PDF of a letter, given to the store of files. */
    record Kept(String name, byte[] bytes) implements MultipartFile {
        @Override public String getName() { return "file"; }
        @Override public String getOriginalFilename() { return name; }
        @Override public String getContentType() { return "application/pdf"; }
        @Override public boolean isEmpty() { return bytes.length == 0; }
        @Override public long getSize() { return bytes.length; }
        @Override public byte[] getBytes() { return bytes; }
        @Override public java.io.InputStream getInputStream() { return new java.io.ByteArrayInputStream(bytes); }
        @Override public void transferTo(java.io.File to) throws IOException { java.nio.file.Files.write(to.toPath(), bytes); }
    }

    /** The words of the page around the text, in one language (T191). */
    private record Words(String dated, String to, String draft, String number, String theirRef, String project, String subject, String stamp) {}

    private static final Words FR = new Words("le ", "À l'attention de", "PROJET, sans numéro : à ne pas envoyer", "N° ", "Votre référence : ", "Projet : ", "Objet : ", "Cadre réservé au destinataire\nCachet, signature et date de réception :");
    private static final Words AR = new Words("في ", "إلى عناية", "مشروع رسالة بدون عدد: لا ترسل", "عدد ", "مرجعكم: ", "المشروع: ", "الموضوع: ", "خاص بالمرسل إليه\nالختم والإمضاء وتاريخ الوصول:");

    /** legal: what « Entreprise » promises on the papers beside the name: form and capital, RNE, telephone, e-mail, web site (T346). */
    record Company(String name, String taxId, String address, String city, byte[] logo, String legal) {}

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

    /** T191: a reminder, whose right was asked before (RL10). */
    byte[] reminder(AppUser me, LetterQuery.Row l) { return write(l, company(me.getOrgId()), settings.of(me.getOrgId()).signatory()); }

    private Company company(UUID org) {
        return jdbc.query("""
                select coalesce(c.raison_sociale, o.name), c.matricule_fiscal, nullif(concat_ws(', ', c.adresse, c.ville), ''), c.ville, c.logo_key,
                       nullif(concat_ws(' · ', nullif(concat_ws(' ', c.forme_juridique, 'au capital de ' || replace(trim(to_char(c.capital, '999G999G999G999')), ',', ' ') || ' TND'), ''),
                                        'RNE ' || nullif(trim(c.rne), ''), 'Tél. ' || nullif(trim(c.telephone), ''), nullif(trim(c.email), ''), nullif(trim(c.site_web), '')), '')
                  from organization o left join company_profile c on c.org_id = o.id where o.id = ?
                """, (rs, n) -> new Company(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), logo(rs.getString(5)), rs.getString(6)), org).getFirst();
    }

    private byte[] logo(String key) {
        try {
            return key == null ? null : storage.load(key);
        } catch (RuntimeException e) {
            return null;                                            // the letter is still valid without its logo
        }
    }

    static byte[] write(LetterQuery.Row l, Company c, String signatory) {
        boolean ar = "AR".equals(l.lang());
        Words w = ar ? AR : FR;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 56, 56, 40, 44);
        PdfWriter.getInstance(doc, out);
        doc.addTitle(l.number() == null ? "Projet de courrier" : "Courrier " + l.number());
        doc.open();

        PdfPTable head = table(ar, 0, 58, 42);
        PdfPCell left = new PdfPCell();
        left.setBorder(Rectangle.NO_BORDER);
        Image logo = image(c.logo());
        if (logo != null) {
            logo.scaleToFit(130, 48);
            left.addElement(new Chunk(logo, 0, 0, true));
        }
        PdfPTable who = table(ar, 0, 100);
        who.addCell(cell(ar, c.name(), bold(12), Element.ALIGN_LEFT));
        if (c.address() != null) who.addCell(cell(ar, c.address(), small(), Element.ALIGN_LEFT));
        if (c.taxId() != null) who.addCell(cell(ar, (ar ? "المعرف الجبائي: " : "MF : ") + c.taxId(), small(), Element.ALIGN_LEFT));
        if (c.legal() != null) who.addCell(cell(ar, c.legal(), small(), Element.ALIGN_LEFT));
        left.addElement(who);
        head.addCell(left);
        head.addCell(cell(ar, (c.city() == null ? w.dated().substring(0, 1).toUpperCase(java.util.Locale.ROOT) + w.dated().substring(1) : c.city() + (ar ? "، " : ", ") + w.dated()) + LetterWords.day(l.datedOn()), regular(10), Element.ALIGN_RIGHT));
        doc.add(head);

        PdfPTable to = table(ar, 20, 50, 50);
        to.addCell(cell(ar, "", regular(10), Element.ALIGN_LEFT));
        PdfPTable box = table(ar, 0, 100);
        box.addCell(cell(ar, w.to(), small(), Element.ALIGN_LEFT));
        box.addCell(cell(ar, l.partyName(), bold(11), Element.ALIGN_LEFT));
        if (l.partyAddress() != null) box.addCell(cell(ar, l.partyAddress(), regular(10), Element.ALIGN_LEFT));
        PdfPCell toCell = new PdfPCell(box);
        toCell.setBorder(Rectangle.NO_BORDER);
        to.addCell(toCell);
        doc.add(to);

        PdfPTable facts = table(ar, 18, 100);
        facts.addCell(cell(ar, l.number() == null ? w.draft() : w.number() + l.number(), bold(11), Element.ALIGN_LEFT));
        if (l.theirRef() != null) facts.addCell(cell(ar, w.theirRef() + l.theirRef(), regular(10), Element.ALIGN_LEFT));
        facts.addCell(cell(ar, w.project() + l.projectName(), regular(10), Element.ALIGN_LEFT));
        facts.addCell(cell(ar, w.subject() + l.subject(), bold(11), Element.ALIGN_LEFT));
        doc.add(facts);

        PdfPTable body = table(ar, 14, 100);
        body.setSplitLate(false);
        for (String line : (l.body() == null ? "" : l.body()).split("\n", -1)) {
            PdfPCell x = cell(ar, line.isBlank() ? " " : line, regular(10.5f), Element.ALIGN_LEFT);
            x.setLeading(0, 1.45f);
            body.addCell(x);
        }
        doc.add(body);

        PdfPTable foot = table(ar, 26, 50, 50);
        PdfPCell stamp = cell(ar, w.stamp(), small(), Element.ALIGN_LEFT);
        stamp.setBorder(Rectangle.BOX);
        stamp.setBorderColor(LINE);
        stamp.setPadding(8);
        stamp.setMinimumHeight(96);
        foot.addCell(stamp);
        foot.addCell(cell(ar, ar && "Le Gérant".equals(signatory) ? "وكيل الشركة" : signatory, bold(10.5f), Element.ALIGN_CENTER));
        foot.setKeepTogether(true);
        doc.add(foot);
        doc.close();
        return out.toByteArray();
    }

    /** ar: the page is read from the right, the first column too. */
    private static PdfPTable table(boolean ar, float before, float... widths) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setSpacingBefore(before);
        if (ar) t.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
        return t;
    }

    private static PdfPCell cell(boolean ar, String s, Font font, int align) {
        PdfPCell c = new PdfPCell(new Phrase(s.replaceAll(" ([:;!?»])", "\u00a0$1").replace("« ", "«\u00a0"), font));   // « : » never starts a line
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(1.5f);
        c.setHorizontalAlignment(align);
        if (ar && !PdfFonts.arabic(s)) {                                                // a line of Latin words and figures on an Arabic page: read from the left, kept on the right side
            c.setRunDirection(PdfWriter.RUN_DIRECTION_LTR);
            if (align == Element.ALIGN_LEFT) c.setHorizontalAlignment(Element.ALIGN_RIGHT);
        }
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
