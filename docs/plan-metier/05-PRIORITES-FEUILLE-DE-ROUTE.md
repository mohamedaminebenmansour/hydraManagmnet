# 05 — Priorités et feuille de route

> **État au 18/12/2026** : contexte, ce n'est plus l'ordre de travail. Voir `TASKS.md`.

**Le gérant a fixé le principe (12/12/2026) : le socle commun d'abord (organisation, sécurité par
rôle, traçabilité, workflow, notifications), le métier ensuite.** Le socle détaillé est dans
`11-SOCLE-PLATEFORME.md` ; l'objectif final (estimation et simulation) dans `12-ESTIMATION-SIMULATION.md`.

**Recommandation : finir le socle (R0), poser la structure et le cadre des documents (R1),
puis l'argent (R2), puis le marché et la sous-traitance ensemble (R3).** Stock, matériel et
mobile viennent après. Pendant R1–R2, on continue le module Contrôle (archive Excel), qui
rend service au gérant tout de suite et sert de référence de chiffres.

## 1. Méthode de priorité

Chaque module est noté de 1 à 5 sur cinq critères. Le score = Valeur × 2 + Douleur actuelle × 2
+ Dépendants + Réutilisation − Effort. Plus le score est haut, plus tôt on le fait,
**sauf** si un module dont il dépend n'est pas prêt (la dépendance passe avant le score).

| Critère | Question |
|---|---|
| Valeur | Combien d'argent ou de risque ce module protège-t-il ? |
| Douleur actuelle | Les données réelles montrent-elles un problème aujourd'hui ? |
| Dépendants | Combien d'autres modules attendent celui-ci ? |
| Réutilisation | Du code ou des règles existent-ils déjà ? |
| Effort | Taille du travail (5 = très gros) |

## 2. Scores

| Module | Valeur | Douleur | Dépendants | Réutil. | Effort | **Score** | Priorité |
|---|---|---|---|---|---|---|---|
| M01–M03, M09 Socle (RLS, audit, archive, contrôles) | 5 | 4 | 5 | 4 | 3 | **24** | MUST R0 |
| M15 Contrôle financier | 5 | 5 | 4 | 4 | 5 | **23** | MUST R2 |
| M16 Sous-traitance | 5 | 5 | 1 | 3 | 3 | **21** | MUST R3 |
| M13 Marché et décomptes | 5 | 4 | 3 | 3 | 5 | **19** | MUST R3 |
| M14 Documents (cadre) | 4 | 4 | 4 | 4 | 4 | **20** | MUST R1 |
| M12 Projets, chantiers | 4 | 3 | 5 | 4 | 2 | **21** | MUST R1 |
| M10–M11 Organisation, tiers | 4 | 3 | 5 | 3 | 2 | **20** | MUST R1 |
| M06 Workflow générique | 4 | 3 | 5 | 4 | 3 | **20** | MUST R1 |
| M05, M08 Historique, tickets | 3 | 2 | 3 | 5 | 2 | **16** | MUST R0 (déjà en partie) |
| M20 Accueil par rôle | 4 | 3 | 0 | 3 | 2 | **15** | MUST R0, grandit à chaque version |
| M07 Notifications | 3 | 2 | 1 | 1 | 2 | **10** | SHOULD R2 |
| M17 Stock | 3 | 2 | 1 | 4 | 3 | **12** | SHOULD R4 |
| M18 Matériel et personnel | 3 | 2 | 0 | 0 | 3 | **7** | SHOULD R4 |
| M19 Plans, SIG, mobile | 3 | 1 | 0 | 2 | 4 | **5** | LATER R6 |
| M22 Budget et fin d'affaire (nouveau) | 5 | 3 | 1 | 2 | 3 | **16** | MUST R3 (minimal), complet R5 |
| M21 Appels d'offres (nouveau) | 3 | 2 | 1 | 2 | 3 | **9** | SHOULD R5 |
| M24 Simulation de trésorerie (nouveau) | 5 | 5 | 0 | 1 | 4 | **17** | v0 par projet en R3, multi-projets et temps réel en R5, optimisation LATER |
| M23 Planning (nouveau) | 4 | 3 | 2 | 0 | 3 | **13** | SHOULD R5 |
| Socle : revue type GitHub, annotations, chaîne porte par porte, tâches (`11`) | 4 | 4 | 5 | 3 | 4 | **20** | MUST R0–R1 |

