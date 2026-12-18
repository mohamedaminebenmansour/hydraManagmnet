# Mxx — <Nom du module>

> **Ne plus utiliser (D149)** : le modèle est `docs/product/MODULE-SPEC-TEMPLATE.md`, la fiche va dans `docs/modules/<module>/spec.md`.

Version, date, auteur. Statut : brouillon / relu / validé par le gérant.

## 1. But
Deux ou trois phrases : quel problème du gérant ce module règle, mesuré comment.

## 2. Périmètre
| MUST | SHOULD | LATER | NEVER |
|---|---|---|---|

## 3. Qui l'utilise
Rôles (de `docs/core/ROLES-ROUTINES.md`) et ce que chacun fait ici, par période.

## 4. Objets métier
Pour chaque objet : définition, champs métier (pas de colonnes SQL), qui le crée,
lien avec les autres objets. Un schéma des relations si plus de 3 objets.

## 5. Cycle de vie
Diagramme d'états ; écarts éventuels par rapport au cycle commun (`04` §2).

## 6. Fonctions
| Id | Fonction | Rôle | Priorité | Version |
|---|---|---|---|---|
| Mxx-F01 | … | … | MUST | R2 |

## 7. Règles métier
`BR-xx-nn` une règle par ligne, testable, avec l'exemple chiffré quand il y a un calcul.

## 8. Calculs
Formules (en clair), arrondis, exemple complet au millime.

## 9. Contrôles
| Clé | Quand | Mode par défaut | Paramètres |
|---|---|---|---|

## 10. Événements publiés
Nom, quand, qui écoute.

## 11. Écrans
Liste des écrans, colonnes des tableaux, actions (icône + mot), panneau latéral.

## 12. Import / export
Fichiers Excel acceptés, colonnes, avertissements ; exports.

## 13. Accroches mobile (futur)
Ce qui devra être saisissable depuis le terrain, sans dépendre de `hydra_v0`.

## 14. Critères d'acceptation
`AC-xx-nn` vérifiables, dont au moins un rejeu de données réelles quand il en existe.

## 15. Étapes (prompts)
Reprend les étapes du module dans `10-PLAN-PAR-MODULE.md`, avec ce que chaque branche livre.

## 16. Questions ouvertes
