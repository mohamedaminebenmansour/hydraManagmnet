# Changer sans casser : méthode d'impact

> **Start with the tool**: `python tools/hydra/hydra.py also <files>` (AGENTS.md §1). This page explains the method behind it.

HYDRA relie l'argent, le stock, les achats, les processus et les documents. Une
modification du cœur peut casser un autre module sans que personne ne le voie.
Ce document dit **comment savoir, avant de coder, ce qu'une modification touche**.

## Le piège à éviter

Un document de dépendances écrit à la main est faux au bout de quelques semaines :
personne ne le met à jour, et un document faux est pire que pas de document, parce
qu'on lui fait confiance. Donc :

- ce qui peut être **calculé** depuis le code est **généré** et vérifié par la CI ;
- seul le **pourquoi** (les décisions) est écrit à la main, car le code ne le dit pas ;
- les **tests** restent la seule preuve que rien n'est cassé.

## Les 4 couches

| # | Quoi | Où | Qui le tient à jour |
|---|---|---|---|
| 1 | **Carte des tables** : quel module lit / écrit chaque table | `docs/core/IMPACT-MAP.md` | Généré par `python tools/impact/impact.py map`. La CI échoue si la carte est périmée. |
| 2 | **Recherche d'usage** : tous les fichiers qui utilisent une table, une colonne, un endpoint, une classe | `python tools/impact/impact.py who <mot>` | Rien à tenir : lit le code à chaque appel. |
| 3 | **Décisions (ADR)** : pourquoi une règle est ainsi, ce qui a été refusé | `docs/adr/NNNN-titre.md` | À la main, une page max. Jamais modifiée après acceptation : une nouvelle ADR la remplace. |
| 4 | **Impact de chaque PR** : section « Impact » du modèle de PR | `.github/pull_request_template.md` | Rempli à chaque PR avec la sortie de la couche 2. |

Garde-fous automatiques (prévus dans l'audit, étape A4) : tests d'architecture qui
interdisent une **nouvelle** écriture d'un module dans la table d'un autre.

## Règle de propriété

**Une table a un seul module propriétaire, le seul qui l'écrit.** Les autres modules
appellent le service du propriétaire. C'est ce qui rend la propagation visible : pour
changer `cash_movement`, on ne regarde qu'un endroit.

État au 13/12/2026 (lu dans la carte) : 3 tables écrites par plusieurs modules métier.

| Table | Écrite par | À faire |
|---|---|---|
| `app_user` | auth, user | Acceptable (connexion = auth). À trancher dans une ADR. |
| `doc_folder` | cash, document, project, stock | Passer par un service `document` (création de dossiers). |
| `ticket` | process, ticket | `process` doit appeler le service `ticket` (audit B-03). |

Objectif : zéro ⚠ dans la carte. Pas de nouveau ⚠ accepté en revue.

## Paramètres configurables

Un paramètre (seuil, modèle de processus, taux, circuit de visa) se propage autant que
du code. Règles :

1. Chaque paramètre vit dans une table, jamais en dur, avec **qui / quand / ancienne valeur / nouvelle valeur**.
2. Un document **validé fige** les paramètres qu'il a utilisés (copie dans le document).
   Changer un seuil demain ne change pas une demande payée hier.
3. La fiche du module (`docs/modules/<module>/`) liste les paramètres qu'il lit.
   `impact.py who <nom_du_parametre>` donne les endroits exacts.

## Avant de toucher le cœur : 5 étapes

1. `python tools/impact/impact.py who <table ou colonne>` : liste ce qui est touché.
2. Lire la ligne de la table dans `IMPACT-MAP.md` : qui écrit, qui lit.
3. Si c'est une règle métier qui change : écrire une ADR (10 lignes suffisent).
4. Écrire ou compléter les tests **des modules lecteurs**, pas seulement du module modifié.
5. Remplir la section « Impact » de la PR : modules touchés, ce qui casserait, comment c'est testé.

## Modèle d'ADR

```markdown
# NNNN — Titre court
Date : AAAA-MM-JJ · Statut : proposée | acceptée | remplacée par NNNN
## Contexte    (le problème, en 3 lignes)
## Décision    (la règle)
## Conséquences (ce qui change, ce qui devient interdit, tables et modules touchés)
## Refusé      (les autres options et pourquoi)
```
