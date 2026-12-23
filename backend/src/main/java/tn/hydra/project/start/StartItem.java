package tn.hydra.project.start;

import java.util.List;

/** T62 (docs/modules/project/dossier-de-depart.md DD1): what a chantier needs to give right figures, in the order of the work, and the rights that complete it (one is enough). */
public enum StartItem {

    IDENTITY("PROJECT_WRITE"),
    TEAM("PROJECT_ASSIGN", "PROJECT_WRITE"),
    VISAS("PROJECT_ASSIGN", "PROJECT_WRITE"),
    BORDEREAU("PROJECT_WRITE"),
    MARKET("MARKET_WRITE"),
    OPENING_MARKET("MARKET_ISSUE"),
    OPENING_SUB("SUBCONTRACT_VALIDATE"),
    CASH("CASH_POT_MANAGE");

    private final List<String> permissions;

    StartItem(String... permissions) { this.permissions = List.of(permissions); }

    List<String> permissions() { return permissions; }
}
