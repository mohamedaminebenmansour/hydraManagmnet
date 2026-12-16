# 33 — Troisième dossier (non rangé) et ce qu'il faut construire en premier

> Dossier réel d'un troisième projet, partagé par le porteur du projet, lu le 13/12/2026.
> **Anonymisé** : projet **PRJ-C**, notre société **SOC-A** en groupement avec **SOC-D**,
> sous-traitants **ST-4** (réseau, payé au prix des articles), **ST-5** (génie civil, payé par étapes),
> **ST-6** (clôture). Aucun nom, signature ou numéro n'est recopié.
> Suite de `26` (R1–R24, projet A) et `32` (R25–R44, projet B). Ici : **R45–R60**, puis la synthèse des
> **trois** projets et le plan de construction.

## 1. Le dossier

| Élément | Valeur |
|---|---|
| Ouvrages | Réservoir 500 m³ (RSE), chambre de vannes, brise-charge, abri javel, clôture, ≈ 900 niches de branchement, conduites Ø110–315 |
| Fichiers | **131** : 50 bons de commande (Word + PDF), 13 demandes de prix, 20 DWG + **13 fichiers de récupération AutoCAD** (`_recover000…003`), 6 fichiers temporaires Word (`~$…`), 21 images de pièces et d'ouvrages, 12 Excel |
| Rangement | Presque rien : tout à la racine, deux copies de la caisse, un « rapport journalier (récupération automatique) » |
| Période lue | 06/2025 → 07/2026 |

Ce n'est pas un archivage : c'est le **dossier de travail** d'une personne, synchronisé tel quel
(fichiers temporaires, copies de secours). La vérité existe, mais dans la tête de celui qui sait quel fichier est le bon.

## 2. Ce que ce dossier apprend (R45–R60)

