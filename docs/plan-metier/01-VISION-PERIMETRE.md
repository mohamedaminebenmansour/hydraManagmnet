# 01 — Vision et périmètre

## En une phrase

HYDRA est le logiciel de gestion d'une entreprise tunisienne de travaux hydrauliques
(conduites, réservoirs, stations de pompage, forages, branchements) : il suit un marché
**de l'appel d'offres jusqu'à la fin de la garantie**, et surtout **l'argent** de ce marché,
du bureau jusqu'au chantier.

## Pour qui

| Utilisateur | Où | Ce qu'il attend |
|---|---|---|
| Gérant | bureau, téléphone | Savoir où est l'argent, ce qui bloque, ce qu'il doit décider aujourd'hui |
| Contrôle (caisses et banque) | bureau | Valider les saisies des autres, rapprocher la banque, clôturer le mois |
| Saisie et pièces | bureau | Saisir vite, joindre les pièces, corriger les refus |
| Chef de projet | bureau + chantier | Suivre ses marchés : avancement, attachements, décomptes, dépenses |
| Achats / magasin | bureau | BC, BL, factures fournisseurs |
| Chef de chantier / détenteur de caisse | chantier | Bons de caisse, réceptions, relevés (version mobile plus tard) |
| Comptable externe | dehors, lecture seule | Exporter le mois et l'année |

Clients de l'entreprise (maîtres d'ouvrage) : surtout publics (SONEDE, CRDA, ONAS,
communes, ministère de l'Agriculture / DGGREE), parfois privés. Les marchés passent par
TUNEPS.

## Le problème réel (constaté sur les données de l'entreprise)

L'analyse de l'Excel de caisse (8 520 lignes, `docs/controle/PLAN-V2.md`) montre que le
risque principal n'est pas technique, il est **financier et de contrôle** :

- 3 390 sorties sans facture ni bon (1,17 M TND) ;
- 52 paiements en espèces au-dessus de 5 000 TND (amende fiscale possible) ;
- sous-traitants payés plus que leur crédit, retenue de garantie mal calculée ;
- un compte bancaire qui passe à −133 760 TND dans l'ordre de l'Excel ;
- 774 lignes sans date.

Côté recettes, une entreprise de travaux publics vit des **décomptes** : si un attachement
n'est pas saisi, ou un décompte pas déposé, l'argent n'arrive pas. Les retards de paiement
des clients publics et les cautions bancaires bloquées pèsent sur la trésorerie.

**Donc HYDRA doit d'abord dire la vérité sur l'argent, puis faire entrer l'argent plus vite.**

**Objectif final du gérant** : estimer vraiment chaque projet à partir de chaque article
(heures, matériaux, engins, stock), et **simuler la trésorerie** de tous les projets en temps
réel, avec scénarios « et si… », parce qu'en Tunisie l'argent du mois 1 arrive souvent au
mois 5 ou 6 et que c'est ce décalage qui fait fermer les entreprises (`12-ESTIMATION-SIMULATION.md`).

## Principes produit (décidés dans la spec v1.0)

1. L'argent d'abord. Le stock vient plus tard (R4).
2. Une seule vérité : les soldes sont **calculés**, jamais saisis.
3. Rien n'est supprimé. L'argent comptabilisé se corrige par **contre-passation**.
4. Les contrôles sont réglables par le gérant ; par défaut ils **avertissent** (WARN), ils ne bloquent pas.
5. Un chantier (site) appartient à un seul projet.
6. Groupements : parts datées + compte courant associé.
7. Caisse chantier = **avance permanente** (imprest) : fonds fixe, bons, relevé, réapprovisionnement.
8. Sous-traitants et fournisseurs : on suit l'argent et le workflow, pas leur gestion interne.
9. Salaires, impôts, frais de bureau = mouvements + échéances sur le projet « Bureau ».
10. **HYDRA n'est pas une comptabilité légale.** Il exporte vers le comptable.

## Dedans / dehors

| Dedans (MUST ou SHOULD) | Dehors (NEVER, décidé) |
|---|---|
| Marchés, bordereaux, attachements, situations, décomptes, avenants, cautions | Comptabilité générale légale, bilan, liasse fiscale |
| Caisses, banques, transferts, rapprochement, clôture du mois | Paie complète (calcul des bulletins, CNSS détaillée) |
| Documents d'achat et de vente (BC, BL, factures, avoirs, bons) | Gestion interne des sous-traitants |
| Sous-traitance : contrats, attachements ST, décomptes ST, retenue | Étude de prix complète type logiciel de métré (LATER peut-être) |
| Tableau d'accueil par rôle, alertes, rapports | Planning Gantt détaillé (LATER : jalons simples seulement) |
| Export pour le comptable | Déclaration fiscale en ligne |

## La version mobile (plus tard)

Le prototype `hydra_v0` (Flutter + Supabase, hors ligne) montre déjà le besoin terrain :
rapports photo/vocal/GPS, validation par le chef de chantier, décision du gérant, circuit
demande de matériel → commande → réception. Le bureau sera construit pour l'accueillir
sans refonte (identifiants stables, pièces jointes génériques, statuts communs), mais
aucune fiche bureau n'en dépend aujourd'hui.

## Ce qui fera dire « ça marche » (mesures)

| Mesure | Aujourd'hui (Excel) | Cible R2 | Cible R3 |
|---|---|---|---|
| Sorties sans pièce | 3 390 lignes | signalées le jour même, < 2 % au mois | < 1 % |
| Écart caisse non expliqué en fin de mois | inconnu | 0 après clôture | 0 |
| Délai saisie → validation | inconnu | < 2 jours ouvrés | < 1 jour |
| Décompte déposé après l'attachement | inconnu | — | < 10 jours, suivi par marché |
| Cautions dont la mainlevée est oubliée | inconnu | — | 0 (alerte à l'échéance) |
