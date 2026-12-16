# HYDRA — Plan métier (phase « documents avant code »)

Version 0.3 — 12/12/2026 (vision du gérant, benchmark par module, guide d'intégration). Auteur : Claude (fil « Planifier la doc métier des modules »).
Statut : **brouillon à relire par le gérant**. Rien n'est poussé sur git. Rien n'est codé.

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
| 17 | `17-PLAN-CONSOLIDE.md` | **L'ordre de travail unique** (phases A socle, A' workflow, B structure pour l'argent, C moteur d'argent, D squelette, E modules, F simulation), regards métier, adoption (psychologie) et business, portes G1–G5 | **à lire en premier** |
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
| 34 | `34-DOCUMENTS-CLASSEMENT.md` | Classer tous les documents : registre unique décrit par attributs, dossiers = vues (ISO 19650, Procore, Autodesk, Aconex), écart avec l'existant, étapes DOC-1…8, D89–D94, Q27–Q30 FR/AR/EN | avant tout travail sur le module documents |
| 35 | `35-FONDATION-V1-V2-V3.md` | **Ordre de travail actuel** (remplace `17` §3 là où ils diffèrent) : l'article du bordereau comme fil, clé d'imputation ART-01…05, cinq quantités par article, V1 tranche fine sur SIGAT / V2 voir le danger / V3 simuler et vendre, patrons retenus, D95–D100, Q31–Q33 | avant tout travail de code |
| 36 | `36-SOCLE-PAR-PILIER.md` | Comment construire le socle : centralisation, sécurité (4 couches, RLS par transaction), traçabilité hybride et archive, notifications actionnables, recherche et filtres communs ; ordre S0–S6 ; D101–D106, Q34–Q36 | avant toute étape du socle |
| 37 | `37-TERRAIN-HORS-LIGNE.md` | Application mobile hors ligne (après le bureau, D123) : qui utilise quoi, défauts bloquants de `hydra_v0` (M-01…06), règles OFF-01…10, rappels et levier du paiement, flux F-T1…T4, contrat de synchronisation, partage Claude / GLM M0…M4, tests en mode avion, D109–D113, Q37–Q39 | avant tout travail sur le mobile |
| 38 | `38-MOBILE-IDEES-ET-VERDICTS.md` | Idées mobile I-1…I-14 avec verdict et moment (V1/V2/V3) : deux modes Chantier/Gestion, règles médias MED-01…07, présence-engins-carburant, argent du sous-traitant, contacts par zone, ordres sur la carte, voix → données (darija), diffusion ; D114–D120, Q40–Q43 | avant tout écran mobile |
| 39 | `39-ARGENT-LECONS.md` | Leçons de l'argent (société laboratoire, chiffres en parts seulement) : méthode d'analyse et niveaux de contrôle, 6 règles, 16 problèmes mesurés, « fausse monnaie » et natures, règles R1–R16, ajustements A1–A8 (pas un logiciel comptable, V1/V2/V3), état de `cash_movement`, contexte tunisien. **Brouillon à rouvrir au début du travail sur l'argent** | avant tout travail sur l'argent |
| 40 | `40-BORDEREAU-VERS-ESTIMATION-PAR-ARTICLE.md` | Du bordereau PDF (TUNEPS) à l'estimation par article : pourquoi le convertisseur PDF → Excel casse les données, import par position avec contrôles IMP-C1…C12, lecture complète d'un lot réel (anonymisé), familles de sous-détail, Pareto EST-01, ce qui manque (rendements, prix), modèle de données « les fils » | avant M21, M22 |
| 41 | `41-LOT2-ANALYSE-EXPERT-CHANTIER.md` | Le même lot vu par un conducteur de travaux : chantier repris, chaîne des travaux, matériaux rares, engins et gasoil, équipes (ordres de grandeur H), essais, risques, opportunités, coûts cachés hors bordereau | avant tout sous-détail |
| 42 | `42-STOCK-REUTILISABLE-ROLES-SIMULATION-PROBABILISTE.md` | Matériel réutilisable (allers-retours dépôt / chantiers, coût d'usage, STK-R1…R8), l'article vu par chaque rôle, autres bordereaux, simulation Monte-Carlo P50 / P80, classe de référence, registre des aléas, sources | avant M17, M24 |
| — | `docs/product/` | Vision, adoption, rôles et accès, sous-traitance (espace ST, matrice par contrat), avancement automatique et métré, carte du projet, une fiche par rôle (`roles/`) | avant une fiche module |
| — | `modules/_MODELE-FICHE.md` | Le modèle commun de toutes les fiches module | avant d'écrire une fiche |

Fiches module (étape 2, après votre relecture) : `modules/M12-…`, `M13-…`, `M14-…`, `M15-…`.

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

1. `17-PLAN-CONSOLIDE.md` (l'ordre de travail unique, 15 minutes)
1b. `18`, `19`, `20` (les exigences des trois premières phases)
1c. `11-SOCLE-PLATEFORME.md` et `12-ESTIMATION-SIMULATION.md` (votre vision, mise en forme)
2. `05-PRIORITES-FEUILLE-DE-ROUTE.md` (référence ; l'ordre de travail est désormais dans `17`)
3. `10-PLAN-PAR-MODULE.md` (les étapes concrètes)
4. `14-INTEGRATION-MODULES.md` (comment tout s'emboîte)
5. `07-DECISIONS-QUESTIONS.md` (valider D13–D46, répondre aux questions)
6. Le reste au besoin.
