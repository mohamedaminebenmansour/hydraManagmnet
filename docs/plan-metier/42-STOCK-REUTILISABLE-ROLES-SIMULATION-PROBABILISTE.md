# 42 — Matériel réutilisable, l'article vu par chaque rôle, simulation probabiliste

> **Anonymisé** : client public de l'eau **MO-A**, appel d'offres et sites masqués (« région sud »), prix de l'entreprise retirés ou remplacés par des parts en %. La version complète reste hors dépôt.

Version 0.1 du 15/12/2026. Suite des docs `40` (import du bordereau) et `41` (lot 2 vu du
chantier). Les ordres de grandeur d'expert sont marqués **(H)** : dans HYDRA, ce sont des
paramètres de départ, remplacés ensuite par les chiffres réels de l'entreprise.

## 0. En bref

1. **Le stock ne s'arrête pas au BL.** Une grande partie du matériel d'un chantier **revient** :
   coffrages, étais, échafaudages, outils, groupes, pompes, chutes et surplus. Il part au chantier,
   passe à un autre chantier, revient au dépôt, s'use, se casse ou se perd. HYDRA doit suivre ces
   **allers-retours**, et faire payer à chaque chantier **son usage**, pas le prix d'achat entier.
2. **Le bordereau est la colonne vertébrale.** Chaque rôle de l'entreprise pose une question
   différente sur le même article (§2). Si l'article est bien construit dès l'import, toutes ces
   questions trouvent leur réponse sans ressaisie.
3. **Une estimation juste n'est pas un chiffre, c'est une fourchette.** Chaque donnée incertaine
   (prix du sable, salaire, rendement, panne, délai de paiement) devient « minimum, probable,
   maximum ». HYDRA tire au hasard des milliers de fois et donne : coût probable (P50), coût prudent
   (P80), probabilité de perte, besoin de trésorerie prudent.
