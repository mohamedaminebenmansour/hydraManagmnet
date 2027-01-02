package tn.hydra.auth.support;

import java.util.Map;

import static java.util.Map.entry;

/** T201 (PS5): what the support read, in the words of the menu: « Caisses et opérations », not « /api/cash/movements/3f… ». SupportAccessTest asks that every address of the server has its word. */
final class SupportPlaces {

    /** Read by every page, by itself: it says nothing about what somebody looked at. */
    private static final String SILENT = "";

    private static final Map<String, String> WORDS = Map.ofEntries(
            entry("audit", "Historique"), entry("events", "Historique"), entry("history", "Historique"), entry("bank", "Banque"), entry("starting-balances", "Banque"), entry("blockers", "Qui bloque quoi"),
            entry("bons-livraison", "Livraisons"), entry("receptions", "Livraisons"), entry("cash", "Caisses et opérations"), entry("my-cash-boxes", "Caisses et opérations"), entry("chain", "De la commande au paiement"),
            entry("checks", "Contrôles du mois"), entry("periods", "Mois et validation"), entry("dossiers", "Mois et validation"), entry("month-papers", "Mois et validation"), entry("rock-prices", "Marchés clients"), entry("month-equal", "Mois et validation"), entry("claims", "Argent à réclamer"), entry("stops", "Arrêts et délais"),
            entry("company", "Entreprise et réglages"), entry("company-start", "Entreprise et réglages"), entry("controls", "Entreprise et réglages"), entry("folder-defaults", "Entreprise et réglages"), entry("delivery-settings", "Entreprise et réglages"), entry("modules", "Entreprise et réglages"),
            entry("notices", "Entreprise et réglages"), entry("size-circuit", "Entreprise et réglages"), entry("second-step", "Entreprise et réglages"), entry("reminders", "Entreprise et réglages"),
            entry("tax-rates", "Entreprise et réglages"), entry("purchase-taxes", "Entreprise et réglages"), entry("trial", "Entreprise et réglages"), entry("imports", "Reprise des données"),
            entry("contract-models", "Modèles de contrats"), entry("controle", "Contrôle de la caisse Excel"), entry("costs", "Coûts"), entry("evidence", "Preuves"), entry("documents", "Documents"), entry("tags", "Documents"),
            entry("extra-works", "Travaux en plus"), entry("factures", "Factures reçues"), entry("payables", "À payer"), entry("field-entries", "Envois du terrain"), entry("home", "Accueil"), entry("find", "Recherche"),
            entry("item-needs", "Besoins"), entry("material-approvals", "Agréments"), entry("site-requests", "Besoins"), entry("item-settings", "Catalogue d'articles"), entry("items", "Catalogue d'articles"), entry("letters", "Courriers"), entry("dated-papers", "Papiers à renouveler"),
            entry("machines", "Engins et gasoil"), entry("market-certificates", "Marchés clients"), entry("markets", "Marchés clients"), entry("me", "Accueil"), entry("my-actions", SILENT), entry("auth", SILENT),
            entry("system", SILENT), entry("mobile", "Application du téléphone"), entry("phones", "Application du téléphone"), entry("parties", "Fournisseurs et tiers"), entry("party-ribs", "Fournisseurs et tiers"),
            entry("price-requests", "Demandes de prix"), entry("quotes", "Demandes de prix"), entry("process", "Validations et circuits"), entry("processes", "Validations et circuits"), entry("projects", "Chantiers"),
            entry("sites", "Chantiers"), entry("purchase-orders", "Bons de commande"), entry("quality", "Essais"), entry("site-tests", "Essais"), entry("roles", "Personnes et droits"), entry("users", "Personnes et droits"), entry("work-left", "Personnes et droits"),
            entry("site-days", "Fiches du jour"), entry("site-teams", "Équipes"), entry("workforce", "Équipes"), entry("crew", "Pointage"), entry("site-week", "La semaine"), entry("places", "Avancement"), entry("site-meetings", "Réunion de chantier"), entry("stock", "Stock"), entry("subcontracts", "Sous-traitants"), entry("sub-accounts", "Sous-traitants"), entry("sub-proposals", "Fiches du jour"), entry("warnings", "Accueil"), entry("sub", SILENT), entry("tickets", "Tickets"),
            entry("troubles", "Soucis signalés"), entry("voices", "Messages vocaux"), entry("withholdings", "Retenues à la source"));

    private SupportPlaces() { }

    static boolean knows(String address) { return WORDS.containsKey(part(address)); }

    /** null: nothing to note. */
    static String of(String address) {
        String word = WORDS.getOrDefault(part(address), "Autre page");
        return word.equals(SILENT) ? null : word;
    }

    /** « cash » in « /api/cash/movements ». */
    private static String part(String address) {
        String[] parts = address.split("/");
        return parts.length > 2 ? parts[2] : "";
    }
}
