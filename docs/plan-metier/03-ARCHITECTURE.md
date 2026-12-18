# 03 — Architecture fonctionnelle

Ce fichier dit **comment les modules s'emboîtent**. Il ne parle pas de code (classes, tables)
sauf quand un choix d'architecture change la logique métier.

## 1. Cinq couches, les dépendances ne descendent que vers le bas

```mermaid
flowchart TB
  subgraph L5[L5 Pilotage]
    M20[M20 Accueil par rôle,<br/>rapports] --- M22[M22 Budget,<br/>sous-détail de prix] --- M23[M23 Planning] --- M24[M24 Simulation<br/>trésorerie]
  end
  subgraph L4b[L4 Gestion spécialisée]
    M16[M16 Sous-traitance] --- M17[M17 Stock] --- M18[M18 Matériel<br/>et personnel] --- M19[M19 Plans, SIG]
  end
  subgraph L4[L4 Argent]
    M15[M15 Contrôle financier :<br/>poches, mouvements, échéances,<br/>banque, clôture]
  end
  subgraph L3[L3 Documents et marché]
    M21[M21 Appels d'offres,<br/>études de prix] --- M13[M13 Marché : bordereau →<br/>attachements → décomptes] --- M14[M14 Documents :<br/>BC, BL, factures, bons]
  end
  subgraph L2[L2 Structure]
    M10[M10 Organisation,<br/>groupements] --- M11[M11 Tiers] --- M12[M12 Projets,<br/>chantiers, intervenants]
  end
  subgraph L1[L1 Plateforme M01–M09]
    P[Tenant · Organisation · Sécurité par rôle · Audit · Fichiers + annotations · Historique + revue type GitHub ·<br/>Workflow séquentiel/parallèle + chaîne porte par porte · Notifications · Tâches et tickets · Paramètres et contrôles]
  end
  L5 --> L4b --> L4 --> L3 --> L2 --> L1
```

Règle : un module ne connaît que les couches **en dessous**. Quand un module du haut doit
réagir à un module du bas (ex. M20 compte les décomptes en retard), il lit ou écoute des
**événements** ; le module du bas ne l'appelle jamais.

## 2. Carte des modules (20 de la spec v1.0 + 4 proposés)