4. **Les fourchettes s'apprennent** des chantiers passés (« classe de référence ») : un nouveau
   projet est comparé aux projets semblables (même client, même région, même type d'ouvrage).
   Pour cela, il faut **enregistrer dès le premier jour** les heures, consommations, pannes,
   problèmes et dates de paiement.
5. Les chocs récents le confirment : en novembre 2026, le sable et le gravier ont augmenté
   **jusqu'à 50 %**, le fer, le cuivre et le ciment **d'environ 10 %** (source en fin de document).
   Pour le lot 2 (plus de 1 000 m³ de remblais), une estimation à prix fixe aurait déjà été fausse.

## 1. Le stock avec retours : matériel qui sert plusieurs fois

### 1.1 Trois natures de choses en stock

| Nature | Exemples (lot 2) | Ce qui se passe | Comment le chantier paie |
|---|---|---|---|
| **Consommable** | Ciment, sable, acier, briques, membrane, gasoil | Entre, sort, disparaît dans l'ouvrage | Quantité sortie × prix moyen du stock |
| **Réutilisable (petit matériel et coffrage)** | Panneaux et bois de coffrage, étais, échafaudages, bétonnière, vibreurs, pompe, groupe, compacteur, outillage | Part, sert, **revient** (ou va ailleurs), s'use | **Coût d'usage** : par jour de présence ou par réemploi |
| **Engin et véhicule** | Pelle, camion, citerne, camion grue | Suivi un par un, avec compteur d'heures ou de km | Heures pointées × coût horaire réel (doc `41` §4) |

Il existe aussi les **retours** : surplus de ciment ou de briques non utilisés, chutes d'acier
réutilisables, palettes et bouteilles de gaz consignées, fournitures du client à rendre.

### 1.2 Les mouvements à suivre

```mermaid
flowchart LR
  ACH[Achat<br/>BC → BL → facture] --> DEP[(Dépôt central)]
  DEP -- bon de sortie --> CH1[(Chantier A)]
  CH1 -- bon de transfert<br/>+ transport --> CH2[(Chantier B)]
  CH1 -- bon de retour<br/>+ état --> DEP
  CH2 -- bon de retour --> DEP
  DEP --> REP[Réparation]
  REP --> DEP
  CH1 -. perte, vol, casse<br/>constat .-> PER[Sortie définitive]
  DEP -. usé .-> REB[Mise au rebut]
```

Règles proposées :

| ID | Règle |
|---|---|
| STK-R1 | Chaque mouvement a un **lieu de départ et un lieu d'arrivée** (dépôt, chantier, camion, atelier de réparation, fournisseur). Rien ne « sort » sans destination |
| STK-R2 | Un retour porte un **état** : bon, à réparer, hors service. Une réparation est un coût rattaché à l'objet (et au chantier qui l'a abîmé si c'est connu) |
| STK-R3 | Le matériel réutilisable de valeur porte un **identifiant** (étiquette ou QR, plus tard lue par l'application de terrain) ; le petit matériel en vrac se compte par lot (ex. « 120 étais ») |
| STK-R4 | **Coût d'usage interne** : tarif par jour (ex. un étai, une bétonnière) ou par réemploi (ex. panneau de coffrage = valeur ÷ nombre de réemplois prévus). Le chantier paie l'usage ; le dépôt garde la valeur restante |
| STK-R5 | **Inventaire de repli** obligatoire avant la clôture d'un chantier : tout ce qui y est encore doit être rentré, transféré ou déclaré perdu |
| STK-R6 | Alerte quand un matériel reste sur un chantier **plus longtemps que prévu** au planning, ou quand un autre chantier en a besoin |
| STK-R7 | Un transfert entre chantiers crée **un coût de transport** imputé au chantier qui reçoit (ou partagé, au choix de l'entreprise) |
| STK-R8 | Les fournitures du client (ex. vannes MO-A) sont un stock **qui n'appartient pas à l'entreprise** : suivies, jamais valorisées dans ses comptes, à justifier pièce par pièce à la réception |

### 1.3 Lien avec l'estimation

Le sous-détail du coffrage du lot 2 (1 096 m², 11 % du montant) dépend surtout du **nombre de
réemplois** : du bois sert peu de fois, un coffrage métallique beaucoup plus (H). Sans suivi des
retours, on ne connaît jamais le vrai coût du coffrage. Avec le suivi, HYDRA apprend : « nos
panneaux font en moyenne N réemplois, notre perte d'étais est de X % par chantier ».

## 2. Le même article vu par chaque rôle

Exemple : **S2 3.05 béton B5/350, 104 m³**.

| Rôle | Question directe sur l'article | Question indirecte |
|---|---|---|
| **Gérant** | Combien je gagne ou je perds sur cet article ? | Puis-je financer ce béton avant d'être payé à M+5 ? Ce marché passe-t-il avec les autres ? |
| **Chargé d'études (estimateur)** | Quel déboursé sec par m³ ? Quel prix proposer ? | Nos rendements réels sur ce type de béton ? Les prix des concurrents dans les offres passées ? |
| **Directeur technique, conducteur de travaux** | Quand le couler, avec quelle équipe, quel matériel ? | Formule agréée ? Essais de convenance faits ? Plan de bétonnage par temps chaud ? |
| **Chef de chantier** | Combien de m³ aujourd'hui ? Qui, quel matériel ? | Le ferraillage et le coffrage sont-ils prêts ? L'eau et le ciment sont-ils là ? |
| **Métreur, topographe** | Combien de m³ réellement coulés (attachement) ? | Écart avec le DQE ? Au-delà de 20 %, avenant |
| **Acheteur** | Combien de ciment HRS, de sable, de gravier, quand ? | Quel fournisseur, quel crédit, faut-il acheter avant une hausse ? |
| **Magasinier** | Ciment entré, sorti, restant ? Bétonnière et vibreurs sur quel chantier ? | Écart entre ciment théorique (0,35 t/m³ × m³ coulés) et ciment sorti |
| **Responsable parc engins, mécanicien** | Bétonnière, groupe, citerne disponibles et en état ? | Heures, gasoil, pannes, coût horaire réel de chaque engin |
| **Chauffeur** | Quel trajet, quelle charge ? | Bon de gasoil rattaché au véhicule et au chantier |
| **Laboratoire, qualité** | Éprouvettes prélevées ? Résultats à 7 et 28 jours ? | Un mauvais résultat bloque-t-il la suite ? |
| **Responsable marchés (juridique)** | L'article est-il dans le marché ? Prix nouveau nécessaire ? | Avenant, pénalités, cautions |
| **Comptable, DAF** | Factures de ciment et de carrière rattachées au chantier et à l'article ? | TVA, retenue à la source, échéances fournisseurs |
| **Paie, RH** | Heures de l'équipe de bétonnage ? | Primes d'éloignement, CNSS, hébergement |
| **Sous-traitant** (si le béton est sous-traité) | Quantité attachée et payée ? | Retenue de garantie ST, attachement ST ≤ attachement client |
| **Client (ingénieur MO-A)** | Quantité conforme aux plans ? Essais conformes ? | Décompte vérifié dans le délai |

Conséquence pour HYDRA : l'article garde **un seul identifiant**, et chaque rôle a **sa vue** sur
lui (les règles d'accès par rôle sont dans `11` et `ROLES-AND-ACCESS`).

## 3. Ce que d'autres bordereaux apprennent

Recherche du 15/12/2026. Les dossiers complets des appels d'offres publics tunisiens se
téléchargent sur TUNEPS (avis du CRDA de Tozeur, 2020 : « le dossier doit être retiré sur
www.tuneps.tn »). Peu de bordereaux complets sont publics ailleurs. On en trouve quand même
chez des bailleurs internationaux :

| Source | Ce qu'on y apprend pour HYDRA |
|---|---|
| DQE d'un bâtiment dans le sud tunisien publié par une agence de l'ONU (génie civil + lots électricité et fluides + VRD) | Un même dossier contient **plusieurs lots de métiers** (génie civil, électricité, fluides) ; les **analyses de matériaux**, les **plans des lots spéciaux** et les **branchements STEG / MO-A** sont à la charge de l'entreprise, sans prix séparé → coûts cachés à ajouter (doc `41` §10) |
| Avis d'appel d'offres pour un forage (CRDA de Tozeur, financement italien) | Caution provisoire fixe (3 500 DT), validité des offres 120 jours, dépôt TUNEPS + papier, **100 % hors taxes** (financement extérieur) → le taux de TVA est un paramètre du marché, pas une constante |
| Les 9 bordereaux déjà analysés (`BORDEREAU-ANALYSIS`) | 5 façons de découper un bordereau (par nature, par ouvrage, par sous-lot…), numérotation libre, unités variées → import tolérant |

**Idées retenues :**
1. **Catalogue d'articles normalisés** : « Béton B5/350 armé, m³ » chez MO-A = « Béton armé dosé à
   350 kg, m³ » chez un CRDA. Chaque article importé est rattaché à un article normalisé. C'est ce
   qui permet de comparer les prix et les rendements **entre tous les marchés**.
2. **Historique des prix de l'entreprise** par article normalisé : prix offert, gagné ou perdu,
   date, client, région.
3. **Résultats d'ouverture des plis** (montants des concurrents, quand ils sont publiés) : ils
   permettent d'estimer, avec le temps, la **probabilité de gagner** selon le prix.
4. La meilleure source n'est pas internet : ce sont **les bordereaux que l'entreprise a déjà
   téléchargés et remplis**. Les rassembler est le premier travail de données (question 1, §6).

## 4. Simuler presque juste : la méthode

### 4.1 Le principe

Au lieu d'un prix unique, chaque donnée incertaine reçoit **trois valeurs** : minimum, probable,
maximum (ou une loi apprise du passé). HYDRA refait le calcul complet (sous-détail × quantités ×
planning × paiements) **10 000 fois**, en tirant à chaque fois des valeurs au hasard dans ces
fourchettes. On obtient une **courbe** des résultats possibles.

| Résultat | Sens pour le gérant |
|---|---|
| **P50** | Coût (ou durée) qui a une chance sur deux d'être dépassé |
| **P80** | Coût qui n'est dépassé qu'une fois sur cinq : base prudente pour l'offre |
| Provision pour aléas | P80 − estimation de base |
| Probabilité de perte | Part des 10 000 tirages où le coût dépasse le prix de vente |
| Besoin de trésorerie P80 | Le trou de trésorerie qu'on a 80 % de chances de ne pas dépasser |
| Tornade (classement) | Les 10 incertitudes qui font le plus bouger le résultat : là où il faut négocier, acheter tôt ou vérifier sur place |

C'est la méthode utilisée par les grands maîtres d'ouvrage publics (par exemple en Australie,
qui fixe les budgets à P50 et P80 ; sources §7).

### 4.2 Chaque variable et comment la prévoir

| Variable | Comment HYDRA la prévoit | Exemple lot 2 |
|---|---|---|
| **Prix des matériaux** | Historique des prix payés par l'entreprise + tendance + chocs possibles (loi avec une petite probabilité de saut) ; prix « bloqués » si achetés ou commandés | Sable et gravier : probable + 10 %, maximum + 50 % sur la durée (H, après le choc de novembre 2026) |
| **Salaires** | Hausses **officielles datées** (marches connues) + prime de marché selon la région et le métier | Décrets 2026-66 à 2026-69 du 30/04/2026 : hausses sur 2026–2028, rétroactives au 1er janvier 2026 ; charges CNSS datées (`09`) |
| **Gasoil** | Prix réglementé daté ; risque de hausse faible mais possible (loi « saut rare ») | Pas de hausse prévue en 2027 selon la SNDP (novembre 2026), mais dépend du pétrole |
| **Coût horaire des engins** | Appris du parc : gasoil par heure, entretien, pannes, disponibilité | Une panne de pelle loin de tout = jours d'arrêt : fréquence et durée apprises |
| **Rendements** | Loi par famille d'articles, apprise des pointages et attachements ; effet d'apprentissage sur le travail répétitif | Clôtures : rendement qui augmente après les premiers mètres (H) |
| **Quantités** | Écart réel / DQE appris par type de marché ; plus large pour un « achèvement » | Achèvement : écarts plus grands que sur un chantier neuf (H) |
| **Délai de paiement du client** | Loi apprise des décomptes passés de ce client (M24-4) ; délais légaux du décret 2014-1039 comme minimum | MO-A : probable M+5, maximum M+7 (H, à apprendre) |
| **Jours perdus (météo, fêtes, saisons)** | Calendrier par région et par mois : chaleur, pluie, ramadan, saison des olives (main-d'œuvre rare) | Été du sud : coulages tôt le matin, rendement plus bas |
| **Problèmes (aléas)** | Registre d'événements : **fréquence × impact** par type de projet (§5) | Essai d'étanchéité raté : probabilité et coût appris |

**Corrélations** : certaines incertitudes bougent ensemble (si le ciment monte, le béton prêt à
l'emploi aussi ; une canicule touche tous les bétons du mois). Le simulateur doit les tirer
**ensemble**, sinon il sous-estime le risque.

### 4.3 La classe de référence : apprendre de « 1 000 projets »

Un gérant expérimenté ne devine pas : il compare. « Les réservoirs MO-A dans le sud dépassent
en moyenne de X % et durent Y mois de plus que prévu. » HYDRA fait la même chose :

1. **Classer** chaque projet : client, région, type d'ouvrage, neuf ou achèvement, taille, saison
   de démarrage.
2. **Mesurer** à la clôture : écart de coût, écart de délai, écart de quantités, délai de paiement
   réel, problèmes survenus.
3. **Corriger** l'estimation d'un nouveau projet par la distribution des écarts de sa classe (c'est
   la « prévision par classe de référence », utilisée par exemple par le Trésor britannique pour
   corriger l'optimisme des estimations ; sources §7).
4. **Au début**, sans historique : fourchettes d'expert (H). Puis, projet après projet, les
   fourchettes se resserrent avec les chiffres réels (mise à jour bayésienne : on part d'un avis,
   on le corrige avec chaque observation).

Avis d'expert : il faut **une dizaine de projets terminés et bien enregistrés** par classe avant
que les chiffres appris valent mieux que l'avis d'un bon conducteur de travaux (H). D'où
l'importance d'enregistrer proprement dès maintenant.

## 5. Les problèmes qui reviennent (registre d'aléas)

Liste d'expert pour les travaux hydrauliques en Tunisie. La **fréquence** est une première
estimation (H) : HYDRA la mesurera.

| Problème | Fréquence (H) | Impact typique | Signal à enregistrer |
|---|---|---|---|
| Retard de paiement du client | Très fréquent | Trésorerie, frais financiers | Dates dépôt / visa / mandatement / encaissement |
| Quantités réelles ≠ DQE | Très fréquent | Avenant, marge, délai | Attachements vs DQE |
| Opposition de riverains ou de propriétaires sur le tracé (conduites) | Fréquent | Arrêt, déviation | Journal, PV |
| Réseaux existants non repérés (eau, STEG, télécom) | Fréquent | Réparation, arrêt | Constat avec photo |
| Rocher, nappe d'eau, sol gypseux | Fréquent dans certaines régions | Heures d'engin, épuisement | Heures par article de fouille |
| Retard des fournitures du client | Fréquent | Attente non payée | Date promise / date réelle |
| Autorisations (traversée de route, voie ferrée, domaine public) | Fréquent pour les conduites | Arrêt partiel | Date de demande / d'accord |
| Panne d'engin loin du dépôt | Moyen | Jours d'arrêt | Pannes, durée, coût |
| Hausse brutale d'un matériau | Moyen (récent : sable + 50 %) | Marge | Prix payés datés |
| Manque de main-d'œuvre (saisons agricoles, ramadan, été) | Moyen | Rendement | Effectif par jour |
| Défaillance d'un sous-traitant | Moyen | Délai, reprise | Avancement ST |
| Essai raté (étanchéité, pression) | Moyen | Réparation, nouvel essai | Résultats d'essais |
| Vol sur chantier isolé | Moyen | Pertes | Écart théorique / réel, constats |
| Accident du travail | Rare mais grave | Arrêt, coûts | Déclarations |
| Crue, intempérie violente | Rare dans le sud, grave | Dégâts | Journal météo |

Chaque événement réel est enregistré avec : type, cause, date, lieu, article et ouvrage touchés,
coût, jours perdus, qui paie (entreprise, client, assurance, ST). C'est ce registre qui nourrit
les probabilités du §4.

## 6. Premier pas et questions

**Premier pas proposé (documentaire, pas de code)** : fixer les **objets à enregistrer dès le
premier chantier**, car sans eux aucune simulation ne sera juste plus tard :
1. mouvements de stock avec lieu de départ et d'arrivée, état au retour, coût d'usage (§1) ;
2. heures et gasoil par engin et par chantier ;
3. registre d'événements (§5) ;
4. prix payés datés par article de stock ;
5. dates de chaque décompte (dépôt, visa, encaissement) ;
6. classe de chaque projet (§4.3).

La simulation Monte-Carlo elle-même vient **après** (M24, `10`), quand ces données existent.

**Questions pour le gérant :**
1. Pouvez-vous rassembler dans un dossier les **bordereaux de vos offres passées** (gagnées et
   perdues), avec vos prix ? C'est la meilleure base de données possible.
2. Avez-vous un **dépôt central** ? Quel matériel réutilisable avez-vous (coffrages, étais,
   échafaudages, groupes, pompes) et comment savez-vous aujourd'hui où il est ?
3. Quand un chantier emprunte du matériel au dépôt, le facturez-vous au chantier (location
   interne) ou non ?
4. Gardez-vous un historique des **pannes et du gasoil** par engin ?
5. Quels sont, selon vous, les **trois problèmes** qui vous ont coûté le plus cher sur vos
   chantiers passés ?

## 7. Sources consultées (15/12/2026)

- Hausse des matériaux (La Presse via AllAfrica, 13/11/2026) : https://fr.allafrica.com/stories/202611130580.html
- Hausses de salaires 2026–2028, décrets 2026-66 à 2026-69 (DLA Piper) : https://knowledge.dlapiper.com/dlapiperknowledge/globalemploymentlatestdevelopments/2026/tunisia-introduces-multi-year-wage-increase-programme-across-public-and-private-sectors
- Hausse de 5 % en 2026 (AllAfrica) : https://fr.allafrica.com/stories/202605010458.html
- Carburants, pas de hausse prévue en 2027 (AllAfrica, 18/11/2026) : https://fr.allafrica.com/stories/202611180620.html
- Réforme des marchés publics attendue début 2027 (Business News, 11/12/2026) : https://businessnews.com.tn/2026/12/11/marches-publics-un-nouveau-texte-juridique-attendu-debut-2027/1433358/
- DQE d'un bâtiment dans le sud tunisien (ONU Tunisie) : https://tunisia.un.org/fr/download/133674/232400
- Avis d'appel d'offres forage, CRDA Tozeur (AICS) : https://tunisi.aics.gov.it/wp-content/uploads/2020/09/Appel-d%E2%80%99offre-n.17-2020-Travaux-de-Cr%C3%A9ation-d%E2%80%99un-Forage.pdf
- P50 et P80 (gouvernement australien) : https://www.finance.gov.au/property-and-investments/property-and-construction/property-management/rmg-500-commonwealth-property-management/public-works-and-capital-works-approvals/defining-p50-and-p80 ; estimation probabiliste : https://investment.infrastructure.gov.au/sites/default/files/documents/supplementary-guidance-note-3A-probabilistic-cost-estimation-v2.pdf
- Correction de l'optimisme, classes de référence (Royaume-Uni) : https://assets.publishing.service.gov.uk/media/6093d448e90e0726f52fc54c/updating-the-evidence-behind-the-optimism-bias-uplifts-for-transport-appraisals.pdf
