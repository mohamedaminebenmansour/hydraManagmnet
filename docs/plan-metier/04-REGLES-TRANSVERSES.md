# 04 — Règles transverses (valables dans tous les modules)

Une fiche module ne répète pas ces règles ; elle dit seulement quand elle s'en écarte, et pourquoi.

## 1. Enregistrement métier

- **BR-X-01** Tout enregistrement métier a : `id` (UUID), entreprise (tenant), créé par / le,
  modifié par / le, version (verrou optimiste), statut, et peut être archivé (`archived_at`).
- **BR-X-02** Rien n'est supprimé. Un brouillon jamais soumis peut être « abandonné » (archivé).
  Un enregistrement validé ne peut plus qu'être archivé ou annulé avec motif.
- **BR-X-03** Toute modification écrit un événement d'audit : qui, quand, champs avant → après, motif.
- **BR-X-04** Toute action métier publie un événement de domaine dans la même transaction.
- **BR-X-05** Un utilisateur = une action = une transaction (pas de sauvegardes en plusieurs appels).

## 2. Cycle de vie commun

```mermaid
stateDiagram-v2
  [*] --> Brouillon
  Brouillon --> Soumis : Envoyer
  Soumis --> Brouillon : Refuser (motif obligatoire)
  Soumis --> Valide : Valider
  Valide --> Comptabilise : Comptabiliser (argent seulement)
  Comptabilise --> ContrePasse : Annuler (crée une écriture inverse liée)
  Brouillon --> Abandonne : Abandonner
  Valide --> Annule : Annuler (documents sans argent, motif)
```

- **BR-X-06** Seul un brouillon se modifie librement. Après « Soumis », toute modification
  repasse par un refus.
- **BR-X-07** Personne ne valide sa propre saisie (contrôle `SELF_APPROVAL`, WARN par défaut).
- **BR-X-08** Le nombre d'étapes de validation dépend des **règles d'approbation** (montant,
  type, projet), pas de l'écran. Un module ne code jamais « il faut l'accord du gérant ».

## 3. Numérotation

- **BR-X-09** Chaque type de document a une série : préfixe + année + compteur, par entité
  (ex. `BC-2026-00042`, `DP-P1-05` pour le décompte provisoire n°5 du marché Projet 1).
- **BR-X-10** Le numéro est attribué à la **validation**, pas au brouillon (pas de trous dans les
  séries officielles). Le brouillon a un numéro provisoire.
- **BR-X-11** Les numéros externes (facture du fournisseur, n° de marché du client) sont des
  champs à part, avec contrôle de doublon (même tiers + même numéro = WARN).

## 4. Argent et dates

- **BR-X-12** Montants en dinars, 3 décimales, `numeric(18,3)` / `BigDecimal`. Jamais de flottant.
- **BR-X-13** Affichage : espace pour les milliers, virgule décimale, « TND » (ex. `1 234,500 TND`).
- **BR-X-14** Arrondi des taxes et retenues : au millime, ligne par ligne puis total (à confirmer, Q04).
- **BR-X-15** Chaque montant a une **date de valeur** (quand l'argent bouge) et une **date de pièce**.
  Les rapports mensuels utilisent la date de valeur.
- **BR-X-16** Un mois clôturé (M15) est fermé : aucune écriture datée dans ce mois, sauf
  réouverture par le gérant avec motif (auditée).
- **BR-X-17** Devise unique TND en R0–R5. Devises étrangères : LATER.

## 5. Contrôles réglables (M09)

| Mode | Effet | Défaut |
|---|---|---|
| OFF | rien | — |
| INFO | enregistré en silence | — |
| WARN | message, l'utilisateur continue (motif facultatif), le gérant le voit dans « Exceptions » | **défaut de presque tous** |
| BLOCK | refusé tant que non corrigé ou forcé avec motif par une personne autorisée | caisse négative, mois clôturé |

- **BR-X-18** Aucun message d'alerte n'est codé en dur : tout passe par un contrôle nommé
  (clé, libellé français, mode par défaut, paramètres datés).
- **BR-X-19** Chaque fiche module liste ses contrôles avec leur clé et leur mode par défaut.

## 6. Droits

- **BR-X-20** Droit = rôle × permission × portée (tenant, entité, projet, chantier).
- **BR-X-21** Voir n'est pas modifier : chaque module a au moins `LIRE`, `SAISIR`, `VALIDER`.
- **BR-X-22** Le comptable externe et l'auditeur ont un rôle lecture seule + export.
- **BR-X-23** Les rôles incompatibles (saisir et valider la caisse) sont signalés par le
  contrôle `INCOMPATIBLE_ROLES`.

## 7. Écrans (rappel de `docs/core/UX-RULES.md`)

- Chaque tableau : filtres type Excel, pagination, total des lignes filtrées, « Exporter Excel ».
- Chaque enregistrement s'ouvre dans un panneau latéral : Détail · Pièces · Validation · Tickets · Historique.
- Chaque action = icône + mot français. Chaque tâche quotidienne à 1 clic de l'accueil.
- Montrer le chiffre utile **avant** l'action (solde après paiement, reste à décompter).

## 8. Import depuis Excel

- **BR-X-24** Toute donnée qui existe aujourd'hui dans un Excel de l'entreprise doit pouvoir
  être importée (bordereau, caisse, liste de tiers, attachements), avec aperçu, avertissements
  ligne par ligne et annulation de l'import.
- **BR-X-25** Un import ne remplace jamais une saisie validée sans le dire.
- **BR-X-26** Les tests construisent leur propre petit fichier Excel ; jamais de vrai fichier
  de l'entreprise dans le dépôt.

## 9. Rapports et chiffres de référence

- **BR-X-27** Quand un script de référence existe (ex. `tools/controle/analyse.py`), l'application
  donne **les mêmes chiffres** sur le même fichier ; c'est un critère d'acceptation.
