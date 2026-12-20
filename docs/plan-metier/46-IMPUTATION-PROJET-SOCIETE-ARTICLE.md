# 46 — Chaque dinar à sa place : projet ou société, et article du bordereau, sans fatiguer l'utilisateur

> **État au 18/12/2026** : codé en partie (« Siège » V1.3, coûts par lot V1.7 ; choix exacts : `39` §9.3, D143, D147). Le reste est pour la version 2.

Version 0.1 du 17/12/2026. Recherche et plan seulement : **rien n'est codé**. Publié le 18/12/2026. Suite des docs `44` (chaîne et bon de paiement) et
`45` (factures). S'appuie sur `35` §2 (l'article comme fil, règles ART-01 à ART-05, dans le dépôt),
`40` §6 (les fils de l'article), `42` §2 (l'article vu par chaque rôle), `12` §2 (sous-détail),
`19` ST-6 (catégories).

Valeurs de départ d'expert marquées **(H)**, réglables par société.

## 0. En bref

1. **Le besoin du gérant (17/12/2026)** : un bon de paiement ou une facture appartient soit à un
   **projet**, soit à la **société** (ex. un PC pour le bureau). Et l'argent doit être relié au
   **bordereau**, jusqu'à l'**article**, dès le premier jour, pour que l'estimation et la
   simulation futures (`12`, `40`, `42`) se nourrissent de vrais coûts. Sans rendre la saisie dure.
2. **Tous les logiciels du BTP font la même chose** : une « clé de coût » en quelques segments
   (Procore : sous-projet + code de coût + type de coût ; Sage : chantier + phase + code + type ;
   HCSS : le code de coût **naît de l'article de l'offre** et le terrain y saisit heures et
   quantités). Et ils rendent la saisie facile de la même façon : **valeurs par défaut**, **la clé
   est choisie une fois en amont et héritée**, **règles automatiques**, et maintenant
   **suggestions apprises** que l'humain confirme.
3. **La clé HYDRA a quatre segments** : **Porteur** (un projet, ou le « Siège » de la société) ·
   **Où dans le bordereau** (lot, ouvrage ou article, le plus fin connu) · **Nature** (matériaux,
   engins, ST…) · **Ressource** (ciment HRS, gasoil, pelle 20 t…, facultatif). C'est la règle
   ART-01 de `35`, précisée.
