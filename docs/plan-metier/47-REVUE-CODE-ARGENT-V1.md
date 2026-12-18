# 47 — Revue du code argent V1.0 + V1.1 (PR #86) : ce qui est juste, ce qu'il faut corriger

> **État au 18/12/2026** : trous corrigés avant V1.3 (PR #90, D142). Gardé comme historique de revue.

Version 0.1 du 18/12/2026. Lecture seule de `main` au merge de la PR #86 (`787357b`), revérifiée sur
`main` à `b0baf1e` (après la V1.2, PR #87) : **aucun des points ci-dessous n'est encore corrigé**.
Origine : une revue extérieure envoyée par le gérant le 17/12/2026 (points A à D), vérifiée ligne
par ligne contre le code et contre le plan argent (`15`, `39`, `modules/tresorerie.md`), plus sept
trous que la revue n'avait pas vus. Rien n'a été modifié dans le code.

Pour qui : la session qui code la V1.3 (facture → paiement) ou une branche de correction
`fix/money-v1-guards`. Les numéros de ligne sont ceux de `787357b` ; ils peuvent avoir bougé.

> **État au 18/12/2026, branche `fix/money-v1-guards` (V69, D142)** : constats A, B, C et M1 à M6 vérifiés vrais et
> corrigés, avec un test chacun (`cash/ledger/MoneyGuardsTest`). Choix : « Annuler » est gardé dans un mois ouvert (D139),
> mais refusé sur un mouvement contre-passé ; l'écart de transit est **affiché** sur les deux poches, qui le paie reste
> à décider (V1.4). **Pas fait** : M7 (une caisse sans porteur reçoit tout de suite) — le bloquer empêcherait une petite
> société sans porteur nommé de travailler : décision du gérant.

## 0. En bref

- La direction est bonne : argent réel / non réel, transit confirmé par le porteur, mouvements
  verrouillés, mois clos, contre-passation liée, deuxième personne au-dessus d'un seuil, visa BC
  cumulé sur 30 jours. La revue extérieure ne contredit pas le plan.
- **Les 4 constats de la revue sont vrais** (D seulement en partie).
- **7 trous de plus**, dont trois plus graves que le point A : « Annuler » après « Contre-passer »
  compte la correction deux fois ; annuler n'a pas de contrôle de solde ; une contre-passation
  échappe à la règle des deux personnes.
- À corriger **avant la V1.3**, parce que la V1.3 écrira des paiements dans ce grand livre.

## 1. Les constats de la revue extérieure, vérifiés

| # | Constat | Verdict | Où dans le code | Effet |
|---|---|---|---|---|
| A | Le verrou en base est incomplet | **Vrai** | `V66__money_ledger_core.sql:105-119` fige montant, poches, date, projet, tiers, type, numéro ; **pas** `status`, `received_amount`, `currency`, `label`, `note`, `bc_id`, `facture_id`. Dans un mois ouvert, la base laisserait un mouvement POSTED revenir en DRAFT puis être supprimé (`:93-97`, `:129-131`). L'exception de fusion de tiers (`:100-103`) laisse passer **toute** la mise à jour, pas seulement le tiers | Aucun écran ne le fait aujourd'hui : c'est la deuxième ligne de défense qui est faible |
| B | Une réception partielle fait disparaître la différence | **Vrai** | 4 800 reçus sur 5 000 : la ligne passe POSTED (`TransitService.java:71-74`) et « en transit » ne compte que les lignes IN_TRANSIT (`CashService.java:590-594`) | Les 200 TND ne sont dans aucune poche ; seul le journal en parle. Contraire à `tresorerie.md` T2 (« écart de transit » visible) et à `15` §4.2, §6.2 (« écart à décider ») |
| C | Deux personnes peuvent passer le seuil cumulé en même temps | **Vrai** | `PurchaseOrderApproval.java:75-95` lit le total 30 jours sans verrou | Deux BC de 3 000 confirmés au même instant passent tous les deux sans visa ; aucun test |
| D | Contre-passations peu testées | **En partie** | Deux contre-passations simultanées sont déjà sûres (verrou de ligne `CorrectionService.java:60`, une seule contre-passation par mouvement `V66:61`). Mais contre-passer une réception partielle renvoie 4 800 (`:87`) : les 200 restent perdus. La clé RIB n'est déjà qu'un avertissement (`RibKey.java`) | — |

## 2. Ce que la revue n'a pas vu

| # | Trou | Où | Exemple | Règle du plan |
|---|---|---|---|---|
| M1 | **« Annuler » après « Contre-passer » compte la correction deux fois** | `voidMovement` (`CashService.java:1598-1608`) ne regarde pas si le mouvement a déjà été contre-passé ni s'il est lui-même une contre-passation | 5 000 contre-passés, puis l'original annulé : la caisse finit 5 000 sous la vérité (et l'inverse si on annule la contre-passation) | `31`, D139 |
| M2 | **Annuler sans contrôle de solde** | même méthode | Annuler un dépôt de 5 000 dont 3 000 ont déjà été dépensés : la caisse devient négative | `NEGATIVE_CASH_BOX` (`15` §6.3) |
| M3 | **La contre-passation échappe aux deux personnes** | `CorrectionService.java:98-107` | Une personne avec CASH_VOID contre-passe seule 50 000 TND | BR-X-07, `tresorerie.md` T4 |
| M4 | **Un BC antidaté échappe au cumul 30 jours** | La fenêtre regarde seulement en arrière depuis la date du BC (`PurchaseOrderApproval.java:83`), et cette date se modifie (`PurchaseOrderService.java:338`) | BC daté du mois précédent : il ne voit pas les BC récents | D138 |
| M5 | **Confirmer un transit après la clôture change le mois clos** | La réception est permise dans un mois clos (`V66:130`) et garde la date d'origine ; clôturer ne vérifie pas l'argent en transit | Mois de novembre clos, réception le 3 décembre datée du 28 novembre | `20` modèle 6 (porte « transit = 0 ») |
| M6 | **Un transit peut rester bloqué pour toujours** | Pas d'annulation ni de contre-passation d'un IN_TRANSIT ; pas d'alerte de retard | Porteur parti, argent jamais confirmé | `15` (« annulé », `TRANSIT_LATE`) |
| M7 | **Une caisse sans porteur reçoit l'argent tout de suite** ; l'expéditeur porteur confirme sans alerte | `LedgerRules.java:57-62` | — | `15` §6.1 (une caisse sans porteur ne reçoit rien), `TRANSIT_SELF_CONFIRM` |

Deux écarts de fond avec le plan, que la revue n'a pas cités :

- Le code garde **une ligne par mouvement avec « de » et « vers »**. Le plan veut des opérations dont
  les écritures s'additionnent à zéro (`15` I1), avec TRANSIT comme compte : B serait alors
  impossible par construction.
- « Annuler » existe encore à côté de « Contre-passer » : c'est le choix encore ouvert entre
  annulation et contre-écriture (`39` A3 contre D03).

## 3. Corrections proposées, dans l'ordre

| # | Correction | Tests à ajouter |
|---|---|---|
| 1 | « Annuler » refuse un mouvement déjà contre-passé et une contre-passation, et vérifie le solde de la poche qui avait reçu. Mieux : **supprimer « Annuler » pour tout mouvement POSTED**, ne garder que « Contre-passer » (tranche `39` A3 / D03) | M1 dans les deux sens ; M2 |
| 2 | Enregistrer l'écart de transit comme montant en attente (« écart à décider »), visible sur les deux poches ; permettre d'annuler un transit IN_TRANSIT ; alerte `TRANSIT_LATE` | B ; D (contre-passer une réception partielle) ; M6 |
| 3 | Verrou en base : seules transitions permises DRAFT→POSTED, DRAFT→IN_TRANSIT, IN_TRANSIT→POSTED, POSTED→VOID (mois ouvert) ; figer **tous** les champs d'argent ; l'exception de fusion ne change que le tiers | A, avec une mise à jour SQL directe en `hydra_app` |
| 4 | Visa cumulé : verrou par société + projet + fournisseur avant de faire la somme ; fenêtre de 30 jours **des deux côtés** | C avec deux confirmations simultanées ; M4 |
| 5 | Deux personnes sur la contre-passation au-dessus du seuil ; refuser une réception de transit dans un mois clos, ou bloquer la clôture tant qu'il reste du transit | M3 ; M5 |
| 6 | Caisse sans porteur : refuser l'envoi ; avertir quand l'expéditeur confirme sa propre réception | M7 |
| 7 | Scénario de bout en bout de la revue, avec des données inventées : banque 20 000 → transfert 5 000 en transit → reçu → dépense 1 200 → avance 3 000 (non réel) → contre-passation → clôture → deux BC simultanés | Un test d'intégration |

## 4. Lien avec la suite

- La V1.3 (facture → paiement, doc `44` §4 et §10) écrit des paiements dans ce grand livre : les
  corrections 1, 3 et 5 doivent être faites **avant** ou dans la même branche.
- Le bon de paiement de `44` passe à « Émis » quand le grand livre est écrit : il hérite donc
  directement de ces garanties.

## Sources

- Revue extérieure (texte remis par le gérant le 17/12/2026, hors dépôt).
- Code lu : `V66__money_ledger_core.sql`, `TransitService.java`, `CashService.java`,
  `CorrectionService.java`, `PurchaseOrderApproval.java`, `PurchaseOrderService.java`,
  `LedgerRules.java`, `RibKey.java` (`main` à `787357b`, vérifié à `b0baf1e`).
- Plan : `15` §4.2, §6.1–6.3 ; `31` ; `39` A3, D138, D139 ; `modules/tresorerie.md` T2–T6.
