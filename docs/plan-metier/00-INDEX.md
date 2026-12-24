# HYDRA — Plan métier (phase « documents avant code »)

Mis à jour le 18/12/2026.

> **Ce dossier explique le métier ; il ne dit pas quoi faire maintenant.** Le travail en cours est dans `TASKS.md`, l'état de chaque
> module dans `docs/modules/`. Un document qui dit « rien n'est codé » parle du jour où il a été écrit.

## Quel document suivre

| Documents | Valeur aujourd'hui |
|---|---|
| `39` (argent, décisions D137 et suivantes), `35`, `36` | **Décisions en vigueur** |
| `22` | **Règles en vigueur** pour le code |
| `44`, `45`, `46`, `47` | Études du 17/12 : une partie est codée (V1.3 à V1.8, voir `39` §9.3), le reste est pour la version 2 |
| `49` | Étude du 20/12, D152 approuvée : sert de base à T23 à T27, après T17 |
| `50`, `51` | Étude et questions du 20/12, D153 approuvée : sert de base à T28 à T31, après T17 et T18 |
| `37`, `38`, `40`, `41`, `42` | Directions pour plus tard : ne pas coder maintenant |
| `01` à `21`, `23` à `34` | Contexte métier. Utile pour comprendre, **jamais un ordre de travail** |

## But de ce dossier

Décrire la logique métier de HYDRA module par module, côté **bureau** d'abord,
puis fixer les priorités. Ce dossier sera comparé avec le plan fait sur l'autre compte
Claude, puis on choisira une stratégie de travail.

La version mobile (chantier) vient plus tard. Les fiches bureau ne dépendent pas de
`hydra_v0`, mais elles prévoient des points d'accroche pour la brancher (voir
`03-ARCHITECTURE.md` §7).

## Fichiers

