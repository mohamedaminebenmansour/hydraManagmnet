package tn.hydra.guard;

import static tn.hydra.guard.Control.Mode.BLOCK;
import static tn.hydra.guard.Control.Mode.REASON;
import static tn.hydra.guard.Control.Mode.SECOND;
import static tn.hydra.guard.Control.Mode.WARN;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import tn.hydra.guard.Control.Mode;

/**
 * T433 (docs/modules/platform/controles.md CT8 to CT10): three ready sets for a small, a medium and a large company. A set speaks only of the checks written here: the others keep what the
 * company chose, and amounts and limits never change. The size of the first day ({@code SizePlan}) stays softer: nobody knows yet what the checks will say. Here the gérant reads the last 30 days first.
 */
enum ControlSet {
    PETITE("Petite entreprise", "Le gérant et une ou deux personnes au bureau."),
    MOYENNE("Entreprise moyenne", "Un chef de projet demande, une autre personne paie."),
    GRANDE("Grande entreprise", "Celui qui demande, celui qui accepte et celui qui paie sont trois personnes.");

    final String label;
    final String who;

    ControlSet(String label, String who) {
        this.label = label;
        this.who = who;
    }

    /** One line: small, medium, large. */
    private static final Map<Control, Mode[]> LINES = new EnumMap<>(Control.class);

    private static void line(Control c, Mode small, Mode medium, Mode large) { LINES.put(c, new Mode[] {small, medium, large}); }

    static {
        line(Control.PAY_SAME, REASON, REASON, REASON);
        line(Control.PAY_OVER_DUE, REASON, REASON, REASON);
        line(Control.PAY_CHEQUE, REASON, REASON, BLOCK);
        line(Control.PAY_OTHER_PERSON, WARN, REASON, REASON);
        line(Control.PAY_NO_PAPER, WARN, REASON, REASON);
        line(Control.PAY_ALONE, WARN, REASON, BLOCK);
        line(Control.PAY_CASH, WARN, REASON, REASON);
        line(Control.PAY_ACCOUNT, REASON, SECOND, SECOND);
        line(Control.PAY_CREDIT, REASON, REASON, REASON);
        line(Control.IN_SAME, REASON, REASON, REASON);
        line(Control.PAY_HAND_PHOTO, WARN, WARN, REASON);
        line(Control.PAY_ENDED_PAPER, WARN, WARN, REASON);
        line(Control.SUB_OVER, REASON, SECOND, SECOND);
        line(Control.SUB_NOT_SIGNED, WARN, REASON, REASON);
        line(Control.SUB_CONTESTED, WARN, REASON, REASON);
        line(Control.SUB_RETENTION_FREE, BLOCK, BLOCK, BLOCK);
        line(Control.SUB_RETENTION_GERANT, SECOND, SECOND, SECOND);
        line(Control.SUB_NO_INVOICE, WARN, WARN, REASON);
        line(Control.SUB_MATERIAL_LEFT, WARN, WARN, REASON);
        line(Control.ORDER_DUPLICATE, WARN, REASON, REASON);
        line(Control.ORDER_APPROVER, WARN, REASON, REASON);
        line(Control.ORDER_SUPPLIER, WARN, WARN, REASON);
        line(Control.ORDER_PRICE, WARN, WARN, REASON);
        line(Control.ORDER_OVER_MARKET, WARN, WARN, REASON);
        line(Control.ORDER_NOT_AGREED, WARN, WARN, REASON);
        line(Control.DELIVERY_INVOICED, WARN, WARN, REASON);
        line(Control.INVOICE_CLOSED_MONTH, WARN, WARN, REASON);
        line(Control.SIGNED_DIFFERENT, WARN, WARN, REASON);
    }

    Map<Control, Mode> modes() {
        Map<Control, Mode> out = new EnumMap<>(Control.class);
        LINES.forEach((c, m) -> out.put(c, m[ordinal()]));
        return out;
    }

    /** CT10: the checks for which a word of warning is not enough, the most useful first, and why. */
    static final Map<Control, String> ADVICE;

    static {
        Map<Control, String> a = new LinkedHashMap<>();
        a.put(Control.PAY_SAME, "un paiement fait deux fois revient rarement.");
        a.put(Control.PAY_OVER_DUE, "ce qui part en trop se rattrape sur un travail qui n'existe pas encore.");
        a.put(Control.PAY_CHEQUE, "un chèque ne paie qu'une fois.");
        a.put(Control.PAY_OTHER_PERSON, "sans son accord écrit, il peut réclamer une deuxième fois.");
        a.put(Control.PAY_NO_PAPER, "dans trois mois, personne ne saura pourquoi.");
        a.put(Control.SUB_CONTESTED, "il dit non à une ligne : répondez avant de payer.");
        ADVICE = Collections.unmodifiableMap(a);
    }
}
