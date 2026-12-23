package tn.hydra.common;

import org.openpdf.text.pdf.BaseFont;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/** DejaVu Sans (free): French and Arabic letters, embedded so that every PC prints the same page. For every PDF of HYDRA. */
public final class PdfFonts {

    public static final BaseFont REGULAR = font("DejaVuSans.ttf");
    public static final BaseFont BOLD = font("DejaVuSans-Bold.ttf");

    private PdfFonts() {}

    /** Arabic needs its own right-to-left cell. */
    public static boolean arabic(String s) {
        return s.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.ARABIC);
    }

    private static BaseFont font(String file) {
        try (InputStream in = PdfFonts.class.getResourceAsStream("/fonts/" + file)) {
            return BaseFont.createFont(file, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
