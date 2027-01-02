package tn.hydra.document.service;

import tn.hydra.exception.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * T458: the first bytes of a file against the end of its name. A file that is clearly something else is refused with what it is;
 * a file whose first bytes say nothing is kept, because old drawings and scans have many forms. Nothing is opened or run.
 */
public final class FileContent {

    private static final int LOOK = 1024;

    /** word: what the person reads. ends: the names it may have; empty = never kept. */
    private enum Kind {
        PROGRAM("un programme"), PAGE("une page web"),
        PDF("un PDF", "pdf"),
        IMAGE("une image", "png", "jpg", "jpeg", "gif", "webp", "heic", "heif"),
        NEW_OFFICE("un fichier Word, Excel, PowerPoint ou ZIP", "docx", "xlsx", "pptx", "zip"),
        OLD_OFFICE("un ancien fichier Word, Excel, PowerPoint ou un e-mail", "doc", "xls", "ppt", "msg");

        private final String word;
        private final Set<String> ends;

        Kind(String word, String... ends) { this.word = word; this.ends = Set.of(ends); }
    }

    private FileContent() {}

    /** Text and e-mails may hold the words of a web page: HYDRA gives them to download, it never shows them. */
    private static final Set<String> WORDS = Set.of("txt", "csv", "eml", "dxf", "ifc");

    public static void check(String fileName, byte[] bytes) {
        Kind kind = kind(bytes);
        String end = FilenameBuilder.extension(fileName);
        if (kind == null || kind.ends.contains(end) || kind == Kind.PAGE && WORDS.contains(end)) return;
        throw new BadRequestException("FILE_IS_SOMETHING_ELSE", "Ce fichier s'appelle « ." + end + " » mais c'est " + kind.word
                + (kind.ends.isEmpty() ? ". Il n'est pas gardé." : ". Renommez-le ou choisissez le bon fichier."));
    }

    private static Kind kind(byte[] b) {
        String head = new String(b, 0, Math.min(b.length, LOOK), StandardCharsets.ISO_8859_1);
        if (head.startsWith("%PDF-")) return Kind.PDF;
        if (head.startsWith("\u0089PNG") || head.startsWith("\u00ff\u00d8\u00ff") || head.startsWith("GIF8") || head.startsWith("RIFF") && head.startsWith("WEBP", 8)) return Kind.IMAGE;
        if (head.startsWith("PK\u0003\u0004")) return Kind.NEW_OFFICE;
        if (head.startsWith("\u00d0\u00cf\u0011\u00e0")) return Kind.OLD_OFFICE;
        if (head.startsWith("MZ") || head.startsWith("\u007fELF") || head.startsWith("#!")) return Kind.PROGRAM;
        String text = head.replace("\u00ef\u00bb\u00bf", "").stripLeading().toLowerCase(Locale.ROOT);
        return List.of("<!doctype html", "<html", "<script", "<svg").stream().anyMatch(text::startsWith) ? Kind.PAGE : null;
    }
}
