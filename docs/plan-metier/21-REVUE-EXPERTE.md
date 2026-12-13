# 21 — Revue experte du plan métier (00 à 20) et améliorations

Version 1.0 — 13/12/2026. Auteur : Claude (fil « revue architecture »). Statut : **proposition à
valider par le gérant**. Relu : les 22 fichiers `docs/plan-metier/` sur `main` (commit 44ef2ce),
plus les documents de ce fil non encore poussés : `docs/product/` (VISION, ADOPTION, ROLES-AND-ACCESS,
SUBCONTRACT-MODEL, PROGRESS-AND-METRE, PROJECT-MAP, `roles/`), `docs/core/` (DESIGN-RULES,
VIEWS-RULES, ARCHITECTURE-PLAN), et `22-REGLES-INGENIERIE.md`.

Critère de réussite fixé par le gérant : **chaque rôle travaille plus facilement et gagne du temps**.
Toute la revue est faite avec ce critère.

---

## 1. Verdict en une page

**Ce qui est très bon (à garder tel quel)**
- Le **noyau argent** (`15`, `16`) : parti de 31 problèmes réels, grand livre « comme une banque »,
  gestes métier qui génèrent les écritures, trois soldes, cautions hors coût, « payé par le porteur ».
  C'est le meilleur document du dossier et le vrai avantage de HYDRA.
- Les **règles tunisiennes sourcées** (`09`) et le principe « tout taux est un paramètre daté ».
- Le **guide d'intégration** (`14`) : monolithe modulaire, événements, points d'extension, recette.
- La **chaîne porte par porte** (`11` §5) : c'est exactement le modèle du suivi d'un tronçon de
  conduite (implantation → tranchée → pose → essai → remblai → attachement).
- Les **règles d'adoption AD-1…AD-10** et les **portes business G1–G5** (`17`).

**Ce qui risque de faire échouer le produit**
| # | Risque | Gravité |
|---|---|---|
| R1 | Les rôles terrain voient quelque chose **en dernier** (mobile = R6, après ~45 branches). Or 30 % des sorties sans pièce (`15` P21) se corrigent **à la source**, avec une photo au moment de la dépense. | Haute |
| R2 | Le socle (phase A + A') fait **18 branches** avant le premier écran d'argent ; plusieurs briques (annotations dessinées, comparaison de PDF, éditeur visuel de flux) n'ont pas de premier usage pressant. | Haute |
| R3 | **Contradiction sous-traitant** : `01` et D08 disent « on ne gère pas la gestion interne des ST » ; la vision du gérant (13/12) veut un espace ST avec ouvriers, présence, paie, stock confié. | Haute (décision) |
| R4 | **Terrain, avancement, carte** : absents du plan métier (M19 « LATER R6 »). Pourtant attachement et décompte (la recette) en dépendent. | Moyenne |
| R5 | **Aucune règle de performance** (1 000 utilisateurs simultanés) ni de règle frontend/design mesurable dans le plan métier. | Moyenne → `22` |
| R6 | Petites incohérences techniques (millimes entiers vs `numeric(18,3)`, RLS et lien ST inter-entreprises, PgBouncer). | Basse, mais à trancher avant C1 et 1b |

**Recommandation principale** : garder toutes les briques, mais **changer l'ordre en tranches
verticales par rôle** (§3). Chaque tranche livre un gain de temps réel à un rôle, avec seulement la
partie du socle dont elle a besoin. La phase C (moteur d'argent) reste au centre.

---

## 2. Revue point par point

### 2.1 L'ordre de travail (`17`) — R1, R2
- Phase A (12 branches) + A' (6) + B (7) + C (11) = **36 branches avant la phase D**, la première où
  un chef de chantier existe. Avec un développeur et GLM, c'est 6 à 12 mois sans gain pour le terrain.
- La recherche sur l'adoption dans le BTP dit la même chose que AD-2 : les outils échouent quand
  **ceux qui saisissent ne reçoivent rien** et que la donnée sert seulement la direction ; 61 % des
  entreprises citent l'acceptation par le terrain comme premier frein (étude Dodge/B2W, voir sources).
- Le plan dit lui-même « chaque brique du socle livrée avec un premier usage réel » (`11`). Les
  tranches du §3 appliquent cette règle jusqu'au bout.

### 2.2 Le socle (`11`, `18`, `20`) — R2
Classement par **nécessité pour la première tranche** :

| Brique | Verdict | Pourquoi |
|---|---|---|
| RLS, `hydra_app`, audit v2, archivage, RecordRef + historique, contrôles OFF/INFO/WARN/BLOCK | **MUST tout de suite** | Tout ce qui est saisi après dépend d'eux ; coûteux à rattraper |
| Rôle × portée, « Mes actions », notifications de base, tâches simples | **MUST tranche 1** | Le gain de temps par rôle passe par l'accueil |
| Revue « Vu / Validé » des changements d'argent | **Avec C (argent)** | Son premier usage est le mouvement de caisse |
| Workflow : étapes Réponse / Condition / Fin + modèles prêts paramétrés | **Avec C** | Bon de paiement, relevé de caisse |
| Parallèle / Jonction, Porte, dossier de suivi | **Avec la tranche terrain** (tronçon) et le démarrage de projet | Premier vrai besoin |
| Éditeur visuel de flux | **Plus tard** | Les 6 modèles prêts + paramètres (seuils, rôles) couvrent 90 % ; l'éditeur vient quand un client demande un flux nouveau |
| Annotations dessinées sur PDF | **Plus tard (sauf épingle simple)** | Commencer par **commentaire + épingle** sur une pièce ; formes et couleurs ensuite |
| Comparaison de PDF / superposition de plans | **Plus tard** | Coût élevé ; la comparaison de **données** (révisions) suffit au début |
| Départements | **Petit, avec la portée** | Utile aux files de tâches |
| Spring Modulith (`14`) | **Oui, mais vérifier la compatibilité Spring Boot 4.1** avant INT-1 | Sinon test ArchUnit, même effet |

### 2.3 Le sous-traitant — R3 (décision D47 proposée)
- Côté **entreprise**, D08 reste vrai : HYDRA suit l'argent et le workflow du ST (compte tiers,
  engagement, décomptes ST, retenue, paiement pour son compte). C'est déjà parfaitement décrit (`15` §8,
  `19` ST-5).
