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
| 15 | `15-NOYAU-ARGENT.md` | **Le noyau argent** : 31 problèmes réels relevés dans SIGAT-finance, règles tunisiennes (espèces, chèques, RS), grand livre type banque, cautions, caisse à fonds fixe, banque, liens ST et stock, contrôles WARN / BLOCK, minimum R2 | avant R2 (M15, M16, M17) |
| 16 | `16-SAISIE-UNIQUE-GROUPEMENTS.md` | **Une saisie → tous les effets**, bon de paiement signé (TunTrust), groupements 2–3 sociétés (3 modes, parts datées), HT / TTC / RS TVA 25 %, pack pays Afrique ; **choix par module + toutes les questions (Q-G, Q-U, Q-S, Q-H…)** | à remplir par le gérant avant R2 |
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

1. `11-SOCLE-PLATEFORME.md` et `12-ESTIMATION-SIMULATION.md` (votre vision, mise en forme : vérifiez que c'est bien ce que vous voulez)
2. `05-PRIORITES-FEUILLE-DE-ROUTE.md` (10 minutes, c'est là que se joue la stratégie)
3. `10-PLAN-PAR-MODULE.md` (les étapes concrètes)
4. `14-INTEGRATION-MODULES.md` (comment tout s'emboîte)
5. `07-DECISIONS-QUESTIONS.md` (valider D13–D28, répondre aux questions)
6. Le reste au besoin.
