# 14 — Comment les modules travaillent ensemble (guide pour coder)

Ce document est la **référence d'intégration** : qui possède quoi, comment un module parle à un
autre, quels événements circulent, les flux réels de bout en bout, et comment ajouter une
fonction plus tard sans tout casser. Il complète `03-ARCHITECTURE.md` (le quoi) par le comment.
Il reste au niveau conception : pas de code, mais des noms précis que les prompts réutiliseront.

## 1. Style d'architecture : monolithe modulaire

**Décision proposée (D26)** : HYDRA reste **une seule application** Spring Boot (pas de
microservices), découpée en **modules étanches**. C'est le bon choix pour une petite équipe :
un seul déploiement, une seule base, des transactions simples, mais des frontières nettes qui
permettront d'extraire un module plus tard si besoin.

Outil recommandé : **Spring Modulith** (projet Spring officiel). Il fait trois choses utiles :
1. **Vérifie les frontières** par un test : un module qui utilise l'intérieur d'un autre fait échouer la CI.
2. **Événements entre modules** fiables : chaque publication est enregistrée dans la même
   transaction que l'action (registre de publications, comportement d'« outbox ») et rejouée
   si l'auditeur échoue.
3. **Documentation générée** des modules et de leurs dépendances.
(Compatibilité de version avec Spring Boot 4.1 à vérifier au moment du prompt.)

### Règles de frontière (non négociables)

