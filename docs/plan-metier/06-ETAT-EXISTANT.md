# 06 — Ce qui existe dans le code et ce qu'on en fait

État lu sur `main` le 12/12/2026 (dernier commit `52e4744`, migration V58), à partir de
`docs/MAP.md`. Classement : **GARDER** (tel quel) · **CORRIGER** (petites reprises) ·
**REPRENDRE** (refonte partielle sur le nouveau cadre) · **REMPLACER** · **REPORTER**.

| Existant | Module cible | Décision | Pourquoi / quand |
|---|---|---|---|
| Tenant sur chaque connexion (V58) | M01 | GARDER | Fait en wave 1 (P-03) |
| RLS activée sans politique sur 25 tables | M01 | CORRIGER | P-04 |
| `event_log` (journal sans avant / après) | M03 | REMPLACER par `audit_event` | P-05 ; l'ancien reste en lecture |
| `domain_event` (V47) | M05/M07 | GARDER | Base des notifications et de l'historique |
| Suppressions physiques (tiers, ouvrages, membres de groupement, règles…) | M01–M12 | CORRIGER | P-06 |
| Documents, dossiers à 2 niveaux, stockage S3 | M04 | GARDER | Déjà générique ; à relier à `RecordRef` (P-07) |
| Signalements / tickets (5 types, visibilité centrale) | M08 | GARDER | Bon modèle ; à lier à tout enregistrement (wave 2) |
| Moteur d'approbation (règles, étapes ANY/ALL, remplaçants, absences) | M06 | GARDER le moteur, REPRENDRE l'accroche | Devient le workflow générique (M06-1) |
| Rôles, permissions, paires incompatibles | M02 | CORRIGER | Ajouter la portée (M02-1) ; paires → contrôle `INCOMPATIBLE_ROLES` (P-08) |
| Profil entreprise, validateurs MF / RIB | M10 | GARDER | — |
| Groupements (membres + parts, non datées) | M10 | REPRENDRE | Parts datées, historique (M10-2) |
| `party` (fournisseurs, ST) | M11 | REPRENDRE | Multi-rôles, alias, conformité (M11-1, M11-2) |
| Projets (chantiers), membres, onglets | M12 | CORRIGER | Séparer projet et chantier (M12-1, M12-2) |
| Ouvrages, types, suggestions | M12/M13 | GARDER | Rattacher l'ouvrage au chantier |
| Bordereau : versions, import Excel, paires fourniture / pose | M13 | GARDER | Base de M13-2 ; très bon travail déjà fait |
| BC → BL → facture, rapprochement | M14 | REPRENDRE | Migrer sur le cadre document (M14-3) |
| Caisse v1 (`cash_pot`, `cash_movement`, `CashService` 2 000 lignes) | M15 | REPRENDRE | Remplacé progressivement par le grand livre M15-2 ; jamais touché par le module Contrôle |
| Module Contrôle (archive de l'Excel, articles, rubriques, synthèse) | M15 (référence) | GARDER, à part | Source des soldes d'ouverture (M15-11) et des chiffres de test |
| Stock (articles, emplacements, mouvements, contre-passations) | M17 | REPORTER | Revu en R4 ; ne pas l'étendre avant |
| Page d'accueil (~510 lignes) | M20 | REMPLACER | P-09 |
| Prototype mobile `hydra_v0` (Flutter + Supabase) | R6 | REPORTER | Accroches prévues (`03` §7), branchement en R6 |