| Module | Nom | Couche | Rôle en une ligne | Existe déjà ? |
|---|---|---|---|---|
| M01 | Tenant (entreprise cliente du SaaS) | L1 | Isoler chaque entreprise (RLS PostgreSQL) | partiel (1a fait, 1b à faire) |
| M02 | Sécurité et accès | L1 | Rôles, permissions, portée (entreprise / entité / projet / chantier) | partiel |
| M03 | Audit | L1 | Qui a changé quoi, avant / après, pourquoi | ancien journal, v2 à faire |
| M04 | Fichiers | L1 | Pièces jointes liées à n'importe quel enregistrement, dossiers par projet | oui |
| M05 | Historique (timeline) | L1 | Un fil unique par enregistrement | partiel (tickets) |
| M06 | Workflow | L1 | Brouillon → soumis → validé → comptabilisé ; règles d'approbation | moteur d'approbation existant |
| M07 | Notifications | L1 | Événements → boîte « Mes actions » → courriel quotidien | non |
| M08 | Tickets | L1 | Signalements, réserves, demandes, tâches, liés à tout enregistrement | oui (signalements) |
| M09 | Paramètres et contrôles | L1 | Valeurs datées, contrôles OFF / INFO / WARN / BLOCK | non (prompt 08) |
| M10 | Organisation et groupements | L2 | Entités juridiques, groupements à parts datées, mandataire | partiel |
| M11 | Tiers | L2 | Un tiers, plusieurs rôles (client, fournisseur, ST, associé, banque…) | partiel (party) |
| M12 | Projets, chantiers, intervenants | L2 | Projet → chantiers → ouvrages ; qui intervient où | oui (à corriger) |
| M13 | Marché et décomptes | L3 | Bordereau → attachements → situations → décomptes → avenants → cautions | bordereau + ouvrages seulement |
| M14 | Documents commerciaux | L3 | Un cadre unique pour tous les documents (en-tête, lignes, liens) | BC/BL/facture séparés |
| M25 | Factures et passerelle fiscale (proposé 18/12/2026, `45`) | — | Boîte de réception des pièces, factures émises, passerelle El Fatoora / TEJ du pack pays | Le rapprochement reste dans les achats |
| M15 | Contrôle financier | L4 | Poches, mouvements, transit, imprest, banque, échéances, clôture | caisse v1 + module Contrôle (archive Excel) |
| M16 | Sous-traitance | L4 | Contrats ST, attachements ST, décomptes ST, retenue | non (analyse dans Contrôle) |
| M17 | Stock | L4 | Articles, magasins, mouvements, consommation par chantier | oui (à revoir en R4) |
| M18 | Matériel et personnel | L4 | Engins, heures, équipes, pointage simple | non |
| M19 | Plans et SIG | L4 | Plans, tracé des conduites, positions GPS | non (mobile `hydra_v0` en partie) |
| M20 | Accueil par rôle, rapports | L5 | « Mes actions », rapports R-01…R-12 | page d'accueil simple |
| **M21** | Appels d'offres et études de prix (**nouveau**, voir 08) | L3 | Veille, DAO, détail estimatif de l'offre, caution provisoire, gagné / perdu → crée le marché | non |
| **M22** | Budget, sous-détail de prix, fin d'affaire (**nouveau**, voir 08 et 12) | L5 | Coût par article (MO, matériaux, matériel, ST), budget, engagé, réalisé, prévision de marge | non |
| **M23** | Planning des travaux (**nouveau**, voir 12) | L5 | Tâches liées aux articles, séquence / parallèle, chemin critique, courbe en S | non |
| **M24** | Simulation de trésorerie et scénarios (**nouveau**, voir 12) | L5 | Projet et multi-projets (vue DAF), délais clients appris, « et si… », temps réel, optimisation | non |

Briques de plateforme précisées par le gérant (détail dans `11-SOCLE-PLATEFORME.md`) :
M03/M05 reçoivent la **revue type GitHub** (différences par ligne, « Vu / Validé » sur les changements
d'argent) ; M04 reçoit la **comparaison de documents côte à côte** et les **annotations avec
discussion** ; M06 devient un moteur unique pour le **workflow séquentiel / parallèle** et la
**chaîne de processus porte par porte** (conditions d'entrée, contrôles manuels et automatiques,
dossier de suivi) ; M08 reçoit les **tâches à catégories** type Jira ; M10 reçoit les **départements**.

## 3. Les quatre objets qui relient tout

### 3.1 La référence d'enregistrement (`RecordRef`)
Tout enregistrement métier est désigné par **(type, id)**. Pièces jointes, historique, tickets,
workflow, notifications, contrôles s'accrochent à un `RecordRef`, jamais à une table précise.
Conséquence : un nouveau module obtient historique, pièces, tickets et validation sans
code spécifique.

### 3.2 Le document (M14)
Un document = **en-tête** (type, numéro, date, tiers, projet, chantier, statut) + **lignes**
(article, quantité, prix, taxes, imputation) + **liens** vers d'autres documents
(BC → BL → facture ; facture → avoir ; décompte → facture client). Tous les types partagent
ce cadre : un seul écran de liste, un seul moteur de numérotation, un seul workflow.

### 3.3 Le grand livre de mouvements (M15)
Toute somme d'argent qui bouge = une **écriture** dans une **poche**, datée, imputée (projet,
chantier, rubrique, tiers). Les soldes sont la somme des écritures : jamais un champ modifiable.
Une écriture comptabilisée ne se modifie pas ; on la contre-passe.

### 3.4 L'échéance et son règlement (M15)
Ce qui est **dû** (une obligation) est séparé de ce qui est **payé** (un règlement).

