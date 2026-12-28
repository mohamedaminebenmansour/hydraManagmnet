package tn.hydra.process.run;

import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.util.Objects;
import java.util.UUID;

/** Who may give an approval to whom (D351): the gérant names whom he wants; the others never give the place of the gérant, and never name themselves. */
public final class Naming {

    private Naming() {}

    static final String GERANT = "OWNER";

    static boolean gerant(AppUser me) { return Boolean.TRUE.equals(me.getIsOwner()); }

    static BusinessRuleException gerantOnly() {
        return new BusinessRuleException("GERANT_ONLY", "Cette étape est celle du gérant : lui seul la confie à une autre personne.");
    }

    /** The place of the gérant is given by the gérant. */
    static void place(AppUser me, String role) {
        if (!gerant(me) && GERANT.equalsIgnoreCase(role == null ? null : role.trim())) throw gerantOnly();
    }

    /** Nobody names themselves, as the person or as the replacement. */
    static void other(AppUser me, UUID person) {
        if (!gerant(me) && Objects.equals(me.getId(), person)) {
            throw new BusinessRuleException("NOT_ONESELF", "Vous ne pouvez pas vous nommer vous-même : le gérant ou un autre administrateur du chantier le fait.");
        }
    }
}
