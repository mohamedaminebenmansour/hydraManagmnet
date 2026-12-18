# 17 — Le plan consolidé : un seul ordre de travail

> **18/12/2026** : ce n'est plus l'ordre de travail, voir `TASKS.md`. Depuis le 13/12/2026, le périmètre est dans `35-FONDATION-V1-V2-V3.md` (tranche fine V1, bordereau et clé d'imputation dès la V1). Ce document reste la référence du contenu des phases.

Version 1.0 — 12/12/2026. Statut : **proposition à valider par le gérant**. Rien n'est codé ni poussé.

Ce document **remplace l'ordre de travail** dispersé dans `05`, `10`, `15` §13, `16` et les anciens
documents du 16/11 (plan avant l'argent, catalogue des mouvements, carte des flux, blueprint
d'architecture, tri des anciennes idées). Les autres fichiers restent la **référence de détail** ;
ici on dit **quoi faire, dans quel ordre, et pourquoi**.

## 1. Le plan en une phrase

**D'abord le socle (sécurité par rôle, traçabilité, organisation, workflow), puis la structure
minimale dont l'argent a besoin (sociétés, groupements, tiers, projets, sous-traitants, stock : la
partie argent seulement), puis le moteur d'argent, et seulement ensuite on revient compléter
chaque module un par un.**

```mermaid
flowchart LR
  A[Phase A<br/>Socle<br/>doc 18] --> B[Phase B<br/>Structure pour l'argent<br/>doc 19]
  A --> W[Phase A'<br/>Workflow<br/>doc 20]
  W --> C
  B --> C[Phase C<br/>Moteur d'argent<br/>docs 15 et 16]
  C --> D[Phase D<br/>Squelette de bout en bout<br/>sur données réelles]
  D --> E[Phase E<br/>Compléter les modules<br/>un par un]
  E --> F[Phase F<br/>Estimation, simulation<br/>doc 12]
```

## 2. Les trois regards d'expert

### 2.1 Regard métier (BTP hydraulique tunisien)
- Ce qui tue une entreprise de travaux publics ici, c'est **la trésorerie**, pas la technique :
  avance de 5 à 10 %, décomptes payés 4 à 6 mois plus tard, cautions bloquées, espèces sur les
  chantiers (`12` §1, `09`). Aucun des anciens plans à 15 ans ne l'avait vu ; **c'est l'avantage
  de HYDRA**.
- Les données réelles de SOC-A montrent 31 problèmes (`15` §1) qui viennent presque tous de la
  **structure** de l'Excel (soldes tapés, transferts écrits d'un seul côté, noms libres). Donc le
  bon outil n'est pas « un Excel en ligne », c'est **un grand livre type banque** où l'erreur
  devient impossible (`15` §4).
- Le marché est servi par 5 à 8 logiciels étrangers combinés ; personne ne fait banque + caisse
  chantier + projet + groupement + preuves au même endroit (`13`, anciens docs « bank and cash »).

### 2.2 Regard adoption (psychologie des utilisateurs)
Les utilisateurs viennent d'Excel et de WhatsApp, travaillent sous pression et peuvent voir un
nouveau logiciel comme **un outil de surveillance**. Un ERP échoue plus souvent par rejet que par
bug. Règles d'adoption, à respecter dans chaque phase :

| # | Règle | Pourquoi (mécanisme humain) | Comment dans HYDRA |
|---|---|---|---|
| AD-1 | **Ça ressemble à ce qu'ils connaissent** | La familiarité réduit la peur et l'effort | Grilles type Excel, coller depuis Excel, mêmes noms de colonnes que leurs classeurs |
| AD-2 | **Un bénéfice personnel dès la première semaine, pour chaque rôle** | On adopte ce qui aide soi-même, pas « l'entreprise » | Chef de chantier : preuve signée de l'argent reçu ; saisie : fini les recherches dans 44 feuilles ; gérant : sa trésorerie du jour |
| AD-3 | **Bouclier, pas espion** | La peur d'être jugé bloque la saisie honnête | Chaque contrôle est présenté comme une protection (« cette décharge prouve que vous avez remis l'argent ») ; vocabulaire neutre dans « Exceptions » |
| AD-4 | **Avertir avant de bloquer, et resserrer progressivement** | Un blocage dès le jour 1 pousse à contourner | WARN par défaut ; « date de nouveau départ » après laquelle les pièces deviennent obligatoires (`15` D34) |
| AD-5 | **Vérifiable : mêmes chiffres que l'Excel** | La confiance vient de la preuve, pas du discours | Un mois en double (Excel et HYDRA), écran de comparaison, écarts expliqués |
| AD-6 | **Le moins de saisie possible** | Chaque champ en plus est une raison d'abandonner | Valeurs par défaut (dernier projet, dernière catégorie), modèles, une saisie = tous les effets (`16` §3) |
| AD-7 | **Des relais humains** | On suit un collègue plus qu'un logiciel | Un « référent » par rôle, formé en premier, qui aide les autres |
| AD-8 | **Montrer l'argent récupéré** | L'aversion à la perte motive plus que le gain | Tuile « Argent à récupérer » : cautions à libérer, RG à réclamer, intérêts moratoires |
| AD-9 | **Déploiement par cercles** | Petits succès visibles avant la généralisation | 1) bureau finance (2–3 personnes) ; 2) gérant et chefs de projet ; 3) chefs de chantier, d'abord via le bureau puis au téléphone |
| AD-10 | **Formation courte, dans leur langue** | L'attention est rare sur un chantier | Vidéos de 2 minutes par geste, en français et en darija ; aide intégrée à l'écran |

