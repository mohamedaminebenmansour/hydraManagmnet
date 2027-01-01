# 12 — Estimation par article, planning, stock type MES, simulation de trésorerie

**C'est l'objectif final du gérant** : estimer vraiment un projet à partir de chaque article du
bordereau, simuler son argent mois par mois (et celui de tous les projets ensemble), tester
des scénarios « et si… », puis optimiser l'ordre des travaux pour réduire le trou de trésorerie
et augmenter le bénéfice.

## 1. Le problème tunisien, chiffré

Un marché public paie avec retard : avance de 5 à 10 % au départ, attachement chaque mois,
mais l'argent du mois 1 arrive souvent au mois 5 ou 6. Pendant ce temps, l'entreprise paie
ouvriers, matériaux, engins et sous-traitants. **Beaucoup d'entreprises ferment avec des
marchés rentables, faute de trésorerie.**

Exemple calculé (modèle simple, à affiner) : marché de 2 000 000 TND HT sur 12 mois,
production régulière, coûts = 85 % (marge 15 %), moitié payée le mois même, moitié selon le
crédit fournisseur, avance 10 % remboursée sur les décomptes, retenue de garantie 10 %.

| Scénario | Besoin de trésorerie maximal | Quand |
|---|---|---|
| Client paie à M+3 | 300 000 TND | mois 12 |
| Client paie à M+5 | **566 667 TND** | mois 12 |
| Client paie à M+6 | 700 000 TND | mois 12 |
| M+5 et crédit fournisseur 60 jours sur les matériaux | 425 000 TND | mois 12 |

Le bénéfice final est de 300 000 TND, mais il faut **avancer près du double** pendant
l'exécution. Un mois de retard de paiement coûte environ 133 000 TND de trésorerie en plus.
C'est exactement ce que HYDRA doit montrer **avant** de signer et **pendant** le chantier.

## 2. Le sous-détail de prix par article (estimation réelle)

Chaque article du bordereau (dans sa série) reçoit une **décomposition de son coût** pour
une unité (1 ml de conduite, 1 m³ de béton…). C'est le « sous-détail de prix » des métiers du BTP.

| Composant | Exemple pour « Fourniture et pose PEHD Ø200, le ml » | Source dans HYDRA |
|---|---|---|
| Main-d'œuvre | 0,35 h ouvrier × taux horaire chargé + 0,05 h chef d'équipe | taux par catégorie (M18), charges CNSS (`09`) |
| Matériaux | 1,02 ml tuyau (2 % de chute) + raccords + sable de lit | prix fournisseurs (M14), stock (M17) |
| Matériel | 0,08 h pelle × coût horaire + 0,05 h camion | coût horaire engin (M18) |
| Sous-traitance | si l'article est sous-traité : prix ST | contrats ST (M16) |
| Frais de chantier | part des frais fixes (gardiennage, installation, eau, énergie) | répartition par projet |
| Frais généraux et marge | coefficient | paramètre entreprise |

On obtient pour chaque article : **déboursé sec** (coût direct), **prix de revient**, **prix de
vente**, et la **marge par article**. Multiplié par les quantités du détail estimatif : le coût
prévu du projet, par série, par ouvrage, par nature de dépense.

Règles :
- **BR-12-01** Les décompositions sont des **modèles réutilisables** (bibliothèque d'ouvrages
  élémentaires) : une fois « Pose PEHD Ø200 » décrite, elle sert à tous les marchés.
- **BR-12-02** Les quantités de ressources sont des **rendements** révisables avec le réel :
  après 3 mois, HYDRA compare les heures et matériaux réellement consommés par ml posé et
  propose de corriger le modèle.
- **BR-12-03** Les prix des ressources sont **datés** (le prix du tuyau en mars n'est pas celui
  de septembre).

## 3. Le planning des travaux (séquence et parallèle)

- Les travaux sont des **tâches** liées aux articles et aux ouvrages : quantité, rendement →
  durée ; liens « finit avant que commence » (séquence) ; tâches sans lien = **parallèles**.
- On calcule le **chemin critique** (les tâches qui ne peuvent pas glisser sans retarder la fin)
  et la **marge** de chaque tâche (de combien elle peut glisser).
- Chaque tâche porte son coût (du sous-détail) et sa valeur de vente (bordereau) répartis
  dans le temps → **courbe en S** des dépenses et des recettes.
- Avis d'expert : un planning simple (tâches, durées, liens, mois) suffit ; on ne refait pas un
  logiciel de planification complet. Import et export Excel / MS Project pour ceux qui en ont un.
- Idée étudiée le 31/12/2026, non approuvée : `docs/modules/field/planning.md` (ordre des tâches, deux équipes sur une ligne, ce qui prévient ou bloque).

## 4. Stock « type MES » relié au vrai travail

L'idée vient des systèmes d'exécution de production (MES) des usines : chaque matière est
reliée à l'ordre de travail qui la consomme.

