package tn.hydra.guard;

import java.math.BigDecimal;

/**
 * The checks made before an action (docs/modules/platform/controles.md CT1). Each one has a value of the first day here; the company changes it on
 * « Entreprise », tab « Contrôles ». A new check = one line here, and the module that knows the facts gives its {@link ControlGate.Found}.
 */
public enum Control {

    TEST_MISSING(Group.BILL, "Essai manquant", "Des travaux facturés n'ont pas de PV d'essai conforme pour toute leur quantité.", Mode.WARN),
    ATTACHMENT_UNSIGNED(Group.BILL, "Attachement non signé", "Le décompte part sans attachement signé par le client.", Mode.WARN),
    SIGNED_DIFFERENT(Group.BILL, "Quantité différente du papier signé", "Le cumul du décompte n'est pas celui que le client a signé.", Mode.WARN),
    SIGNED_OTHER_NAME(Group.BILL, "Signé au nom d'une autre entreprise", "Le papier n'est ni à votre raison sociale ni au nom d'un de vos groupements.", Mode.WARN),
    BILL_OVER(Group.BILL, "Plus que le marché", "Le cumul d'un article dépasse de beaucoup la quantité du marché.", Mode.REASON, "Dépassement accepté", "%", new BigDecimal("20")),
    BILL_ABOVE_SITE(Group.BILL, "Plus que le chantier", "Le cumul d'un article dépasse de beaucoup ce que le chantier a accepté.", Mode.REASON, "Écart accepté", "%", new BigDecimal("20")),
    BILL_AFTER_ACCEPTANCE(Group.BILL, "Travaux après la réception", "Un décompte ajoute des travaux alors que sa période finit après la réception provisoire.", Mode.REASON),

    SUB_OVER(Group.SUB, "Plus que le contrat", "Le cumul d'une ligne dépasse de beaucoup la quantité du contrat : souvent un zéro de trop. Rien ne compte avant la réponse.", Mode.SECOND, "Dépassement accepté", "%", new BigDecimal("20")),
    SUB_ABOVE_SITE(Group.SUB, "Plus que le chantier", "Le travail d'un sous-traitant dépasse de beaucoup ce que le chantier a accepté.", Mode.REASON, "Écart accepté", "%", new BigDecimal("20")),
    SUB_NOT_READY(Group.SUB, "Commence sans tout avoir", "Avant son premier attachement : le contrat signé scanné, ses réponses, qui apporte quoi, ou sa garantie manquent.", Mode.WARN, "Prévenir avant le début", "jours",
            new BigDecimal("7")),
    SUB_TEXT_HOLES(Group.SUB, "Contrat fait avec des blancs", "Le texte d'un contrat est fait alors que des réponses manquent encore : elles restent « à compléter ».", Mode.WARN),
    SUB_NOT_SIGNED(Group.SUB, "Contrat pas signé", "Le travail d'un sous-traitant est validé avant son contrat signé.", Mode.WARN),
    SUB_APPROVAL(Group.SUB, "Accord de l'acheteur public", "L'acheteur public n'a pas encore accepté ce sous-traitant, ou personne n'a dit s'il le faut.", Mode.WARN),
    SUB_CLAUSES(Group.SUB, "Clauses absentes", "Une clause de votre liste n'est pas dans le contrat.", Mode.WARN),
    SUB_PAYEE_CERTIFIES(Group.SUB, "Celui qui est payé certifie", "La personne qui valide ou saisit le travail est celle que ce contrat paie.", Mode.BLOCK),
    SUB_PRICE_RULE(Group.SUB, "Prix du sous-traitant", "Un prix dépasse la règle du contrat (prix du marché moins x %), ou le prix du client.", Mode.WARN, "Écart accepté", "%", BigDecimal.ZERO),

