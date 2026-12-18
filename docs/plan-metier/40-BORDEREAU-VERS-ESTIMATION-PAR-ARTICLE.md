# 40 — Du bordereau PDF à l'estimation, la simulation et l'optimisation par article

> **Anonymisé** : client public de l'eau **MO-A**, appel d'offres et sites masqués (« région sud »), prix de l'entreprise retirés ou remplacés par des parts en %. La version complète reste hors dépôt.

Version 0.1 du 15/12/2026. Cas réel étudié : **MO-A, appel d'offres 2026, lot 2** (achèvement du génie
civil, RSE 500 m³ et ouvrages annexes, région sud), 38 pages.
Fichiers de travail (tableau des articles, scripts d'essai) : gardés hors dépôt.
Documents liés : `12` (estimation, simulation), `10` (M21, M22, M23, M24), `13` (HCSS, équipes
types), `14` (événements), `35` (« l'article du bordereau est le fil »), `BORDEREAU-ANALYSIS.md`.

## 0. En bref

1. **Le PDF du site d'appels d'offres est un PDF texte, pas un scan.** On peut lire chaque mot
   avec sa position sur la page. Le convertisseur gratuit PDF → Excel a étalé les données sur
   environ 53 colonnes : c'est la cause des plages SOMME cassées. Un lecteur par colonnes
   (prototype `scripts/import_bpde_pdf.py`) retrouve **les 129 articles chiffrables et les 21
   en-têtes de groupe**, avec des quantités identiques à celles du fichier rempli.
2. Le prototype a trouvé ce que le convertisseur a perdu : **les unités de 3 articles** (série 1 :
   6.05 « m² », 6.06 « m² », 7.15 « Kg ») sont vides dans l'Excel rempli. Le « ² » en exposant et
   le « Kg » majuscule ont disparu à la conversion.
3. Le bordereau donne beaucoup plus que des quantités : **les recettes des bétons et mortiers**,
   les couches et épaisseurs des enduits, les matériaux exigés, ce qui est inclus et exclu de
   chaque prix, et le lieu de prise des fournitures. Avec cela, HYDRA peut déjà calculer
   les besoins en ciment, sable, granulats, chaux et acier du lot.
4. Il ne donne pas les **rendements**, les **prix des ressources**, les **coûts des engins et de
   la main-d'œuvre**, ni la **répartition des quantités par ouvrage**. Ce sont les données que
   l'entreprise doit apporter, puis corriger avec le réel.
5. **33 articles sur 129 font 80 % du montant.** C'est là que le sous-détail doit être juste
   d'abord.
6. Le client **exige un sous-détail de chaque prix** (page 2 du BPDE). Le premier livrable
   utile de HYDRA est donc : importer le PDF, contrôler, puis produire le bordereau rempli **et**
   les sous-détails au format demandé.

## 1. D'où vient le bordereau et pourquoi l'Excel était faux

| Étape actuelle | Problème | Remplacement dans HYDRA |
|---|---|---|
| Téléchargement du PDF sur le site d'appels d'offres (probablement **TUNEPS**, le portail des achats publics tunisiens : à confirmer) | Aucun | On garde le PDF d'origine comme **pièce source**, avec son empreinte (hash) et sa date |
| Conversion par un site gratuit PDF → Excel | Colonnes éclatées (≈ 53), cellules fusionnées, unités perdues, nombres en texte | Lecture directe du PDF par HYDRA (positions des mots) ; jamais de convertisseur externe |
| Saisie des prix et formules à la main | Plages SOMME fausses (4 erreurs), 5 prix manquants | Les montants sont **calculés** par HYDRA ; l'humain ne saisit que les prix unitaires |
| Envoi du dossier | Pas de contrôle final | Contrôles bloquants avant export (§2.3) |

Le fichier envoyé sur le site d'appels d'offres reste un fichier sensible (données de
l'entreprise). Il ne doit jamais passer par un service en ligne gratuit.

## 2. Import fiable : PDF → articles structurés

### 2.1 Les étapes

```mermaid
flowchart LR
  A[PDF téléchargé] --> B{Texte ou scan ?}
  B -- texte --> C[Lecture des mots avec position]
  B -- scan --> C2[OCR, puis même lecture<br/>LATER]
  C --> D[Repérage des colonnes<br/>N°, désignation, unité, quantité]
  D --> E[Arbre : lot > série > titre > article > sous-article]
  E --> F[Contrôles C1 à C12]
  F --> G[Écran de vérification<br/>page PDF à gauche, articles à droite]
  G --> H[Version de bordereau validée<br/>identifiants stables]
```

- Le repérage des colonnes se fait **par position** (ici : N° à moins de 75 pt du bord, unité
  entre 355 et 395 pt, quantité entre 388 et 440 pt). Une unité et une quantité proches
  verticalement forment un couple, rattaché au dernier numéro de prix lu. Cela marche même
  quand la quantité est imprimée au-dessus de l'unité (cas des articles 10.12.1, 10.13,
  10.17.2, 10.17.6 de ce lot).
- Les positions des colonnes sont **détectées sur l'en-tête** « Unité / Quantité » de chaque
  page, pas codées en dur (le prototype les code en dur : à généraliser).
- Un sous-article hérite du texte de son parent : « 7.9.2 DE 160 mm » ne veut rien dire sans
  « 7.09 Conduites en polyéthylène série assainissement PN6 ».
- Chaque article garde **la page source** : un clic sur l'article ouvre la page du PDF.

### 2.2 Résultat sur le lot 2 (prototype)

| Mesure | Valeur |
|---|---|
| Numéros de prix lus | 150 |
| Articles avec unité et quantité | 129 (série 1 : 52, série 2 : 77) |
| En-têtes de groupe sans quantité | 21 (ex. 1.02, 7.09, 9.01, 10.17) : attendu |
| Titres | 17 (7 en série 1, 10 en série 2) |
| Quantités comparées au fichier rempli | 126 identiques, 3 absentes du fichier rempli faute d'unité |
| Montant HT recalculé (quantité × prix unitaire rempli) | de l'ordre de **1,2 M DT** (série 1 ≈ 27 %, série 2 ≈ 73 %) |
| Articles à prix zéro dans le fichier rempli | 5 (série 2 : 9.03.1, 9.04.1, 9.04.2, 9.05.1, 9.05.2) |

### 2.3 Contrôles d'import (règles proposées)

Ils suivent la règle déjà écrite dans `BORDEREAU-ANALYSIS` §6 : **on n'écarte jamais un fichier,
on importe et on signale ligne par ligne**. Les contrôles marqués BLOCK empêchent seulement
l'export de l'offre.

| ID | Contrôle | Niveau |
|---|---|---|
| IMP-C1 | Chaque article feuille a une unité connue (m3, m2, ml, kg, U, Ens, Forf) et une quantité > 0 | WARN à l'import, BLOCK à l'export |
| IMP-C2 | Unité écrite gardée telle quelle (`unite_brute`) et unité normalisée à part | info |
| IMP-C3 | Numérotation : pas de doublon dans une même série, pas de saut (ex. 7.13 puis 7.15 : 7.14 absent dans ce lot) | WARN |
| IMP-C4 | Nombre d'articles par titre et par série affiché, à comparer au PDF | info |
| IMP-C5 | Chaque article a sa page source | BLOCK |
| IMP-C6 | Total de titre = somme de ses articles ; récapitulatif de série = somme des titres ; lot = somme des séries (calculés, jamais saisis) | BLOCK à l'export |
| IMP-C7 | Prix unitaire manquant ou nul | BLOCK à l'export (5 cas ici) |
| IMP-C8 | Montant en lettres = montant en chiffres (réutilise `lettres.py`) | BLOCK à l'export |
| IMP-C9 | Taux de TVA lu dans le document (« T.V.A (19 %) ») et comparé au paramètre daté | WARN |
| IMP-C10 | Nouvelle version d'un bordereau (avenant, rectificatif) : différences ligne par ligne avec la précédente | info |
| IMP-C11 | Ratios de cohérence entre articles (§5) | WARN |
| IMP-C12 | Second lecteur indépendant (ex. extraction par tableau) : les deux lectures doivent donner les mêmes couples (numéro, unité, quantité) | WARN si différence |

## 3. Ce que dit vraiment le bordereau (lecture complète)

### 3.1 Structure

| Série | Titres | Articles | Part du montant |
|---|---|---|---|
| 1 — Achèvement du RSE 500 m³ | 1 Fouilles · 2 Remblais · 3 Bétons · 4 Aciers · 5 Coffrages · 6 Enduits, badigeons · 7 Équipements divers | 52 | ≈ 27 % |
| 2 — Chambre des vannes, station de reprise, brise-charge, loge gardien, abri de javellisation, clôtures | 1 Fouilles · 2 Remblais · 3 Bétons · 4 Aciers · 5 Coffrages · 6 Maçonnerie, plancher · 7 Enduits · 8 Étanchéité · 9 Équipements d'ouvrages et conduites · 10 Travaux divers | 77 | ≈ 73 % |

Remarque importante : **la série 2 regroupe six ouvrages, mais ses quantités ne sont pas
réparties par ouvrage** (les 104 m³ de béton B5/350 sont pour tous les ouvrages ensemble). Pour
planifier par ouvrage, il faudra répartir les quantités (à la main, ou depuis les plans).

### 3.2 Données techniques réutilisables

| Donnée | Où | Usage dans HYDRA |
|---|---|---|
| Recettes des bétons B1 à B7 (ciment CEM I 42,5 HRS en kg/m³, sable et granulats en litres) | p. 7 et 22 | Matériaux par m³ de béton, calculés. Pour B4 et B5, sable et granulats « déterminés par l'entrepreneur » (*) : à saisir |
| Mortiers M1, M2, M3 (ciment, chaux, sable) | p. 7 et 22 | Matériaux des enduits et maçonneries |
| Enduits E1 à E8 : couches et épaisseurs | p. 7, 12, 13, 26 | Ex. E3 = 5 mm M3 + 15 mm M2 + 5 mm M2 → ciment, chaux, sable par m² |
| Matériaux exigés | toutes les pages | Acier Fe E40A et Fe E24, PEHD assainissement PN6 DE 110 et 160, briques 6 et 12 trous, membrane bitume polypropylène 4 mm, polyane 65 µm, aluminium, galvanisation à chaud… |
| « Y compris » et « payé à part » | chaque article | Ce que le sous-détail doit contenir. Ex. le béton B5/350 exclut aciers et coffrages ; la clôture inclut fouille, béton, coffrage, enduit, peinture |
| Prix rendus au site du chantier | p. 2 | Le transport est dans chaque prix |
| Fournitures du client à prendre au **parc du client, à environ 300 km** | p. 2, 28 | Les articles « pose seule » (vannes, débitmètres, crépines, robinets à flotteur, soupapes) portent un vrai coût de transport : parc → chantier (distance à vérifier) |
| Tableau d'équivalence linéaire des raccords | p. 31 | Règle de métré (ex. un coude fonte = 3 ml en transport, 4 ml en pose) : table de paramètres |
| Règles de métré | p. 4, 8, 19 | Béton payé au volume réel sans déduire les armatures ; tranchée = diamètre + 50 cm ; remblai « mesuré au vide remblayé » |
| Modèle de sous-détail exigé | p. 2 | Format de sortie : nature des travaux, quantité, prix unitaire, total partiel, prix de revient, coefficient, prix de vente |

### 3.3 Familles de sous-détail

Chaque article est rangé dans une famille, qui dit **quel type de décomposition** il demande
(colonne « Famille » du tableau joint).

| Famille | Articles | Part | Ce qui pilote le coût |
|---|---|---|---|
| Fourniture et pose (menuiserie métallique, tuyauterie galvanisée, PEHD, carrelage, équipements…) | 47 | 27,7 % | Prix d'achat fournisseur, puis pose |
| Ouvrage composite (clôtures types 1 et 2, portails, fosse septique) | 4 | 16,4 % | Un mini-métré par mètre de clôture : fouille, gros béton, béton armé, briques, enduit, peinture |
| Enduits et peintures | 13 | 13,0 % | Main-d'œuvre (rendement m²/jour), mortier calculé |
| Coffrage | 2 | 11,1 % | Main-d'œuvre, bois et réemplois |
| Acier | 4 | 7,6 % | Prix de l'acier, chutes, façonnage |
| Béton | 11 | 7,1 % | Ciment, granulats, centrale ou bétonnière, transport |
| Remblais et granulats | 12 | 6,6 % | Prix carrière et distance de transport |
| Étanchéité | 7 | 4,4 % | Membrane, main-d'œuvre spécialisée ou sous-traitant |
| Maçonnerie et plancher | 5 | 3,9 % | Briques, corps creux, mortier, main-d'œuvre |
| Terrassement | 11 | 1,3 % | Heures de pelle et de camion, nature du sol |
| Forfaits (essai du RSE, passivation des armatures) | 2 | 0,6 % | Estimation globale |
| Pose seule de fournitures MO-A | 11 | 0,3 % | Transport depuis le parc du client, main-d'œuvre, petit matériel |

### 3.4 Les articles qui comptent (Pareto)

33 articles font 80 % du montant. Les 10 premiers :

| Rang | Article | Quantité | Cumul |
|---|---|---|---|
| 1 | S2 10.12.2 Clôture type 2 (entre voisins) | 239 ml | 10 % |
| 2 | S1 5.01.1 Coffrage ordinaire | 650 m² | 17 % |
| 3 | S2 9.02.1 Fourniture tuyauterie galvanisée | 3 500 kg | 23 % |
| 4 | S2 4.01 Acier HA Fe E40A | 6 921 kg | 28 % |
| 5 | S2 10.07 Menuiserie métallique | 3 822 kg | 33 % |
| 6 | S2 10.12.1 Clôture type 1 (façade) | 110 ml | 38 % |
| 7 | S2 3.05 Béton B5/350 | 104 m³ | 43 % |
| 8 | S2 5.01 Coffrage ordinaire | 446 m² | 47 % |
| 9 | S2 9.06 PEHD assainissement DE ≤ 160 | 400 ml | 50 % |
| 10 | S2 6.02.2 Briques 12 trous à plat | 282 m² | 53 % |

Règle proposée **EST-01** : HYDRA trie les articles par montant et demande un sous-détail
complet d'abord pour ceux qui font 80 % ; les autres peuvent partir d'un ratio de la famille.

## 4. Ce qu'on peut tirer du bordereau, ce qui manque

| Donnée | Dans le bordereau ? | D'où elle viendra dans HYDRA |
|---|---|---|
| N°, désignation, unité, quantité, hiérarchie | Oui | Import (§2) |
| Matériaux exigés et dosages | Oui, en grande partie | Import + extraction (`BORDEREAU-ANALYSIS` §7.3) |
| Quantités de sable et granulats des bétons B4 et B5 | Non (« à déterminer par l'entrepreneur ») | Formule de l'entreprise, saisie une fois |
| Composition des enduits E1 et E5 | Non (fiche du fournisseur) | Fiche produit du fournisseur |
| **Rendements** (ml/jour, m²/jour, heures par m³) | **Non** | Bibliothèque d'équipes types (M22-1), puis réel (M22-5) |
| **Prix des matériaux** (ciment, acier, PEHD, bois, membrane, briques…) | **Non** | Prix fournisseurs datés (M14), demandes de prix |
| **Coût de la main-d'œuvre** par catégorie | Non | Taux chargés avec CNSS (M18, `09`) |
| **Coût horaire des engins** | Non | Calcul engin (M18) ou prix de location |
| Distances (carrière, décharge, parc du client → chantier) | Non | Saisie par projet |
| Répartition des quantités par ouvrage (série 2) | Non | Plans d'exécution, ou répartition manuelle |
| Délai d'exécution, avance, retenue de garantie, pénalités | Non (dans le CCAP) | Import du CCAP ou saisie dans M21 |
| Délai de paiement du client | Non | Appris des décomptes passés (M24-4) |
| Frais de chantier et frais généraux, coefficient | Non | Paramètres de l'entreprise |

## 5. Contrôles de cohérence révélés par ce lot

Ces ratios sont ce que HYDRA doit vérifier automatiquement (IMP-C11). Ils ne disent pas qu'il y
a une erreur ; ils disent où regarder.

| Ratio | Série 1 | Série 2 | Repère habituel |
|---|---|---|---|
| Coffrage par m³ de béton armé | 650 m² / 20 m³ = **32,5 m²/m³** | 446 / 106 = 4,2 m²/m³ | à valider par l'entreprise (souvent quelques m²/m³) |
| Acier par m³ de béton armé | 2 100 kg / 20 m³ = 105 kg/m³ | 7 783 / 106 = 73 kg/m³ | à valider |
| Pose de fournitures MO-A à prix zéro | — | 5 articles à 0 DT | un vrai coût existe (transport depuis le parc du client, pose, mise en service) |

Le ratio coffrage de la série 1 est très élevé : peut-être des coffrages pour des parties déjà
bétonnées ou des quantités du marché arrêté. C'est une question pour l'entreprise, pas une
correction (règle du gérant : on signale, on ne corrige pas).

## 6. Le modèle de données par article : « les fils »

L'idée du gérant : chaque article est relié à tout, comme les fils dans un ordinateur. Si un
fil bouge (un prix, une quantité, une date), tout ce qui est branché dessus se recalcule. Le
doc `35` dit déjà « l'article du bordereau est le fil ».

```mermaid
flowchart TB
  ART((Article du bordereau<br/>identifiant stable))
  ART --- SD[Sous-détail<br/>déboursé sec, PR, PV, marge]
  SD --- OE[Ouvrages élémentaires<br/>équipe type + rendement]
  OE --- RES[Ressources<br/>MO, matériaux, engins, ST]
  RES --- PX[Prix datés<br/>fournisseurs, location]
  ART --- TAC[Tâches de planning<br/>par ouvrage, durée = qté / rendement]
  TAC --- MOIS[Mois<br/>dépenses et production]
  ART --- ATT[Attachements → décomptes → encaissements]
  ART --- ACH[Besoins matières → BC → BL → stock → sorties]
  ART --- ST[Contrats et attachements ST]
  MOIS --- SIM[Simulation de trésorerie<br/>scénarios]
  ATT --- SIM
  ACH --- SIM
```

### 6.1 Objets (première version, à valider)

> **Mise à jour 18/12/2026** : `RepartitionArticleOuvrage` et le sous-détail servent aussi à **suggérer l'article** d'un achat (ressource + ouvrage + période) : voir `46` §2.2.


| Objet | Champs principaux | Règle |
|---|---|---|
| `Bordereau` (version) | marché ou offre, source (fichier, hash, date de téléchargement, site), version (initial, rectificatif, avenant) | Le PDF source est gardé |
| `ArticleBordereau` | id stable, chemin (lot / série / titre), n°, parent, désignation complète, `unite_brute`, unité, quantité, PU, page source, famille, `fourniture_client` (oui / non, lieu de prise), inclus, exclus, `specs` (dosage, DE, DN, PN, matériau) | `35` ART-04 : même article = même id entre versions |
| `Ouvrage` | type (réservoir, chambre des vannes, station, brise-charge, loge, abri, clôture…) | `BORDEREAU-ANALYSIS` §7.1 |
| `RepartitionArticleOuvrage` | article, ouvrage, quantité | Somme = quantité de l'article (série 2) |
| `OuvrageElementaire` (bibliothèque) | nom, unité, équipe type, rendement par jour, composants | BR-12-01 : réutilisable entre marchés |
| `Composant` | ressource, quantité par unité, chute en % | Ex. 0,350 t de ciment par m³ de B5/350 |
| `Ressource` | type (MO, matériau, engin, ST, frais), unité | |
| `PrixRessource` | ressource, prix, date, source, fournisseur, validité | BR-12-03 : prix datés |
| `SousDetail` | article, lignes (ouvrage élémentaire × quantité), déboursé sec, frais, coefficient, prix de vente, marge | Exportable au modèle MO-A p. 2 |
| `Scenario` | base, hypothèses modifiées (prix, rendements, dates, délai client) | Ne touche jamais aux données réelles |

### 6.2 Exemple : S2 3.05 béton B5/350, 104 m³

| Ligne | Quantité par m³ | Source |
|---|---|---|
| Ciment CEM I 42,5 HRS | 0,350 t | Bordereau (recette B5/350) |
| Sable 0/4 | à saisir (*) | Formule de l'entreprise |
| Granulats 4/20 | à saisir (*) | Formule de l'entreprise |
| Plastifiant, produit de cure | selon fournisseur | Fiche produit |
| Équipe de bétonnage (chef, ouvriers, bétonnière ou centrale, vibreur) | heures = 1 / rendement | Bibliothèque, à fournir |
| Transport et essais (éprouvettes, laboratoire) | forfait par m³ | Inclus d'après la p. 8 |
| Aciers et coffrages | 0 | « Payés à part » (articles 4.01, 4.02, 5.01) |

Avec les recettes du bordereau et les quantités, HYDRA calcule déjà (feuille « Besoins
matières » du tableau joint, hypothèses notées) : environ **66 t de ciment**, 101 m³ de sable,
130 m³ de granulats, 3 t de chaux, **8,9 t d'acier HA** et 1 t de ronds lisses pour tout le lot.
Ces chiffres sont des ordres de grandeur ; ils seront justes quand les formules B4 et B5 et
les compositions E1 et E5 seront saisies.

## 7. Simulation et optimisation par article

### 7.1 Ce que l'article permet de simuler

- **Sensibilité aux prix** (calculable dès l'import) : 1 DT de plus par kg d'acier coûte
  environ 9 900 DT sur le lot ; 10 DT de plus par tonne de ciment coûtent environ 660 DT ;
  1 DT de plus par kg de tuyauterie galvanisée coûte 4 100 DT. HYDRA affiche ces chiffres pour
  dire **quels prix il faut négocier ou bloquer d'abord**.
- **Courbe de dépenses et de recettes** : chaque tâche (article × ouvrage) a un coût (sous-détail)
  et une valeur (PU × quantité) répartis dans le temps. Avec le délai de paiement du client et
  la retenue de garantie, on obtient le besoin de trésorerie (`12` §5).
- **Scénarios « et si… »** sur un article : prix de l'acier + 15 %, rendement des clôtures
  − 20 %, livraison des fournitures MO-A retardée d'un mois.

### 7.2 Leviers d'optimisation visibles sur ce lot

1. **Attacher tôt ce qui rapporte** : les clôtures (16 % du lot) et la menuiserie métallique sont
   indépendantes du réservoir ; elles peuvent avancer en parallèle et produire des attachements
   tôt.
2. **Achats groupés** : ciment (≈ 66 t), acier (≈ 9,9 t), tuyauterie galvanisée (4 100 kg) ;
   négocier un crédit fournisseur sur ces trois lignes réduit le besoin de trésorerie.
3. **Un seul voyage au parc du client** pour toutes les fournitures MO-A (vannes, débitmètres,
   crépines, robinets à flotteur, soupapes), au bon moment du planning.
4. **Marge par article** : comparer le prix de vente au déboursé sec article par article, pour
   savoir où l'offre gagne et où elle perd (ex. les 5 poses à 0 DT).

L'optimisation mathématique reste **plus tard** (`12` §6, étape C), quand les rendements et les
délais clients réels seront connus.

## 8. Ce que ce document change dans le plan

| Où | Changement proposé |
|---|---|
| `BORDEREAU-ANALYSIS` §8, question 1 | **Répondue** : les bordereaux arrivent en PDF texte depuis le site d'appels d'offres. L'import doit lire le PDF |
| `10` M21 | Ajouter **M21-0 Import du bordereau PDF** avec contrôles IMP-C1 à C12 et écran de vérification, avant M21-2 |
| `10` M21-2 | Sortie au **format de sous-détail MO-A** (p. 2) en plus du bordereau rempli |
| `10` M22-1 | Familles de sous-détail (§3.3) comme point de départ de la bibliothèque |
| `12` §2 | Ajouter EST-01 (Pareto 80 %) et le calcul automatique des matériaux depuis les recettes du bordereau |
| `35` | L'article porte `fourniture_client` et `RepartitionArticleOuvrage` (série multi-ouvrages) |

## 9. Premier pas concret

**Étape 1 — Import et contrôle du bordereau (offre)** : importer ce PDF, afficher les 129
articles avec leur page, appliquer les contrôles, laisser saisir les prix unitaires, exporter
le bordereau rempli (montants et lettres calculés). Test d'acceptation sur ce lot :
- 129 articles, 21 en-têtes, 17 titres, quantités identiques au PDF ;
- les 3 unités perdues par le convertisseur sont présentes ;
- les 5 prix à zéro et le saut 7.14 sont signalés ;
- le total recalculé est égal à la somme des quantités × prix unitaires remplis (valeur exacte hors dépôt).

**Étape 2 — Bibliothèque pour les 33 articles qui font 80 %** : une équipe type et un rendement
pour chacun, avec les prix de l'entreprise.

**Étape 3 — Sous-détail et export au format MO-A**, puis besoins matières et sensibilité.

**Étape 4** — branchement sur M23 (planning) et M24 (simulation), déjà prévus dans `10`.

## 10. Questions pour le gérant

1. Le site est-il bien **TUNEPS** ? Les bordereaux y sont-ils toujours des PDF texte ?
2. Pour les 10 premiers articles du tableau §3.4, quels **rendements** et quels **prix d'achat**
   avez-vous utilisés pour cette offre ?
3. Avez-vous un **sous-détail** déjà rempli pour une offre passée (Excel ou papier) ? Il servirait
   de premier modèle pour la bibliothèque.
4. Le ratio coffrage de la série 1 (32,5 m² par m³) correspond-il au chantier réel ?
5. Les 5 poses à 0 DT (débitmètres, crépines, robinets à flotteur) : est-ce voulu ?
