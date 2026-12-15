# 41 — Lot 2 vu par un conducteur de travaux : matériaux, engins, équipes, essais, risques

> **Anonymisé** : client public de l'eau **MO-A**, appel d'offres et sites masqués (« région sud »), prix de l'entreprise retirés ou remplacés par des parts en %. La version complète reste hors dépôt.

Version 0.1 du 15/12/2026. Suite du doc `40`. Même cas : MO-A, appel d'offres 2026, lot 2 (deux localités de la région sud).

**Avertissement.** Les rendements, consommations et durées de ce document sont des **ordres de
grandeur d'expert**, donnés pour mesurer la taille du chantier. Ils ne remplacent pas les chiffres
de l'entreprise. Chaque hypothèse est marquée **(H)** : elle devient un paramètre dans HYDRA,
corrigé ensuite par le réel.

## 0. En bref

1. **Ce n'est pas un chantier neuf, c'est un chantier repris.** Le mot « achèvement » et l'article
   10.20 (armatures restées exposées pendant l'arrêt) disent qu'un ancien chantier s'est arrêté.
   Le plus grand risque est **ce qu'on ne voit pas** dans l'existant.
2. **Le chantier est loin de tout** (sud tunisien, près de la frontière libyenne, chaleur, peu
   d'eau). La vraie dépense n'est pas seulement le béton : c'est **le transport, l'eau, l'hébergement
   des équipes et l'attente**.
3. **Le volume de travail est surtout de la main-d'œuvre** (coffrage, enduits, clôtures,
   maçonnerie, métallerie), pas des engins. Ordre de grandeur : **1 000 à 1 450 journées
   d'ouvrier**, soit 6 à 8 mois de chantier avec 12 à 18 personnes (H).
4. **Plus de 1 000 m³ de matériaux granulaires** arrivent de carrière (≈ 70 à 90 camions) (H) : la
   distance de la carrière décide de la marge du titre 2 de la série 1.
5. **L'essai d'étanchéité du réservoir demande au moins 500 m³ d'eau** dans une zone qui n'a pas
   encore d'eau (c'est le but du projet). Le forfait 10.19 doit couvrir cela.
6. Plusieurs fournitures sont **rares ou spéciales** (ciment HRS, revêtement alimentaire,
   galvanisation à chaud, débitmètres fournis par MO-A) : les délais d'approvisionnement
   commandent le planning.

## 1. Lire le lot comme un chantier

### 1.1 Les ouvrages

| Ouvrage | Ce que le bordereau montre | Ce qu'il faut vérifier sur place |
|---|---|---|
| Réservoir semi-enterré 500 m³ (série 1) | Béton armé peu important (20 m³) mais 650 m² de coffrage, enduits intérieurs étanches, revêtement alimentaire de la coupole, étanchéité de la coupole, drains, remblais drainants 400 m³ | Ce qui est déjà construit (radier, voiles, coupole ?), son état, fissures, armatures en attente |
| Chambre des vannes | Tuyauterie galvanisée, vannes DN 300/250/150, débitmètres DN 150, crépines, robinets à flotteur, soupapes anti-bélier | Les réservations (trous dans les voiles) déjà faites sont-elles aux bonnes cotes ? |
| Station de reprise | Béton, armatures existantes à traiter (10.20) | Pompes et électricité : hors lot ? |
| Brise-charge | Armatures existantes à traiter (10.20) | Idem |
| Loge gardien, abri de javellisation | Briques, plancher corps creux, carrelage, faïence, sanitaire, électricité, menuiserie alu et bois, fosse septique | Plans d'exécution complets |
| Clôtures (349 ml) et 3 portails | 110 ml type 1 (façade), 239 ml type 2 (voisins), hauteur 2,20 m | Terrain, pentes, limites de parcelle bornées |

**Question à poser avant de chiffrer :** les ouvrages de la série 2 sont-ils tous dans la même localité,
ou répartis entre les deux ? Deux sites = deux installations, deux gardiens, deux fois les trajets.

### 1.2 Pourquoi « achèvement » change tout

- **État des lieux contradictoire** au démarrage (PV avec photos, mesures, carottages si doute) :
  sinon l'entreprise hérite des défauts de l'ancien titulaire.
- **Armatures exposées** : l'article 10.20 paie le brossage et la passivation, mais **pas le
  remplacement** des aciers corrodés. Toute perte de section = constat + décision du maître
  d'ouvrage = **travaux en plus à faire payer** (avenant ou prix nouveau). HYDRA doit garder ce fil
  : constat → photo → décision → prix nouveau → attachement.
