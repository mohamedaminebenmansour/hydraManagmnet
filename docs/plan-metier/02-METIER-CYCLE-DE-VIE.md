# 02 — Le métier : cycle de vie d'un marché hydraulique

Ce fichier décrit **comment travaille une entreprise de travaux hydrauliques en Tunisie**,
pour que chaque fiche module parte du même vocabulaire. Les taux et délais cités sont des
valeurs courantes ; dans HYDRA ce sont toujours des **paramètres** (par marché ou par
entreprise), à confirmer avec le comptable et le CCAP de chaque marché.
Les règles légales détaillées, avec articles et sources, sont dans `09-TUNISIE-REGLES.md`.

## 1. Le cycle en 9 étapes

```mermaid
flowchart LR
  A[1 Veille et<br/>appel d'offres] --> B[2 Offre<br/>et caution provisoire]
  B -->|gagné| C[3 Marché signé<br/>caution définitive]
  B -->|perdu| Z[Mainlevée<br/>caution provisoire]
  C --> D[4 Ordre de service<br/>démarrage]
  D --> E[5 Exécution<br/>achats, ST, caisses]
  E --> F[6 Attachements<br/>mensuels]
  F --> G[7 Décomptes<br/>provisoires → encaissement]
  G --> E
  G --> H[8 Réception provisoire]
  H --> I[9 Garantie →<br/>réception définitive<br/>décompte définitif<br/>restitution RG et cautions]
```

| # | Étape | Ce qui se passe | Argent en jeu | Module |
|---|---|---|---|---|
| 1 | Veille, appel d'offres | Le client publie le DAO (TUNEPS). L'entreprise retire le dossier, étudie le bordereau. | Frais de dossier | M12 (projet au statut « Étude ») |
| 2 | Offre | Prix unitaires sur le bordereau → détail estimatif → montant de l'offre. Caution provisoire déposée. | Caution provisoire (banque) | M12, M13 (bordereau), M15 (instrument) |
| 3 | Marché | Marché notifié. Caution définitive (souvent **3 %** du marché) remplace la provisoire. | Caution définitive, commission bancaire | M13 (marché), M15 |
| 4 | Ordre de service | OS de commencement : le délai d'exécution démarre. OS d'arrêt / de reprise possibles. Avance de démarrage éventuelle (contre caution d'avance). | Avance, caution d'avance | M13 |
| 5 | Exécution | Chantiers (sites), achats (BC/BL/factures), sous-traitants, main-d'œuvre, matériel, caisses chantier. | Toutes les dépenses | M14, M15, M16, M17, M18 |
| 6 | Attachements | Chaque mois, on mesure ce qui est réalisé (métrés) par article du bordereau, signé contradictoirement avec le client. | — (base du décompte) | M13 |
| 7 | Décomptes provisoires | Valeur des travaux cumulés − décompte précédent − retenue de garantie (**10 %** courant) − remboursement d'avance − pénalités ± révision → TVA → retenue à la source → **net à payer**. Le client paie (souvent avec retard). | Recette principale | M13 → M15 (créance puis encaissement) |
| 8 | Réception provisoire | PV de réception, réserves éventuelles. Début du délai de garantie (souvent 1 an). | — | M13 |
| 9 | Réception définitive | Levée des réserves, décompte définitif, restitution de la retenue de garantie, mainlevée de la caution définitive. | RG restituée, cautions libérées | M13, M15 |

## 2. Le même cycle côté sous-traitant (miroir)

L'entreprise est **client** de ses sous-traitants (ST) : contrat ST (prix sur une partie du
bordereau ou au forfait) → attachements ST → décomptes ST → paiement de 90 % → retenue de
**10 %** (parfois 5 % ou 0) gardée jusqu'à la réception → restitution.
Les données réelles montrent que c'est là que les erreurs coûtent cher (ST payés plus que
leur crédit, retenue comptée deux fois). → M16.

## 3. Le bordereau, cœur du marché

- **Bordereau des prix** : liste d'articles (n°, désignation, unité, prix unitaire), groupés
  en **séries** (terrassement, conduites, ouvrages, équipements…). Voir
  `docs/BORDEREAU-ANALYSIS.md` pour les particularités constatées (fourniture et pose sur deux
  lignes, numérotation libre, unités à normaliser).
- **Détail estimatif** : bordereau × quantités prévues = montant du marché.
- **Ouvrage** : objet physique (conduite, réservoir, station, forage, branchements) auquel on
  rattache des articles. Permet de suivre l'avancement par ouvrage, pas seulement par article.
