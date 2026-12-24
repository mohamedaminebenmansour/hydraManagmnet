package tn.hydra.document.service;

import org.springframework.stereotype.Component;
import tn.hydra.exception.BadRequestException;
import tn.hydra.document.domain.DocType;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Builds the mandatory file name: PRJ-<CODE>_<TYPE>_<Description>_<RevXX>.<ext>
 * The server owns the final name so conventions stay consistent.
 */
@Component
public class FilenameBuilder {

    /** Upper-cased, accent-stripped, non-alphanumeric collapsed to single dashes. */
    public static String sanitize(String value) {
        if (value == null || value.isBlank()) return "DOC";
        String t = Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        t = t.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-+|-", "").replaceAll("-+$", "");
        return t.isEmpty() ? "DOC" : t.toUpperCase(Locale.ROOT);
    }

    /** The mark of a revision becomes a part of a file name: letters, digits and simple signs only. */
    public static String revision(String typed) {
        String label = typed.trim();
        if (label.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} ._-]{0,39}")) return label;
        throw new BadRequestException("REV_INVALID", "Révision : lettres, chiffres, espaces, points et tirets seulement, 40 caractères au maximum.");
    }

    public static String extension(String originalFilename) {
        if (originalFilename == null) return "bin";
        int i = originalFilename.lastIndexOf('.');
        return (i >= 0 && i < originalFilename.length() - 1)
                ? originalFilename.substring(i + 1).toLowerCase(Locale.ROOT) : "bin";
    }

    public String build(String projectCode, DocType type, String description,
                        String revLabel, String originalFilename) {
        String code = (projectCode == null || projectCode.isBlank()) ? "PRJ" : "PRJ-" + projectCode.replaceAll("[^\\p{L}\\p{N}._-]+", "-");
        String typeStr = (type == null) ? "AUTRE" : type.name();
        String rev = (revLabel == null || revLabel.isBlank()) ? "Rev.0" : revLabel.replace(' ', '_');
        return code + "_" + typeStr + "_" + sanitize(description) + "_" + rev
                + "." + extension(originalFilename);
    }
}