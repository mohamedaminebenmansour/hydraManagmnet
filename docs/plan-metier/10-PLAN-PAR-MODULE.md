# 10 — Le grand plan : étapes par module

> **État au 18/12/2026** : contexte, ce n'est plus l'ordre de travail. Voir `TASKS.md` et `docs/modules/`.

Chaque étape ≈ **une branche / un prompt** pour Claude Code ou GLM. Les numéros donnent
l'ordre **dans** un module ; l'ordre **entre** modules suit les versions R0 → R6
(`05-PRIORITES-FEUILLE-DE-ROUTE.md`). « Dépend de » liste ce qui doit être fusionné avant.
Une fiche module détaillée (`modules/Mxx-….md`) est écrite et relue **avant** la première
étape du module.

Total estimé : environ 100 étapes. C'est une estimation de taille, pas un engagement.

---

## R0 — Socle vrai (prompts wave 1 déjà écrits)

| Étape | Contenu | Dépend de | État |
|---|---|---|---|
| P-01 | Documents core dans le dépôt | — | ✓ fusionné (#44) |
| P-02 | CI verte (TicketServiceTest) | — | ✓ fusionné (#45) |
| P-03 | Tenant sur chaque connexion (1a) | P-01 | ✓ fusionné (#46) |
| P-04 | Politiques RLS sur toutes les tables (1b) | P-03 | à faire |
| P-05 | Audit v2 avant / après / motif (2a) | P-04 | à faire |
| P-06 | Archiver au lieu de supprimer (2b) | P-05 | à faire |
| P-07 | Référence d'enregistrement + historique unique (3) | P-06 | à faire |
| P-08 | Paramètres et contrôles OFF/INFO/WARN/BLOCK (4) | P-07 | à faire |
| P-09 | Accueil par rôle « Mes actions » | P-08 | à faire |

---

## R1a — Socle complet (vision du gérant, détail dans `11-SOCLE-PLATEFORME.md`)

| Étape | Contenu | Premier usage |
|---|---|---|
| INT-1 | Frontières de modules (Spring Modulith : test `verify`, paquets `internal`) + registre de publications d'événements ; premiers auditeurs sur les événements existants (`14` §1, §3) | rend tout le reste extensible |
| SOC-1 | Organisation : départements + rattachement des personnes ; portée « département » | files de travail par service |
| SOC-2 | « Voir comme… » pour le gérant (tracé) + masquage de champs sensibles par rôle | tester la sécurité par rôle |
| SOC-3 | Écran « Comparer » deux révisions d'un enregistrement (champs et lignes, effet sur le total) | mouvements de caisse, factures |
| SOC-4 | Revue des changements d'argent : Vu / Validé / Refusé / Question, seuil réglable, point orange tant que non revu | mouvements de caisse |
| SOC-5 | Moteur de workflow : étapes en séquence, branches parallèles avec jonction, étapes bureau / chantier, délais, déclenchement par événement, versions de flux | démarrage de projet |
| SOC-6 | Éditeur visuel simple (Étape / Parallèle / Condition) + modèles prêts (évolution du constructeur de règles actuel) | le gérant crée son flux de commande |
| SOC-7 | Chaîne porte par porte : conditions d'entrée, contrôles d'entrée et de sortie manuels / automatiques, porte bloquante ou avertissement, dérogation motivée, dossier de suivi | commande → réception → facture |
| SOC-8 | Tâches à catégories : statuts avec « À valider », tableau en colonnes, Mes tâches / mon équipe, lien vers tout enregistrement (extension du type TACHE) | tâches du démarrage de projet |
| SOC-9 | Annotations sur PDF / image (cercle, rectangle, flèche, épingle, couleurs) avec fil de discussion, statut, conversion en ticket ; contrôle `ANNOTATIONS_OUVERTES` | pièces de caisse, factures |
| SOC-10 | Notifications centralisées (abonnements, résumé quotidien) — remplace M07-1 en R2 | toutes les briques |

## R1b — Structure et cadre des documents

### M02 Sécurité et portées
1. **M02-1** Portée des droits : rôle × permission × portée (tenant / entité / projet / chantier) ; migration des droits actuels sans perte.
2. **M02-2** Écran « Qui voit quoi » pour le gérant (matrice rôle × module × portée), avec historique.

### M10 Organisation et groupements
1. **M10-1** Entités juridiques du tenant (société, établissements) ; identifiants fiscaux (matricule fiscal, RIB) déjà validés par `TunisianIds`.
2. **M10-2** Groupements : membres, mandataire, **parts datées**, mode de paiement du groupement ; historique des parts (fin du « supprimer puis recréer »).
3. **M10-3** Compte courant associé par membre (préparé ici, alimenté en R2).

### M11 Tiers
1. **M11-1** Un tiers, plusieurs rôles (client, fournisseur, ST, associé, banque, employé, administration) ; alias pour les noms d'Excel (reprend l'idée de `ctl_article_alias`).
2. **M11-2** Conformité : attestation de situation fiscale, attestation CNSS, RNE, avec dates d'expiration ; contrôle `TIERS_ATTESTATION_EXPIREE` (WARN) avant paiement.
3. **M11-3** Import Excel de la liste des tiers avec dédoublonnage proposé.

### M12 Projets, chantiers, intervenants
1. **M12-1** Projet : type (marché public, privé, interne « Bureau »), client, entité ou groupement porteur, statuts (Étude → En cours → Réception provisoire → Garantie → Clôturé).
2. **M12-2** Chantiers d'un projet (un chantier = un projet), coordonnées GPS, responsable ; ouvrages rattachés au chantier.
3. **M12-3** Intervenants par projet / chantier : personnes internes (rôle sur le projet), ST, fournisseurs principaux, contacts du client (ingénieur, bureau de contrôle).
4. **M12-4** Modèles de projet : cloner catégories, workflows, chaînes et listes de contrôle d'un projet type (idée Fieldwire, `13`).

### M06 Workflow générique
1. **M06-1** Cycle de vie commun (Brouillon → Soumis → Validé → Comptabilisé / Annulé) disponible pour tout type d'enregistrement ; branché sur le moteur de règles d'approbation existant.
2. **M06-2** Délégation, absences et remplaçants étendus à tous les types ; contrôle `SELF_APPROVAL` partout.

### M14 Documents commerciaux (cadre)
1. **M14-1** Cadre document : en-tête, lignes, liens entre documents, imputation (axes de `03` §4), totaux HT / TVA / TTC.
2. **M14-2** Numérotation par série et par entité, numéro attribué à la validation, sans trou.
3. **M14-3** Migration BC, BL, facture fournisseur sur le cadre (données existantes reprises) ; rapprochement BC / BL / facture **affiché côte à côte avec écarts surlignés** (idée Kojo).
4. **M14-4** Bon de retour, avoir fournisseur, demande d'achat par **catalogue et panier** (accroche mobile).
5. **M14-5** Demande de prix à plusieurs fournisseurs et tableau comparatif avant BC.

**Porte R1** : un projet réel saisi avec chantiers, groupement et tiers ; un BC → BL → facture passe par le cadre.

---

## R2 — Argent

### M15 Contrôle financier
1. **M15-1** Poches : comptes bancaires, caisse bureau, caisses chantier ; propriétaire (entité), projet par défaut ; soldes calculés.
2. **M15-2** Grand livre de mouvements : entrée, sortie, transfert ; date de valeur ; imputation ; comptabilisation ; contre-passation. Contrôles `NEGATIVE_CASH_BOX` (BLOCK), `CASH_PAYMENT_LIMIT`, `MISSING_RECEIPT`.
3. **M15-3** Transferts et **transit** : sortie d'une poche, confirmation à l'arrivée ; alerte transit > N jours.
4. **M15-4** Catalogue des mouvements A–G (types normalisés : achat, ST, salaire, impôt, alimentation, encaissement client, prêt…) relié aux rubriques du module Contrôle.
5. **M15-5** Caisse chantier en **avance permanente** : fonds fixe, bon de caisse (photo, montant, catégorie), relevé de caisse, réapprovisionnement, PV de comptage ; alerte fonds < 20 %.
6. **M15-6** Échéances (obligations) et règlements : à payer / à recevoir, partiels, lettrage ; créées par les documents (facture) et à la main (impôts, CNSS, salaires sur le projet « Bureau »).
7. **M15-7** Import de relevé bancaire (Excel / CSV par banque) et rapprochement automatique puis manuel ; lignes « à identifier ».
8. **M15-8** Instruments : chèques et effets émis / reçus avec échéance ; cautions bancaires (provisoire, définitive, avance, retenue) avec banque, montant, commission, date de mainlevée prévue.
9. **M15-9** Compte courant associé (groupement) et prêts / ordres bancaires (OB).
10. **M15-10** Clôture du mois : liste de contrôle (transit = 0, à identifier justifiés, caisses comptées), verrouillage, réouverture motivée.
11. **M15-11** Reprise des soldes d'ouverture depuis le module Contrôle (archive Excel) ; comparaison des chiffres avec `analyse.py`.
12. **M15-12** Vues : trésorerie par poche / entité / projet, diagnostics (anomalies du module Contrôle transposées aux vraies saisies).

### Socle (suite)
1. **SOC-11** Comparaison de documents côte à côte (PDF texte : mots changés ; image / scan : superposition) ; fichiers Excel connus comparés sur les données.

**Porte R2** : un mois réel rejoué avec les mêmes totaux que `analyse.py` ; mois clôturé.

---

## R3 — Marché, sous-traitance, budget minimal

### M13 Marché et décomptes
1. **M13-1** Marché : n°, client, montant, délai, taux (RG, avance, pénalités, RS, TVA ou « TVA suspendue » + attestation), groupement et parts, mode de paiement.
2. **M13-2** Bordereau et détail estimatif versionnés (reprend l'import existant) ; séries ; articles liés aux ouvrages.
3. **M13-3** Ordres de service (démarrage, arrêt, reprise) → calcul du délai contractuel et de la date de fin.
4. **M13-4** Métrés et **attachements** par période, par article et par ouvrage ; cumul ; signature contradictoire (PV joint) ; contrôle `MARCHE_DEPASSEMENT` (quantité > détail estimatif, 20 % du marché).
5. **M13-5** **Décompte provisoire** : situation cumulée − précédent − RG − remboursement d'avance − pénalités ± révision → TVA → RS → net ; numérotation DP-n ; PDF au format client.
6. **M13-6** Décompte → échéance à recevoir (M15) avec date attendue (dépôt + 8 + 30 + 15 j) ; suivi « déposé / vérifié / contesté / mandaté / encaissé » ; intérêts moratoires indicatifs.
7. **M13-7** Avance de démarrage et sa caution ; remboursement automatique sur les décomptes.
8. **M13-8** **Événement de modification** (aléa, travaux supplémentaires, dépassement) chiffré avant l'avenant, impact « en attente » au budget, puis avenant client + avenant ST liés ; nouvelle version du détail estimatif, nouveaux prix, prolongation de délai (idée Procore Change Events).
9. **M13-9** Réceptions (provisoire avec réserves via tickets, définitive), décompte définitif, restitution RG, mainlevée cautions (dates de l'art. 108 et 111).
10. **M13-10** Facture client au format El Fatoora (TTN) : export ou émission, n° TTN conservé.
11. **M13-11** Groupement : répartition des décomptes par membre selon les parts datées.

### M16 Sous-traitance
1. **M16-1** Contrat ST : périmètre (articles du bordereau ou forfait), prix, taux de retenue 10 / 5 / 0, agrément du client, paiement direct ou non.
2. **M16-2** Attachements ST et décomptes ST (miroir de M13), avec contrôle « attachement ST > attachement client sur le même article » (WARN).
3. **M16-3** Retenue ST, solde ST, paiements (via M15) ; contrôle « ST payé plus que son crédit » (WARN) ; chiffres identiques à `analyse.py`.
4. **M16-4** Restitution de la retenue ST à la réception ; relevé de compte ST à faire confirmer (routine trimestrielle).

### M22 Budget et sous-détail de prix
1. **M22-1** Bibliothèque d'ouvrages élémentaires : sous-détail par **équipe type avec rendement** (ex. 1 chef + 4 ouvriers + 1 pelle + 1 camion = 120 ml/jour) plus matériaux, ST, frais ; coût horaire d'engin calculé ; prix des ressources datés (idée HCSS HeavyBid).
2. **M22-2** Sous-détail appliqué au bordereau d'un marché → déboursé sec, prix de revient, marge par article, par série, par ouvrage → budget du projet.
3. **M22-3** Réalisé (M15) et engagé (BC non facturés, contrats ST non décomptés) face au budget ; reste à dépenser.

### M24 Simulateur de trésorerie v0 (par projet)
1. **M24-1** Simulation d'un projet sur hypothèses, avec **courbes de répartition prêtes** (avancée, retardée, en S, linéaire) : production mensuelle, délai client, avance, RG, crédit fournisseur, marge → solde mois par mois, besoin maximal (exemple de `12` §1 comme test d'acceptation).
2. **M24-2** Scénarios : copier, modifier, comparer côte à côte ; jamais de modification des données réelles.

**Porte R3** : décomptes d'un marché réel rejoués au millime ; soldes ST identiques à `analyse.py`.

---

## R4 — Stock et matériel

### M17 Stock
1. **M17-1** Revue du stock existant : magasins = chantiers ou dépôt, entrées depuis BL (M14), sorties imputées au chantier / article.
2. **M17-2** Inventaire, écarts, valorisation (coût moyen pondéré, à confirmer Q).
3. **M17-3** Coût chantier = argent + stock consommé, sans double comptage (un achat stocké n'est une dépense chantier qu'à la sortie).

### M18 Matériel et personnel
1. **M18-1** Parc d'engins et véhicules : propriété ou location, coût horaire, affectation à un chantier.
2. **M18-2** **Rapport journalier de chantier** (météo, présents et heures, engins, quantités, photos, signature) → heures et coûts imputés, quantités vers M13, consommations vers M17 (idée Raken / HeavyJob).
3. **M18-3** Masse salariale par projet et échéances CNSS (taux paramétré) ; pas de bulletins.
4. **M18-4** Entretien, assurances, visites techniques : échéances et alertes.
5. **M18-5** Carburant par engin (bons, consommation, coût par heure).

**Porte R4** : coût complet d'un chantier sans double comptage.

---

## R5 — Pilotage

### M21 Appels d'offres et études de prix
1. **M21-1** Veille et dossier d'appel d'offres (lien TUNEPS, dates, client), statut Étude → Déposé → Gagné / Perdu.
2. **M21-2** Étude de prix : bordereau, prix unitaires, déboursé sec par article (main-d'œuvre, matériaux, matériel, ST), coefficient de vente → détail estimatif de l'offre.
3. **M21-3** Caution provisoire (instrument M15) et sa mainlevée ; offre gagnée → création du marché M13 et du budget M22.

### M22 Budget (complet)
1. **M22-4** Prévision fin d'affaire : recettes prévues (détail estimatif + avenants) − dépenses prévues (réalisé + engagé + reste à faire) = marge prévue ; historique mensuel.
2. **M22-5** Rendements réels : comparaison heures / matériaux consommés par unité attachée et proposition de correction des sous-détails.

### M23 Planning des travaux
1. **M23-1** Tâches liées aux articles et ouvrages, durées depuis quantité ÷ rendement, liens de séquence, tâches parallèles.
2. **M23-2** Chemin critique, marges, courbe en S coût et vente ; import / export Excel et MS Project.
3. **M23-3** Avancement réel depuis les attachements et les postes des chaînes.

### M24 Simulation (complet)
1. **M24-3** Branchement sur le réel : planning (M23), sous-détail (M22), échéances (M15), décomptes (M13) ; recalcul à chaque événement ; réel au passé, prévision au futur, écart mémorisé.
2. **M24-4** Délais de paiement appris par client (optimiste / probable / pessimiste).
3. **M24-5** Vue DAF multi-projets : besoin total, seuil de sécurité, « puis-je prendre ce marché ? ».
4. **M24-6** Suggestions par règles (articles à forte marge tôt, tâches non critiques décalées, achats groupés).
5. **M24-7** (LATER, après 6–12 mois de données) Optimisation mathématique multi-projets.

### M17 Stock type MES (en R5, une fois le planning prêt)
1. **M17-4** Besoins matières calculés depuis le planning et le sous-détail ; consommation imputée à la tâche ; écart théorique / réel ; lots de matériaux reliés aux tronçons.

### M20 Accueil et rapports
1. **M20-1** Rapports R-01…R-12 (liste dans la fiche M20) : marge par projet / article, créances clients par âge, cautions, ST, caisse, banque.
2. **M20-2** Export comptable mensuel et annuel (format à définir avec le comptable, Q).
3. **M20-3** Tableau de bord du gérant pour la réunion mensuelle.

---

## R6 — Terrain et mobile

1. **MOB-1** API mobile : synchronisation hors ligne, identifiants créés par l'appareil, idempotence.
2. **MOB-2** Reprise de `hydra_v0` : rapports chantier (travail, problème, matériel) → tickets M08 ; réception matériel → BL M14.
3. **MOB-3** Bons de caisse et relevés depuis le téléphone (M15-5).
4. **MOB-4** Attachements de terrain (quantités + photos + GPS) → brouillon d'attachement M13.
5. **M19-1** Plans par chantier (versions, visas) ; **M19-2** tracé des conduites et positions des ouvrages sur carte.

**Porte R6** : un chef de chantier travaille une semaine hors ligne, tout arrive au bureau sans ressaisie.

---

## Tout au long du plan

- Module Contrôle (archive Excel) : phases 5 et 6 en parallèle de R1–R2.
- M20 « Mes actions » reçoit de nouvelles tuiles à chaque version.
- Chaque version se termine par une démonstration au gérant sur des données réelles.