- **Reprises de bétonnage** entre l'ancien et le nouveau béton : traitement de surface, joints
  waterstop dans le réservoir (pas d'article visible dans le bordereau : à vérifier).
- **Quantités incertaines** : dans un achèvement, les quantités du DQE sont souvent estimées de
  loin. Les écarts au-delà de 20 % du marché imposent un avenant.

## 2. La chaîne des travaux (séquence et parallèle)

```mermaid
flowchart LR
  P[Préparation<br/>OS, installation, état des lieux,<br/>formules béton à faire agréer,<br/>commandes longues] --> R[Traitement de l'existant<br/>passivation 10.20]
  R --> T[Terrassements<br/>fouilles, puits, rigoles]
  T --> GC[Gros œuvre<br/>propreté, gros béton,<br/>ferraillage, coffrage, béton]
  GC --> CU[Cure et décoffrage<br/>7 à 28 jours]
  CU --> E1[Enduits intérieurs<br/>E1, E7]
  E1 --> ES[Essai d'étanchéité<br/>7 jours, réparations]
  ES --> EXT[E5 sur parties enterrées,<br/>étanchéité talus et drains]
  EXT --> RB[Remblais, drains,<br/>terre végétale]
  GC --> EQ[Équipement chambre des vannes<br/>tuyauterie galvanisée, vannes]
  EQ --> MS[Mise en service<br/>débitmètres, essais]
  P --> CL[Clôtures et portails<br/>en parallèle]
  GC --> SO[Second œuvre loge et abri<br/>maçonnerie, carrelage, sanitaire,<br/>électricité, menuiserie]
  RB --> RC[Réception provisoire]
  MS --> RC
  SO --> RC
  CL --> RC
```

Points d'expert :
- **On ne remblaie pas autour du réservoir avant l'essai d'étanchéité** : il faut voir les fuites.
  Le remblai drainant (400 m³) et les drains attendent donc l'essai.
- **L'enduit E5 (brai de pétrole) se fait avant le remblai**, en deux couches à 10 h d'intervalle.
- **Les clôtures n'attendent personne** : 16 % du montant, travail répétitif, elles peuvent démarrer
  dès l'installation et produire des attachements tôt (bon pour la trésorerie).
- **La tuyauterie galvanisée** (4 100 kg) passe par un atelier de chaudronnerie puis un
  galvaniseur : c'est une **commande longue**, à lancer dès les plans approuvés.
- **Les formules des bétons B4 et B5** doivent être agréées par le maître d'ouvrage avant le
  premier coulage (« quantités déterminées expérimentalement ») : prévoir les essais de convenance
  au début.

## 3. Matériaux : quantités, origine, difficultés

| Matériau | Quantité du lot (≈) | Difficulté ou piège |
|---|---|---|
| Ciment CEM I 42,5 **HRS** (résistant aux sulfates) | ≈ 66 t (doc `40`) | Ciment spécial : pas toujours en stock chez les revendeurs du sud ; ruptures de ciment déjà vues en Tunisie. Acheter et stocker tôt, à l'abri de l'humidité |
| Granulats et sable | ≈ 230 m³ pour bétons et enduits | **Sable de concassage interdit** (2.08, 2.04) : il faut du sable roulé de carrière agréée |
| Remblais achetés (TV 0/12, TV 12/25, caillasse 25/40, remblai drainant ES 40–50, terre végétale, sable) | ≈ 1 030 m³, soit ≈ 1 750 t | Le remblai drainant doit avoir un **ES entre 40 et 50** : essai à chaque provenance. Terre **sans gypse** (sols gypseux fréquents dans le sud) |
| Acier HA Fe E40A et ronds lisses | ≈ 9,9 t | Prix volatil ; vol sur chantier isolé |
| Bois de coffrage, étais, huile | 1 096 m² de coffrage | Peu de réemplois si les formes changent ; bois cher dans le sud |
| Briques 12 trous, 6 trous, corps creux | ≈ 320 m² de murs + 62 m² de plancher + clôtures (≈ 770 m² de mur) | Casse au transport (prévoir 5 à 8 % (H)) |
| Membrane bitume polypropylène 4 mm (coupole, talus, terrasses) | ≈ 380 m² + 129 ml de relevés | Pose au chalumeau par une équipe formée ; souvent un sous-traitant |
| **Revêtement alimentaire** de la coupole (E7, > 7 bars direct, > 2 bars indirect, adhérence > 15 bars) | 142 m² | Produit spécial, souvent importé ; il faut la **fiche technique et l'attestation de contact eau potable** avant agrément |
| Enduit étanche E1 (cuvelage) | 473 m² | Produit et épaisseur « selon le fournisseur » : choisir le produit avant de chiffrer |
| Hydrofuge (B4/400, B5/400) | 1 % du liant | « Après accord du maître d'ouvrage » : à clarifier |
| Tuyauterie et pièces spéciales en acier galvanisé à chaud | 4 100 kg | Peu de galvaniseurs (atelier éloigné) ; payé au kg : **peser avant livraison** |
| Ferronnerie, menuiserie métallique, garde-corps | ≈ 4 200 kg + 40 ml | Fabrication en atelier puis galvanisation (7.15) et peinture |
| PEHD assainissement PN6 DE 110 et 160 | 580 ml | Soudure bout à bout : machine et soudeur qualifié |
| Aluminium (porte, fenêtres, grilles, échelle) | 21 m² + pièces | Atelier dans la région (H) |
| Électricité, sanitaire, carrelage, faïence | petites quantités | Beaucoup de petits achats : risque d'oubli et de facture non imputée |

**Fournitures données par MO-A** (vannes, débitmètres, crépines, robinets à flotteur, soupapes) :
à prendre **au parc du client**, environ 300 km du chantier (H, à confirmer). Il faut un camion
avec grue ou un engin de levage (une vanne DN 300 pèse plusieurs centaines de kg), une
réception contradictoire au parc (état, nombre, numéros de série) et un stockage sûr sur le
chantier. **Si MO-A livre en retard, l'attente n'est payée par aucun prix du bordereau.**

## 4. Engins, matériel, gasoil

| Engin ou matériel | Pour quoi | Heures ou usage (H) | Remarque |
|---|---|---|---|
| Pelle hydraulique (+ brise-roche hydraulique) | Fouilles « dans toutes natures de terrain, y compris rocher », sans plus-value | 60 à 150 h selon le rocher | **Le rocher est au risque de l'entreprise** : un sondage avant de chiffrer vaut de l'argent |
| Mini-pelle ou tractopelle | Rigoles, puits, tranchées, remblais | 80 à 150 h | |
| Camions benne | Remblais de carrière, évacuation des déblais « à toutes distances » | 70 à 90 rotations pour les remblais | Distance carrière et décharge publique à mesurer |
| Compacteur (rouleau, plaque vibrante, pilonneuse) | Couches de 20 cm « pilonnage à refus » | tout le titre 2 | Contrôle de compactage |
| **Citerne d'eau** | Béton, cure, arrosage des remblais, **essai d'étanchéité** | ≥ 25 rotations de 20 m³ pour l'essai seul | L'eau est une vraie ligne de coût dans le sud |
| Bétonnière ou petite centrale, vibreurs | 163 m³ de béton | tout le gros œuvre | Béton prêt à l'emploi : rare ou loin (H) |
| Groupe électrogène | Vibreurs, soudure, éclairage, base vie | tout le chantier | Pas de réseau électrique au début (H) |
| Échafaudages, étais | Coupole, voiles, planchers | tout le gros œuvre | Location ou achat |
| Poste à souder, chalumeau, machine à souder PEHD | Métallerie, étanchéité, PEHD | ponctuel | |
| Compresseur, brosses, sableuse | Passivation 10.20 | ponctuel | |
| Pompe d'épuisement | Fouilles « y compris épuisement » | selon la nappe | |
| Camion grue | Fournitures MO-A, tuyauterie, portails | quelques voyages | |

**Coût horaire d'un engin** = amortissement (ou location) + entretien + **gasoil** + conducteur +
transport aller-retour jusqu'au chantier (l'amenée d'un engin dans le sud peut coûter plus que
ses heures de travail sur un petit lot (H)).

