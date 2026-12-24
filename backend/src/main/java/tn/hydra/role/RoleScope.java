package tn.hydra.role;

import tn.hydra.common.BusinessRuleException;

/**
 * Which chantiers a role opens (D133, D271): every chantier of the company, or only those where the person is a member.
 * The rows are chosen in SQL by {@code hydra_sees_project}; here only the words and the choice.
 */
public enum RoleScope {

    ALL("Toute la société"),
    ASSIGNED("Chantiers affectés");

    private final String label;

    RoleScope(String label) { this.label = label; }

    public String label() { return label; }

    /** The scope of the table. Unknown reads as the narrow one. */
    static RoleScope stored(Object value) { return "ALL".equals(value) ? ALL : ASSIGNED; }

    /** The scope asked by a screen; {@code absent} when it says nothing. */
    static RoleScope asked(String value, RoleScope absent) {
        if (value == null || value.isBlank()) return absent;
        for (RoleScope s : values()) if (s.name().equals(value)) return s;
        throw new BusinessRuleException("UNKNOWN_SCOPE", "Choisissez « Toute la société » ou « Chantiers affectés ».");
    }

    /** What the change does, said before it is saved. */
    static String impact(RoleScope before, RoleScope after, int people, int withoutSite) {
        String text = "Ce rôle passe de « " + before.label + " » à « " + after.label + " ». "
                + (people == 1 ? "1 personne est concernée." : people + " personnes sont concernées.");
        if (after == ALL) return text + (people == 1 ? " Elle verra" : " Elles verront") + " tous les chantiers de la société.";
        if (withoutSite == 0) return text;
        return text + (withoutSite == 1 ? " 1 n'est affectée à aucun chantier : elle ne verra plus" : " " + withoutSite + " ne sont affectées à aucun chantier : elles ne verront plus") + " aucun chantier.";
    }
}
