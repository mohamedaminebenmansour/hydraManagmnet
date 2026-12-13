# 26 — Leçons d'un vrai dossier de chantier (anonymisé)

Version 1.0 — 13/12/2026. Source : le dossier partagé complet d'un projet réel de l'entreprise
(réhabilitation d'un réseau d'eau potable rurale : réservoir semi-enterré 250 m³ + ~90 km de
conduites PEHD), marché **gré à gré** avec un **CRDA** (maître d'ouvrage public), 2024–2025.
~200 fichiers lus (arborescence complète, Excel ouverts, PDF texte ; les PDF scannés seulement en
partie). **Aucun nom, MF, CIN, RIB ni montant exact n'est recopié ici** ; les montants sont arrondis
ou en proportion.

---

## 1. Comment le dossier est rangé aujourd'hui (Google Drive)

```
Projet X/
├─ Attachement/        attachements PDF signés + un classeur Excel « décompte » qui grossit
├─ Dossier administratif/
│   ├─ Demandes/       lettres envoyées (FR et AR) : avis technique, arrêt, suspension de délai,
│   │                  essai des conduites, dépôt du dossier du marché + caution définitive…
│   ├─ Décharges/      la copie tamponnée « reçu » de chaque lettre = la preuve
│   ├─ Ordres de service/  commencement, enregistrement, suspension (pluie)
│   └─ cahier des charges, panneau de chantier, logo
├─ Dossier de participation/  administratif · financier (BP, devis fournisseurs) · technique
│                              (CV, moyens matériels, engagement, contrat de location camion)
├─ Dossier financier/   BC fournisseurs (n° 10 → 35), suivi des BC, caisse, caution définitive,
│                       bordereaux ST, factures (labo, ingénieur conseil, panneau), quittances
├─ Dossier technique/   plans (DWG, TIF de ferraillage), profils, devis, PV, essais du réservoir,
│                       suivi des conduites, pièces des ST
├─ Sous-traitants/      un dossier par ST : offre, attachements, planning (.mpp), contrat, BC
└─ Récolement/          plans de masse, profils A3 (PL1…PL8), schéma du réseau, fiches techniques
                        des tubes + certificat ISO, PV d'écrasement, 16 photos
```

**Constat** : c'est un très bon classement… fait à la main, avec des doublons (`(1)`, `2222`,
`.docx` + `.pdf` du même BC), des fichiers `.bak`, et des pièces au mauvais endroit (des BC dans
« fichiers techniques »). → Cette arborescence devient **le modèle de dossier par défaut** de HYDRA
(`FolderFilingService`), et le classement devient automatique (DOC-04).

## 2. Ce que les vrais fichiers apprennent — et ce que le plan avait oublié