| # | Constat | Ce qu'il faut |
|---|---|---|
| R45 | Le **rapport journalier** (Excel) mélange 4 choses dans des cellules libres : effectif, engins, avancement, et « tâches » qui sont en fait des **paiements** (avec n° de bon pour paiement), des **commandes**, des **livraisons**, des **contrôles qualité** (« forme de pente à refaire ») | Le journal du jour est **produit** par HYDRA à partir de ce qui a été saisi (paiement, commande, réception, écart, photo, note vocale) ; le chef ajoute seulement ce qui manque. Une saisie, plusieurs vues (16) |
| R46 | Caisse de chantier **négative** pendant des jours ; à la fin, sorties > entrées de ≈ 2 400 DT : le porteur a **avancé son argent** | Solde négatif interdit en silence : il devient une « **avance du porteur** » visible, à rembourser (15, contrôle `NEGATIVE_CASH_BOX`) |
| R47 | Une équipe payée en espèces, puis la société **rembourse la caisse** par virement le lendemain | Mouvement « remboursement de caisse » lié à la dépense d'origine (pas une recette) |
| R48 | **Deux façons de payer un ST** sur le même projet : ST-4 au prix des articles du marché × quantités ; ST-5 par **étapes** (prix fixe par étape : fondation, poteaux, dalle…), retenue de garantie **10 %** dans les deux cas ; ST-6 au mètre (85 DT/ml, 30 % compté à 150 ml) | Le contrat ST choisit son mode : **quantités**, **étapes**, **forfait au mètre** ; l'attachement ST se calcule selon le mode (27 FLX) |
| R49 | Le **ciment** est suivi par commande et réparti **par ouvrage** (réservoir, chambre de vannes, abri, brise-charge, clôture) | Sortie de stock **vers un ouvrage** ; coût matière par ouvrage |
| R50 | Suivi des commandes **ligne par ligne** : date commandée, date livrée, « en attente », « reçu sans collerettes », « **substitution** par deux pièces plus courtes » | Réception par ligne avec états : reçu / partiel / en attente / **non conforme** / **substitué** (avec ce qui a été reçu à la place) ; facture payée seulement si commande = réception = facture (rapprochement à trois) |
| R51 | Bon de commande **rectifié le lendemain** (tailles d'emballage corrigées, deux articles retirés) | Bon de commande en **brouillon** vérifié avant envoi ; une rectification = version B du même bon (32 R31) |
| R52 | Pièces commandées **pour un autre projet**, payées par le partenaire, livrées sur ce chantier | Commande imputée à un projet ≠ lieu de livraison ; transfert entre projets tracé |
| R53 | Le tractopelle du partenaire travaille **5 jours** ici, le reste du mois sur un autre projet ; 250 DT/jour → 1 250 DT | Pointage d'engin **par jour et par projet** ; coût réparti automatiquement |
| R54 | **Délai consommé** compté à la main, jour par jour, mois par mois (un mois à 3 jours, un autre à 1 jour : arrêts) | Délai calculé depuis les ordres de service (commencement, arrêt, reprise) : jours consommés / restants, toujours à jour (26 R15) |
| R55 | Métré du réservoir calculé dans Excel : béton, coffrage, **acier barre par barre** (diamètre, nombre, longueur, kg/ml) | Lien avec `hydra-etudes` (bureau d'études) : les quantités de l'étude alimentent le budget et le métré ; REPORTER, après le noyau |
| R56 | Bibliothèque d'**images de pièces** (vanne, ventouse, joint de démontage, té, cône…) et d'ouvrages types | Catalogue des articles **avec image** : sert à l'appli terrain (icône + un mot, MOBILE-APP) et aux commandes |
| R57 | Défaut constaté (« à refaire ») écrit dans une cellule, sans suite visible | Écart (31 §4) : détecté → pris en charge → corrigé, avec le temps |
| R58 | Une image de **signature** et une image « access » sont dans un dossier partagé par lien | Signatures et accès **jamais** dans un dossier partagé ; dans HYDRA, la signature est un visa dans l'appli (16 M14) |
| R59 | Fichiers temporaires et de récupération synchronisés (`~$`, `.dwl`, `_recover`) : l'outil a **planté** ou a été fermé en cours d'écriture | Ne rien perdre : sauvegarde à chaque saisie (MOBILE-APP SYN-01) ; c'est l'argument n° 1 pour quitter Excel |
| R60 | Les documents des ST sont **bilingues** (titre arabe, tableau français) et signés en arabe | Modèles bilingues (32 R44) |

## 3. Les trois projets ensemble : ce qui revient **chaque semaine**

| Tâche | Projet A (26) | Projet B (32) | Projet C (33) | Déjà dans le code ? (MAP.md) |
|---|---|---|---|---|
| Caisse du chef (même modèle Excel : n°, mois, date, destination, désignation, mode, encaissement, décaissement, solde) | oui | oui | oui (×2 copies) | `cash` (caisses, mouvements) ; `controle` importe la caisse **de la société** |
| Bon de commande numéroté, puis « rectif » / « MAJ » | oui | oui (150) | oui (50) | `purchase` : BC → BL → facture, rapprochement |
| Demande de prix → comparaison | oui | oui | oui (13) | Partiel |
| Bon pour paiement numéroté (cité partout : « BP 319 ») | oui | oui (170, manuscrits) | oui | `PaymentFacade` + règles d'approbation |
| Attachement ST + retenue de garantie 10 % | oui | oui | oui (2 modes) | Partiel |
| Pointage engins / ouvriers par ST et par mois | oui | oui | oui | Non |
| Rapport journalier | — | réunions | oui | Non (appli terrain prévue) |
| Attachement / décompte client | oui | oui (6) | — (pas dans ce dossier) | Bordereau, métré partiel |

**Conclusion** : les trois sociétés / projets utilisent **les mêmes cinq papiers** chaque semaine.
Ce n'est pas une hypothèse de logiciel : c'est ce que montrent 1 500 fichiers réels.

## 4. Ce qu'il faut construire en premier (le « vrai » noyau)

Principe : remplacer d'abord les fichiers que **tout le monde** remplit **chaque semaine**, en partant du
code existant, et vérifier avec **les chiffres des vrais fichiers** (comme `analyse.py` pour le contrôle).

| Ordre | Bloc | Remplace | Part du code existant | Test d'acceptation (réel) |
|---|---|---|---|---|
| K1 | **Caisse de chantier** + avance du porteur + remboursement (R46, R47) + import du modèle Excel « Etat de caisse » | Les feuilles de caisse des 3 projets | `cash` | Importer une feuille réelle (hors dépôt) → mêmes totaux et même solde, ligne par ligne |
| K2 | **Commande → réception par ligne → facture** avec états partiel / non conforme / substitué (R50–R52) | « Commandes CH.V », BC Word | `purchase` | Rejouer une commande réelle de 30 lignes avec 3 « en attente », 1 non conforme, 1 substitution → mêmes restes à livrer |
| K3 | **Bon pour paiement numérique**, 3 visas, numéro continu | BP manuscrits | `PaymentFacade` + règles | Un BP créé sur téléphone, visé en < 1 min par chaque personne |
| K4 | **Attachement ST** en 3 modes (quantités, étapes, mètre) + retenue 10 % | Annexes et attachements ST | Nouveau, sur `cash` (parties) | Recalculer l'attachement ST réel de PRJ-C → même total HT et même retenue |
| K5 | **Pointage** engins et ouvriers par jour et par projet (R53) + **journal du jour** généré (R45) | Pointages, rapport journalier | Nouveau ; appli terrain (`terrain-mobile.md`) | Le journal d'un jour réel se reconstruit à partir des saisies K1–K4 |

Ensuite : attachement / décompte client (32 F1), délai consommé (R54), puis bureau d'études (R55).

Règles de travail (CLAUDE.md) : une branche par bloc ; plan d'abord ; **aucun fichier réel dans le dépôt** :
les tests construisent un petit fichier imitant le modèle ; la comparaison avec les vrais fichiers se fait
en local, comme `ControleExcelDumpTest`.

**Mise en garde (avis d'expert)** : ces 5 blocs suffisent pour un **pilote réel** sur un seul chantier.
Ajouter des modules avant qu'un chef de chantier ait utilisé K1–K3 pendant un mois serait refaire l'erreur
décrite en 23 (logiciel abandonné parce que trop large au départ).

## 5. Questions (français · arabe · anglais)

| # | Pour | Français | العربية | English |
|---|---|---|---|---|
| Q16 | P | Quand la caisse du chef est négative, qui le sait, et en combien de jours il est remboursé ? | كي تولّي الكاسة متاع الشاف بالسالب، شكون يعرف، وفي قدّاش من نهار يترجعلو فلوسو ؟ | When the site cash goes negative, who knows, and how many days until the holder is repaid? |
| Q17 | P | Pourquoi deux copies de la caisse du même projet ? Laquelle est la vraie ? | علاش فمّا جوز نسخ من الكاسة لنفس المشروع ؟ أيّا وحدة الصحيحة ? | Why are there two copies of the same project's cash file? Which is correct? |
| Q18 | P | Payer un ST par étapes, au mètre ou par quantités : qui choisit, et selon quoi ? | خلاص المناول بالمراحل، بالمتر ولاّ بالكميات : شكون يختار، وعلى حساب شنوّة ? | Paying a subcontractor by stage, by metre or by quantity: who chooses, and based on what? |
| Q19 | I | Une pièce reçue non conforme ou remplacée : qui accepte, et la facture change-t-elle ? | قطعة وصلت موش مطابقة ولاّ تبدّلت : شكون يقبلها، والفاتورة تتبدّل ولاّ لا ? | A part received non-compliant or substituted: who accepts, and does the invoice change? |
| Q20 | I | Pourquoi un bon de commande est-il rectifié après l'envoi ? Qui le vérifie avant ? | علاش الـ bon de commande يتصلّح بعد ما يتبعث ? شكون يثبّت فيه قبل ? | Why is a purchase order corrected after sending? Who checks it before? |
| Q21 | P | Les pièces commandées pour un autre projet : comment vous les refacturez au bon projet ou au partenaire ? | القطع المطلوبة لمشروع آخر : كيفاش تحسبوها على المشروع الصحيح ولاّ على الشريك ? | Parts ordered for another project: how do you charge them to the right project or partner? |
| Q22 | P | Un engin du partenaire partagé entre deux projets : qui pointe, et qui paie quoi ? | ماكينة الشريك تخدم في جوز مشاريع : شكون يعمل البوانتاج وشكون يخلّص شنوّة ? | A partner's machine shared by two projects: who records the days, and who pays what? |
| Q23 | C | Votre rapport journalier : qui le lit, et pour quelle décision ? | الرّابور اليومي متاعك : شكون يقراه وباش ياخذ أيّا قرار ? | Your daily report: who reads it, and for which decision? |
| Q24 | C | Combien de minutes par jour pour le rapport, la caisse et les commandes ? | قدّاش من دقيقة في النهار للرّابور والكاسة والطلبيات ? | How many minutes a day for the report, the cash and the orders? |
| Q25 | I | Le délai consommé : le comptez-vous comme le MO (ordres de service) ? Y a-t-il eu un litige ? | المدّة المستهلكة : تحسبوها كيف الإدارة (أوامر المصلحة) ؟ صار نزاع قبل ? | Time used: do you count it like the client (service orders)? Has there been a dispute? |
| Q26 | P | Accepteriez-vous un **pilote d'un mois** sur un seul chantier avec seulement caisse, commandes et bons pour paiement ? | تقبلوا **تجربة شهر** في حضيرة وحدة بالكاسة والطلبيات والـ bons pour paiement برك ? | Would you accept a **one-month pilot** on one site with only cash, orders and payment orders? |

C = chef de chantier. Q24 et Q26 décident de la suite : Q24 mesure le temps gagné, Q26 ouvre le pilote.

## 6. Décisions proposées

- **D83** Noyau à construire d'abord = K1–K5, dans cet ordre, sur le code existant (`cash`, `purchase`, paiements).
- **D84** Chaque bloc a un test d'acceptation fondé sur un vrai fichier (comparaison locale, jamais dans le dépôt).
- **D85** Solde de caisse négatif = avance du porteur, visible et à rembourser.
- **D86** Contrat ST à trois modes de paiement : quantités, étapes, mètre ; retenue de garantie paramétrable (10 % observé).
- **D87** Réception par ligne avec états partiel / non conforme / substitué ; paiement de la facture après rapprochement à trois.
- **D88** Pointage d'engin par jour et par projet, coût réparti automatiquement.

## Sources

- Rapport journalier : [Fieldwire, rapport journalier](https://www.fieldwire.com/blog/construction-daily-report/) ; [Fieldwire, bonnes pratiques](https://fieldwire.com/blog/construction-daily-report-best-practices) ; [Procore, Daily Log](https://support.procore.com/products/online/user-guide/project-level/daily-log)
- Rapprochement à trois : [Sage](https://www.sage.com/en-ie/blog/3-way-matching-in-accounts-payable/) ; [Corpay, bon de réception](https://www.corpay.com/sv/resources/blog/receiving-report) ; [Microsoft Dynamics 365](https://learn.microsoft.com/en-us/dynamics365/finance/accounts-payable/three-way-matching-policies)
- Engins partagés : [Workyard](https://www.workyard.com/blog/how-to-track-construction-equipment-job-costing) ; [Procore, Rates](https://support.procore.com/products/online/rates-user-guide) ; [Foundation Software](https://www.foundationsoft.com/learn/equipment-job-costing/) (pages de fournisseurs)