| Usine (MES) | HYDRA |
|---|---|
| Nomenclature d'un produit | Sous-détail de l'article : matériaux par unité |
| Ordre de fabrication | Tâche du planning / poste d'une chaîne (`11` §5) |
| Besoin matière calculé | Quantité planifiée × matériaux par unité = **besoin par mois et par chantier** |
| Consommation déclarée | Sortie de stock imputée à la tâche et à l'article |
| Écart théorique / réel | Quantité attachée × consommation théorique **vs** sorties réelles → alerte (vol, perte, erreur de métré) |
| Traçabilité de lot | Lot de tuyaux → tronçon posé (dossier de suivi) |

Gain direct sur la trésorerie (idée du gérant) : connaissant les besoins et les prix, on peut
**acheter maintenant** ce qui va augmenter, ou **négocier un crédit fournisseur** sur les gros
achats, et le simulateur montre l'effet sur le besoin de trésorerie.

## 5. Le simulateur de trésorerie (par projet et multi-projets)

### 5.1 Ce qu'il calcule, mois par mois
- **Recettes prévues** : production planifiée → attachement du mois → décompte (− RG, − avance
  remboursée, − pénalités, + TVA − RS) → **date d'encaissement prévue** = mois + délai du client.
- **Dépenses prévues** : sous-détail × planning → main-d'œuvre (mois même), matériaux (selon
  crédit fournisseur), engins, ST (selon leur décompte et leur retenue), frais fixes.
- **Autres flux** : avance de démarrage, cautions (commissions, argent bloqué), restitution RG,
  impôts, CNSS, remboursements de prêts.
- **Solde de trésorerie** cumulé, **besoin maximal**, mois critiques, coût du financement
  (découvert, facilités bancaires) au taux paramétré.

### 5.2 Le délai de paiement du client est appris
- Paramètre de départ par client (SONEDE, CRDA…) ; puis HYDRA mesure le **délai réel** des
  décomptes passés (dépôt → encaissement) et propose une valeur réaliste, avec fourchette
  (optimiste, probable, pessimiste).

### 5.3 Scénarios « et si… »
- Copier la situation réelle en **scénario**, changer des hypothèses, comparer côte à côte :
  « et si le client paie à M+7 ? », « et si on démarre le réservoir avant la conduite ? »,
  « et si on prend ce deuxième marché en mars ? », « et si le prix du PEHD monte de 12 % ? ».
- Un scénario ne touche jamais aux données réelles.

### 5.4 Temps réel
- Le scénario « Réel + prévision » se recalcule à chaque événement : mouvement comptabilisé,
  BC validé, attachement signé, décompte déposé ou encaissé, tâche décalée.
- Les mois passés montrent le réel ; les mois futurs, la prévision ; l'écart prévu / réel est
  gardé chaque mois (pour mesurer la qualité des prévisions).

### 5.5 Vue DAF multi-projets
- Tous les projets sur un même calendrier : besoin de trésorerie total, projets qui financent
  les autres, mois où l'entreprise passe sous le seuil de sécurité.
- Question clé pour le gérant : « Puis-je accepter ce nouveau marché sans casser ma trésorerie ? »

## 6. Optimisation (dernière étape)

But : choisir l'ordre et le rythme des travaux pour **réduire le besoin de trésorerie** et
**augmenter le bénéfice**, en respectant les liens de séquence et les délais du marché.

Leviers que l'optimiseur peut proposer :
1. Faire tôt les articles **à forte marge et vite attachables** (l'argent rentre plus vite).
2. Décaler dans leur marge les tâches non critiques et coûteuses.
3. Grouper les achats pour obtenir un crédit fournisseur, ou acheter avant une hausse.
4. Répartir les ST et les engins entre projets pour éviter les pointes.

Avis d'expert sur la méthode, par étapes :
- **Étape A** (R3–R5) : simulation et scénarios faits par l'humain. C'est 80 % de la valeur.
- **Étape B** : suggestions par règles simples (les leviers 1 et 2), affichées comme conseils.
- **Étape C** (LATER) : optimisation mathématique (programmation linéaire ou recherche
  heuristique) sur plusieurs projets. Elle n'a de sens qu'avec 6 à 12 mois de données réelles
  fiables (rendements, délais clients) ; sans données, elle optimise des suppositions.

## 7. Ce qu'il faut pour que ce soit juste

| Donnée | Vient de | Version où elle devient fiable |
|---|---|---|
| Argent réel, soldes | M15 | R2 |
| Décomptes et délais clients réels | M13 | R3 |
| Coûts par article (réel) | M15 imputé + M17 + M18 | R3–R4 |
| Rendements réels | attachements + heures + sorties de stock | R4 |
| Planning | M23 | R5 |

C'est pourquoi le socle et l'argent passent avant : **une simulation ne vaut que ce que valent
les données réelles qui la nourrissent.**

## 8. Modules concernés

| Module | Contenu |
|---|---|
| M22 Budget, sous-détail de prix, fin d'affaire | Bibliothèque d'ouvrages élémentaires, sous-détail par article, budget, engagé, réalisé, prévision de marge |
| **M23 Planning des travaux** (nouveau) | Tâches liées aux articles, séquence / parallèle, chemin critique, courbe en S |
| **M24 Simulation de trésorerie et scénarios** (nouveau) | Projet et multi-projets, délais clients appris, scénarios, temps réel, puis optimisation |
| M17 Stock type MES | Besoins calculés, consommation imputée, écart théorique / réel, lots |