    SUB_FACTS_OPEN(Group.SUB, "Contrat signé avec des questions ouvertes", "Au moment de signer : le contrat ne dit rien sur un point important, ou personne n'a recopié ce qu'il dit.", Mode.WARN),
    SUB_FACT_SELF_READ(Group.SUB, "Saisi et relu par la même personne", "La personne qui a recopié une réponse du contrat qui change de l'argent la relit elle-même.", Mode.WARN),
    SUB_ACCEPTS(Group.SUB, "Accord d'une autre partie sur l'attachement", "Le contrat du sous-traitant demande que le bureau de contrôle ou le client accepte l'attachement.", Mode.WARN),
    SUB_PAPERS_DUE(Group.SUB, "Papiers dus avec chaque paiement", "Avant un paiement : le contrat du sous-traitant demande des papiers avec chaque paiement.", Mode.WARN),
    SUB_BEFORE_CLIENT(Group.SUB, "Payer avant le client", "Avant un paiement : le contrat dit qu'une part se paie après le paiement du client, et il n'a pas encore payé.", Mode.WARN),
    SUB_INVOICE_GAP(Group.SUB, "Facture différente de la situation", "La facture d'un sous-traitant ne dit pas le montant des situations qu'elle couvre.", Mode.REASON, "Écart accepté", "%", BigDecimal.ONE),
    SUB_NO_INVOICE(Group.SUB, "Payer sans la facture", "Un paiement à un sous-traitant couvre un travail dont la facture n'est pas arrivée.", Mode.WARN),
    SUB_GUARANTEE(Group.SUB, "Payer sans réponse sur la garantie", "Avant un paiement : personne n'a dit s'il y a une garantie, ou elle est manquante ou finie.", Mode.WARN),
    SUB_WORKERS_PAID(Group.SUB, "Ses ouvriers sont-ils payés ?", "Avant un paiement : personne n'a dit que ses ouvriers sont payés pour une situation, ou ils ne le sont pas.", Mode.WARN),
    SUB_CONTESTED(Group.SUB, "Il conteste une ligne", "Avant un paiement : le sous-traitant conteste une ligne de son relevé et personne n'a décidé.", Mode.WARN),
    SUB_NOT_ANSWERED(Group.SUB, "Relevé sans réponse", "Avant un paiement : le sous-traitant n'a pas dit oui à son relevé, ou son compte a changé depuis.", Mode.WARN),
    SUB_RETENTION_FREE(Group.SUB, "Retenue rendue sans papier", "La retenue de garantie est libérée sans le numéro du PV de réception et son fichier, ni caution bancaire.", Mode.BLOCK),
    SUB_RETENTION_GERANT(Group.SUB, "Retenue rendue sans le gérant", "Une personne demande de rendre la retenue de garantie. « Deuxième personne » : le gérant confirme dans « À faire », et rien n'est dû avant.", Mode.SECOND),
    SUB_MATERIAL_LEFT(Group.SUB, "Matériel pas expliqué", "Avant un paiement : le sous-traitant a reçu plus de matériel qu'il n'en a posé ou rendu.", Mode.WARN, "Écart accepté", "%", new BigDecimal("2")),

    ORDER_SUPPLIER(Group.ORDER, "Commande sans fournisseur", "Le bon de commande part sans fournisseur.", Mode.WARN),
    ORDER_PRICE(Group.ORDER, "Ligne sans prix", "Une ligne du bon de commande n'a pas de prix.", Mode.WARN),
    ORDER_APPROVER(Group.ORDER, "Commande sans visa", "Aucun circuit de visa ne s'applique à cette commande : personne d'autre ne la voit avant qu'elle parte.", Mode.WARN,
            new BigDecimal("1000")),
    ORDER_DUPLICATE(Group.ORDER, "Commande en double", "La même quantité du même article est déjà commandée pour ce chantier.", Mode.WARN, "Chercher sur", "jours", new BigDecimal("30")),
    ORDER_OVER_MARKET(Group.ORDER, "Plus que le besoin du chantier", "Le total commandé dépasse ce qu'il faut pour les quantités du marché.", Mode.WARN, "Dépassement accepté", "%", BigDecimal.ZERO),
    ORDER_PAST_DATE(Group.ORDER, "Livraison dans le passé", "La date de livraison prévue est déjà passée quand la commande part.", Mode.WARN),
    ORDER_NOT_AGREED(Group.ORDER, "Matériel pas accepté par le client", "Une ligne commande un matériel montré au client, et il ne l'a pas encore accepté.", Mode.WARN),
    DELIVERY_INVOICED(Group.ORDER, "Réception annulée après la facture", "Une réception s'annule alors que la facture du fournisseur est déjà validée sur la même commande.", Mode.WARN),

    INVOICE_CLOSED_MONTH(Group.INVOICE, "Facture d'un mois clôturé", "La facture d'un fournisseur porte la date d'un mois déjà clôturé, pour l'entreprise ou pour le chantier.", Mode.WARN),

    DELIVERY_TO_CONFIRM(Group.INVOICE, "Livraison pas confirmée", "La facture paie une livraison que seul le sous-traitant a signée : personne de chez vous ne l'a confirmée.", Mode.REASON),

    MACHINE_HOURS(Group.INVOICE, "Heures d'engin pas sur les fiches", "La facture d'un engin loué compte plus d'heures que les fiches du jour.", Mode.REASON, "Écart accepté", "h", BigDecimal.ZERO),
    MACHINE_NOT_NAMED(Group.INVOICE, "Engin loué pas nommé", "Le fournisseur vous loue un engin et la facture ne dit pas lequel, ni combien d'heures.", Mode.WARN),

