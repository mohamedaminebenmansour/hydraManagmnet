package tn.hydra.answer;

import tn.hydra.exception.BadRequestException;

/** T141 (docs/modules/field/refus.md): what the office answers when it refuses. code: a reason of the list; reason: its own words; voice: a recording. One of the first two is needed. */
public record Refusal(String code, String reason, byte[] voice) {

    /** To = what is refused, because an article cannot be wrong in a request of money. */
    public enum To { ENTRY, MONEY }

    private static final int MAX = 500;

    /** The French text kept in the entry: « Photo illisible : la date manque ». */
    public String text(To to) {
        RefuseReason r = code == null ? null : RefuseReason.of(code);
        if (code != null && (r == null || !(to == To.ENTRY ? r.entry : r.money))) throw new BadRequestException("REASON_UNKNOWN", "Choisissez une raison de la liste.");
        String own = reason == null || reason.isBlank() ? null : reason.trim();
        if (r == null && own == null) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi : la personne sur le chantier doit pouvoir corriger.");
        String text = r == null ? own : own == null ? r.label : r.label + RefuseReason.SEPARATOR + own;
        if (text.length() > MAX) throw new BadRequestException("REASON_TOO_LONG", "La raison est trop longue (" + MAX + " lettres au plus). Dites-la avec la voix.");
        return text;
    }
}