| # | Règle |
|---|---|
| I-01 | Un module = un paquet racine (`tn.hydra.<module>`). Ce qui est public est dans `<module>` (API) ; tout le reste dans `<module>.internal`. |
| I-02 | Un module **ne lit ni n'écrit jamais les tables d'un autre module**. Il passe par l'API publique (lecture) ou un événement. |
| I-03 | Les dépendances directes (appel d'API) ne vont que **vers le bas** des couches (`03` §1). Vers le haut : **événements uniquement**. |
| I-04 | Pas de dépendance circulaire entre modules (vérifié par le test de frontières). |
| I-05 | Les objets échangés sont des **objets valeur immuables** (records Java), jamais des entités JPA. |
| I-06 | Une action utilisateur = une transaction (règle 14 de `AI-RULES`). Les réactions des autres modules se font dans **leurs propres** transactions, après validation de l'action. |

## 2. Le noyau partagé (shared kernel)

Petit ensemble de types que tous les modules utilisent. Il ne contient **aucune logique métier
d'un module**.

| Type | Rôle |
|---|---|
| `RecordRef(type, id)` | Désigne n'importe quel enregistrement (P-07) |
| `Money(amount, currency)` | Montant `BigDecimal` 3 décimales, TND ; opérations et arrondis centralisés |
| `Quantity(value, unit)` + `Unit` | Quantité avec unité normalisée (ml, m³, u, kg…) — voir `BORDEREAU-ANALYSIS` §2.4 |
| `Rate` | Pourcentage (RG 10 %, TVA 19 %…) avec arrondi défini |
| `Period` | Mois comptable (`2026-11`), utilisé par la clôture et les rapports |
| `Imputation` | Les axes d'analyse (entité, projet, chantier, ouvrage, rubrique, article, tiers) — `03` §4 |
| `Actor` | Qui agit (utilisateur, système, appareil mobile) |
| `Reason` | Motif obligatoire des refus, annulations, dérogations |
| `TenantContext` | Entreprise et utilisateur courants (existe déjà) |
| `DatedValue<T>` | Valeur valable à partir d'une date (taux, prix, parts de groupement) |

## 3. Trois façons de communiquer entre modules

```mermaid
flowchart LR
  subgraph Bas[Module du bas]
    APIb[API publique<br/>lecture / commande]
    EVb[Publie des événements]
  end
  subgraph Haut[Module du haut]
    H1[Appelle l'API]
    H2[Écoute les événements]
  end
  H1 -->|1 appel synchrone<br/>vers le bas seulement| APIb
  EVb -->|2 événement après commit<br/>vers le haut| H2
  P[Point d'extension<br/>SPI / registre] -.3 un module fournit<br/>une implémentation.-> Bas
```

| Mécanisme | Quand l'utiliser | Exemple |
|---|---|---|
| **1. Appel d'API** (façade du module) | Le module du haut a besoin d'une réponse **maintenant**, pour décider | M13 demande à M12 « ce chantier appartient-il à ce marché ? » |
| **2. Événement de domaine** | Prévenir d'un fait accompli ; plusieurs modules peuvent réagir ; le publicateur ne les connaît pas | M13 publie `DecompteDepose` ; M15 crée l'échéance, M24 recalcule, M20 met à jour les tuiles |
| **3. Point d'extension** (interface + registre) | Ajouter un **type** de chose sans toucher au module qui l'utilise | Un nouveau contrôle, un nouveau type de document, un nouveau format de relevé bancaire |

### Deux journaux d'événements, deux rôles
- `domain_event` (existe, V47) : **journal métier** lisible (historique, journal des événements du
  gérant, rapports). On le garde.
- Registre de publications Spring Modulith : **livraison fiable** aux auditeurs (rejeu en cas
  d'échec). Technique, invisible pour l'utilisateur.
Les deux sont écrits dans la transaction de l'action.

## 4. Qui possède quoi (propriété des données)

| Module | Possède (seul à écrire) | Les autres obtiennent par |
|---|---|---|
| M01–M03 | tenant, utilisateurs, rôles, portées, audit | API sécurité ; audit écrit via `AuditRecorder` |
| M04 | fichiers, versions, annotations | API fichiers par `RecordRef` |
| M05 | rien en propre (agrège) | lit audit, événements, commentaires, fichiers |
| M06 | modèles de flux, instances, étapes, portes, dossiers de suivi | API workflow ; événements `EtapeTerminee`, `PorteFranchie` |
| M08 | tickets, tâches, catégories | API tâches ; événements |
| M09 | paramètres, politiques de contrôle, résultats | `Settings.get`, `Controls.check` |
| M10–M12 | entités, groupements, parts, tiers, projets, chantiers, ouvrages | API structure (lecture) |
| M13 | marchés, détail estimatif, OS, attachements, décomptes, avenants, réceptions | API marché ; événements |
| M14 | documents (en-têtes, lignes, liens), séries de numérotation | API documents ; événements |
| M15 | poches, écritures, transferts, échéances, règlements, instruments, cautions, clôtures | API argent ; événements |
| M16 | contrats ST, attachements ST, décomptes ST | API ST ; événements |
| M17 | articles de stock, magasins, mouvements de stock, lots | API stock ; événements |
| M18 | engins, équipes, rapports journaliers, heures | API ressources ; événements |
| M22 | sous-détails, équipes types, budgets | API budget |
| M23 | tâches de planning, liens, avancement | API planning |
| M24 | scénarios, projections (calculées) | lecture seule par M20 |
| M20 | vues de lecture (tuiles, rapports) | — |

## 5. Catalogue des événements (première version)

Nommage : **nom au passé, en français, sans accent** dans le code (`DecompteDepose`), libellé
français à l'écran. Chaque événement porte : `eventId`, `tenantId`, `occurredAt`, `actor`,
`recordRef`, et ses données utiles (jamais l'entité entière). Les événements sont **versionnés**
(`DecompteDepose.v1`) : on ajoute des champs, on n'en retire pas.

| Événement | Publié par | Données utiles | Écouté par → réaction |
|---|---|---|---|
| `ProjetCree` | M12 | projet, type, client, entité | M06 lance le flux « démarrage projet » ; M04 crée l'arborescence de dossiers ; M22 crée un budget vide |
| `MarcheSigne` | M13 | marché, montant, taux, délais | M15 crée l'instrument « caution définitive » à suivre ; M24 crée le scénario de base |
| `OrdreServiceEmis` | M13 | type (démarrage, arrêt, reprise), date | M13 recalcule la fin contractuelle ; M20 alerte |
| `AttachementSigne` | M13 | période, lignes (article, quantité) | M16 compare aux attachements ST ; M22 met à jour l'avancement ; M23 avancement réel ; M17 calcule la consommation théorique |
| `DecompteDepose` | M13 | n°, net, date de dépôt, date prévue d'encaissement | M15 crée l'échéance à recevoir ; M24 recalcule ; M08 crée la tâche de relance à J+8+30 |
| `DecompteEncaisse` | M15 (rapprochement) | décompte, montant, date | M13 passe le décompte à « encaissé » ; M24 apprend le délai client réel |
| `DocumentValide` | M14 | type (BC, BL, facture…), montants, imputation | M15 (facture → échéance à payer) ; M17 (BL → entrée de stock) ; M22 (BC → engagé) |
| `MouvementComptabilise` | M15 | poche, montant, imputation | M22 réalisé ; M24 recalcule ; M20 tuiles |
| `MouvementModifie` | M15 | différence avant / après | M05 revue « Vu / Validé » (SOC-4) |
| `CaisseSousSeuil` | M15 | poche, solde, fonds fixe | M08 tâche « envoyer le relevé » ; M07 notification |
| `TransitEnRetard` | M15 (tâche planifiée) | transfert, âge | M07, M20 |
| `MoisCloture` | M15 | période | M20 rapports figés ; M24 fige le réel du mois |
| `DecompteSTValide` | M16 | ST, net, retenue | M15 échéance à payer ST |
| `PaiementSTBloque` | M16 | ST, motif (attestation, dépassement) | M07 ; M08 ticket |
| `SortieStock` | M17 | article, quantité, chantier, tâche | M22 réalisé ; M17 écart théorique / réel |
| `RapportJournalSigne` | M18 | chantier, heures, engins, quantités | M18 coûts ; M13 brouillon d'attachement ; M17 consommations |
| `EtapeAssignee` / `EtapeEnRetard` | M06 | instance, étape, responsable | M07 notification ; M20 « Mes actions » |
| `PorteFranchie` / `PorteRefusee` | M06 | chaîne, poste, résultats de contrôle | module propriétaire de l'objet suivi (ex. M13 autorise l'attachement du tronçon) |
| `ControleDeclenche` | M09 | clé, mode, enregistrement | M20 « Exceptions » ; M07 si BLOCK |
| `AnnotationOuverte` / `AnnotationResolue` | M04 | document, auteur, mentions | M07 notifie les personnes mentionnées ; M06 vérifie `ANNOTATIONS_OUVERTES` |
| `AttestationExpiree` | M11 (tâche planifiée) | tiers, type | M16 bloque les paiements ; M08 tâche de relance |

## 6. Les flux réels de bout en bout

### W1 — Marché gagné → démarrage du chantier

```mermaid
sequenceDiagram
  actor G as Gérant
  participant M21 as M21 Offres
  participant M13 as M13 Marché
  participant M12 as M12 Projets
  participant M06 as M06 Workflow
  participant M15 as M15 Argent
  participant M22 as M22 Budget
  G->>M21: Offre gagnée
  M21->>M13: créer marché (depuis l'offre)
  M13->>M12: créer projet + chantiers
  M12-->>M06: ProjetCree
  M06->>M06: flux « Démarrage » : 4 branches parallèles
  Note over M06: Administratif (caution, assurances, OS)<br/>Finance (budget, avance)<br/>Technique (plans, planning)<br/>Achats/ST (contrats, BC)
  M13-->>M15: MarcheSigne → suivre caution définitive
  M12-->>M22: ProjetCree → budget depuis sous-détail de l'offre
  M06-->>M12: jonction terminée → statut « En cours »
```

### W2 — Demande d'achat → paiement du fournisseur

```mermaid
sequenceDiagram
  actor C as Chef de chantier
  participant M14 as M14 Documents
  participant M06 as M06 Workflow / Porte
  participant M22 as M22 Budget
  participant M17 as M17 Stock
  participant M15 as M15 Argent
  C->>M14: Demande d'achat (catalogue + panier)
  M14->>M06: démarrer chaîne « Commande »
  par Contrôles d'entrée en parallèle
    M06->>M22: budget disponible ? (API)
    M06->>M17: stock disponible ? (API)
  end
  M06-->>M14: Porte franchie → BC (numéro attribué)
  M14-->>M22: DocumentValide(BC) → engagé
  C->>M14: Réception (BL + photo)
  M14-->>M17: DocumentValide(BL) → entrée de stock
  M14->>M14: Facture : rapprochement BC/BL/facture côte à côte
  M14-->>M15: DocumentValide(facture) → échéance à payer
  M15->>M15: Paiement (règlement) → MouvementComptabilise
  M15-->>M22: réalisé
```

### W3 — Caisse chantier (avance permanente)
1. Le chef de chantier saisit des **bons de caisse** (photo, montant, catégorie) → M15 écritures en brouillon sur la poche du chantier.
2. Solde < 20 % du fonds fixe → `CaisseSousSeuil` → tâche « Envoyer mon relevé ».
3. **Relevé de caisse** soumis → revue par le contrôle (porte : chaque bon a une photo ; contrôle espèces > 5 000 TND).
4. Validé → écritures comptabilisées, imputées au projet → transfert de **réapprovisionnement** depuis la banque (transit jusqu'à la confirmation « reçu » par le chef de chantier, avec décharge).

### W4 — Du terrain à l'encaissement (le cœur du métier)

```mermaid
sequenceDiagram
  participant M18 as M18 Rapport journalier
  participant M06 as M06 Chaîne tronçon
  participant M13 as M13 Marché
  participant M15 as M15 Argent
  participant M24 as M24 Simulation
  participant M08 as M08 Tâches
  M18-->>M13: RapportJournalSigne (quantités du jour)
  M06-->>M13: PorteFranchie (essai de pression OK)
  M13->>M13: Brouillon d'attachement du mois<br/>(seules les quantités ayant franchi leurs portes)
  M13->>M13: Attachement signé avec le client (PV joint)
  M13-->>M24: AttachementSigne
  M13->>M13: Décompte provisoire (RG, avance, pénalités, TVA, RS)
  M13-->>M15: DecompteDepose → échéance à recevoir (date prévue)
  M13-->>M08: tâche de relance à J+8 et J+38
  M13-->>M24: recalcul trésorerie
  M15->>M15: Relevé bancaire importé → rapprochement
  M15-->>M13: DecompteEncaisse
  M15-->>M24: délai réel appris
```

### W5 — Sous-traitant : du travail au paiement
Attachement ST (M16) → contrôle « quantité ST ≤ quantité attachée au client sur le même article »
(WARN) → décompte ST (retenue 10/5/0) → `DecompteSTValide` → M15 échéance à payer →
**porte de paiement** : attestations valides (M11), crédit ST non dépassé, pas d'annotation
« erreur » ouverte → paiement, sinon `PaiementSTBloque` avec motif et dérogation possible.

### W6 — Une ligne d'argent change (revue façon GitHub)
La finance modifie le montant d'un mouvement validé → M15 crée une **révision** (avant / après,
motif) et publie `MouvementModifie` → M05 crée un **élément de revue** pour le responsable
désigné par la règle (seuil) → le responsable voit la différence et répond **Vu / Validé /
Refusé / Question** → tant que non revu, point orange sur la ligne, dans la synthèse et à la
clôture du mois (la clôture refuse ou avertit selon le contrôle).

### W7 — Clôture du mois
Tâche planifiée « J-3 » → liste de contrôle M15 : transit = 0, « à identifier » justifiés,
caisses comptées, revues d'argent faites, relevés de caisse saisis → chaque point est une
**porte** (WARN ou BLOCK) → le gérant clôture → `MoisCloture` → rapports figés, réel figé dans M24.

### W8 — Événement de modification → avenant client et avenant ST
Aléa constaté (ticket M08 ou annotation M04) → **événement de modification** (M13) → chiffrage
(sous-détail M22) + demande de prix au ST (M16) → impact « en attente » visible dans le budget →
avenant client (M13) et avenant ST (M16) liés au même événement → budget et simulation mis à jour.

## 7. Points d'extension et patrons de conception

L'objectif : **ajouter une fonction = ajouter une classe et l'enregistrer**, sans modifier le
cœur (principe ouvert / fermé).

| Besoin d'évolution | Patron | Point d'extension (nom proposé) | Exemple d'ajout futur |
|---|---|---|---|
| Nouveau contrôle (WARN/BLOCK) | **Stratégie** + **Registre** | `ControlRule` (clé, libellé, mode par défaut, `evaluate`) | « Facture sans BL », « Engin sans assurance » |
| Nouveau type d'enregistrement visible partout (historique, pièces, tâches) | **Registre / plugin** | `RecordTypeRegistry` (P-07) | « Rapport journalier », « Engin » |
| Nouveau type de document | **Méthode patron** + Registre | `DocumentType` (champs, lignes, numérotation, cycle de vie, crochets `onValidate`, `onCancel`) | « Bon de transfert entre chantiers » |
| Créer un document depuis un autre | **Fabrique** | `DocumentDerivation` (BC → BL, BL → facture, décompte → facture client) | « Demande d'achat → demande de prix » |
| Calculs réglementaires (RG, TVA, RS, pénalités, avance) | **Stratégie** + valeurs datées | `DecompteRule` dans un **pipeline** ordonné | Nouvelle règle de la réforme 2027 sans toucher aux autres |
| Étapes de calcul enchaînées du décompte | **Chaîne de responsabilité** / pipeline | `DecomptePipeline` : situation → RG → avance → pénalités → TVA → RS → net | Ajouter « révision des prix » à sa place |
| Contrôles d'une porte | **Chaîne de responsabilité** + **Spécification** | `GateCheck` (manuel, automatique, mixte) | « Essai de pression saisi et ≥ valeur » |
| Conditions dans les workflows et règles | **Spécification** (combinables ET / OU) | `Condition` (montant >, type =, projet =…) | « Si le tiers est nouveau » |
| Cycle de vie des enregistrements | **État** | `Lifecycle` (états, transitions autorisées, gardes) | Statut « Contesté » pour les décomptes |
| Orchestration multi-modules (flux longs) | **Gestionnaire de processus / saga** | Instance de workflow M06 qui écoute les événements et commande les étapes | Nouveau flux « Réception provisoire » |
| Réagir aux faits sans couplage | **Observateur** (événements de domaine) | `@ApplicationModuleListener` | Nouveau rapport qui écoute `DecompteEncaisse` |
| Actions utilisateur traçables et rejouables (mobile) | **Commande** + clé d'idempotence | `Command` (acteur, motif, `idempotencyKey`) | Synchronisation hors ligne R6 |
| Différences entre versions | **Mémento / révisions** | `Revision` (instantané + diff) | Comparer deux versions d'un décompte |
| Argent jamais modifié en place | **Journal en ajout seul** (proche event sourcing) + contre-passation | Écritures M15 immuables | Annulation partielle |
| Tableaux de bord et simulation rapides | **CQRS** (vues de lecture séparées, reconstruites par les événements) | `Projection` | Nouveau rapport sans requête lourde sur les tables métier |
| Formats externes (banques, TTN, Excel, `hydra_v0`) | **Adaptateur** / couche anti-corruption | `BankStatementParser`, `EInvoiceGateway`, `ExcelImporter`, `MobileSyncAdapter` | Nouvelle banque (BIAT, STB…) = un nouvel adaptateur |
| Répartition dans le temps (simulation) | **Stratégie** | `DistributionCurve` (avancée, retardée, en S, linéaire, depuis planning) | Courbe apprise sur les marchés passés |
| Canaux de notification | **Stratégie** + Registre | `NotificationChannel` (boîte, courriel, plus tard SMS / WhatsApp) | WhatsApp Business |
| Comportement transverse sur l'accès aux données | **Décorateur** | `TenantAwareDataSource` (existe) | — |
| Fonctions activées par client du SaaS | **Interrupteurs de fonction** | `Feature` par tenant (paramètre M09) | Ouvrir M24 en bêta à un seul client |

### Règle d'or des points d'extension
Chaque point d'extension a : une **interface** dans l'API du module propriétaire, un **registre**
qui découvre les implémentations (beans Spring), un **test de contrat** commun que toute
implémentation doit passer, et une **entrée dans `docs/MAP.md`**.

## 8. Recette : ajouter une fonction ou un module plus tard

1. Écrire ou compléter la **fiche module** (`modules/_MODELE-FICHE.md`) et la faire relire.
2. Placer le module dans sa **couche** ; vérifier qu'il ne dépend que de modules du dessous.
3. Lister ses **objets** (et leur propriétaire), ses **événements publiés** et ceux qu'il **écoute** ; les ajouter au §5.
4. Enregistrer ses types dans `RecordTypeRegistry` → historique, pièces, tâches, annotations offerts automatiquement.
5. Déclarer son **cycle de vie** (État) et ses **contrôles** (`ControlRule`) avec leurs modes par défaut.
6. Brancher les flux sur **M06** (modèles prêts) plutôt que coder des statuts en dur.
7. Exposer des **projections** pour M20 au lieu de requêtes directes.
8. Tests : frontières (Modulith), contrats d'événements, isolation des tenants, chiffres de référence si un Excel existe.
9. Mettre à jour `docs/MAP.md`.

## 9. Synchronisation mobile (préparée, branchée en R6)

- Identifiants UUID créés par l'appareil ; chaque création porte une **clé d'idempotence**
  (rejouer la même saisie ne crée pas de doublon).
- Le mobile envoie des **commandes** (`CreerBonDeCaisse`, `DeclarerReception`, `SignerRapportJournalier`),
  jamais des écritures de tables.
- Conflits : le serveur gagne pour les données validées ; les brouillons du terrain sont
  fusionnés ou mis en « à revoir » avec les deux versions visibles (revue façon GitHub).
- `MobileSyncAdapter` isole le format de `hydra_v0` : le bureau n'en dépend pas.

## 10. Tests qui protègent l'intégration

| Test | Ce qu'il garantit |
|---|---|
| Frontières de modules (Spring Modulith `verify`) | Personne n'utilise l'intérieur d'un autre module ; pas de cycle |
| Contrat d'événement | Le format d'un événement versionné ne casse pas ses auditeurs |
| Scénarios de bout en bout W1–W8 | Les flux traversent les modules comme décrit ici |
| Isolation des tenants (P-04) | Aucun module ne voit les données d'une autre entreprise |
| Chiffres de référence | Mêmes totaux que `analyse.py` et que les décomptes réels rejoués |