    PAY_SAME(Group.PAY, "Paiement qui ressemble à un autre", "Même bénéficiaire et même montant, à quelques jours près.", Mode.WARN, "Chercher sur", "jours", new BigDecimal("7")),
    PAY_CHEQUE(Group.PAY, "Chèque déjà utilisé", "Un autre paiement du même compte porte déjà ce numéro de chèque, pour une autre personne ou un autre jour.", Mode.REASON),
    PAY_PAPER(Group.PAY, "N° de bon papier déjà écrit", "Un autre paiement porte déjà ce numéro de bon papier : sur le même chantier, ou pour la même personne ou le même montant.", Mode.WARN),
    THOUSAND(Group.PAY, "Dinars ou millimes", "Un montant est bien plus grand que d'habitude, et redevient normal divisé par mille : 20 000 au lieu de 20.", Mode.WARN, "À partir de", "fois l'habitude", new BigDecimal("5")),
    PAY_ENDED_PAPER(Group.PAY, "Papier fini", "Avant un paiement : un papier de ce fournisseur ou de ce sous-traitant est fini (assurance, attestation fiscale, CNSS…). Il se renouvelle dans « Papiers à renouveler ».", Mode.WARN),
    PAY_OVER_DUE(Group.PAY, "Plus que ce qui lui reste dû", "Avant de payer un sous-traitant : le montant dépasse le reste de son compte, et ce n'est pas une avance.", Mode.WARN),
    PAY_NO_PAPER(Group.PAY, "Aucun papier derrière le paiement", "Ni facture, ni commande, ni livraison, ni photo, et personne n'a écrit pourquoi.", Mode.WARN),
    PAY_OTHER_PERSON(Group.PAY, "Payé à une autre personne", "L'argent part chez une personne et compte sur le compte d'un sous-traitant. Il faut son accord écrit.", Mode.WARN),
    PAY_ALONE(Group.PAY, "Une seule personne du début à la fin", "La même personne a demandé, approuvé et payé. « Demander un motif » lit le mot écrit au moment d'approuver.", Mode.WARN),
    PAY_HAND_PHOTO(Group.PAY, "Bon écrit à la main sans sa photo", "Votre entreprise écrit ses bons elle-même : le numéro est tapé, et la photo ou le PDF du papier n'est pas joint.", Mode.WARN),
    PAY_CREDIT(Group.PAY, "Avoir pas encore déduit", "Ce fournisseur a fait un avoir, et il est encore en brouillon : le paiement ne le compte pas.", Mode.WARN),
    IN_SAME(Group.PAY, "Encaissement en double", "Le même client a déjà versé le même montant, à quelques jours près.", Mode.WARN, "Chercher sur", "jours", new BigDecimal("30")),
    PAY_ACCOUNT(Group.PAY, "Compte bancaire pas sûr", "Un virement part vers un RIB que personne d'autre n'a validé, ou changé depuis peu. « Deuxième personne » : elle vérifie le compte avant que l'argent parte. Espèces et chèques : rien.", Mode.SECOND,
            "RIB changé depuis moins de", "jours", new BigDecimal("15")),
    PAY_CASH(Group.PAY, "Trop d'espèces", "Le total payé en espèces sur une facture atteint la limite de votre entreprise.", Mode.WARN),

    SITE_OVER(Group.SITE, "Plus que le bordereau", "La quantité acceptée dépasse de beaucoup celle du bordereau : souvent un zéro de trop.", Mode.REASON, "Dépassement accepté", "%", new BigDecimal("20")),
    SITE_TWICE(Group.SITE, "Saisie déjà faite", "Le même jour, une autre saisie du chantier dit la même chose.", Mode.WARN),

    SITE_PLACE(Group.SITE, "Quantité et endroit", "Le même article est déjà compté sans son endroit, ou au même endroit sous une autre étape, ou il y a plus de mètres que l'endroit. Personne ne peut dire si c'est le même travail.", Mode.REASON, "Chercher sur", "jours", new BigDecimal("60")),

    SITE_STRETCH(Group.SITE, "Écart avec le chantier", "Sur une ligne, la quantité acceptée n'est pas celle que le chantier a dite, ou celle que le plan donne.", Mode.REASON, "Écart accepté", "%", new BigDecimal("5")),

    ROCK_SELF(Group.SITE, "Rocher : mesurer et répondre", "La personne qui a mesuré un rocher écrit elle-même la réponse du client. Le gérant le peut toujours. Petite entreprise : choisissez « avec une raison ».", Mode.BLOCK),

    SITE_SELF(Group.SITE, "Vérifier sa propre saisie", "La personne qui a envoyé une quantité, une livraison ou un ticket l'accepte elle-même. Le gérant le peut toujours, et c'est écrit dans l'historique.", Mode.BLOCK),

