# Fiches de flux : qui écrit quoi, ce qui se propage, ce qu'on teste

Une fiche par flux métier. **Rôle** : avant de changer un flux, lire sa fiche ; après l'avoir
livré, la mettre à jour (D99, `docs/plan-metier/35-FONDATION-V1-V2-V3.md`). Complète la carte
générée `IMPACT-MAP.md` (qui écrit quelle table) avec ce qu'elle ne peut pas dire : **l'ordre,
les événements, les effets sur l'argent, les tests**.

Statut de chaque fiche : **cible** (conçue, pas encore codée) · **partiel** · **livré**.
Toutes les fiches ci-dessous sont **cibles V1** au 13/12/2026.

## Modèle de fiche

```markdown
## F-xx — Nom du flux            Statut : cible | partiel | livré
Déclencheur : qui, sur quel écran, quelle action
Module propriétaire : … (seul à écrire ses tables)
Écrit : tables (dans une seule transaction)
Émet : événements (après validation de la transaction)
Réagissent : module → effet
Effet sur les cinq quantités : prévu / engagé / réalisé / facturé / payé
Effet sur le grand livre : écritures, comptes
Invariants : ce qui ne doit jamais être faux après le flux
Annulation : comment on corrige (jamais de suppression)
Tests : liste minimale
```

## F-01 — Importer une version du bordereau
| | |
|---|---|
| Déclencheur | Conducteur de travaux / bureau d'études importe l'Excel du marché ou d'un avenant |
| Propriétaire | `bordereau` |
| Écrit | `bordereau_version`, `bordereau_line` (lots, articles), rapport d'anomalies |
| Émet | `BordereauVersionPublished(project, version)` |
| Réagissent | contrôle → recalcule le **prévu** par lot / article |
| Cinq quantités | **Prévu** créé ou modifié |
| Grand livre | Aucun |
| Invariants | Même article d'une version à l'autre = même identifiant (ART-04) ; total importé = total du fichier |
| Annulation | Nouvelle version ; l'ancienne reste lisible |
| Tests | Total = `analyse.py` ; avenant garde les identités ; fichier faux → rapport, rien d'écrit |

## F-02 — Valider un bon de commande
| | |
|---|---|
| Déclencheur | Acheteur valide un BC (visa selon montant) |
| Propriétaire | `purchase` |
| Écrit | `purchase_order` (statut VALIDÉ), lignes avec **clé d'imputation** (ART-01, ART-02) |
| Émet | `PurchaseOrderValidated(lines[clé, montant])` |
| Réagissent | contrôle → **engagé** + ; notifications → fournisseur à relancer si pas de BL à J+n |
| Cinq quantités | **Engagé** + |
| Grand livre | Aucun (un engagement n'est pas un mouvement d'argent) |
| Invariants | Chaque ligne a projet + nature ; engagé du projet = somme des BC validés non soldés |
| Annulation | « Annuler le BC » avec motif → événement inverse, engagé − |
| Tests | Ligne sans imputation refusée ; visa requis au-delà du seuil ; 200/403 ; isolation |