**Gasoil** : chaque engin a une consommation par heure (H, à mesurer) ; chaque camion une
consommation aux 100 km. Le gasoil est un **stock** (cuve ou bidons sur chantier) qui sort vers un
engin, une heure de travail et une tâche.

## 5. Équipes

| Équipe | Travaux | Volume (≈) | Ordre de grandeur d'heures (H) |
|---|---|---|---|
| Coffreurs | Coffrage ordinaire | 1 096 m² | 1 100 à 1 650 h |
| Ferrailleurs | Acier HA et ronds lisses | 9 900 kg | 300 à 500 h |
| Bétonnage | Tous les bétons | 163 m³ | 330 à 490 h |
| Maçons enduiseurs | Enduits E1 à E8 | ≈ 2 900 m² | 1 500 à 2 300 h |
| Peintres | Peinture à l'eau et laquée | ≈ 1 200 m² | 180 à 300 h |
| Maçons | Briques et corps creux | ≈ 380 m² | 320 à 500 h |
| Équipe clôtures | 349 ml de clôture complète | 349 ml | 2 800 à 4 200 h |
| Carreleurs | Carrelage, faïence, plinthes | ≈ 360 m² + 120 ml | 360 à 540 h |
| Métallerie (atelier + pose) | Ferronnerie, garde-corps, portails | ≈ 4 200 kg | 200 à 400 h |
| Plombiers-soudeurs | Tuyauterie galvanisée, liaisons, vannes | 4 100 kg + 6 liaisons | 200 à 330 h |
| Étancheurs (souvent ST) | Membranes, relevés | ≈ 380 m² | 110 à 190 h |
| Électricien, plombier sanitaire | Loge, abri, chambre | petites quantités | 150 à 250 h |
| **Total** | | | **≈ 7 500 à 11 500 h ≈ 1 000 à 1 450 journées** |

