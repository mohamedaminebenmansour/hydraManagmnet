package tn.hydra.cash;

/**
 * V1.1 (R2, `39` §1): the type of money of a movement. Only REAL is income or cost; every balance shows
 * written − non-real = real. Kept apart from {@link MovementNature} (the expense category).
 * A transfer between our own pockets is always INTERNAL (also checked in the database, V66).
 */
public enum MoneyKind {
    REAL("Réel"),
    INTERNAL("Interne (entre nos comptes)"),
    LOAN("Prêt"),
    CAUTION("Caution"),
    ADVANCE("Avance à justifier"),
    RETENTION("Retenue"),
    PARTNER("Argent du partenaire"),
    ASSOCIATE("Argent de l'associé");

    private final String label;

    MoneyKind(String label) { this.label = label; }

    public String label() { return label; }

    /** Null or blank → null; unknown code → IllegalArgumentException (the caller turns it into a 400). */
    public static MoneyKind from(String code) {
        if (code == null || code.isBlank()) return null;
        return MoneyKind.valueOf(code.trim().toUpperCase());
    }

    /** The kind stored for a movement: TRANSFER → INTERNAL always; IN / OUT → the chosen kind, REAL by default. */
    public static MoneyKind forMovement(String movementType, MoneyKind requested) {
        if ("TRANSFER".equals(movementType)) return INTERNAL;
        return requested == null ? REAL : requested;
    }
}