    MONTH_DELIVERY(Group.MONTH, "Livraison sans facture", "Une livraison du mois n'a pas de facture validée.", Mode.WARN),
    MONTH_ATTACHMENT(Group.MONTH, "Attachement pas validé", "L'attachement d'un sous-traitant, qui finit dans le mois, est encore en brouillon.", Mode.WARN),
    MONTH_MESSAGE(Group.MONTH, "Message pas fini", "Un message du chantier dit dans le mois n'est pas encore terminé.", Mode.WARN),
    MONTH_EXCEL(Group.MONTH, "Écart avec votre Excel", "Un écart entre HYDRA et votre Excel n'a pas de nom.", Mode.WARN),
    FUEL_GAP(Group.MONTH, "Gasoil à expliquer", "Un engin a reçu plus de litres que ses heures n'en demandent, ou des litres sortis du dépôt ne sont sur aucune fiche.", Mode.WARN, "Écart accepté", "%", new BigDecimal("20")),

    STOCK_LOW(Group.WATCH, "Stock bientôt fini", "Au rythme des 30 derniers jours, un article du dépôt d'un chantier sera fini dans moins de jours que cela. Rien n'est dit s'il est déjà demandé ou commandé.", Mode.WARN, "Prévenir à moins de", "jours", new BigDecimal("5")),
    MACHINE_SILENT(Group.WATCH, "Engin sans nouvelle", "Un engin n'est plus sur aucune fiche du jour, alors que son chantier en écrit encore.", Mode.WARN, "Prévenir après", "jours", new BigDecimal("7"));

    /** WATCH (T385): said on « Accueil » and in « Gestion », before nothing. */
    public enum Group { BILL, SUB, ORDER, INVOICE, PAY, SITE, MONTH, WATCH }

    /** OFF: nothing is said. WARN: said, and recorded if the person goes on. REASON: a reason is needed. SECOND (T442): a reason, and another person confirms; the gérant may confirm alone. BLOCK: refused. */
    public enum Mode { OFF, WARN, REASON, SECOND, BLOCK }

    /** CT11: the module of this control knows how to wait for a second person. */
    public boolean maySecond() { return this == SUB_OVER || this == SUB_RETENTION_GERANT || this == PAY_ACCOUNT; }

    /** Its name in French, for a page that is not the settings (T159). */
    public String words() { return label; }

    /** What a company has before it changes anything. */
    public Mode firstDay() { return mode; }

    /** T338 (MI2), T324: the questions about a thousand and about a paper number never stop anything either. T166 (D281): questions for the company's adviser. HYDRA reminds, it never stops a payment for them, whatever the settings. */
    public boolean warnOnly() { return this == SUB_GUARANTEE || this == SUB_WORKERS_PAID || this == THOUSAND || this == PAY_PAPER || group == Group.WATCH; }

    /** T410: the company chooses nothing, a warning or a reason. A paper that ended never stops a payment: the money is owed all the same. */
    public boolean neverBlocks() { return warnOnly() || this == PAY_ENDED_PAPER; }

    /** T346: these find no amount in dinars: « À partir de (TND) » would do nothing, so the settings do not offer it. ControlAmountTest reads the code of the modules. */
    static final java.util.Set<Control> WITHOUT_AMOUNT = java.util.EnumSet.of(SIGNED_DIFFERENT, SUB_TEXT_HOLES, SUB_FACTS_OPEN, SUB_FACT_SELF_READ, ORDER_PRICE, ORDER_DUPLICATE, ORDER_OVER_MARKET, ORDER_PAST_DATE,
            DELIVERY_INVOICED, MACHINE_HOURS, MACHINE_NOT_NAMED, SITE_OVER, SITE_TWICE, SITE_PLACE, SITE_STRETCH, ROCK_SELF, SITE_SELF, MONTH_DELIVERY, MONTH_ATTACHMENT, MONTH_MESSAGE, MONTH_EXCEL, FUEL_GAP, STOCK_LOW, MACHINE_SILENT);

    final Group group;
    final String label;
    final String help;
    final Mode mode;
    final BigDecimal fromAmount;
    /** null: this check has no limit. */
    final String limitLabel;
    final String limitUnit;
    final BigDecimal limit;

    Control(Group group, String label, String help, Mode mode) {
        this(group, label, help, mode, BigDecimal.ZERO, null, null, null);
    }

    Control(Group group, String label, String help, Mode mode, BigDecimal fromAmount) {
        this(group, label, help, mode, fromAmount, null, null, null);
    }

    Control(Group group, String label, String help, Mode mode, String limitLabel, String limitUnit, BigDecimal limit) {
        this(group, label, help, mode, BigDecimal.ZERO, limitLabel, limitUnit, limit);
    }

    Control(Group group, String label, String help, Mode mode, BigDecimal fromAmount, String limitLabel, String limitUnit, BigDecimal limit) {
        this.group = group;
        this.label = label;
        this.help = help;
        this.mode = mode;
        this.fromAmount = fromAmount;
        this.limitLabel = limitLabel;
        this.limitUnit = limitUnit;
        this.limit = limit;
    }
}