À cela s'ajoutent, **hors bordereau mais dans le prix de revient** : chef de chantier,
conducteur de travaux (à temps partiel), gardien jour et nuit, chauffeurs, topographe, magasinier,
**hébergement, repas et déplacements** des ouvriers venus d'ailleurs, primes d'éloignement.

Main-d'œuvre locale : chercher des ouvriers dans la région réduit l'hébergement, mais les
spécialistes (coffreurs, étancheurs, soudeurs PEHD) viennent souvent de loin (H).

## 6. Essais et contrôles

| Essai | Quand | Qui paie | Piège |
|---|---|---|---|
| Essais de convenance des bétons B4, B5 | Avant le premier coulage | Inclus dans les prix (titre 3) | Délai de laboratoire ; laboratoire agréé loin (H) |
| Éprouvettes béton à 7 et 28 jours, affaissement | À chaque coulage | Inclus | Transport des éprouvettes ; un mauvais résultat bloque la suite |
| Ciment, granulats (provenance, ES, propreté) | Avant agrément | Inclus | Changer de carrière = refaire les essais |
| Compactage des remblais (densité) | Par couche | Selon CCTP | Pas d'article visible : à vérifier dans le CCTP |
| **Essai d'étanchéité du RSE et de la chambre des vannes** | 7 jours, après enduits intérieurs | Forfait 10.19 | Eau (≥ 500 m³), évaporation, fuites à réparer, **deuxième essai** si échec |
| Essai des conduites PEHD | Après pose | Selon CCTP | |
| Mise en service des débitmètres | Fin des travaux | 9.03, avec spécialiste agréé MO-A | Dépend de la venue du spécialiste |
| Électricité (prise de terre, disjoncteurs) | Fin des travaux | 10.09, 9.03 | |
| Galvanisation (épaisseur), revêtement alimentaire (attestation) | À la livraison | Inclus | Documents à garder pour la réception |

## 7. Risques

| Risque | Effet | Ce que HYDRA doit suivre |
|---|---|---|
| Défauts cachés de l'existant | Travaux non payés | État des lieux, constats photos, décisions du maître d'ouvrage, prix nouveaux |
| Rocher dans les fouilles, sans plus-value | Heures de brise-roche non payées | Heures d'engin par article de fouille, comparées au prévu |
| Manque d'eau | Retard du béton, de la cure, de l'essai | Stock d'eau et rotations de citerne |
| Chaleur et vent de sable | Béton fissuré, cure ratée (temps chaud au risque de l'entreprise) | Coulage tôt le matin, cure, journal météo |
| Crues d'oued (pluies d'orage rares mais violentes) | Fouilles noyées, accès coupés | Journal de chantier |
| Zone frontalière | Accès, autorisations, sécurité | Documents d'accès du personnel |
| Rupture de ciment HRS ou d'acier | Arrêt du gros œuvre | Stock minimum, commandes anticipées |
| Retard des fournitures MO-A | Chambre des vannes bloquée, attente non payée | Date promise vs date réelle, lettres au maître d'ouvrage |
| Vol (acier, câbles, carburant) sur site isolé | Pertes | Gardiennage, inventaires, écarts théorique / réel |
| Essai d'étanchéité raté | Réparations, nouvel essai, eau en plus | Coût de l'essai suivi à part |
| Retard de paiement MO-A (M+5, M+6) | Trou de trésorerie | Simulation (`12`) |
| Pénalités de retard | Marge mangée | Planning et délai contractuel (CCAP) |
| Prix à zéro (5 poses), erreurs de formules | Perte sur l'offre | Contrôles d'import (`40`) |
| Interface avec l'autre lot (conduites ?) | Raccordements, essais communs | Liste des interfaces |

