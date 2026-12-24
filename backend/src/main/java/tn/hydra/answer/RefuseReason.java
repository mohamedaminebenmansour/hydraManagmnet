package tn.hydra.answer;

import java.util.Arrays;

/**
 * T141 (docs/modules/field/refus.md, RF1): the usual reasons of a refusal. The phone knows each code and says it in the language of the person, with a
 * picture; a free text can only be shown as it was written.
 */
public enum RefuseReason {
    PHOTO_UNCLEAR("Photo illisible", true, false),
    QUANTITY("Quantité à revoir", true, false),
    ARTICLE("Mauvais article", true, false),
    PAPER_MISSING("Papier manquant", true, false),
    WRONG_SITE("Mauvais chantier", true, false),
    TICKETS_FIRST("Envoyez d'abord vos tickets", false, true),
    AMOUNT("Montant à revoir", true, true),
    ALREADY_SENT("Déjà envoyé", true, true),
    CALL("Appelez le bureau", true, true);

    /** Written in French in the entry, for the office, the exports and an older app. */
    public final String label;
    final boolean entry;
    final boolean money;

    RefuseReason(String label, boolean entry, boolean money) {
        this.label = label;
        this.entry = entry;
        this.money = money;
    }

    static RefuseReason of(String code) {
        return Arrays.stream(values()).filter(r -> r.name().equals(code)).findFirst().orElse(null);
    }

    /** What the person added after the reason of the list; everything when no reason was chosen. */
    public static String note(String code, String text) {
        RefuseReason r = of(code);
        if (r == null || text == null || !text.startsWith(r.label)) return text;
        String rest = text.substring(r.label.length());
        return rest.startsWith(SEPARATOR) ? rest.substring(SEPARATOR.length()) : null;
    }

    static final String SEPARATOR = " : ";
}
