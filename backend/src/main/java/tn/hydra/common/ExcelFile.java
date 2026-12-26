package tn.hydra.common;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import tn.hydra.exception.BadRequestException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * T188 (MP6): the one door for an Excel somebody gives. An .xlsx is a zip: some KB can become GB, and Java keeps about ten times the text of the sheets in memory. The
 * size once opened is counted first, without keeping anything; beyond the limit the file is refused. Pictures in the workbook do not count.
 */
public final class ExcelFile {

    /** About 80 000 lines of a bordereau: twenty times the biggest file seen. */
    private static final long MAX_TEXT = 25L * 1024 * 1024;
    private static final long MAX_ALL = 200L * 1024 * 1024;
    private static final int MAX_PARTS = 2000, MAX_OLD_FORMAT = 15 * 1024 * 1024;

    private ExcelFile() {}

    public static Workbook open(byte[] data) {
        check(data);
        try {
            return WorkbookFactory.create(new ByteArrayInputStream(data));
        } catch (IOException | RuntimeException e) {
            throw new BadRequestException("FILE_UNREADABLE", "Ce fichier Excel ne peut pas être lu. Enregistrez-le en .xlsx ou en CSV et réessayez.");
        }
    }

    /** The same file, once its size is known. */
    public static InputStream checked(InputStream file) throws IOException {
        byte[] data = file.readAllBytes();
        check(data);
        return new ByteArrayInputStream(data);
    }

    public static void check(byte[] data) {
        if (data.length < 2 || data[0] != 'P' || data[1] != 'K') {
            if (data.length > MAX_OLD_FORMAT) throw tooBig();
            return;
        }
        long text = 0, all = 0;
        int parts = 0;
        byte[] buffer = new byte[64 * 1024];
        try (ZipArchiveInputStream zip = new ZipArchiveInputStream(new ByteArrayInputStream(data))) {     // the one of Java refuses the files that a program wrote line by line
            for (ZipArchiveEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                boolean words = e.getName().endsWith(".xml") || e.getName().endsWith(".rels");
                for (int n = zip.read(buffer); n > 0; n = zip.read(buffer)) {
                    all += n;
                    if (words) text += n;
                    if (text > MAX_TEXT || all > MAX_ALL) throw tooBig();
                }
                if (++parts > MAX_PARTS) throw tooBig();
            }
        } catch (BadRequestException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new BadRequestException("FILE_UNREADABLE", "Ce fichier Excel ne peut pas être lu. Enregistrez-le en .xlsx ou en CSV et réessayez.");
        }
    }

    private static BadRequestException tooBig() {
        return new BadRequestException("EXCEL_TOO_BIG", "Ce fichier Excel a trop de lignes pour HYDRA. Gardez seulement la feuille utile, supprimez les lignes vides du bas, puis réessayez.");
    }
}