## F-03 — Réceptionner (BL)
| | |
|---|---|
| Déclencheur | Magasinier / chef de chantier saisit le BL contre le BC |
| Propriétaire | `purchase` (BL) ; `stock` (entrée magasin) |
| Écrit | BL et lignes (héritent la clé du BC) ; si destination MAGASIN : mouvement d'entrée de stock |
| Émet | `GoodsReceived(lines, destination)` |
| Réagissent | contrôle → **réalisé** + si destination CHANTIER ; stock → valeur en stock + si MAGASIN |
| Cinq quantités | **Réalisé** + (chantier) ; rien (magasin, jusqu'à la sortie F-04) |
| Grand livre | Aucun (dette constatée à la facture) |
| Invariants | Quantité reçue ≤ commandée + tolérance ; clé héritée, jamais ressaisie |
| Annulation | BL de retour (quantité négative) |
| Tests | Réception partielle ; dépassement refusé ou visé ; clé héritée |

## F-04 — Sortir du stock vers un chantier
| | |
|---|---|
| Propriétaire | `stock` |
| Écrit | Mouvement de sortie avec clé d'imputation (projet + lot) |
| Émet | `StockIssuedToProject(clé, valeur)` |
| Réagissent | contrôle → **réalisé** + |
| Invariants | Stock ne devient pas négatif (verrou `for update`, audit C-05) |
| Tests | Deux sorties simultanées ; valeur au coût moyen |

## F-05 — Enregistrer une facture fournisseur

> **Mise à jour 18/12/2026** : entrée par la boîte de réception (M25 proposé), lecture du XML El Fatoora sans saisie, contrôle `EINVOICE_EXPECTED`, tolérances prix / quantité : `45` §4.3 et `44` §5.3. La facture hérite la clé d'imputation du BC ou du contrat : `46` §3.

| | |
|---|---|
| Propriétaire | `purchase` |
| Écrit | `facture` et lignes, rapprochées avec BC et BL (trois rapprochements) |
| Émet | `SupplierInvoiceRecorded(tiers, montant, échéance, clés)` |
| Réagissent | argent → dette fournisseur + échéance ; contrôle → **facturé** + ; notifications → écart de rapprochement |
| Grand livre | Dette envers le tiers (compte tiers) |
| Invariants | Facturé ≤ reçu × prix + tolérance, sinon blocage avec motif |
| Tests | Écart prix ; écart quantité ; facture sans BL refusée ou visée |

## F-06 — Attachement sous-traitant
| | |
|---|---|
| Propriétaire | `subcontract` |
| Écrit | Attachement (3 modes, `33` K4), quantités par article du contrat ST |
| Émet | `SubcontractorProgressApproved(contrat, clés, montant)` |
| Réagissent | contrôle → **réalisé** + ; argent → dette ST + retenues RG / RS |
| Invariants | Cumul payé ST ≤ cumul attaché approuvé |
| Tests | RG et RS calculées par stratégie datée ; dépassement de quantité du contrat |

## F-07 — Ordre de paiement (3 visas) puis paiement

> **Mise à jour 18/12/2026** : « 3 visas » devient « visas selon le couloir (0, 1 ou 2 personnes) » ; état « Confirmé » (ligne de relevé rapprochée) après « Payé » ; voir `44` §3–4. Corriger d'abord les points de `47`.

| | |
|---|---|
| Propriétaire | `money` |
| Écrit | Ordre de paiement (machine à états : brouillon → visa 1 → visa 2 → visa 3 → payé) ; écriture au grand livre au paiement |
| Émet | `PaymentApproved`, `PaymentExecuted(compte, tiers, montant, échéances réglées)` |
| Réagissent | contrôle → **payé** + ; notifications → prochain viseur |
| Grand livre | Banque ou caisse − ; tiers − (écriture équilibrée) |
| Invariants | Écriture équilibrée ; solde caisse ≥ 0 ; une échéance n'est pas réglée deux fois |
| Annulation | Contre-passation avec motif (`31`) |
| Tests | Ordre des visas ; viseur = demandeur refusé ; idempotence ; contre-passation |

## F-08 — Bon de caisse chantier
| | |
|---|---|
| Propriétaire | `money` |
| Écrit | Bon (clé d'imputation, pièce jointe = document du registre `34`) ; écriture caisse |
| Émet | `CashVoucherRecorded(caisse, clé, montant)` |
| Réagissent | contrôle → **réalisé** + et **payé** + |
| Invariants | Montant ≤ plafond du bon ; caisse ≥ 0 ; pièce obligatoire au-delà du seuil |
| Tests | Plafond ; pièce manquante → ticket + notification ; clôture du mois |

## F-09 — Décompte client et encaissement (V2)
| | |
|---|---|
| Propriétaire | `market` |
| Écrit | Attachement client (quantités exécutées par article), décompte, retenues |
| Émet | `ClientStatementIssued`, `ClientPaymentReceived` |
| Réagissent | contrôle → **facturé** + (recette), **payé** + ; groupement → partage par parts datées |
| Tests | Retenues tunisiennes ; partage 60/40 ; quantité > DQE → alerte avenant |

## Effets croisés (lecture rapide)

| Flux \ Quantité | Prévu | Engagé | Réalisé | Facturé | Payé | Grand livre |
|---|---|---|---|---|---|---|
| F-01 Bordereau | ✔ | | | | | |
| F-02 BC | | ✔ | | | | |
| F-03 BL | | | ✔ (chantier) | | | |
| F-04 Sortie stock | | | ✔ | | | |
| F-05 Facture fourn. | | | | ✔ | | ✔ dette |
| F-06 Attachement ST | | | ✔ | ✔ | | ✔ dette |
| F-07 Paiement | | | | | ✔ | ✔ |
| F-08 Bon de caisse | | | ✔ | | ✔ | ✔ |
| F-09 Décompte client | | | | ✔ | ✔ | ✔ |

**Pour savoir quoi tester quand on change une table** : `impact.py who <table>` donne les
fichiers ; cette page donne les **flux** qui l'utilisent ; on reteste ces flux et les colonnes
de la ligne « Effets croisés ».
