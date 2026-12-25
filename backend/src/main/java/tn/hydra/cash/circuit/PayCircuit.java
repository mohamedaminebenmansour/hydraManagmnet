package tn.hydra.cash.circuit;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The three ready circuits (DP-C). financeUpTo: finance alone; ownerAbove: the gérant too. Between the two: the chantier says the work is done, then finance.
 * Pure: the steps, in order, for one part of the amounts.
 */
public enum PayCircuit {
    SOUPLE("Souple", "Peu de personnes au bureau. La finance paie seule, le gérant décide des gros montants.", 5000, 5000),
    EQUILIBREE("Équilibrée", "Le chantier dit que le travail est fait, la finance vérifie, le gérant décide des gros montants.", 1000, 10000),
    STRICTE("Stricte", "Le chantier répond de chaque paiement, le gérant voit presque tout.", 0, 1000);

    /** key: DRAFT and POST prepare and execute, SERVICE says the work is there; only APPROVE is an approval in the sense of D135. */
    public record Step(String key, String name, String role) {}

    static final Step SERVICE = new Step("SERVICE", "Dire que le travail est fait", "CHEF_PROJET");
    static final Step CHECK = new Step("DRAFT", "Contrôler le dossier de paiement", "FINANCE");
    static final Step OWNER = new Step("APPROVE", "Approuver le paiement", "OWNER");
    static final Step PAID = new Step("POST", "Confirmer le paiement fait", "FINANCE");
    static final Step CHECK_AND_PAY = new Step("POST", "Contrôler et payer", "FINANCE");

    /** SMALL: finance alone. MIDDLE: chantier and finance. LARGE: the gérant too. */
    public enum Part { SMALL, MIDDLE, LARGE }

    public final String label;
    public final String help;
    public final BigDecimal financeUpTo;
    public final BigDecimal ownerAbove;

    PayCircuit(String label, String help, int financeUpTo, int ownerAbove) {
        this.label = label;
        this.help = help;
        this.financeUpTo = BigDecimal.valueOf(financeUpTo);
        this.ownerAbove = BigDecimal.valueOf(ownerAbove);
    }

    public List<Step> steps(Part part) {
        List<Step> out = new ArrayList<>();
        if (part == Part.SMALL) return List.of(CHECK_AND_PAY);
        if (this != SOUPLE) out.add(SERVICE);
        out.addAll(part == Part.MIDDLE ? List.of(CHECK_AND_PAY) : List.of(CHECK, OWNER, PAID));
        return out;
    }

    /** A part nobody can fall into is not written: « Souple » has no middle, « Stricte » no small one. */
    public static List<Part> parts(BigDecimal financeUpTo, BigDecimal ownerAbove) {
        List<Part> out = new ArrayList<>();
        if (financeUpTo.signum() > 0) out.add(Part.SMALL);
        if (ownerAbove.compareTo(financeUpTo) > 0) out.add(Part.MIDDLE);
        out.add(Part.LARGE);
        return out;
    }

    public static Part part(BigDecimal total, BigDecimal financeUpTo, BigDecimal ownerAbove) {
        return total.compareTo(financeUpTo) <= 0 ? Part.SMALL : total.compareTo(ownerAbove) <= 0 ? Part.MIDDLE : Part.LARGE;
    }
}