- **Métré** : calcul d'une quantité réalisée (longueur posée, volume de béton…).
- **Attachement** : relevé contradictoire des quantités réalisées pour une période.
- **Situation de travaux** : valeur cumulée des quantités attachées × prix unitaires.
- **Décompte** : la situation transformée en montant à payer (retenues, taxes).
- **Avenant** : modification du marché (nouveaux articles, quantités, délai, montant).
  Dépasser les quantités du détail estimatif au-delà d'un seuil exige un avenant.

## 4. Règles tunisiennes à paramétrer (jamais en dur)

| Sujet | Valeur courante (à confirmer) | Paramètre HYDRA | Source / remarque |
|---|---|---|---|
| Cadre des marchés publics | Décret n° 2014-1039 et CCAG travaux | — | référence juridique |
| Caution provisoire | 0,5 % à 1,5 % du montant estimatif | par marché | décret 2014-1039 art. 57 |
| Cautionnement définitif | max 3 % du montant + avenants | par marché, défaut 3 % | art. 105 |
| Retenue de garantie client | max 10 % des acomptes, restituée 4 mois après réception définitive ; remplaçable par une caution ; cautionnement + RG ≤ 15 % | par marché, défaut 10 % | art. 109–112 |
| Retenue de garantie ST | 10 %, 5 % ou 0 % | par contrat ST | données SIGAT |
| Avance de démarrage | 10 % travaux (20 % PME si > 1 an), contre caution, remboursée sur décomptes | par marché | art. 92–96 |
| Délais de paiement client | vérification 8 j, mandatement 30 j, comptable 15 j ; intérêts moratoires au-delà | par marché | art. 101–103 |
| Pénalités de retard | taux par jour de retard, plafonnées | par marché | CCAP |
| TVA travaux | 19 % (taux normal) | par article / marché, daté | à confirmer avec le comptable |
| Retenue à la source sur marchés publics | 1,5 % (non confirmé, Q15) | entreprise, daté | Code IRPP-IS |
| TVA suspendue (projets sur emprunt extérieur) | sur attestation | par marché | LF 2026 art. 44 |
| Facture électronique | via El Fatoora (TTN) | entreprise | LF 2026 |
| Timbre fiscal / droits d'enregistrement | montant fixe par pièce | entreprise, daté | — |
| Paiement en espèces > 5 000 TND | amende 20 % (min. 2 000 TND) côté payeur | contrôle CASH_PAYMENT_LIMIT | PLAN-V2 |
| Révision des prix | formule paramétrique du CCAP | par marché | LATER |
| Délai de garantie | souvent 1 an après réception provisoire | par marché | — |
| Déclaration mensuelle TVA / RS | vers le 28 du mois suivant | routine | ROLES-ROUTINES |
| CNSS | employeur ≈ 17–20,6 %, salarié 9,18 % ; trimestrielle | routine | CLEISS |

## 5. Glossaire (mots utilisés à l'écran)

| Mot | Sens dans HYDRA |
|---|---|
| Projet / marché | Un contrat avec un client (ou un projet interne comme « Bureau »). Un projet peut avoir plusieurs chantiers. |
| Chantier (site) | Un lieu de travaux d'un projet. Appartient à un seul projet. |
| Groupement | Association de plusieurs entreprises pour un marché, avec des parts datées. Un membre est « mandataire ». |
| Tiers (partie) | Client, fournisseur, sous-traitant, associé, banque, employé, administration. Un tiers peut avoir plusieurs rôles. |
| Poche (pocket) | Endroit où se trouve l'argent : compte bancaire, caisse bureau, caisse chantier. |
| Mouvement | Une entrée, une sortie ou un transfert d'argent entre poches. |
| Transit | Argent sorti d'une poche et pas encore confirmé dans l'autre. |
| À identifier | Ligne de banque reçue dont on ne connaît pas encore l'origine. |
| Avance permanente (imprest) | Fonds fixe confié à un chef de chantier, justifié par bons, réapprovisionné. |
| Bon de caisse | Pièce d'une dépense en espèces sur chantier (photo + montant + catégorie). |
| Relevé de caisse | Liste des bons d'une période, envoyée pour réapprovisionnement. |
| Décharge | Preuve qu'une personne a reçu de l'argent ou du matériel. |
| Échéance (obligation) | Montant dû à une date (impôt, CNSS, fournisseur, client). |
| Article | Ligne du bordereau (côté marché) ; dans le module Contrôle, le poste où va l'argent. |
| RG | Retenue de garantie. |
| OS | Ordre de service. |
| PV | Procès-verbal (réception, comptage de caisse). |