## 8. Opportunités

1. **Travaux en plus probables** sur l'existant (aciers à remplacer, reprises) : bien documentés,
   ils deviennent des prix nouveaux payés.
2. **Réutiliser les déblais** en remblai (article 2.01) au lieu d'acheter : moins de camions.
3. **Clôtures répétitives** (349 ml) : une équipe dédiée, des coffrages réutilisés, un rendement
   qui monte avec la répétition.
4. **Atelier métallerie de l'entreprise** (si elle en a un) : ≈ 4 200 kg de ferronnerie
   et 4 100 kg de tuyauterie, c'est une marge interne.
5. **Achats groupés et transport groupé** : ciment, acier, tuyauterie, un seul voyage au parc de du client.
6. **Installation de l'ancien chantier** (clôture provisoire, base vie, citerne) : à récupérer si
   elle existe.
7. **Attachements tôt** : clôtures, terrassements, passivation, fournitures livrées.

## 9. Comment tout se relie (ce que l'estimation doit voir)

Le gérant l'a bien dit : un article n'est jamais seul. Exemple, **S1 2.07 remblai drainant,
400 m³** :

```mermaid
flowchart LR
  A[Article 2.07<br/>400 m³ × PU] --> M[Matériau<br/>remblai ES 40–50<br/>prix carrière daté]
  A --> TR[Transport<br/>≈ 30 camions × distance carrière]
  TR --> G[Gasoil camions<br/>stock gasoil]
  A --> EN[Engins<br/>chargeur, compacteur, citerne<br/>heures × coût horaire]
  EN --> G
  EN --> MEC[Mécanique<br/>entretien, pannes, pièces]
  A --> MO[Main-d'œuvre<br/>heures × taux chargé CNSS]
  A --> ESS[Essais ES à chaque provenance]
  A --> PL[Planning<br/>après l'essai d'étanchéité]
  M --> F[Factures fournisseurs<br/>BC → BL → stock → sortie]
  G --> F
  MEC --> F
  PL --> TRE[Trésorerie<br/>mois de dépense,<br/>mois d'attachement, M+5 encaissement]
```

Ce que cela veut dire pour HYDRA :
- **Chaque facture** (carrière, gasoil, location, pièces de mécanique, ST) doit pouvoir être rattachée
  à un chantier **et**, quand c'est possible, à un article ou à un engin. Sinon le coût réel par
  article ne sera jamais connu.
- **Chaque engin** est une ressource avec un compteur (heures ou km), un stock de gasoil qui le
  nourrit, un carnet d'entretien et des pannes. Son coût horaire réel = (gasoil + entretien +
  pièces + conducteur + amortissement) ÷ heures pointées.
- **Le stock** est par lieu (dépôt, chantier, camion) et chaque sortie va vers une tâche (article ×
  ouvrage) ou vers un engin.
- **L'écart** entre la consommation théorique (sous-détail × quantité attachée) et la sortie réelle
  est l'alerte la plus utile sur un chantier isolé : perte, vol, erreur de métré.

## 10. Ce que l'estimation de ce lot doit ajouter au bordereau

| À ajouter | Pourquoi |
|---|---|
| Installation de chantier, base vie, gardiennage, hébergement | Aucun article ne les paie : ils vont dans les frais de chantier |
| Amenée et repli des engins | Coût fixe élevé loin de tout |
| Eau (achat et transport) | Béton, cure, remblais, essai |
| Transport parc du client → chantier des fournitures MO-A | Les 11 poses sont presque gratuites dans le bordereau |
| Provision « existant » | Réparations non prévues |
| Provision « rocher » | Fouilles sans plus-value |
| Attente et arrêts (météo, fournitures client) | Non payés |
| Coût du financement | Paiement à M+5, M+6 |

## 11. Questions pour le gérant

1. Avez-vous vu le chantier ? Qu'est-ce qui est déjà construit au réservoir et aux autres ouvrages ?
2. Les ouvrages de la série 2 sont-ils sur un seul site ?
3. Quelle carrière et quelle distance pour les remblais et le sable ?
4. Avez-vous les engins (pelle, brise-roche, citerne, groupe) ou faut-il les louer sur place ?
5. D'où viendront les ouvriers ? Faut-il les loger ?
6. D'où viendra l'eau pour l'essai du réservoir ?
7. Avez-vous un atelier de métallerie, ou tout passe par un sous-traitant ?
8. Quel est le délai d'exécution du CCAP et le montant des pénalités ?
