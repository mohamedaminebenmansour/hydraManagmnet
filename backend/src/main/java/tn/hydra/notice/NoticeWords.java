package tn.hydra.notice;

import tn.hydra.home.HomeQuery;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * T81: the French words of the morning e-mail. The same words as the home page ({@code home-lines.ts}); {@code NoticeWordsTest}
 * fails when the two differ. MM5: no amount, no name of a person, a supplier or a chantier.
 */
final class NoticeWords {

    private record Word(String one, String many) {}

    /** One line of the e-mail: « Paiements à valider », 3, « 1 en retard ». */
    public record Line(String text, long count, String late) {}

    private static final Word OTHER = new Word("Demande à traiter", "Demandes à traiter");

    private static final Map<String, Word> WORDS = Map.ofEntries(
            word("CASH_MOVEMENT", "Paiement à valider", "Paiements à valider"),
            word("PURCHASE_ORDER", "Commande à valider", "Commandes à valider"),
            word("SITE_REQUEST", "Demande du chantier à décider", "Demandes du chantier à décider"),
            word("SITE_NEED", "Demande du chantier à servir", "Demandes du chantier à servir"),
            word("PROBLEM", "Problème ou tâche qui vous attend", "Problèmes et tâches qui vous attendent"),
            word("NEED_WHY", "Demande urgente à expliquer", "Demandes urgentes à expliquer"),
            word("VOICE", "Message du chantier à écouter", "Messages du chantier à écouter"),
            word("VOICE_REPLY", "Question du bureau sur votre message", "Questions du bureau sur vos messages"),
            word("BANK_APPROVAL", "Ligne de banque à valider", "Lignes de banque à valider"),
            word("MONEY_CHECK", "Argent reçu ou envoyé, à valider", "Opérations d'argent à valider"),
            word("ROLE_TO_NAME", "Personne qui valide, à confirmer", "Personnes qui valident, à confirmer"),
            word("MONEY_REQUEST", "Argent demandé par un chantier", "Demandes d'argent des chantiers"),
            word("PARTY_RIB", "RIB à valider", "RIB à valider"),
            word("PAY_ACCOUNT", "Compte bancaire d'un virement à vérifier", "Comptes bancaires de virements à vérifier"),
            word("CASH_GAP", "Écart de caisse à décider", "Écarts de caisse à décider"),
            word("CASH_TRANSIT", "Envoi d'argent à confirmer", "Envois d'argent à confirmer"),
            word("CASH_COUNT", "Caisse à compter", "Caisses à compter"),
            word("BOX_LEFT", "Caisse sans responsable : la personne est partie", "Caisses sans responsable : les personnes sont parties"),
            word("CASH_SIGN", "Comptage à signer", "Comptages à signer"),
            word("CASH_TO_FIX", "Paiement refusé, à corriger", "Paiements refusés, à corriger"),
            word("ORDER_TO_FIX", "Commande refusée, à corriger", "Commandes refusées, à corriger"),
            word("BANK_LINE", "Vieille ligne de banque à expliquer", "Vieilles lignes de banque à expliquer"),
            word("BANK_REVIEW", "Ligne de banque à vérifier", "Lignes de banque à vérifier"),
            word("SITE_ENTRY", "Saisie de terrain à vérifier", "Saisies de terrain à vérifier"),
            word("TICKET", "Signalement à valider", "Signalements à valider"),
            word("BILL_ISSUE", "Décompte du client à émettre", "Décomptes des clients à émettre"),
            word("BILL_FILE", "Décompte à déposer chez le client", "Décomptes à déposer chez les clients"),
            word("INVOICE_LATE", "Facture en retard de paiement", "Factures en retard de paiement"),
            word("INVOICE_WEEK", "Facture à payer sous 7 jours", "Factures à payer sous 7 jours"),
            word("BANK", "Ligne de banque à expliquer", "Lignes de banque à expliquer"),
            word("DELIVERY", "Livraison attendue", "Livraisons attendues"),
            word("MACHINE_DOWN", "Engin en panne", "Engins en panne"),
            word("DELIVERY_CONFIRM", "Livraison à confirmer", "Livraisons à confirmer"),
            word("DELIVERY_GAP", "Livraison incomplète, à réclamer", "Livraisons incomplètes, à réclamer"),
            word("FUEL_EXIT", "Gasoil sorti du dépôt, à confirmer", "Gasoil sorti du dépôt, à confirmer"),
            word("DELIVERY_SURPLUS", "Livré en trop, à décider", "Livraisons en trop, à décider"),
            word("DELIVERY_BACK", "Matériel à rendre au fournisseur", "Livraisons avec du matériel à rendre"),
            word("TICKET_FREE", "Problème signalé, sans responsable", "Problèmes signalés, sans responsable"),
            word("MY_TICKETS", "Signalement à traiter", "Signalements à traiter"),
            word("INVOICE_DRAFT", "Facture saisie, à valider", "Factures saisies, à valider"),
            word("TO_PRICE", "Livraison sans prix, à valoriser", "Livraisons sans prix, à valoriser"),
            word("SUB_START", "Sous-traitant : il manque des choses pour commencer", "Sous-traitants : il manque des choses pour commencer"),
            word("SUB_ATTACHMENT", "Attachement de sous-traitant à valider", "Attachements de sous-traitants à valider"),
            word("SUB_RETENTION", "Retenue d'un sous-traitant à rendre, à confirmer", "Retenues de sous-traitants à rendre, à confirmer"),
            word("SUB_CONTESTED", "Sous-traitant : ligne contestée à décider", "Sous-traitants : lignes contestées à décider"),
            word("SUB_DECIDE", "Sous-traitant : déduction à décider", "Sous-traitants : déductions à décider"),
            word("SUB_DAYS", "Sous-traitant : jours à ajouter à décider", "Sous-traitants : jours à ajouter à décider"),
            word("SUB_INVOICE", "Sous-traitant : facture à rattacher", "Sous-traitants : factures à rattacher"),
            word("MARKET_CHECK", "Marché client : quantités à vérifier", "Marchés clients : quantités à vérifier"),
            word("CONTRACT_DELAY", "Délai de marché : la fin approche ou est dépassée", "Délais de marché : la fin approche ou est dépassée"),
            word("ORDER_RESERVES", "Ordre de service à lire : réserves ou non", "Ordres de service à lire : réserves ou non"),
            word("STOP_TODO", "Arrêt de chantier à faire suivre au client", "Arrêts de chantier à faire suivre au client"),
            word("MONEY_TO_CLAIM", "Argent à réclamer à un client", "Sommes à réclamer aux clients"),
            word("EXTRA_PRICE", "Travail en plus sans prix", "Travaux en plus sans prix"),
            word("TROUBLE", "Souci dans HYDRA, à lire", "Soucis dans HYDRA, à lire"),
            word("SOUND_STUCK", "Voix du chantier qui ne va pas dans le stockage", "Voix du chantier qui ne vont pas dans le stockage"),
            word("PHONE_STUCK", "Téléphone de chantier où des saisies ne partent pas", "Téléphones de chantier où des saisies ne partent pas"),
            word("PHONE_SILENT", "Téléphone de chantier sans nouvelles", "Téléphones de chantier sans nouvelles"),
            word("SITE_TEST_CHECK", "Essai du chantier à vérifier", "Essais du chantier à vérifier"),
            word("SITE_TEST_BACK", "Essai à corriger", "Essais à corriger"),
            word("SITE_TEST_RESULT", "Résultat d'essai pas encore reçu", "Résultats d'essai pas encore reçus"),
            word("LETTER_ANSWER", "Courrier reçu, à répondre", "Courriers reçus, à répondre"),
            word("FOLDER_RIGHTS", "Accès aux dossiers, à accepter", "Accès aux dossiers, à accepter"),
            word("PAPER_ENDS", "Papier à renouveler", "Papiers à renouveler"),
            word("REMIND", "Relance à envoyer ou à refaire", "Relances à envoyer ou à refaire"),
            word("LETTER_CHASE", "Courrier envoyé, sans cachet ou sans réponse", "Courriers envoyés, sans cachet ou sans réponse"),
            word("CHECK_GAP", "Deux preuves : écart à régler", "Deux preuves : écarts à régler"),
            word("START_CHECK", "Solde de départ à vérifier", "Soldes de départ à vérifier"),
            word("TO_CLASS", "Dépense à classer par lot", "Dépenses à classer par lot"),
            word("STUCK", "Élément bloqué dans la société", "Éléments bloqués dans la société"),
            word("MONTH", "Mois à clôturer", "Mois à clôturer"),
            word("VOUCHER", "Bon de paiement à compléter", "Bons de paiement à compléter"));