- Côté **ST**, la vision du 13/12 ajoute un **« Espace sous-traitant » gratuit**, à lui, privé
  (`docs/product/SUBCONTRACT-MODEL.md`) : ses ouvriers, présence en un tap, paie calculée, avances,
  « Mon argent » (ce qu'on lui doit), preuves photo. L'entreprise ne voit que ce que le **contrat**
  impose et ce qu'il **partage**.
- Les deux se rejoignent par le **contrat** : matrice de responsabilités (qui paie les ouvriers, qui
  pointe, qui fournit les matériaux, qui garde le stock, matériel, carburant) choisie **par contrat**,
  avec 4 préréglages. Cette matrice alimente directement `PAY_POUR_COMPTE` et les retenues de `15`.
- **Loi n° 9 de 2025** (Code du travail art. 28–30, responsabilité solidaire sur salaires et CNSS du
  prestataire, d'après la presse) : l'entreprise a intérêt à recevoir du ST un **« Conformité ✔ »**
  (ouvriers payés, CNSS déclarée) **sans les montants**. C'est un argument de vente de l'espace ST.
- **Proposition D47** : D08 inchangé pour l'entreprise ; l'espace ST est un **produit séparé, gratuit,
  relié par contrat**, construit **après** M16 minimal. Retirer « Gestion interne des sous-traitants »
  de la colonne NEVER de `01` et le mettre en LATER « Espace ST ».

### 2.4 Terrain, avancement, carte — R4
- La **chaîne tronçon** de `11` §5.1 et le modèle `PROGRESS-AND-METRE.md` sont la **même idée** :
  un tronçon = une plage de PK sur un tracé ; chaque poste = une étape ; la porte « essai réussi »
  autorise l'attachement. À fusionner : `M13-4 attachements` lit les quantités **validées** des
  tronçons qui ont franchi leurs portes.
- Trois quantités jamais mélangées : **estimée** (GPS, pour l'avancement), **déclarée** (mesurée par le
  ST ou le chef d'équipe), **validée** (chef de chantier / métreur / topographe) — seule la validée
  fait de l'argent. Validation **hybride** : automatique seulement si tous les contrôles sont verts et
  le montant sous un seuil ; sinon humaine ; double au-delà ; contradictoire pour l'attachement client.
- La **carte du projet** (`PROJECT-MAP.md`) est une **vue** sur tous les enregistrements géolocalisés,
  avec curseur de temps et « fiche du lieu ». Elle remplace la mémoire perdue dans WhatsApp.
- Conséquences techniques à prévoir **dès maintenant** (pas à coder) : extension **PostGIS**, colonnes
  `lat/lng/precision` déjà prévues (`03` §7), **clé d'idempotence** sur les créations (`18` S11.4).

### 2.5 Les rôles — critère de réussite
- `01` « Pour qui » ne liste que 7 rôles, surtout bureau. Il manque : **sous-traitant, ouvrier / chef
  d'équipe, conducteur de travaux, métreur, magasinier, topographe, qualité/HSE, études de prix**.
  Les fiches sont prêtes dans `docs/product/roles/` (problème, gain, accueil, nombre de clics).
- Chaque fiche module (`_MODELE-FICHE.md` §3) doit contenir un **budget de clics** et un **gain de temps
  visé** par rôle (règle DS-3 de `22`).
- Un même utilisateur a plusieurs rôles (cas des bureaux de 2–3 personnes) : un seul accueil, une
  section par rôle, **packs** de rôles à l'installation (`ROLES-AND-ACCESS.md` §4).

### 2.6 WhatsApp, Gmail et notifications
- Constat partagé : WhatsApp a la donnée mais la **perd** (pas de statut, pas de lien au chantier, pas
  de preuve). HYDRA ne doit pas le combattre mais **vivre à côté** : lien « Partager sur WhatsApp »
  vers une fiche (connexion requise), et **canal de notification WhatsApp** pour les rôles terrain.
- Coût : l'API WhatsApp Business facture par message ; les messages « utilitaires » en « reste de
  l'Afrique » sont annoncés autour de **0,004 USD** (tarifs Meta à vérifier, ils changent au
  01/10/2026). Un résumé quotidien à 50 personnes ≈ 6 USD/mois : viable. Il faut une **vérification
  d'entreprise Meta** et des modèles de messages approuvés.
- Le courriel reste pour le bureau et le résumé quotidien (`18` S8.3).

### 2.7 Paiement des ouvriers et argent mobile
- Le paiement mobile progresse (+80 % en 2025 selon la BCT) mais reste **embryonnaire** ; l'inclusion
  financière tourne autour de 40 % ; D17 (La Poste) compte environ 300 000 utilisateurs actifs.
- Donc : **espèces + décharge signée sur le téléphone** (doigt ou photo) comme défaut ; portefeuille
  mobile comme option du « pack pays » plus tard (`16` §12 l'a déjà prévu).

### 2.8 Concurrence
- Recherche « logiciel BTP Tunisie » : **aucun éditeur tunisien spécialisé** trouvé ; partenaires
  Odoo (généraliste) et ERP français (Graneet, Kalitics, Onaya) qui ne connaissent ni le décret
  2014-1039, ni la RS, ni la TVA suspendue, ni El Fatoora. Un guide algérien recommande de tester
  « attachement du mois → cumul → antérieur → retenue → PDF/Excel » : c'est le scénario d'acceptation
  de M13. **Le créneau est confirmé** ; l'Algérie est un second marché naturel (pack pays).

### 2.9 Incohérences techniques à trancher
| # | Sujet | Proposition |
|---|---|---|
| T1 | `15` §4.2 « montants entiers en millimes » vs AI-RULES 3 `numeric(18,3)` + `BigDecimal` | Garder **`numeric(18,3)` en base** et `Money` (BigDecimal, échelle 3) en Java ; « au millime » = règle d'arrondi, pas un type |
| T2 | RLS (1b) : un ST de l'entreprise S lit un contrat de l'entreprise A | Politique RLS « org = courante **ou** contrat lié à mon org » à prévoir dans 1b ; données privées du ST jamais copiées |
| T3 | `set_config(..., false)` au niveau session | Correct avec Hikari ; **incompatible** avec PgBouncer en mode transaction. Décider dans 1b (`ARCHITECTURE-PLAN.md` §5.4) |
| T4 | Numérotation sans trou sous 100 validations simultanées (`18` S9.4) | Table de compteurs par série verrouillée (`SELECT … FOR UPDATE`) dans la transaction de validation ; jamais `max()+1` ; jamais une séquence PostgreSQL (elle laisse des trous) |
| T5 | Arabe / darija (AD-10) | Si des libellés arabes viennent un jour, l'interface doit être **prête au RTL** dès maintenant (propriétés CSS logiques) — sinon tout est à reprendre |
| T6 | GPS | **Jamais de suivi continu** des personnes ; position prise **seulement au moment d'une saisie** et présentée comme une preuve qui protège (peur de la surveillance = premier motif de rejet sur le terrain) |

---

## 3. Ordre de travail révisé : tranches verticales par rôle (proposition D48)

Principe : une tranche = **un rôle gagne du temps sur une tâche réelle**, de bout en bout, sur des
données réelles. Les briques du socle et de l'argent sont construites **dans** la tranche qui en a
besoin. Les documents `17`–`20` restent la référence de contenu ; seul l'ordre change.

| Tranche | Rôle qui gagne | Contenu (renvoie aux branches de `17`) | Porte |
|---|---|---|---|
| **T0 Socle minimal** | tous (invisible) | A1 RLS, A2 audit v2, A3 archivage, A5 RecordRef + historique, A6 contrôles + pack pays, A7 rôle × portée (sans « voir comme ») | Suite d'isolation verte |
| **T1 Structure et accueil** | gérant, saisie | B1–B4, B6 (sociétés, groupements, tiers, projets, catégories) ; A12 « Mes actions » minimal ; A11 tâches simples | G1 « c'est bien mon entreprise » |
| **T2 Argent du bureau** | finance, contrôle, gérant | C1 grand livre, C2 « + Opération », C3 transferts / transit, C6 import banque + rapprochement, C10 contrôles + clôture ; A9 revue Vu / Validé ; W1–W2 flux « bon de paiement » | Un mois réel = mêmes chiffres que `analyse.py` |
| **T3 Caisse chantier au téléphone** | chef de chantier, finance | C4 fonds fixe ; **PWA Terrain minimale** : bon de caisse photo + GPS + hors ligne, confirmation de réception (décharge), relevé en 1 tap ; notification WhatsApp/courriel | Une caisse réelle tenue 1 mois sans papier ; sorties sans pièce < 2 % |
| **T4 Sous-traitants et fournisseurs** | finance, chef de projet, ST (lecture) | B5 engagements ; C5 échéances + bon de paiement signé ; C7 comptes tiers (relevé ST signable) ; « payé pour son compte » ; porte de paiement (attestations, crédit) ; C8 cautions ; C9 groupements | Soldes ST identiques à `analyse.py` ; G2–G3 |
| **T5 Marché et décomptes** | métreur, chef de projet, gérant | M13 : marché, OS, attachement, décompte provisoire → échéance client, RG, avance, pénalités, El Fatoora ; M16 attachements / décomptes ST | Décomptes d'un marché réel rejoués au millime |
| **T6 Terrain : avancement et carte** | chef de chantier, conducteur, métreur, ST | Tracé + PK, captures photo/GPS par étape, chaîne tronçon (Parallèle / Porte / dossier de suivi de `20`), trois quantités, validation hybride, carte du projet ; brouillon d'attachement depuis les tronçons validés | Un mois d'attachement préparé depuis le terrain sans ressaisie |
| **T7 Espace sous-traitant** | ST (et l'entreprise par la conformité) | Espace privé gratuit, contrat + matrice, présence, paie, « Mon argent », partage par autorisation, « Conformité ✔ » | 3 ST réels l'utilisent 1 mois |
| **T8 Stock, matériel, rapport journalier** | magasinier, conducteur | M17 / M18 (`17` phase E 4–5) ; rapport journalier construit automatiquement depuis la journée | Coût chantier sans double comptage |
| **T9 Pilotage** | gérant | M22 sous-détail par équipe type, M24 simulateur (v0 possible dès T5), M23 planning, M21 appels d'offres | Réunion mensuelle tenue avec HYDRA seul |

Différences avec `17` :
- Le terrain arrive en **T3** (caisse) et **T6** (avancement) au lieu de « plus tard ».
- Les briques lourdes du socle (éditeur visuel, annotations dessinées, comparaison PDF) sortent du
  chemin critique ; elles arrivent quand une tranche en a besoin.
- Rien n'est supprimé du plan : même contenu, autre ordre.

---

## 4. Décisions proposées

| # | Proposition | Recommandation |
|---|---|---|
| D47 | Espace sous-traitant gratuit et privé, relié par contrat ; D08 inchangé côté entreprise ; « gestion interne des ST » passe de NEVER à LATER | Oui |
| D48 | Ordre de travail en tranches verticales par rôle (§3) à la place des phases A→F | Oui |
| D49 | PWA Angular pour le Mode Terrain d'abord ; `hydra_v0` (Flutter) sert de spécification et de tests | Oui (revoir après T3 si le hors-ligne PWA ne suffit pas) |
| D50 | Trois quantités (estimée / déclarée / validée) ; seule la validée fait de l'argent ; validation hybride réglable | Oui |
| D51 | Règles d'ingénierie de `22` obligatoires dans chaque branche (revue + CI) | Oui |
| D52 | GPS seulement au moment d'une saisie, jamais de suivi continu | Oui |
| D53 | Interface prête au RTL (propriétés CSS logiques) même si l'arabe vient plus tard | Oui |
| D54 | Canal de notification WhatsApp Business pour les rôles terrain, après T3 | Oui, après vérification des tarifs Meta |
| D55 | T1 du §2.9 : `numeric(18,3)` en base, `Money` en Java | Oui |

## 5. Questions nouvelles pour le gérant

| # | Question | Bloque |
|---|---|---|
| Q29 | Les chefs de chantier ont-ils des smartphones Android récents ? Réseau sur les chantiers types ? | T3 |
| Q30 | Quels contrats ST réels : qui paie les ouvriers, qui fournit les tuyaux, qui garde le stock ? (pour valider les 4 préréglages) | T4, T7 |
| Q31 | Vos clients paient-ils la pose, l'essai et le remblai séparément, ou un prix global « fourniture et pose » ? | T6 |
| Q32 | Avez-vous les tracés en KML / DXF, ou seulement des plans papier / PDF ? | T6 |
| Q33 | Acceptez-vous des notifications WhatsApp au nom de l'entreprise (vérification Meta) ? | D54 |
| Q34 | Faut-il des libellés en arabe pour le terrain ? | D53 |

## Sources (lues le 13/12/2026)
- Adoption terrain, étude Dodge / B2W (61 %) : https://nrca.net/RoofingNews/dodge-study-finds-worker-acceptance-challenges-construction-technology-adoption.5-29-2018.6813/Details/Story
- Pourquoi les logiciels échouent sur le chantier : https://www.forconstructionpros.com/business/business-services/training-education/article/22958838/remato-solutions-why-construction-software-fails-on-the-jobsite-and-what-must-change
- Adoption, peur de la surveillance : https://projul.com/blog/construction-mobile-app-adoption-strategies-guide/
- Tarifs WhatsApp Business (officiel) : https://developers.facebook.com/docs/whatsapp/pricing
- Tarifs Afrique (secondaire) : https://sleekflow.io/blog/whatsapp-business-price
- Paiement mobile en Tunisie (BCT, +80 %) : https://fr.allafrica.com/stories/202607080538.html
- Cash vs mobile money, Tunisie : https://www.lapresse.tn/2026/03/13/cash-vs-mobile-money-la-tunisie-peut-enfin-moderniser-ses-paiements/
- D17 (ITU) : https://www.itu.int/net4/wsis/stocktaking/Prizes/2026/Details/16420145975511582
- ERP BTP, fonctions attendues : https://www.lafabriquedunet.fr/logiciels/gestion/erp/erp-btp-batiment
- Logiciel de chantier en Algérie (attachements, DQE) : https://zoomalgerie.com/logiciel-gestion-chantier-btp-algerie/
- Partenaire Odoo en Tunisie : https://www.odoo.com/fr_FR/partners/sys-expert-technology-17574014
- Sources de la sous-traitance, de l'avancement et de la carte : voir `docs/product/SUBCONTRACT-MODEL.md`,
  `PROGRESS-AND-METRE.md`, `PROJECT-MAP.md`.