Lecture : M15 a le score le plus haut après le socle, mais il a besoin de M10–M12 (à qui
appartient l'argent) et de M14 (les pièces). D'où l'ordre R1 → R2.

## 3. Les versions et leurs portes

Une **porte** = condition vérifiable pour passer à la version suivante. Sans porte franchie,
on ne commence pas la suite.

```mermaid
flowchart LR
  R0[R0 Socle vrai] --> R1[R1 Structure<br/>+ cadre documents] --> R2[R2 Argent] --> R3[R3 Marché<br/>+ sous-traitance] --> R4[R4 Stock<br/>+ matériel] --> R5[R5 Pilotage<br/>et rapports] --> R6[R6 Terrain<br/>et mobile]
  C[Contrôle Excel<br/>phases 5-6] -.en parallèle.-> R2
```

| Version | Contenu | Porte de sortie | Taille (branches, estimation) |
|---|---|---|---|
| **R0 Socle vrai** | Prompts wave 1 restants : 04 RLS, 05 audit v2, 06 archiver au lieu de supprimer, 07 historique, 08 paramètres et contrôles, 09 accueil « Mes actions » | Suite d'isolation verte ; production sur le rôle `hydra_app` ; plus aucun `delete` métier ; 5 contrôles actifs en WARN | 6 |
| **R1 Structure + cadre documents** | Socle `11` : départements, « Vu / Validé » sur l'argent, workflow séquentiel et parallèle, tâches à catégories, annotations, moteur de chaîne porte par porte ; M02 portées ; M10 entités et groupements à parts datées ; M11 tiers multi-rôles et alias ; M12 projet → chantiers → ouvrages, intervenants ; M06 workflow générique ; M14 cadre (en-tête, lignes, liens, numérotation) avec BC, BL, facture fournisseur migrés dessus | Un projet réel saisi avec ses chantiers, son groupement et ses tiers ; son démarrage passe par un workflow parallèle (admin, finance, technique, achats) ; un BC → BL → facture passe par le cadre et sa chaîne de portes ; une modification de montant est revue « Vu / Validé » | 14–16 (à couper en R1a socle, R1b structure) |
| **R2 Argent** | M15 : poches, mouvements, transferts et transit, caisse chantier en avance permanente (bon de caisse, relevé, réapprovisionnement), échéances et règlements, import de relevé bancaire et rapprochement, « à identifier », clôture du mois, soldes d'ouverture repris du module Contrôle ; M07 notifications de base | Un mois réel rejoué dans HYDRA : mêmes totaux que `analyse.py` ; mois clôturé avec transit = 0 et « à identifier » justifiés ; aucune caisse négative non expliquée | 10–12 |
| **R3 Marché + sous-traitance** | M13 : marché, détail estimatif, OS, attachements, situations, décomptes provisoires → échéance client, retenue de garantie, avance, pénalités, cautions, avenants, réception, TVA suspendue, facture El Fatoora ; M16 : contrat ST, attachements ST, décomptes ST, retenue 10/5/0, solde ST ; M22 sous-détail de prix et budget ; M24 v0 simulateur par projet | Les décomptes d'un marché réel (N°1 à N) rejoués au millime ; soldes ST identiques à `analyse.py` ; chaque caution a une date d'échéance et une alerte | 10–12 |
| **R4 Stock + matériel** | M17 revu (stock par chantier, consommation imputée) ; M18 engins, heures, équipes | Coût d'un chantier = argent + stock consommé + heures engins, sans double comptage | 6–8 |
| **R5 Pilotage** | M21 appels d'offres ; M22 complet (prévision fin d'affaire) ; M23 planning ; M24 multi-projets, scénarios, temps réel, suggestions ; M20 complet : rapports R-01…R-12 (marge par projet / article, trésorerie prévisionnelle, créances clients, cautions, ST), export comptable mensuel, courriel quotidien | Le gérant prépare sa réunion mensuelle uniquement avec HYDRA | 5–6 |
| **R6 Terrain et mobile** | API mobile (synchronisation hors ligne), reprise de `hydra_v0`, M19 plans et SIG | Un chef de chantier saisit bons de caisse et réceptions hors ligne ; tout arrive au bureau sans ressaisie | 8–10 |

## 4. Pourquoi l'argent avant le marché (et l'alternative)

**Pour l'argent d'abord (recommandé)**
- Les chiffres réels montrent la douleur ici (pièces manquantes, espèces, caisses négatives).
- Le module Contrôle a déjà le vocabulaire (poches, rubriques, articles) et les chiffres de référence.
- M13 a besoin des échéances de M15 pour suivre l'encaissement des décomptes.

**Alternative : marché d'abord (R2 = M13, R3 = M15)**
- Avantage : c'est la partie la plus propre au métier hydraulique, donc l'argument commercial du SaaS.
- Risque : on produit des décomptes sans savoir s'ils sont payés ; la trésorerie reste sur Excel un an de plus.

→ Décision à prendre par le gérant : **D13** dans `07-DECISIONS-QUESTIONS.md`.

## 5. Ce qu'on fait en parallèle (petit, utile tout de suite)

| Quoi | Pourquoi maintenant |
|---|---|
| Module Contrôle phase 5 (sous-traitants 90/10) et phase 6 (anomalies, soldes réels) | Le gérant voit les erreurs ST et caisses dès maintenant ; ces chiffres deviendront les tests d'acceptation de R2 et R3 |
| Actions propriétaire listées dans `00-LISEZ-MOI` wave 1 (Supabase, mots de passe, test de restauration) | Sécurité, aucune ligne de code |
| Collecter 2–3 marchés réels complets (bordereau, attachements, décomptes, cautions) | Indispensable pour écrire et tester M13 |

## 6. Ce qui ne bouge pas, quel que soit l'ordre

- R0 d'abord : sans isolation, audit et archivage, toute donnée saisie ensuite est à reprendre.
- Une version = des branches petites, une par prompt ; le gérant fusionne.
- Chaque fiche module est relue par le gérant avant d'écrire son premier prompt.