| # | Fichier | Contenu | À lire si… |
|---|---|---|---|
| 01 | `01-VISION-PERIMETRE.md` | Pour qui, quel problème, ce qui est dedans / dehors | toujours |
| 02 | `02-METIER-CYCLE-DE-VIE.md` | Le cycle d'un marché hydraulique de l'appel d'offres à la garantie, glossaire, règles tunisiennes | toujours |
| 03 | `03-ARCHITECTURE.md` | Couches, carte des 24 modules, dépendances, objets centraux, accroches mobile | avant toute fiche module |
| 04 | `04-REGLES-TRANSVERSES.md` | Règles valables partout : statuts, numérotation, argent, contrôles, droits, historique | avant toute fiche module |
| 05 | `05-PRIORITES-FEUILLE-DE-ROUTE.md` | Méthode de priorité, score par module, versions R0 à R6 et leurs portes | pour décider l'ordre |
| 06 | `06-ETAT-EXISTANT.md` | Ce que le code actuel contient et ce qu'on en fait (garder, corriger, remplacer) | pour la stratégie |
| 07 | `07-DECISIONS-QUESTIONS.md` | Décisions prises, décisions à prendre, questions pour le gérant | à chaque relecture |
| 08 | `08-BENCHMARK-LOGICIELS.md` | Ce que font Vista, Procore, Onaya, SAP… et ce qu'on en retient (M21, M22 proposés) | pour l'architecture |
| 09 | `09-TUNISIE-REGLES.md` | Décret 2014-1039 (cautions, RG, avances, délais de paiement), facture électronique, TVA suspendue, CNSS, avec sources | avant M13, M15, M16 |
| 10 | `10-PLAN-PAR-MODULE.md` | Le grand plan : environ 95 étapes, module par module, version par version | pour la stratégie |
| 11 | `11-SOCLE-PLATEFORME.md` | Votre vision du socle : organisation, sécurité par rôle, traçabilité type GitHub, annotations, workflow séquentiel / parallèle, chaîne porte par porte type Coficab, tâches type Jira | avant R0–R1 |
| 12 | `12-ESTIMATION-SIMULATION.md` | Votre objectif final : sous-détail de prix par article, planning, stock type MES, simulation de trésorerie multi-projets, scénarios, optimisation | pour la vision long terme |
| 13 | `13-BENCHMARK-PAR-MODULE.md` | Pour chaque module : HCSS, Procore, Bluebeam, Fieldwire, Textura, Kojo, Raken, Siteline, ALICE, Autodesk… et les idées reprises | pour enrichir chaque fiche |
| 14 | `14-INTEGRATION-MODULES.md` | **Guide pour coder** : monolithe modulaire, propriété des données, catalogue d'événements, 8 flux de bout en bout, points d'extension et patrons de conception, recette pour ajouter une fonction | avant chaque prompt |
| 15 | `15-NOYAU-ARGENT.md` | **Le noyau argent** : 31 problèmes réels relevés dans FIN-A, règles tunisiennes (espèces, chèques, RS), grand livre type banque, cautions, caisse à fonds fixe, banque, liens ST et stock, contrôles WARN / BLOCK, minimum R2 | avant R2 (M15, M16, M17) |
| 16 | `16-SAISIE-UNIQUE-GROUPEMENTS.md` | **Une saisie → tous les effets**, bon de paiement signé (TunTrust), groupements 2–3 sociétés (3 modes, parts datées), HT / TTC / RS TVA 25 %, pack pays Afrique ; **choix par module + toutes les questions (Q-G, Q-U, Q-S, Q-H…)** | à remplir par le gérant avant R2 |
| 17 | `17-PLAN-CONSOLIDE.md` | Ancien ordre de travail, remplacé par `35` puis `TASKS.md` (phases A socle, A' workflow, B structure pour l'argent, C moteur d'argent, D squelette, E modules, F simulation), regards métier, adoption (psychologie) et business, portes G1–G5 | **à lire en premier** |
| 18 | `18-EXIGENCES-SOCLE.md` | Exigences 1 : isolation, organisation et droits par rôle, audit et revue façon GitHub, archivage, fichiers et annotations, contrôles, tâches, notifications, grilles, adoption, extensibilité | phase A |
| 19 | `19-EXIGENCES-STRUCTURE-ARGENT.md` | Exigences 2 : la partie argent seulement de sociétés, groupements, tiers, projets, engagements (ST), catégories, stock, caisses chantier, matériel | phase B |
| 20 | `20-EXIGENCES-WORKFLOW.md` | Exigences 3 : moteur de workflow séquentiel / parallèle, portes et dossier de suivi, responsables et délais, éditeur, 6 modèles prêts | phase A' |
| 21 | `21-REVUE-EXPERTE.md` | Revue experte de 00–20 : risques (terrain trop tard, socle trop gros, contradiction ST), ordre révisé en **tranches par rôle** (D48), décisions D47–D55, questions Q29–Q34 | **à lire avant de valider 17** |
| 22 | `22-REGLES-INGENIERIE.md` | Règles vérifiables : performance (1 000 utilisateurs), backend, base de données, frontend, design ; définition de « terminé » | avant chaque branche de code |
| 23 | `23-ECHECS-ET-DANGERS.md` | Pourquoi les logiciels de chantier sont abandonnés (16 causes), ce qui fait réussir, registre des dangers, indicateurs d'échec | avant chaque tranche |
| 24 | `24-MODULES-ET-ARCHIVE.md` | Modules des grands logiciels, catalogue complet HYDRA, comment tout fonctionne ensemble (L-01…L-06), archive documentaire (DOC-01…DOC-11) | avant une fiche module |
| 25 | `25-PAGES.md` | Toutes les pages, de la page 0 à la dernière, composants partagés, budget de clics, endpoint « vue » | avant tout écran |
| 26 | `26-DOSSIER-REEL-CHANTIER.md` | Leçons d'un vrai dossier de chantier (anonymisé) : 24 constats R1–R24 (certificat de paiement, métré par dimensions, 4 quantités des conduites, « payé quand payé » ST, courrier FR/AR, compteur de délai, essais, récolement), questions Q35–Q39 | avant M13, M16, achats, caisse |
| 27 | `27-FLEXIBILITE-STRATEGIES.md` | Chaque entreprise garde sa stratégie : options à trois niveaux (FLX-01..09), le « −21 % » expliqué, contrat ST configurable (5 modèles, alerte précoce du ST en retard, loi 2025-9), caisse chef d'équipe en fonds fixe (CAI-01..08), achats multi-critères, entrée virtuelle en stock (STK-01..05), D56–D60 | avant M16, achats, stock, caisse, paramètres |
| 28 | `28-QUESTIONS-PATRONS.md` | Fiche de questions à imprimer pour les patrons (remplace Q35–Q39) | avant de coder 26 et 27 |
| 29 | `29-TERRAIN-CARTE-ET-REVUE-CHATGPT.md` | Standard type ISO par défaut (STD-01..04), application chantier hors ligne (OFF-01..07, voix VOX, GPS), paquet carte hors ligne, ajouts carte (ordre depuis la carte, passation, MAP-01..09), revue des échanges ChatGPT (garder / changer / reporter), D61–D67 | avant les écrans terrain et la carte |
| 30 | `30-NOTIFICATIONS.md` | Notifications sans fatigue : niveaux P1–P4, P1 verrouillés, escalade en escalier (appli → WhatsApp → SMS → personne suivante), défauts par rôle → société → personne, regroupement, heures calmes, canaux et coûts, D68–D72 | avant le module notification |
| 31 | `31-ARGENT-ERREURS-ET-VERITE.md` | Corrections à la manière d'une banque (contre-passation, ajustement, compte d'attente), journée d'espèces et arrêté du soir, rien n'est effacé (conservation 10 ans), registre des écarts avec temps de correction, culture sans accusation, D73–D77 | avec le noyau argent (15) |
| 32 | `32-DEUXIEME-DOSSIER-ET-CHAINE-DOCUMENTS.md` | Deuxième vrai dossier (anonymisé, 1 316 fichiers) : chaîne complète des documents de l'appel d'offres à la réception, constats R25–R44, états de document et « chez qui » (ISO 19650, Procore, Autodesk, Aconex), fonctions F1–F13, 15 questions FR/AR/EN, D78–D82 | avant le module documents et attachements |
| 33 | `33-TROISIEME-DOSSIER-ET-QUOI-CONSTRUIRE.md` | Troisième vrai dossier (anonymisé) et ce qu'il faut construire | contexte |
| 34 | `34-DOCUMENTS-CLASSEMENT.md` | Classement des documents par attributs (DOC-1…8) | avant de changer le module documents |
| 35 | `35-FONDATION-V1-V2-V3.md` | Fondation et périmètre V1 / V2 / V3 | **en vigueur** |
| 36 | `36-SOCLE-PAR-PILIER.md` | Le socle, pilier par pilier, par niveaux | **en vigueur** |
| 37 | `37-TERRAIN-HORS-LIGNE.md` | Terrain hors ligne et synchronisation | plus tard (mobile) |
| 38 | `38-MOBILE-IDEES-ET-VERDICTS.md` | Idées pour le mobile et verdicts | plus tard (mobile) |
| 39 | `39-ARGENT-LECONS.md` | Règles de l'argent R1–R16 et décisions D137 et suivantes (§9.3) | **en vigueur, avant tout travail sur l'argent** |
| 40–42 | `40-42-VERDICT.md` | Quand construire chaque partie de 40, 41, 42 (T10) | **à lire d'abord** |
| 40 | `40-BORDEREAU-VERS-ESTIMATION-PAR-ARTICLE.md` | Du bordereau à l'estimation par article | plus tard |
| 41 | `41-LOT2-ANALYSE-EXPERT-CHANTIER.md` | Analyse d'un lot réel par un expert chantier | plus tard |
| 42 | `42-STOCK-REUTILISABLE-ROLES-SIMULATION-PROBABILISTE.md` | Stock réutilisable, rôles, simulation probabiliste | plus tard |
| — | `docs/product/` | Vision, adoption, rôles et accès, sous-traitance (espace ST, matrice par contrat), avancement automatique et métré, carte du projet, une fiche par rôle (`roles/`) | avant une fiche module |
| — | `docs/product/planning-2026-12-22/` | Planification du 22/12/2026 (en anglais) : avis sur la revue, étapes vers un vrai chantier, hébergement en Tunisie (D185), comparaison avec les logiciels du marché, idées tirées de vidéos et de cours, « Qui bloque quoi », revue rôle par rôle | avant de préparer le mois d'essai ou l'hébergement |
| 44 | `44-CHAINE-ACHAT-PAIEMENT-VALIDATION-HYBRIDE.md` | BC → BL → facture → bon de paiement → paiement → relevé ; validation hybride vert / orange / rouge (modes D141) ; signatures selon le moyen ; écran « Valider le mois » ; ERP et BTP comparés | avant V1.3 |
| 45 | `45-FACTURES-RECUES-EMISES-EL-FATOORA.md` | Factures reçues et émises, El Fatoora (TEIF, TTN), TEJ (certificats RS), module proposé M25 | avant les achats et la facture électronique |
| 46 | `46-IMPUTATION-PROJET-SOCIETE-ARTICLE.md` | Projet ou société (porteur « Siège »), article du bordereau sans fatiguer l'utilisateur, clé à 4 segments, bon de paiement redessiné | avant V1.3 et les achats |
| 47 | `47-REVUE-CODE-ARGENT-V1.md` | Revue du code argent V1.0 + V1.1 : constats vérifiés et trous à corriger avant V1.3 | **avant de coder V1.3** |
| 49 | `49-UNE-SEULE-CHAINE-COMMANDE-STOCK-ST-DECOMPTE-BANQUE-CAISSE.md` | Une seule chaîne : commande, stock, sous-traitant, décompte, banque, caisse ; compte de situation du ST et du titulaire ; ordre T23 à T27 (D152) | avant T23 à T27 |
| 50 | `50-VOIR-L-ARGENT-ARBRE-TABLEAUX-ALERTES.md` | Voir l'argent : arbre « Où va l'argent », tableaux société, chantier et compte, alertes, prévision à 13 semaines, une seule saisie ; ordre T28 à T31 (D153) | avant T28 à T31 |
| 51 | `51-QUESTIONS-ARGENT-PATRON-ET-BUREAU.md` | Questions sur l'argent à imprimer, une partie par personne ; complète `28` | avant T24, T28 à T31 |
| 53 | `53-ROLES-PROBLEMES-ALERTES-VALIDATION.md` | Study D (one subcontracted project, six records compared): vente / achat of a subcontractor, problems and time lost per role, how ERPs solve them, alert catalogue W-01–W-20, gates G0–G8, controls engine, T38–T42 | before T26, T27, T38 |
| 52 | `52-QUESTIONS-GERANT-PAR-CATEGORIE.md` | **Toutes** les questions encore ouvertes au gérant, au comptable et aux ingénieurs, sans doublon, par catégorie ; les 12 à poser en premier ; ce qui est déjà répondu | avant chaque entretien |
| 54 | `54-DOSSIER-MARCHE-COMPLET-PAR-ROLE.md` | Study E (a whole public-works file read by role): délai lost on paper, change without avenant, Excel ≠ signed paper, sub-contracting without contract, margin not computable, tests billed without PV; rules R-54-01–13; T94–T97 | before T94–T97 |
| 56 | `56-ARGENT-TERRAIN-SOUS-TRAITANTS-BC-BL.md` | Study (24/12/2026): one BC, BL or invoice for several ST; catalogue of BC/BL problems and signals; ST without account or status, invoice in another name (Tunisian law with sources, legal ways, 4 African countries); verdict and ranked builds; 10 questions | before any task on reception, avoirs, sharing a document or paying an ST through another person |
| — | `modules/_MODELE-FICHE.md` | Ancien modèle de fiche, remplacé par `docs/product/MODULE-SPEC-TEMPLATE.md` (D149) | ne plus utiliser |

Fiches module : `docs/modules/<module>/` (D149).

## Identifiants utilisés partout

| Préfixe | Sens | Exemple |
|---|---|---|
| M | Module | M13 Marché et décomptes |
| F | Fonction d'un module | M13-F04 Saisir un attachement |
| BR | Règle métier | BR-13-07 La retenue de garantie = taux × montant brut |
| AC | Critère d'acceptation (testable) | AC-13-07a |
| S | Scénario de bout en bout | S03 Du bordereau au premier décompte |
| R | Version livrable (release) | R2 Argent |
| D / Q | Décision / Question ouverte | D07, Q12 |

Étiquettes de priorité : **MUST** (sans ça la version n'a pas de sens) · **SHOULD** (important,
peut glisser d'une version) · **LATER** (plus tard) · **NEVER** (hors périmètre, décidé).

## Ordre de lecture conseillé pour le gérant

1. `TASKS.md` (ce qui est fait, ce qui vient ensuite)
2. `docs/modules/README.md` (les modules)
3. `35` (périmètre V1 / V2 / V3), puis `39` §9.3 (décisions sur l'argent)
4. Le reste seulement au besoin.
