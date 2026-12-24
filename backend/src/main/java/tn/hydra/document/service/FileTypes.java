package tn.hydra.document.service;

import tn.hydra.exception.BadRequestException;

import java.util.Map;
import java.util.Set;

/**
 * The kinds of files HYDRA keeps. The type of a file comes from the end of its name, chosen here, never from what the
 * sender says: a file is shown inside the browser only when this list says so.
 */
public final class FileTypes {

    private static final String UNKNOWN = "application/octet-stream", CAD = "application/acad", MAIL = "application/vnd.ms-outlook";

    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("pdf", "application/pdf"),
            Map.entry("doc", "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("ppt", "application/vnd.ms-powerpoint"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("rtf", "application/rtf"),
            Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"), Map.entry("webp", "image/webp"),
            Map.entry("heic", "image/heic"), Map.entry("heif", "image/heic"),
            Map.entry("dwg", CAD), Map.entry("dxf", CAD), Map.entry("ifc", "application/x-step"),
            Map.entry("zip", "application/zip"), Map.entry("txt", "text/plain"), Map.entry("csv", "text/csv"),
            Map.entry("msg", MAIL), Map.entry("eml", MAIL), Map.entry("m4a", "audio/mp4"));

    private static final Set<String> SHOWN = Set.of("application/pdf", "image/png", "image/jpeg", "image/gif", "image/webp", "image/heic");

    private FileTypes() {}

    /** The type HYDRA gives to a file of this name. */
    public static String of(String fileName) {
        return TYPES.getOrDefault(FilenameBuilder.extension(fileName), UNKNOWN);
    }

    /** May the browser show it in a page? Everything else is downloaded. */
    public static boolean shown(String type) { return SHOWN.contains(type); }

    static void check(String fileName) {
        if (TYPES.containsKey(FilenameBuilder.extension(fileName))) return;
        throw new BadRequestException("FILE_TYPE_NOT_ALLOWED",
                "Type de fichier non autorisé. Formats acceptés : PDF, Word, Excel, PowerPoint, "
                        + "images (dont photos HEIC), DWG/DXF/IFC, ZIP, TXT/CSV, e-mails .msg/.eml");
    }
}