    /** Their last day comes; it has not passed. */
    private static final Set<String> SOON = Set.of("ORDER_RESERVES");

    private NoticeWords() {}

    static Line line(HomeQuery.Line l) {
        Word w = WORDS.getOrDefault(l.code(), OTHER);
        String word = SOON.contains(l.code()) ? "à faire vite" : "en retard", late = l.late() <= 0 ? "" : l.late() == l.count() ? word : l.late() + " " + word;
        return new Line(l.count() > 1 ? w.many() : w.one(), l.count(), late);
    }

    static String subject(List<HomeQuery.Line> lines) {
        long all = lines.stream().mapToLong(HomeQuery.Line::count).sum();
        long late = lines.stream().filter(l -> !SOON.contains(l.code())).mapToLong(HomeQuery.Line::late).sum();
        return "HYDRA : " + (all == 1 ? "1 point vous attend" : all + " points vous attendent")
                + (late == 0 ? "" : late == all ? ", en retard" : ", dont " + late + " en retard");
    }

    /** Known codes, for the test that compares them with the screen. */
    static Map<String, List<String>> all() {
        return WORDS.entrySet().stream().collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> List.of(e.getValue().one(), e.getValue().many())));
    }

    private static Map.Entry<String, Word> word(String code, String one, String many) {
        return Map.entry(code, new Word(one, many));
    }
}