### 2.3 Regard business
- **Client pilote = SOC-A** (vos données, vos problèmes). Le produit est validé quand SOC-A tient
  son argent dans HYDRA **sans Excel parallèle** pendant 2 mois.
- **Ce qui se vend** : « je sais combien d'argent j'aurai dans 13 semaines, et je récupère l'argent
  oublié (cautions, RG) ». Le planning, le stock et le mobile se vendent moins ; ils viennent après.
- **Canaux** à tester après le pilote : experts-comptables (ils reçoivent l'export et voient
  plusieurs entreprises), fédérations professionnelles du BTP, banques (le rapport de trésorerie
  prévisionnelle aide à obtenir un crédit pendant l'attente des décomptes).
- **Portes business** (remplacent les chiffres inventés des anciens plans) :

| Porte | Condition |
|---|---|
| G1 | SOC-A utilise le socle et la structure au quotidien (phase B finie) |
| G2 | Un mois réel de SOC-A tenu dans HYDRA, mêmes chiffres que l'Excel (fin phase C) |
| G3 | SOC-A abandonne l'Excel de caisse 2 mois de suite |
| G4 | Une deuxième entreprise, inconnue, démarre seule avec le pack Tunisie |
| G5 | Trois entreprises payantes ; le simulateur de trésorerie utilisé chaque semaine |

## 3. L'ordre de travail (branches)

Chaque ligne ≈ une branche / un prompt. La colonne « Exigences » renvoie aux documents 18, 19, 20.
Les étapes P-04…P-09 sont les prompts wave 1 déjà écrits.

### Phase A — Socle (`18-EXIGENCES-SOCLE.md`)

| # | Branche | Exigences | Remarque |
|---|---|---|---|
| A1 | P-04 RLS sur toutes les tables | S1 | prompt prêt |
| A2 | P-05 audit v2 avant / après / motif | S3 | prompt prêt |
| A3 | P-06 archiver au lieu de supprimer | S4 | prompt prêt |
| A4 | INT-1 frontières de modules + registre d'événements | S11 | nouveau |
| A5 | P-07 RecordRef + historique unique | S3, S11 | prompt prêt |
| A6 | P-08 paramètres et contrôles | S6 | prompt prêt ; ajouter le « pack pays » daté (`16` D42) |
| A7 | Accès : affectations rôle × portée, « qui voit quoi », « voir comme » | S2 | wave 2 du blueprint, étape 5 |
| A8 | Organisation : départements | S2 | petit |
| A9 | Revue façon GitHub : comparer deux révisions, Vu / Validé / Refusé / Question | S3 | SOC-3, SOC-4 |
| A10 | Fichiers liés à tout enregistrement (`document_link`) + annotations avec discussion | S5 | SOC-9 |
| A11 | Tâches à catégories et tickets liés à tout enregistrement | S7 | SOC-8 |
| A12 | Notifications + « Mes actions » + résumé quotidien | S8 | P-09 + SOC-10 |

### Phase A' — Workflow (`20-EXIGENCES-WORKFLOW.md`), en parallèle de la fin de A

| # | Branche | Exigences |
|---|---|---|
| W1 | Sujet = RecordRef, projet facultatif, gestionnaires de sujet (fin des « if » par module) | WF-1 |
| W2 | Étapes : Réponse, Condition, Parallèle / Jonction, Fin ; versions de modèles | WF-2, WF-3 |
| W3 | Responsables (personne, rôle, département, rôle sur le projet), remplaçants, délais, relances | WF-4 |
| W4 | Portes : conditions d'entrée, contrôles manuels / automatiques, dossier de suivi | WF-5 |
| W5 | Déclencheurs par événement, minuteries, liens avec tâches et notifications | WF-6 |
| W6 | Éditeur visuel simple + 6 modèles prêts | WF-7, WF-9 |

### Phase B — Structure pour l'argent (`19-EXIGENCES-STRUCTURE-ARGENT.md`)

| # | Branche | Exigences |
|---|---|---|
| B1 | Sociétés (entités) et leurs comptes (banques, caisses) | ST-1 |
| B2 | Groupements : entité, membres, parts datées, mandataire, mode M1/M2/M3 | ST-2 |
| B3 | Tiers : rôles multiples, alias, RIB, matricule, attestations | ST-3 |
| B4 | Projets (dont « Bureau ») et chantiers ; porteur (société ou groupement), client | ST-4 |
| B5 | Engagements : sous-traitance, fourniture, location, prêt ; taux RG et RS ; chantiers couverts | ST-5 |
| B6 | Catégories de dépenses et de recettes (arbre réglable) ; articles suivis | ST-6, ST-7 |
| B7 | Caisses chantier : porteur, fonds fixe, plafond de bon | ST-8 |

**Porte G1.**

### Phase C — Moteur d'argent (`15` §13 A1–A10, `16` §3–§7)

| # | Branche | Référence |
|---|---|---|
| C1 | Comptes à 6 classes, opérations équilibrées, contre-passation, trois soldes | `15` A1 |
| C2 | Catalogue des opérations + écran « + Opération » guidé (une saisie, tous les effets) | `15` A2, `16` §3 |
| C3 | Transferts en deux temps (transit, DAB, versement) + décharge | `15` A3 |
| C4 | Caisse à fonds fixe : bons, relevé, « payé par le porteur », PV de comptage | `15` A4 |
| C5 | Échéances et règlements N:M ; bon de paiement généré et signé | `16` §6, blueprint §4.3 |
| C6 | Import des relevés bancaires, rapprochement, « à identifier », chèques et traites | `15` A5 |
| C7 | Comptes tiers : ST, porteur, associé, prêt, État ; relevés signables | `15` A6 |
| C8 | Cautions : trois formes, compte BLOQUÉ, échéances | `15` A7 |
| C9 | Groupements : comptes courants membres, partage par parts datées | `16` §5 |
| C10 | Contrôles et invariants ; clôture du mois | `15` A8, A9 |
| C11 | Reprise de l'Excel SOC-A avec rapport d'anomalies ; soldes d'ouverture | `15` A10 |

**Porte G2.**

### Phase D — Squelette de bout en bout (sur données réelles)
Groupement 60/40 → projet à 2 chantiers → 2 ST sur un chantier → fonds fixe confié au chef →
bons de caisse → relevé → réapprovisionnement ; facture → bon de paiement → approbation → virement
→ réglé ; pièce manquante → ticket → notification → historique. Puis un mois réel en double avec
l'Excel. **Porte G3.**

### Phase E — Compléter les modules, un par un (ordre conseillé)
1. M13 marché, attachements, décomptes (recette, `09`) ; 2. M16 sous-traitance complète
(attachements ST, décomptes ST) ; 3. M14 achats (BC/BL migrés sur le cadre) ; 4. M17 stock
complet ; 5. M18 matériel et rapport journalier ; 6. M20 rapports. Chaque module suit
`modules/_MODELE-FICHE.md` et `14` §8.

### Phase F — Estimation et simulation (`12`)
M22 sous-détail par équipe type, M24 simulateur (v0 sur hypothèses possible dès la fin de C),
M23 planning, puis optimisation quand les données réelles suffisent.

### Plus tard — Terrain et mobile (R6), reprise de `hydra_v0`.

## 4. Ce qu'on ne fait pas maintenant (décidé)

Paie complète, comptabilité légale, CPQ et modules d'hydraulique industrielle des anciens fichiers,
IoT, jumeau numérique, marketplace, chatbot, blockchain (anciens docs « tri », §Drop).

## 5. Correspondance avec les anciens découpages

| Ancien | Devient |
|---|---|
| `05` R0 | Phase A |
| `05` R1 (socle + structure) | Phases A, A', B |
| `05` R2 / `15` §13 | Phase C |
| Blueprint étapes 6–9 | Phases B, C, D |
| `05` R3 | Phase E (1–2) |
| `05` R4–R5 | Phase E (4–6) et F |
| `05` R6 | Plus tard |

## 6. Décisions à valider

| # | Proposition | Recommandation |
|---|---|---|
| D43 | Ce document fixe l'ordre de travail ; `05` et `10` deviennent des références | Oui |
| D44 | Structure « partie argent seulement » avant le moteur d'argent ; compléter les modules après | **Demandé par le gérant** |
| D45 | Règles d'adoption AD-1 à AD-10 obligatoires dans chaque fiche et chaque écran | Oui |
| D46 | Portes business G1–G5 à la place des chiffres des anciens plans | Oui |