| # | Constat dans les fichiers | Déjà dans le plan ? | À ajouter |
|---|---|---|---|
| R1 | **Un seul classeur Excel** contient tout l'historique : Attachement 1, Décompte 1, Récap 1, Certificat de paiement 1, Attachement 2… une feuille par pièce ; noms de fichiers en double (« Décompte N°3 » et « Décompte N°12 » pour la même période) | Import du bordereau oui ; import de l'historique des décomptes **non** | Import « reprise d'un marché en cours » : lire un classeur multi-feuilles (attachements + décomptes passés) et reconstituer le cumul antérieur |
| R2 | **Certificat pour paiement** de l'administration : imputation budgétaire (gestion, chapitre, titre, section, article), « payé hors budget / budget », montant **en toutes lettres**, chaîne de signatures (chef d'arrondissement → chef de division → directeur / gouverneur), « inscrit sous le N° … du journal » | Décompte oui ; certificat de paiement **non** | Générer le **certificat pour paiement** au format de l'acheteur public ; montant en lettres (FR, et AR plus tard) ; champs d'imputation du marché |
| R3 | Récap du décompte : **RG 10 %** sur travaux terminés, **RS 1 %** (IRPP) et **retenue de 25 % de la TVA** à la source ; « à déduire les dépenses des exercices antérieurs » | Oui (`09`, `16` §7, D39) | Test de référence avec ces 3 retenues sur un vrai décompte |
| R4 | **Écart d'arrondi d'1 millime** entre deux feuilles du même décompte (reste dû …,501 vs …,502) | Règle d'arrondi oui | Arrondir **une seule fois** par ligne, au millime, côté serveur ; afficher l'écart si un import Excel diffère |
| R5 | **Métré par dimensions** : article → lignes « NB × long × larg × haut × épaisseur − à déduire », y compris des formes (radier circulaire par le diamètre) ; feuilles Métré → Attachement → Décompte | Trois quantités oui ; **feuille de métré détaillé non** | Grille de métré : lignes de dimensions par article, formules par forme (rectangle, cylindre, poids), « à déduire », total qui alimente la quantité **déclarée** |
| R6 | **Quatre quantités par diamètre de conduite** : profils (étude), marché, livrées, posées. Une ligne dépasse le marché de **+65 %**, le total posé dépasse le marché de **~9 %** ; livré ≠ posé (chutes, retours) | Trois quantités (estimée / déclarée / validée) | Ajouter **quantité marché** et **quantité livrée** à côté ; alerte **dépassement de quantité** par prix (seuil réglable) → préparer un **avenant** ; écart livré − posé = stock à justifier |
| R7 | **Trois sous-traitants sur un projet**, chacun par lot (réseau, réservoir, autre) | Oui (M16) | Lot = sous-ensemble des prix du bordereau, affecté à un contrat ST |
| R8 | Contrat ST : prix = **PU HT du marché − 21 %** ; mais les offres réelles sont **négociées ligne par ligne** (« PU demandé » puis « PU final ») et une offre est exprimée **TTC** alors que le marché est HT | Matrice de responsabilités oui ; mode de prix **non** | Trois modes de prix ST : coefficient sur le marché, prix négocié par ligne (demandé → final, historique), forfait ; **contrôle HT/TTC obligatoire** à l'import d'une offre |
| R9 | Paiement ST : **90 % le lendemain du paiement du client**, 10 % après réception définitive ; paiement conditionné à l'attestation CNSS du trimestre et à la situation fiscale | Porte de paiement (attestations) oui ; **« payé quand payé » non** | Échéance ST **créée automatiquement** par l'événement « encaissement client » du décompte correspondant ; part retenue jusqu'à la réception définitive |
| R10 | L'entreprise émet aussi des **bons de commande au ST** (pièces, travaux complémentaires) | Non | BC adressé à un ST, imputé sur son contrat (ou en dépense refacturable) |
| R11 | Suivi des BC fournisseurs : commandé vs livré par ligne, **livraisons partielles**, **sur-livraison** (8 livrés pour 4 commandés), commentaires (« à vérifier »), dates manquantes ; numéros de BC en double | BC → BL → facture oui | Reste à livrer par ligne ; sur-livraison = alerte ; numérotation sans trou (DB-07) ; commentaires sur la ligne |
| R12 | **Une caisse tenue par une personne sert plusieurs projets** ; alimentée par chèque retiré en banque (+ frais bancaires) ; mandat postal vers un ST pour des dépenses du projet (+ frais postaux) ; projet indiqué dans le texte libre | Fonds fixe oui | Caisse **par porteur**, projet obligatoire **par ligne** ; frais (bancaires, postaux) proposés automatiquement ; mode « mandat postal » |
| R13 | Dates ambiguës (« 10/9/2024 » saisie pour un jour d'octobre) | Non | Saisie de date par calendrier seulement ; format unique jj/mm/aaaa à l'import avec contrôle du mois |
| R14 | **Courrier administratif** : une lettre (demande) → une **décharge** tamponnée = preuve de dépôt ; beaucoup en **arabe** | Non (seulement « ordres de service ») | Module **Courrier** : modèles de lettres FR / AR, numéro d'envoi, photo de la décharge, délai de réponse, relance ; lié au marché |
| R15 | **Ordres de service** : commencement, enregistrement, **suspension pour intempéries** avec période (ex. 7 jours) | OS oui ; calcul des délais **partiel** | **Compteur de délai** : date de commencement + délai contractuel + suspensions (OS) + prolongations = date de fin ; jours restants ; base des pénalités de retard |
| R16 | **Dossier de participation** réutilise les mêmes pièces à chaque appel d'offres (CV, liste et engagement du matériel, contrat de location de camion, page de garde, adresse) | M21 oui | **Bibliothèque de l'entreprise** (CV, matériel, attestations avec date de fin, modèles) qui pré-remplit chaque dossier de candidature |
| R17 | **Demandes de prix** aux fournisseurs (conduites, pièces) puis devis comparés | Achats oui | Demande de prix multi-fournisseurs depuis une liste de pièces → tableau comparatif → BC |
| R18 | Caution définitive : demande à la banque, **quittance d'enregistrement** du marché à la recette des finances, soumission, CCAP | Cautions oui ; enregistrement en partie | Étape « démarrage du marché » : enregistrement (droits payés, quittance), caution définitive, OS de commencement — en **liste de contrôle** |
| R19 | Qualité : **auscultation sonique** et **scléromètre** du réservoir, **PV d'écrasement** (béton), essai des conduites PEHD, **PV provisoire** du bureau de contrôle, PV de séance avec le maître d'ouvrage | Qualité/HSE succinct | Essais rattachés à l'ouvrage (réservoir) ou au tronçon (PK) avec résultat conforme / non conforme, rapport PDF et facture du labo |
| R20 | **Agrément des matériaux** : fiches techniques des tubes PE (PN10 / PN16) + certificat ISO du fabricant | Non | Fiche « matériau agréé » par article : fiche technique, certificat, date d'agrément ; BC bloqué en WARN si le matériau n'est pas agréé |
| R21 | **Dossier de récolement** : plans de masse, profils en long A3, schéma final du réseau, photos, PV | Export récolement prévu (PROJECT-MAP) | Générer le dossier de récolement depuis HYDRA (profils, tracé posé, photos par PK, PV d'essais) |
| R22 | Coûts du chantier hors ST et matériaux : labo, ingénieur conseil, panneau de chantier, tirage de plans | Catégories oui | Catégories par défaut BTP hydraulique : études / labo / contrôle / signalisation / tirages |
| R23 | Plans **DWG** et planning **MS Project (.mpp)** | Plans : documents ; planning : M23 | Documents : accepter et prévisualiser (PDF exporté) ; planning : import .mpp / .xml plus tard |
| R24 | Les contrats contiennent CIN et RIB des gérants | Classes de données oui | CIN, RIB = données **sensibles** : masquées par défaut, visibles par permission |

## 3. Ce que ça change dans le plan

1. **Nouveaux éléments** (à mettre dans les fiches de module) :
   - M13 : certificat pour paiement (R2), compteur de délai et suspensions (R15), démarrage du marché en
     liste de contrôle (R18), import de reprise d'un marché en cours (R1), alerte de dépassement de quantité (R6).
   - M16 : lots, trois modes de prix, contrôle HT/TTC (R8), « payé quand payé » automatique (R9), BC au ST (R10).
   - Avancement et métré : feuille de métré par dimensions (R5), quantités marché et livrée (R6).
   - Achats : reste à livrer et sur-livraison (R11), demande de prix comparée (R17), matériau agréé (R20).
   - Caisse : caisse par porteur multi-projets, frais automatiques, mandat postal (R12).
   - **Nouveau module « Courrier »** (R14) — petit, mais il porte la preuve des délais et des réclamations.
   - Qualité : essais et PV (R19) ; récolement généré (R21).
   - Appels d'offres : bibliothèque de l'entreprise (R16).
2. **Arabe** : Q34 a sa réponse — les lettres et les ordres de service sont en **arabe**. Les modèles de
   documents générés doivent exister en FR **et** AR (D53, RTL obligatoire pour les documents).
3. **Données de test** : ce dossier sert de **scénario d'acceptation de bout en bout** (marché → OS →
   métré → attachement → décompte → certificat → paiement ST 90 %) — avec des données **anonymisées et
   reconstruites en code** (jamais les fichiers réels dans le dépôt, AI-RULES).
4. **Modèle de dossier** : l'arborescence du §1 devient le modèle de dossier projet par défaut.

## 4. Questions pour le gérant
| # | Question |
|---|---|
| Q35 | Le « −21 % » du contrat ST : est-ce votre règle habituelle, ou chaque ST est-il négocié ligne par ligne ? |
| Q36 | « Payé quand payé » (90 % le lendemain de l'encaissement client) : est-ce le cas pour tous vos ST ? |
| Q37 | Pour les dépassements de quantité (+65 % sur un diamètre), y a-t-il eu un avenant, ou le maître d'ouvrage paie-t-il dans la limite d'un pourcentage ? |
| Q38 | Les lettres en arabe : les rédigez-vous à partir de modèles Word ? Peut-on récupérer ces modèles (vides) ? |
| Q39 | La caisse partagée entre projets : un porteur = une caisse, quel que soit le projet ? |