4. **Le secret pour que ce soit facile** : l'utilisateur ne choisit **jamais** parmi 300 articles.
   Il dit **quoi** (la ressource) et **où** (le chantier, l'ouvrage) ; HYDRA **propose** l'article
   à partir du sous-détail et du planning (quels articles consomment du ciment dans cet ouvrage
   ce mois-ci ?), au plus 3 à 5 choix, avec un choix par défaut. Chacun ne remplit que **ce qu'il
   sait** : le chef de chantier l'ouvrage, l'acheteur la ressource, le conducteur de travaux
   l'article.
5. **Le bon de paiement redessiné** n'a presque rien à imputer : il paie des factures déjà imputées
   et **montre** la ventilation. Seuls les bons sans facture (caisse, frais directs) demandent une
   imputation, sur une ligne de trois champs dont deux sont pré-remplis.
6. **Mesurer la qualité au lieu de l'exiger partout** : HYDRA affiche par projet le « % du coût
   imputé jusqu'à l'article ». Le lot suffit au début ; le gérant monte l'exigence quand
   l'équipe est prête.

## 1. Projet ou société : qui porte la dépense

### 1.1 Les porteurs

| Porteur | Exemples | Compte dans le coût d'un projet ? | Rapport avec le bordereau |
|---|---|---|---|
| **Projet — coût direct** | Ciment, tubes, ST, location de pelle pour le chantier P1 | Oui | Lot, ouvrage ou article |
| **Projet — frais de chantier** | Installation de chantier, gardiennage, eau et électricité du chantier, baraque, panneau | Oui | Aucun article : poste « frais de chantier » du projet, réparti sur les articles par ART-03 pour les calculs |
| **Projet — offre (avant le marché)** | Achat du dossier d'appel d'offres, caution provisoire (mouvement, pas un coût, `15` §5), déplacements | Oui, sur l'**offre** ; si l'offre est gagnée, l'historique suit le projet | Aucun |
| **Siège — frais généraux** | Loyer du bureau, salaires du bureau, téléphone, comptable, assurances générales | Non (sauf calcul du coefficient, §1.3) | Aucun |
| **Siège — investissement** | **PC du bureau**, véhicule, engin acheté | Non : c'est un bien de la société (catégorie « Investissements » de ST-6) ; s'il sert aux chantiers, son coût y entre par **location interne** (coût horaire, `42` §1) | Aucun |
| **Partagé** | Une facture de gasoil pour 3 chantiers, un camion qui sert à 2 projets | Oui, par **répartition** déclarée (60/40, par jours, par litres) | Selon chaque part |
| **Partenaire / associé / mouvement interne** | Apport, prêt d'associé, transfert entre poches | **Jamais** (EX-ST6.2) | Aucun |

Proposition (D-IM1) : chaque société a un porteur permanent **« Siège »** qui se comporte comme un
projet (mêmes écrans, mêmes bons) ; la spécification de référence prévoyait déjà un projet
« Bureau » pour la paie et les frais de bureau. Ainsi **toute** ligne de coût a un porteur, et
aucun écran n'a deux cas.

### 1.2 Comment l'utilisateur choisit (sans y penser)

- Celui qui saisit est **rattaché** à un chantier (chef de chantier, magasinier de chantier) : le
  porteur est **pré-rempli**, il ne le change que s'il le faut.
- Au bureau, le porteur vient du **document amont** (le BC dit pour quel chantier ; la facture hérite).
- Un tiers peut avoir un **porteur par défaut** (le propriétaire du bureau → Siège ; STEG compteur X
  → chantier P1). C'est le même principe que Sage 100 Contractor, qui prend le code et le type de
  coût sur la fiche du fournisseur, et que les « modèles de répartition analytique » d'Odoo
  (s'appliquent seuls selon le fournisseur, l'article ou le compte).
- Le choix « Siège » masque les champs bordereau : on ne demande pas d'article pour un PC.

### 1.3 Le Siège nourrit l'estimation

Le sous-détail (`12` §2) a une ligne « frais généraux et marge » : aujourd'hui un coefficient
deviné. Avec le Siège imputé proprement, HYDRA calcule chaque année le **vrai taux de frais
généraux** = coûts du Siège ÷ production des chantiers, et le propose comme coefficient pour les
prochaines offres. C'est l'exemple le plus simple de « la donnée d'aujourd'hui sert l'idée de
demain ».

## 2. La clé d'imputation (précise ART-01 de `35`)

### 2.1 Les quatre segments

| Segment | Valeurs | Obligatoire ? | Qui le connaît | Équivalent ailleurs |
|---|---|---|---|---|
| **Porteur** | Projet (ou offre) · Siège · Partagé (répartition) | **Toujours** | Tout le monde | Procore : projet / sous-projet ; Sage : chantier |
| **Où dans le bordereau** | Lot → série → **ouvrage** → **article** ; ou « frais de chantier » ; ou « hors bordereau » (ART-05) | Lot au minimum pour un coût direct (H) ; l'article est **suggéré** | Chef de chantier (ouvrage), conducteur de travaux (article) | Procore : code de coût (hiérarchique) ; Sage : phase + code ; HCSS : article de l'offre + activité |
| **Nature** | Catégories ST-6 : matériaux, matériel et engins, ST, main-d'œuvre, transport, énergie… | **Toujours** (déduite de la ressource) | Acheteur, comptable | Procore et Sage : type de coût |
| **Ressource** | Catalogue : ciment HRS, sable 0/4, tube PEHD Ø200 PN16, gasoil, pelle 20 t, équipe de pose… | Facultatif ; **obligatoire pour les achats sur BC** (la ligne de BC est une ressource) | Acheteur, magasinier | Ressources de l'estimation (HCSS, `40` §6.1) |

Pourquoi la ressource compte autant que l'article : le sous-détail est écrit en **ressources par
unité d'article** (0,350 t de ciment par m³ de B5/350, `40` §6.2). Si le coût réel est connu par
ressource et par ouvrage, HYDRA peut **retrouver l'article** et comparer le réel au prévu
ressource par ressource. C'est ce que fait HCSS dans les deux sens : l'offre crée les codes de coût,
et les heures, engins et quantités saisis sur le terrain reviennent dans l'estimation comme
**rendements historiques**.

### 2.2 La suggestion d'article : comment HYDRA trouve l'article à la place de l'utilisateur

```mermaid
flowchart LR
  Q[Quoi : ressource<br/>ex. ciment HRS] --> F
  O[Où : chantier + ouvrage<br/>ex. réservoir R1] --> F
  T[Quand : ce mois] --> F
  F{Filtre HYDRA} --> S1[Articles du sous-détail<br/>qui consomment cette ressource]
  S1 --> S2[… dans cet ouvrage<br/>répartition article-ouvrage, 40 §6.1]
  S2 --> S3[… en cours ce mois<br/>planning ou attachements récents]
  S3 --> P[Proposition : 1 à 5 articles<br/>et une répartition par défaut]
```

| Cas | Ce que HYDRA propose | Action de l'utilisateur |
|---|---|---|
| Un seul article possible (gravier pour la couche de pose, un seul article de lit de pose dans l'ouvrage) | Cet article, coché | Aucune |
| Plusieurs articles (ciment pour béton B4 **et** B5 dans le réservoir) | Les 2–3 articles, avec une **répartition au prorata du prévu restant** | Accepter (1 clic) ou corriger |
| Pas de sous-détail encore (V1) | Articles du lot qui ont la même **famille** (`40` §3.3 : terrassement, conduite, béton…) | Choisir ou laisser au lot |
| Ressource inconnue du sous-détail | Rien : imputation au **lot** et tâche « à préciser » au conducteur de travaux | Le conducteur précise plus tard (ou jamais : le lot suffit, ART-03 répartit) |

La répartition proposée n'est **pas** inventée : elle suit le sous-détail et le prévu restant. Elle
est marquée « répartition proposée » et peut être corrigée plus tard quand l'attachement montre où
le travail a vraiment été fait (ART-03, recalculable).

### 2.3 Règles d'imputation (le gérant les écrit, HYDRA les apprend)

| Type | Exemple | Effet |
|---|---|---|
| **Règle fixe** | Tiers = propriétaire du bureau → Siège, nature Loyer | S'applique seule (comme les modèles d'Odoo : toutes les conditions doivent être vraies, la première règle dans l'ordre gagne) |
| **Règle de répartition** | Facture gasoil de la station X → 50 % P1, 30 % P2, 20 % Siège (ou selon les bons de gasoil par véhicule) | Ventilation automatique |
| **Suggestion apprise** | Les 3 dernières factures de la carrière Y ont été imputées à P1, lot 2, gravier | Proposée, jamais appliquée seule ; après N confirmations sans correction (H : 3), proposée au gérant comme règle fixe |
| **Suggestion par lecture** (V3, **mise de côté par D160** : pas de lecture par IA ; la « suggestion apprise » ci-dessus reste, c'est un comptage des choix passés) | Facture qui cite « Chantier P1 » ou un n° de BC | Proposée, comme les outils d'IA de comptabilité BTP (Adaptive) : s'il n'est pas sûr, il **demande** au lieu de deviner, et chaque correction améliore la suite |

## 3. Choisir une fois, au plus tôt, et hériter (ART-02 en pratique)

| Document | Qui saisit | Ce qu'il choisit | Ce qui est hérité |
|---|---|---|---|
| **Demande d'achat** (chantier) | Chef de chantier | Ressource (dans le catalogue, avec photo), quantité, **ouvrage** (liste courte des ouvrages du chantier) | Porteur = son chantier |
| **Bon de commande** | Acheteur | Fournisseur, prix ; vérifie l'article proposé | Ressource, quantité, porteur, ouvrage, article proposé |
| **Contrat ST** | Conducteur de travaux | **Articles du bordereau** confiés au ST (le contrat ST est écrit en articles, `16` §8) | — |
| **BL / réception** | Magasinier ou chef de chantier | Quantité reçue (et destination : chantier ou magasin) | Tout le reste |
| **Facture** | Personne (lue depuis le XML ou rapprochée, `45`) | Rien, si elle est rapprochée au BC / BL / contrat | Toute la clé, ligne par ligne |
| **Bon de paiement** | Personne | Rien (il paie des factures) | Ventilation affichée |
| **Sortie de stock** | Magasinier | Ouvrage (liste courte) | Article proposé ; le coût entre dans le chantier **à la sortie**, pas à l'achat (F-04) |
| **Bon de caisse, frais directs sans facture amont** | Porteur de caisse ou bureau | Quoi + où (§4.3) | Porteur pré-rempli |

Règle pour le stock (D-IM5) : un achat pour le **magasin** n'a **pas** d'article ; il en reçoit un
à la **sortie** vers un chantier. Cela évite les imputations fausses « au cas où ».

## 4. Le bon de paiement redessiné (complète `44` §4.2)

### 4.1 Principe

Le bon n'est pas l'endroit où l'on impute ; c'est l'endroit où l'on **voit** l'imputation et où
l'on corrige ce qui manque. Trois parties :

```
┌─ BON DE PAIEMENT BP-2026-00412 ─────────────────────── couloir ORANGE ─┐
│ À : Carrière Y (MF 1234567/A)   RIB 0812…   Virement depuis Banque 1   │
│ Net à payer : 18 420,000 TND   (dix-huit mille quatre cent vingt…)     │
├─ CE QU'ON PAIE ────────────────────────────────────────────────────────┤
│ Facture F-2026-118  (BC-0233 ✔ BL-0451 ✔)        12 300,000            │
│ Facture F-2026-131  (BC-0240 ✔ BL-0477 ✔)         6 600,000            │
│ − RS 1 %                                           −  189,000          │
├─ OÙ VA CET ARGENT (calculé, lecture seule) ────────────────────────────┤
│ P1 · Lot 2 · Réservoir R1 · art. 3.05 béton B5/350   9 840  53 % │
│ P1 · Lot 2 · Réservoir R1 · art. 3.04 béton B4      2 460  13 % │
│ P2 · Lot 1 · Conduite · art. 1.12 lit de pose       6 600  36 % │
│ Imputé jusqu'à l'article : 100 %   ✔                                    │
└────────────────────────────────────────────────────────────────────────┘
```

- Un bon peut régler des factures de **plusieurs projets** (même fournisseur) : la ventilation le
  montre, chaque part va au bon projet dans le grand livre.
- Si une facture réglée n'est imputée qu'au lot, la ligne affiche « lot 2 (article à préciser) » en
  orange ; le bon **n'est pas bloqué** pour cela (WARN), sauf si le gérant a mis le projet en
  exigence « article » (§6).

### 4.2 Bon sans facture amont (avance, acompte, frais direct)

Une seule ligne, trois champs, deux déjà remplis :

| Champ | Pré-rempli par | Exemple |
|---|---|---|
| **Pour quoi** (ressource ou nature, recherche avec mots courants : « gasoil », « pneu », « PC ») | Dernier choix pour ce tiers | Gasoil |
| **Pour où** (projet / Siège / partagé) | Chantier de la personne, ou règle du tiers | P1 |
| **Article** (seulement si le porteur est un projet et la nature est un coût direct) | Suggestion §2.2 | Proposé ; sinon « frais de chantier » |

Le PC du bureau : « Pour quoi » = PC portable → nature Investissements ; « Pour où » = Siège ;
le champ Article **disparaît**. Trois clics.

### 4.3 Acompte ou avance à un fournisseur

Un acompte (avant facture) est imputé au **BC** qu'il concerne, donc hérite de sa clé ; il ne compte
pas dans le coût tant que la facture n'est pas arrivée (c'est une créance sur le fournisseur,
compte TIERS de `15` §4.1).

## 5. Ce qu'on gagne pour le futur (pourquoi le faire dès le départ)

| Donnée captée dès V1 | Ce qu'elle permet plus tard | Doc |
|---|---|---|
| Coût réel par article et par ressource | Comparer réel et prévu du sous-détail ; corriger les rendements (BR-12-02) | `12`, `40` |
| Coût réel par ouvrage | Base de prix « réservoir de 500 m³ », « chambre de vannes » pour les offres suivantes | `40` §3.3 |
| Quantités achetées vs quantités exécutées (attachements) | Écart théorique / réel (ciment sorti vs 0,35 t × m³ coulés) | `42` §2 |
| Dates de paiement réelles par fournisseur | Délais réels pour la simulation de trésorerie | `12` §5 |
| Coûts du Siège | Vrai coefficient de frais généraux (§1.3) | `12` §2 |
| Historique de nombreux projets | Classe de référence pour la simulation probabiliste (« 1 000 projets ») | `42` §4.3 |

Une donnée imputée « au hasard » est **pire** que pas de donnée : elle trompe l'estimation. D'où
la règle « le plus fin **connu** » (ART-01) et la mesure de qualité (§6) au lieu d'un article
obligatoire partout.

## 6. Mesurer et monter l'exigence petit à petit

| Indicateur par projet | Calcul | Seuil d'alerte (H) |
|---|---|---|
| **% imputé à l'article** | coût direct imputé jusqu'à l'article ÷ coût direct total | Montré au gérant ; objectif 60 % après 3 mois, 80 % après 6 mois |
| % « à préciser » vieux de plus de 30 jours | tâches non faites du conducteur | > 10 % → rappel |
| % de suggestions corrigées | corrections ÷ suggestions | > 30 % → la règle ou le sous-détail est mauvais |
| Coût « frais de chantier » ÷ coût direct | — | Sert l'estimation ; écart avec l'offre → alerte |

Exigence réglable **par projet** (D-IM6) : **lot** (défaut au démarrage) → **ouvrage** →
**article** pour les natures choisies (ex. matériaux et ST seulement, H). Le gérant monte d'un cran
quand l'indicateur est bon. Un projet ancien repris de l'Excel reste au niveau lot.

## 7. Ce que font les autres (recherche)

| Logiciel | Structure de la clé | Ce qui rend la saisie facile |
|---|---|---|
| **Procore** (Work Breakdown Structure) | Code budgétaire = **segments** : code de coût (hiérarchique, obligatoire), type de coût (liste plate, obligatoire), sous-projet (facultatif) + jusqu'à 10 segments libres ; l'ordre est réglé par la société | Une seule structure pour budget, engagements, factures ; types de coût par défaut attachés aux codes |
| **Sage 300 CRE / Sage 100 Contractor** | Chantier → phase → code de coût → type de coût | Le code et le type sont **pris sur la fiche du fournisseur** ; une facture peut être **répartie** entre plusieurs chantiers et phases, et le total réparti doit égaler le total comptable avant d'enregistrer |
| **HCSS HeavyBid → HeavyJob** (travaux publics, très proche de nos métiers) | Les codes de coût du chantier sont **créés depuis l'offre** (article + activité) ; chaque code garde un « code d'activité historique » qui le relie à l'estimation | Le chef d'équipe saisit heures, engins et quantités produites par code ; dès que la fiche est verrouillée, le rendement réel remonte dans l'estimation |
| **Odoo** (répartition analytique) | Plans analytiques, répartition en % | **Modèles de répartition** appliqués seuls selon le fournisseur, l'article, la catégorie, le compte, la société ; plan **obligatoire** ou facultatif réglable |
| **Adaptive** (IA pour comptabilité BTP) | Code de coût du client | Propose chantier et code d'après le fournisseur, le n° de BC, l'adresse et l'historique ; s'il doute, il **envoie à une personne** ; les écritures restent validées par un humain |

Ce qu'on reprend : la clé en segments (Procore), la valeur par défaut du fournisseur et la
répartition contrôlée (Sage), **la clé née de l'offre et le retour des rendements** (HCSS, c'est
exactement « l'article comme fil »), les règles automatiques ordonnées (Odoo), la suggestion qui
demande au lieu de deviner (Adaptive). Ce qu'on ne reprend pas : obliger l'utilisateur à taper un
code de coût (« 03-200-M ») : il choisit des mots et des images.

## 8. Ce que cela change dans les autres docs

| Doc | Changement proposé (au moment où le gérant autorise de pousser) |
|---|---|
| `35` §2 (dépôt) | ART-01 précisé en 4 segments ; ajouter ART-06 « suggestion d'article par ressource + ouvrage + période » et ART-07 « porteur Siège » |
| `19` ST-4 / ST-6 | Porteur « Siège » par société ; nature déduite de la ressource ; catalogue de ressources minimal |
| `44` §4.2 | Le bon montre la ventilation (§4.1) ; bon sans facture = ligne de 3 champs (§4.2) |
| `45` §4.3 | La facture lue (XML) reçoit sa clé par le rapprochement ou par une règle (§2.3) |
| `core/FLOWS.md` F-02, F-05, F-07, F-08 (dépôt) | Clé à 4 segments ; acompte imputé au BC |
| `40` §6.1 | `RepartitionArticleOuvrage` sert aussi à la suggestion d'imputation |

## 9. Ordre proposé (sans changer D137)

| Étape | Contenu |
|---|---|
| V1 (avec V1.3) | Porteur Projet / Siège / Partagé ; nature obligatoire ; lot obligatoire pour un coût direct ; article facultatif choisi dans une liste **filtrée par lot** ; héritage BC → facture → bon ; indicateur « % imputé à l'article » |
| V2 | Catalogue de ressources ; ouvrage ; suggestion par famille ; règles fixes et de répartition ; tâches « à préciser » ; exigence par projet |
| V3 | Suggestion par sous-détail et planning (§2.2) ; suggestions apprises ; lecture des factures ; retour des rendements vers l'estimation ; coefficient de frais généraux calculé |

## 10. Décisions proposées

| Id | Décision proposée |
|---|---|
| **D-IM1** | Chaque société a un porteur permanent **Siège** ; toute ligne de coût a un porteur (projet, offre, Siège ou partagé) |
| **D-IM2** | Clé d'imputation à 4 segments : porteur · où dans le bordereau (le plus fin connu) · nature · ressource |
| **D-IM3** | L'utilisateur ne choisit jamais dans la liste complète des articles : il choisit quoi et où, HYDRA propose au plus 5 articles |
| **D-IM4** | La clé est choisie au premier document (demande, BC, contrat ST) et héritée ; facture et bon de paiement n'imputent rien quand ils viennent d'un BC ou d'un contrat |
| **D-IM5** | Un achat pour le magasin n'a pas d'article ; l'article vient à la sortie de stock |
| **D-IM6** | L'exigence d'imputation (lot, ouvrage, article) se règle par projet et par nature ; HYDRA mesure le % imputé à l'article |
| **D-IM7** | Un investissement (PC, véhicule, engin) va au Siège ; il entre dans un chantier seulement par location interne |

## 11. Questions pour le gérant

| # | Question | Choix proposé |
|---|---|---|
| Q-IM1 | Aujourd'hui, comment savez-vous qu'une dépense est pour un chantier ou pour le bureau ? Qui le décide ? | rôle |
| Q-IM2 | Le chef de chantier peut-il dire pour quel **ouvrage** (réservoir, conduite, chambre de vannes) est un achat ? | ★ oui, sur une liste courte |
| Q-IM3 | Qui connaît le mieux l'article : le conducteur de travaux, le métreur, vous ? | rôle |
| Q-IM4 | Au démarrage, exiger seulement le **lot** pour tous les projets ? | ★ oui, puis monter |
| Q-IM5 | Les dépenses communes (gasoil, camion, gardien qui tourne) : répartir par jours, par litres, ou à parts fixes ? | ★ par bons de gasoil / jours quand ils existent, sinon parts fixes |
| Q-IM6 | Le matériel acheté par la société (engins, véhicules) : facturer un coût horaire interne aux chantiers ? | ★ oui (V2) |

## Sources

- Procore, Work Breakdown Structure : [Procore Support — About Work Breakdown Structure](https://support.procore.com/products/online/user-guide/company-level/admin/tutorials/about-work-breakdown-structure)
- Sage 100 Contractor, répartition des coûts par chantier, code et type pris sur le fournisseur :
  [Sage — About job cost distribution](https://help-sage100contractor.na.sage.com/Sage100Contractor/US/21_2/Content/Modules/6-Project_Management/About_job_cost_distribution.htm) ;
  Sage 300 CRE et Procore : [Procore — Sage 300 CRE detailed data mapping](https://support.procore.com/products/online/user-guide/company-level/erp-integrations/sage-300-cre/detailed-data-mapping)
- HCSS, de l'offre aux codes de coût et retour des rendements :
  [HCSS — The Full Circle: HeavyBid to HeavyJob & Back Again](https://www.hcss.com/events/past-webinars/the-full-circle-heavybid-to-heavyjob-back-again/)
- Odoo, répartition analytique et modèles : [Odoo — Analytic accounting](https://www.odoo.com/documentation/latest/applications/finance/accounting/reporting/analytic_accounting.html)
- Adaptive, imputation des factures par IA dans le BTP (source commerciale) :
  [Adaptive — How AI reads construction invoices](https://adaptive.build/blog/how-ai-reads-construction-invoices-flags-budget-overruns-and-runs-your-back-office-automatically)
- Règles internes : `35` §2 (dépôt), `40` §6, `42` §2, `12` §2, `19` ST-6.
