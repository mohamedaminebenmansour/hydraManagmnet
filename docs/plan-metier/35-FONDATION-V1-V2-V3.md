# 35 — La fondation : l'article comme fil, l'argent d'abord, V1 → V2 → V3

Date : 13/12/2026. **Remplace l'ordre de `17` §3** là où ils diffèrent (§6 ci-dessous) ;
garde tout le contenu de `15`, `16`, `18`, `19`, `20`, `12`.

## 0. En bref

1. **L'article du bordereau est le fil** qui relie marché, achats, stock, sous-traitance,
   travail, factures et argent. Il entre **dès la V1**, pas à la fin : une dépense saisie
   sans lien vers le projet et l'article est **perdue pour toujours** pour la simulation.
2. Mais **le coût ne suit pas l'article un pour un** (§2.2). On rattache chaque coût à une
   **clé d'imputation** à deux axes : *où* (projet → lot/série → article, au niveau connu)
   et *quoi* (nature : matériaux, main-d'œuvre, matériel, sous-traitance, frais).
3. Pour chaque article, HYDRA suit **cinq quantités** : prévu, engagé, réalisé, facturé,
   payé. Le danger se voit dans l'écart entre elles, avant qu'il arrive (§3).
4. **V1 = une tranche fine de bout en bout utilisée par SOC-A chaque mois**, pas 36 branches de
   socle avant le premier usage (§4). Le socle se construit **en même temps** que le flux d'argent,
   juste ce qu'il lui faut.
5. Après chaque travail : une **fiche de flux** (`docs/core/FLOWS.md`) dit ce qui est écrit,
   ce qui est émis, ce qui change, ce qu'il faut tester.

## 1. Les trois regards

**Métier BTP.** Une entreprise de travaux gagne ou perd de l'argent **article par article** :
un article sous-évalué au prix, une quantité réelle qui dépasse le détail estimatif sans
avenant, un sous-traitant payé au-delà de l'avancement. La DAF ne le voit qu'à la fin du
chantier, quand il est trop tard. Les logiciels de chantier sérieux (job costing) suivent
budget, engagé, réalisé et prévision à terminaison **par code de coût** ; c'est ce qui manque
dans les Excel des trois dossiers réels (`26`, `32`, `33`).

**Architecture.** Ce qui est cher à changer plus tard, ce sont **les clés et les invariants**
(ce qui identifie une ligne, ce qui ne peut jamais être faux), pas les écrans. Donc on fige
tôt : identités, clé d'imputation, grand livre en ajout seul, frontières de modules, RLS. Le
reste (écrans, workflow configurable, rapports) peut venir tard et changer souvent.

**Business B2B.** Un client paie pour **ne pas perdre d'argent** et pour **savoir avant**.
« Sécurité, traçabilité, notifications » sont attendues mais ne font pas vendre. Ce qui vend :
« voici les 5 articles où vous perdez de l'argent ce mois-ci » et « votre trésorerie dans 90
jours ». La V1 doit déjà montrer un morceau de cela sur les vrais chiffres de SOC-A.

## 2. L'article comme fil

### 2.1 Les objets et leurs liens

```mermaid
flowchart TB
  ORG[Société] --- GRP[Groupement<br/>membres et parts datées]
  GRP --> PRJ[Projet / marché]
  ORG --> PRJ
  PRJ --> BV[Version du bordereau<br/>initial, avenant 1, 2…]
  BV --> LOT[Lot / série]
  LOT --> ART[Article BPU<br/>prix unitaire × quantité DQE]
  ART -. sous-détail plus tard .-> SD[Ressources prévues]

  subgraph Coûts["Tout coût porte une clé d'imputation (projet, lot ou article, nature)"]
    BC[Ligne de BC] --> BL[Ligne de BL / entrée stock]
    BL --> FF[Ligne de facture fournisseur]
    STK[Sortie de stock vers chantier]
    STA[Attachement sous-traitant]
    MO[Pointage main-d'œuvre]
    CAI[Bon de caisse]
  end
  ART --- Coûts

  subgraph Recettes
    ATT[Attachement client<br/>quantité exécutée par article] --> DEC[Décompte] --> ENC[Encaissement]
  end
  ART --- ATT

  Coûts --> GL[Grand livre<br/>ajout seul]
  Recettes --> GL
```

### 2.2 Pourquoi pas « un coût = un article »

> **Mise à jour 18/12/2026** : ART-01 est précisé en 4 segments (porteur, où dans le bordereau, nature, ressource) ; ART-06 proposé : l'article est **suggéré** à partir de la ressource, de l'ouvrage et de la période (au plus 5 choix) ; ART-07 proposé : porteur « Siège » par société. Voir `46`.


L'article BPU décrit **ce que le client paie** (« Fourniture et pose PEHD Ø200, le ml »). Les
coûts décrivent **ce qu'on dépense** : un BC de 40 m³ de gravier sert à cinq articles ; une
journée d'équipe pose de la conduite et fait des regards. Obliger le chef de chantier à choisir
un article parmi 300 pour chaque bon donne des **données fausses** (il choisit le premier de la
liste). D'où trois règles :

| Règle | Contenu |
|---|---|
| ART-01 | Clé d'imputation = **projet** (obligatoire) + **niveau du bordereau** le plus fin *connu* (lot, série ou article ; le lot suffit) + **nature** (catégories `19` ST-6) |
| ART-02 | La clé est choisie **une fois, au plus tôt** (à la ligne de BC, au contrat ST, à l'affectation de l'équipe) et **héritée** par tout ce qui suit (BL, facture, paiement) ; jamais ressaisie |
| ART-03 | Un coût rattaché à un lot se **répartit** sur ses articles par une règle déclarée (au prorata du prévu, par défaut) pour les calculs ; la répartition est recalculable, jamais saisie à la main |
| ART-04 | L'identité d'un article est stable entre versions du bordereau (avenant) : même article = même identifiant, nouvelle version de quantité / prix |
| ART-05 | Les articles « hors bordereau » (travaux supplémentaires sans prix) existent, marqués, pour ne pas forcer une mauvaise imputation ; ils alimentent la liste des avenants à négocier |

## 3. Les cinq quantités par article (le tableau de bord de la DAF)

| Quantité | Vient de | Question à laquelle elle répond |
|---|---|---|
| **Prévu** | Bordereau (DQE × prix), puis sous-détail (V3) | Combien ça devait coûter / rapporter ? |
| **Engagé** | BC validés, contrats ST, locations | Combien on a déjà promis de payer ? |
| **Réalisé** | BL / sorties de stock, attachements ST, pointages, bons de caisse ; quantités exécutées | Combien c'est réellement en train de coûter ? |
| **Facturé** | Factures fournisseurs et ST ; décomptes client | Combien est dû, dans chaque sens ? |
| **Payé** | Grand livre (décaissements, encaissements) | Combien d'argent a vraiment bougé ? |

Alertes qui en découlent (V2) : engagé > prévu ; coût réalisé par unité > prévu ; quantité
exécutée > quantité DQE sans avenant ; payé ST > réalisé ST ; décompte client en retard sur
l'exécuté. Ce sont des **règles configurables** (seuils par société), pas du code en dur.

## 4. Les trois versions

### V1 — « L'argent juste, sur un vrai chantier de SOC-A »

But : SOC-A tient **un mois réel d'un projet** dans HYDRA, en double avec l'Excel, et les chiffres
sont identiques (`tools/controle/analyse.py` reste la référence).

| Bloc | Contenu minimal | Référence |
|---|---|---|
| Sécurité | RLS sur toutes les tables + rôle `hydra_app` ; permissions par rôle ; audit A1 | Audit A1 ; `18` S1, S2 |
| Traçabilité | Journal avant / après / qui / quand / motif ; **aucune suppression** (archiver, contre-passer) | `18` S3, S4 ; `31` |
| Centralisation | Société, groupement (parts datées), projet, tiers ; **registre de documents** unique | `19` ST-1…4 ; `34` DOC-1…3 |
| Bordereau | Import, versions, identité stable des articles, lots | ART-01…05 ; `BORDEREAU-ANALYSIS.md` |
| Argent | Grand livre en ajout seul, caisses chantier à fonds fixe, banque, transferts, contre-passation, clôture du mois | `15` A1–A4, A8–A9 |
| Achats (partie argent) | BC → BL → facture, **ligne imputée** (ART-02) ; trois rapprochements | `33` K2 |
| Sous-traitance (partie argent) | Contrat ST, attachement en 3 modes, RG / RS, ordre de paiement à 3 visas | `33` K3, K4 ; `16` §6 |
| Stock (partie argent) | Destination chantier / magasin ; sortie = coût du chantier ; quelques articles en quantité | `19` ST-7 |
| Notifications | Seulement « à vous d'agir » (visa en attente, pièce manquante) dans l'application | `30` N1 |
| Écran DAF | Par projet : prévu / engagé / réalisé / payé **par lot** | §3 |
| Propagation | `FLOWS.md` rempli pour chaque flux livré ; `IMPACT-MAP.md` ; section Impact des PR | `CHANGE-IMPACT.md` |

**Hors V1 (décidé)** : moteur de workflow configurable (les 3 circuits de visa de la V1 sont
écrits comme machines à états simples, remplaçables), notifications par mail/SMS, mobile,
sous-détail de prix, simulation, stock complet, paie.

**Porte V1** : un mois réel, chiffres égaux à l'Excel, zéro suppression, un utilisateur d'une
autre société ne voit rien (test d'isolation), chaque flux a sa fiche.

### V2 — « Voir le danger avant »

| Bloc | Contenu |
|---|---|
| Contrôle | Les cinq quantités **par article** ; alertes §3 ; prévision à terminaison simple (réalisé + reste à faire au coût prévu) |
| Workflow | Moteur configurable (`20`) : les machines à états de la V1 deviennent des modèles ; circuits par société |
| Recettes | Attachements client, décomptes, retenues, encaissements (`16` §7, `09`) |
| Terrain | Rapport journalier, pointage, photos (mobile `hydra_v0` sur les règles RLS) |
| Notifications | Résumé quotidien, mail, règles par rôle (`30`) |
| Stock | Quantités, inventaires, écart théorique / réel |
| Modules | Activation par société (`MODULE-RULES.md` X4) |

**Porte V2** : SOC-A ferme ses mois sans Excel sur tous ses projets ; une deuxième société
pilote utilise la V1.

### V3 — « Simuler et vendre »

| Bloc | Contenu |
|---|---|
| Estimation | Sous-détail de prix, bibliothèque d'ouvrages, rendements appris du réel (`12` §2) |
| Simulation | Trésorerie projet et multi-projets, scénarios « et si » (`12` §5) |
| SaaS | Inscription d'une société, modules et prix par société, exports comptables, hébergement en Tunisie possible |

## 5. Les patrons de conception retenus (et pourquoi)

| Patron | Où | Pourquoi |
|---|---|---|
| Monolithe modulaire | Tout le serveur | Un seul déploiement (gratuit), frontières vérifiées (`MODULE-RULES.md`) ; découpable plus tard |
| Grand livre en ajout seul + contre-passation | Argent | Rien ne disparaît ; une erreur se corrige par une écriture inverse (`15`, `31`) |
| Machine à états | Documents, BC, ordres de paiement | Transitions explicites et testables ; devient un modèle de workflow en V2 |
| Événements de domaine + boîte d'envoi (outbox) | Entre modules | Un module réagit sans que l'autre le connaisse ; rien n'est perdu si le serveur redémarre |
| Clé d'imputation (valeur immuable) | Toute ligne de coût | ART-01 ; héritée, jamais ressaisie |
| Stratégie + valeurs datées | Taxes, RS, RG, règles pays | Pas de `if` sur un taux ; une règle change à une date (`22` BE-11) |
| Projections de lecture (CQRS léger) | Écran DAF, alertes | Les cinq quantités sont calculées par événement, pas par grosse jointure (`22` PERF-10) |
| Couche anti-corruption | Imports Excel, bordereau | Le désordre des fichiers ne rentre pas dans le modèle (`analyse.py` comme référence) |
| Clé d'idempotence | Saisie terrain, imports | Rejouer ne crée pas de doublon (`22` BE-08) |

## 6. Ce qui change par rapport à `17`

| `17` disait | `35` décide | Raison |
|---|---|---|
| Phases A (12), A' (6), B (7), C (11) avant le premier flux réel (phase D) | **Tranche fine V1** : de chaque phase, seulement ce que le flux d'argent utilise ; le reste en V2 | 36 branches sans usage réel = risque de construire faux sans le savoir |
| Bordereau et estimation en phase F (à la fin) | **Bordereau et clé d'imputation en V1** ; sous-détail en V3 | Une dépense non imputée ne se rattrape jamais |
| Workflow (A') en parallèle du socle | Machines à états simples en V1, moteur en V2 | Le moteur se conçoit mieux après avoir vu 3 circuits réels |

## 7. SOC-A comme laboratoire : bien, avec trois conditions

1. **Accord écrit** avec SOC-A avant d'aller plus loin : à qui appartient le logiciel, droit
   d'utiliser ses données pour le mettre au point, confidentialité, droit de le vendre à
   d'autres. Sans cela, le jour où HYDRA vaut quelque chose, la question de la propriété peut
   tout bloquer. (Conseil d'un juriste tunisien ; ce document n'en tient pas lieu.)
2. **Rien de propre à SOC-A dans le code** : tout ce qui est « comme chez SOC-A » devient un
   paramètre (MOD-07). Test : une deuxième société doit pouvoir démarrer sans changer de code.
3. **Données anonymisées dans le dépôt** (déjà la règle) ; données réelles seulement dans la base,
   jamais dans Git.

Mesures du succès de la V1 chez SOC-A : jours pour clôturer le mois ; écarts trouvés que l'Excel
ne voyait pas ; nombre de feuilles Excel arrêtées.

## 8. Décisions

| # | Décision |
|---|---|
| D95 | L'article du bordereau et la clé d'imputation (ART-01…05) entrent en V1 |
| D96 | Cinq quantités par article : prévu, engagé, réalisé, facturé, payé |
| D97 | V1 = tranche fine de bout en bout sur un projet réel SOC-A ; porte V1 §4 |
| D98 | Workflow configurable en V2 ; V1 avec machines à états simples remplaçables |
| D99 | Chaque flux livré a sa fiche dans `docs/core/FLOWS.md` |
| D100 | Accord écrit SOC-A (propriété, données, confidentialité) avant la V2 |

## 9. Questions

| # | Français | العربية | English |
|---|---|---|---|
| Q31 | Quand vous commandez du gravier, savez-vous pour quel lot ou quel article il est ? | كي تطلبو الحصى، تعرفو لأي لوت ولا أي فصل؟ | When you order gravel, do you know which lot or item it is for? |
| Q32 | Quel projet SOC-A pour le premier mois en double (petit, en cours, avec un sous-traitant) ? | أي مشروع متاع SOC-A للشهر الأول بالتوازي (صغير، جاري، فيه مقاول فرعي)؟ | Which SOC-A project for the first parallel month (small, ongoing, with a subcontractor)? |
| Q33 | La DAF regarde-t-elle la marge par article aujourd'hui ? Comment ? | المدير المالي يتبّع الربح حسب كل فصل اليوم؟ كيفاش؟ | Does finance track margin per item today? How? |

## 10. Repartir de zéro ? Mobile en même temps ? (13/12/2026)

| Partie | Décision | Raison |
|---|---|---|
| Serveur + web | **Garder** ; remplacer pièce par pièce (`MODULE-RULES.md` §6) | ~31 000 lignes Java et ~33 000 TS qui marchent, 58 migrations, 68 classes de test, déployé ; les défauts (RLS, frontières, gros fichiers, grille commune) se corrigent sans tout jeter |
| Modules précis | **Reconstruire** selon les nouvelles règles : documents (`34`), menu et coque, grille commune, flux d'argent V1 | Le modèle actuel ne porte pas la clé d'imputation ni le registre unique |
| Mobile `hydra_v0` | **Garder les écrans** (rapport, réception, carte, photos, hors ligne) ; **refaire la couche de données** | Aujourd'hui les écrans lisent et écrivent directement une table `reports` d'un projet Supabase séparé, sans connexion ni isolation ; le mobile doit passer par l'API HYDRA (mêmes droits, même journal, une seule vérité) |
| Mobile en même temps que le web | **Non** : web d'abord (V1), mobile reconnecté en V2 | Un seul développeur ; le mobile dépend de contrats d'API qui n'existent pas encore (OpenAPI A3, idempotence, synchronisation) ; deux clients sur une API qui bouge = double travail |
| En attendant | Saisies terrain de la V1 (bon de caisse avec photo, réception) en **web adapté au téléphone** (mode Terrain, `DESIGN-RULES.md`) ; l'API est conçue prête pour le mobile dès maintenant (`22` BE-08, PERF-08, PERF-11) ; `hydra_v0` gelé, sans nouvelle fonction | Rien n'est perdu, rien n'est fait deux fois |
| Exception | Si les chantiers SOC-A n'ont pas de réseau la plupart du temps, le mobile hors ligne avance, limité à **un** flux (réception ou bon de caisse) | Le web ne marche pas sans réseau |

| # | Décision |
|---|---|
| D107 | Pas de réécriture complète ; reconstruction module par module derrière les mêmes écrans |
| D108 | Mobile : écrans gardés, couche de données refaite sur l'API HYDRA, en V2 sauf exception réseau |

**Mise à jour 13/12/2026** : les chantiers SOC-A n'ont presque jamais de réseau → **l'exception s'applique**. Le mobile hors ligne entre en V1, limité aux saisies de terrain : voir `37-TERRAIN-HORS-LIGNE.md` (D109–D113).

**Seconde mise à jour 13/12/2026** : remplacée par §11 (le bureau d'abord, avec la boîte des saisies de terrain ; le mobile ensuite).

## 11. Le bureau d'abord, le mobile ensuite (décision du 13/12/2026)

Remplace l'entrée du mobile en V1 (`37` D109). Raison : un seul fondateur ; une donnée de terrain
ne vaut rien sans le bureau qui l'utilise ; le mobile dépend de la sécurité, des droits et des
comptes (S0–S3), qui sont du travail de bureau.

**La condition qui rend ce choix sûr : le bureau attend déjà les saisies de terrain.**

| ID | Règle |
|---|---|
| SAI-01 | Une **saisie de terrain** est un objet à part : auteur, heure de capture, position (± m), médias avec empreinte, source (`web` ou `mobile`), statut **à vérifier → accepté / refusé (motif)** |
| SAI-02 | Une saisie ne modifie rien seule. Le bureau la vérifie, puis elle **devient** une réception, une quantité réalisée ou un bon de caisse, liée à sa saisie d'origine |
| SAI-03 | Le bureau a une boîte « **Saisies de terrain à vérifier** » dans « Mes actions », par chantier |
| SAI-04 | Au début, le bureau remplit cette boîte lui-même sur le web (ex. la photo du BL reçue par WhatsApp, marquée « importé », sans badge « Prise sur place », `38` CAP-06) |
| SAI-05 | Plus tard, le mobile devient **un expéditeur de plus** dans la même boîte, via `POST /api/sync/push` (`37` §6). Les écrans du bureau ne changent pas |
| SAI-06 | Le modèle de la saisie suit dès le début `37` OFF-01…07 (UUID, ajout seul, heure et écart, position) pour que les saisies mobiles y entrent sans migration de données |

**Ordre de travail** : S0 sécurité → S1 historique → S2 référentiels → S3 droits → coque et grille
commune → flux d'argent V1 avec la boîte des saisies → M0 API de synchronisation → M1–M3 mobile.

**Garde-fous du fondateur seul**

| # | Garde-fou |
|---|---|
| G-1 | Montrer la maquette à 3 personnes de SOC-A (DAF, acheteur, chef de chantier) avant de coder les écrans ; observer sans expliquer |
| G-2 | Poser Q40–Q43 (`38` §12) ; les réponses décident du contenu de la V1 |
| G-3 | Observer ce que le chef de chantier envoie déjà par WhatsApp et à quelle fréquence : c'est le test d'adoption gratuit du futur mobile |
| G-4 | **Limite de temps** : 3 mois de travail bureau, puis le mobile démarre, même si le bureau n'est pas parfait |

`hydra_v0` reste gelé (aucune fonction nouvelle) jusqu'à M1. Toutes les règles du mobile
(`37` OFF, `38` MED, GPS, CAP, deux modes) restent valables, prêtes pour ce moment.

| # | Décision |
|---|---|
| D123 | Le bureau d'abord ; le mobile après le flux d'argent V1. Remplace D109. **Levée le 24/12/2026 par le gérant pour les étapes 0 à 4 de l'application** (`hydra_v0` `docs/PLAN.md`, D255) |
| D124 | Les saisies de terrain sont un objet à part, vérifié au bureau, alimenté d'abord par le web puis par le mobile (SAI-01…06) |
| D125 | Limite de 3 mois avant de démarrer le mobile ; maquette vue par 3 utilisateurs SOC-A avant de coder les écrans |

## 12. Le socle avant toute nouvelle logique métier (décision du 13/12/2026)

Aucune **nouvelle** fonction métier tant que le socle niveau 1 n'est pas fait. Le code métier
existant continue de marcher ; il sert de **terrain d'essai** au socle.

**Le piège évité** : construire une plateforme « parfaite » que rien n'utilise, pensée pour des
besoins imaginés, trop générale, et fausse là où seul un vrai flux l'aurait montré.

| Pièce du socle (`36`) | Prouvée sur l'existant par |
|---|---|
| S0 Sécurité de la base | Test d'isolation sur **toutes** les tables existantes : la société A ne voit rien de la société B |
| S1 Historique | Les bons de commande existants : qui a changé quoi, avant → après |
| S2 Référentiels | Les fournisseurs existants dédoublonnés ; création d'un doublon refusée ou proposée |
| S3 Droits | Les rôles existants reçoivent le bon accès ou un refus (200 / 403) |
| Coque et grille commune | Remplacent **une** liste existante : les bons de commande, comme dans la maquette |

| ID | Règle |
|---|---|
| SOC-01 | Niveau 1 seulement : ce que la V1 demande, rien « au cas où » |
| SOC-02 | Chaque pièce du socle est utilisée par au moins un écran ou une table existante avant d'être déclarée finie |
| SOC-03 | S4 recherche, S5 notifications, S6 registre de documents : construits **pendant** le premier flux d'argent, qui dit ce qu'il leur faut (« Mes actions » et la cloche d'abord ; ni courriel ni SMS) |
| SOC-04 | Limite de temps : **6 à 8 semaines** pour S0–S3 et la coque ; ensuite le flux d'argent V1 démarre même si le socle n'est pas parfait |

Calendrier qui en découle : socle 6–8 semaines → flux d'argent V1 avec la boîte des saisies
(§11) → mobile au plus tard à 3 mois (D125).

| # | Décision |
|---|---|
| D126 | Socle niveau 1 avant toute nouvelle logique métier, prouvé sur le code existant, limité à 6–8 semaines ; S4–S6 construits pendant le premier flux (SOC-01…04) |