```mermaid
flowchart LR
  D13[Décompte client M13] -->|crée| O1[Échéance à recevoir]
  F14[Facture fournisseur M14] -->|crée| O2[Échéance à payer]
  D16[Décompte ST M16] -->|crée| O3[Échéance à payer ST<br/>+ RG retenue]
  T[Impôt, CNSS, salaire] -->|crée| O4[Échéance à payer]
  O1 -->|réglée par| R1[Encaissement = mouvement M15]
  O2 -->|réglée par| R2[Paiement = mouvement M15]
  O3 -->|réglée par| R2
  O4 -->|réglée par| R2
```

C'est ce qui permet de répondre à : « Combien le client nous doit-il ? », « Combien doit-on
au ST après retenue ? », « Quelles échéances tombent ce mois ? » — sans double saisie.

## 4. Les axes d'analyse (imputation)

Chaque ligne d'argent et chaque ligne de document porte les mêmes axes, pour que tous les
rapports se croisent :

| Axe | Obligatoire | Exemple |
|---|---|---|
| Entité (société ou groupement) | oui | SOC-A, Groupement SOC-A + SOC-B |
| Projet | oui (« Bureau » si frais généraux) | Projet 1 |
| Chantier | si le projet en a plusieurs | Réservoir RSE 150 |
| Ouvrage | non | Conduite PEHD Ø200 |
| Rubrique / famille | oui pour les dépenses | Main-d'œuvre, Matériaux, Sous-traitance |
| Article du bordereau | non (utile pour la marge par article) | Art. 3.12 Pose PEHD 200 |
| Tiers | si connu | ST « A » |

Les rubriques et familles reprennent celles du module Contrôle (`ControleRubriques`) pour que
l'historique Excel et les nouvelles saisies se comparent.

## 5. Événements

Chaque action métier publie un événement (table `domain_event`, déjà là) dans la même
transaction. Les modules du haut (notifications, accueil, tickets automatiques, rapports)
**écoutent** ; ils ne sont jamais appelés directement par les modules métier.
Exemples : `ATTACHEMENT_SIGNE`, `DECOMPTE_DEPOSE`, `DECOMPTE_ENCAISSE`, `CAUTION_ECHEANCE_PROCHE`,
`MOUVEMENT_COMPTABILISE`, `CAISSE_SOUS_SEUIL`, `MOIS_CLOTURE`.

## 6. Multi-entreprise (SaaS)

- Chaque entreprise cliente = un tenant, isolé par la base (RLS), pas seulement par Java.
- Dans un tenant : plusieurs **entités** (la société, ses groupements) ; les droits se donnent
  par rôle × portée (tout le tenant, une entité, un projet, un chantier).
- Les référentiels métier communs (types d'ouvrage, séries types, rubriques par défaut,
  modèles de routines) sont **globaux** et copiables par tenant.

## 7. Accroches pour la future version mobile (sans dépendre de `hydra_v0`)

| Besoin mobile prévisible | Ce que le bureau prévoit dès maintenant |
|---|---|
| Saisie hors ligne puis synchronisation | Identifiants UUID créables par le client ; clé d'idempotence sur les créations ; statut « Brouillon » côté serveur |
| Photo, vocal, GPS sur chaque saisie | Pièces jointes génériques par `RecordRef` (M04) ; champs optionnels `lat/lng/precision` sur les objets terrain (bon de caisse, réception, attachement, ticket) |
| Rôles terrain (ST, chef de chantier) | Portée « chantier » dans M02 ; ST = tiers avec un compte utilisateur limité |
| Validation par étapes (chef de chantier → gérant) | Workflow générique M06, pas de statut codé en dur par écran |
| Demande de matériel → commande → réception | Documents M14 « Demande d'achat » → BC → BL avec photo de réception |
| Carte des chantiers | Coordonnées sur chantier et ouvrage (M12), couches SIG en M19 |

Un futur module « API mobile » se branchera sur ces accroches ; aucune fiche bureau n'a à
changer pour cela.
