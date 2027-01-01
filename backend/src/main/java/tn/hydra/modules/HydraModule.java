package tn.hydra.modules;

import java.util.List;

/**
 * T411 (docs/modules/organization/modules.md): what a company may switch off. The rights and the lines of « À faire » of each one are in the table module_part (V235), read by SQL too.
 * A module starts with {@code /api/…}: these addresses belong to it alone, so the refusal says its name. An address shared by two modules is not here: its rights decide.
 */
public enum HydraModule {
    SITE("Terrain", "Le téléphone du chantier, les saisies, les fiches du jour, l'avancement, la semaine, les messages.",
            "Le téléphone n'aura plus rien à envoyer, sauf un problème.",
            "field-entries", "site-days", "site-week", "site-meetings", "site-requests", "site-teams", "crew", "workforce", "voices", "places"),
    TICKET("Signalements", "Les problèmes, les réserves et les tâches, avec la personne qui les a.", "« Problème » disparaît du téléphone.", "tickets"),
    MACHINE("Engins", "Les engins, leurs pannes, leurs papiers et leur gasoil.", "Les heures des engins restent dans les fiches du jour.", "machines"),
    QUALITY("Essais", "Les essais du chantier et leurs procès-verbaux.", "Les essais ne se notent plus, ni au bureau ni sur place.", "quality", "site-tests"),
    LETTER("Courriers et papiers", "Les courriers numérotés et les papiers à renouveler.", "Les dates de fin des papiers ne se voient plus.", "letters", "dated-papers"),
    MARKET("Marchés clients", "Le marché, les décomptes, les arrêts, les travaux en plus, l'argent à réclamer.", "Les décomptes ne se font plus dans HYDRA.",
            "markets", "market-certificates", "claims", "extra-works", "stops"),
    SUBCONTRACT("Sous-traitants", "Les contrats, les attachements, ce qui reste à payer à chacun.", "Les attachements ne se font plus dans HYDRA.", "subcontracts", "contract-models", "sub", "sub-accounts", "sub-proposals"),
    PURCHASE("Achats et factures", "Les devis, les commandes et les factures des fournisseurs.", "Les commandes et les factures ne se saisissent plus dans HYDRA.",
            "purchase-orders", "factures", "quotes", "price-requests", "material-approvals", "item-needs"),
    STOCK("Stock", "Les livraisons, les entrées, les sorties et ce qui est chez chacun.", "Les livraisons acceptées restent enregistrées, mais le stock ne se voit plus.", "stock", "bons-livraison"),
    CASH("Argent", "Les caisses, la banque, les paiements, les bons, la clôture du mois.", "Plus aucun paiement ne se demande ni ne se valide dans HYDRA.",
            "cash", "bank", "payables", "party-ribs", "withholdings", "periods", "starting-balances", "my-cash-boxes"),
    COST("Coûts", "Les dépenses de chaque lot et de chaque article.", "La page « Coûts » et l'imputation des dépenses disparaissent.", "costs"),
    CONTROLE("Ancien Excel de caisse", "L'archive de l'Excel d'avant HYDRA, et son contrôle.", "L'archive ne s'ouvre plus.", "controle");

    public final String label, holds, loses;
    private final List<String> doors;

    HydraModule(String label, String holds, String loses, String... doors) {
        this.label = label;
        this.holds = holds;
        this.loses = loses;
        this.doors = List.of(doors);
    }

    /** Used by pages of other modules too: the names of the articles in an order, the page of a chantier. What they show still follows the rights. */
    private static final List<String> SHARED = List.of("/api/stock/items", "/api/cash/insight/dashboard/projects/");

    /** The module that owns this address alone, or null. */
    static HydraModule of(String path) {
        if (!path.startsWith("/api/") || SHARED.stream().anyMatch(s -> s.endsWith("/") ? path.startsWith(s) : path.equals(s))) return null;
        int end = path.indexOf('/', 5);
        String first = end < 0 ? path.substring(5) : path.substring(5, end);
        for (HydraModule m : values()) if (m.doors.contains(first)) return m;
        return null;
    }
}
