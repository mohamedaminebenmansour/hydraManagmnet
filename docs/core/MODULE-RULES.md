# Modules : ajouter ou retirer une fonction sans casser le reste

Objectif du propriétaire : un code **ouvert**, où l'on peut ajouter une fonction et en
retirer une. Ce document donne les règles (MOD-01…12) et, surtout, **ce qui les fait
respecter**. Complète `docs/plan-metier/22-REGLES-INGENIERIE.md` (BE, DB, FE) et
`docs/core/CHANGE-IMPACT.md`.

## 1. Pourquoi les règles actuelles ne suffisent pas

`22` contient déjà la bonne règle : BE-01 (« un module = un paquet, pas de cycle, test de
frontières en CI »). Mais **aucun test ne la vérifie**. Résultat mesuré (audit B-03,
`IMPACT-MAP.md`) : 45 accès d'un module aux tables d'un autre, 3 tables écrites par
plusieurs modules, 4 modules qui créent des dossiers de documents.

Une règle sans contrôle automatique est une intention. **Chaque règle ci-dessous a son
contrôle**, et le contrôle part de l'état actuel (« ligne de base ») : les écarts d'aujourd'hui
sont listés et tolérés, **tout nouvel écart fait échouer la CI**, et la liste ne peut que
diminuer. C'est la méthode de GitLab pour imposer des frontières à un code existant.

## 2. Cœur et modules

```
                 ┌───────────── modules (amovibles) ─────────────┐
                 │ caisse · achat · stock · processus · tickets  │
                 │ contrôle · bordereau · notifications · …       │
                 └──────────────┬────────────────────────────────┘
                                │ dépendent seulement du cœur
                                │ entre eux : événements ou API déclarée
                 ┌──────────────▼────────────────────────────────┐
                 │ CŒUR (jamais retiré)                           │
                 │ organisation · utilisateurs/rôles/permissions  │
                 │ projets · documents (registre, `34`)           │
                 │ journal d'audit · événements · locataire (RLS) │
                 └───────────────────────────────────────────────┘
```

Un module est **amovible** quand : désactivé pour une société, son menu disparaît, ses API
répondent « module non activé », et **tout le reste fonctionne**. Supprimé du code, la
compilation et les tests des autres modules restent verts.

## 3. Les règles

| ID | Règle | Contrôle |
|---|---|---|
| MOD-01 | Un module = un paquet `tn.hydra.<module>` + un dossier `frontend/src/app/features/<module>` + des tables à préfixe propre + un dossier `docs/modules/<module>/` + un **manifeste** (code, nom, dépendances, permissions, entrées de menu) | Test : chaque paquet a son manifeste et sa fiche |
| MOD-02 | Un module dépend **du cœur seulement**. Vers un autre module : **événement** (après validation de la transaction, BE-06) ou API publique **déclarée** dans le manifeste. Jamais de cycle | Spring Modulith `ApplicationModules.verify()` en CI, avec ligne de base |
| MOD-03 | Une table a **un seul module propriétaire**, seul à l'écrire (`CHANGE-IMPACT.md`). Clé étrangère permise **vers le cœur** ; vers un autre module : un identifiant + un événement | `IMPACT-MAP.md` : le nombre de ⚠ ne peut pas augmenter ; requête de contrôle des clés étrangères entre préfixes |
| MOD-04 | Activation **par société** : table `org_module (org_id, module, enabled)`. Le serveur refuse les appels d'un module désactivé ; le menu est construit depuis les modules activés et les permissions | Test 200 / 403 « module non activé » par module |
| MOD-05 | Front : un dossier `features/<module>` n'importe que `core/` et `shared/`, jamais un autre `features/` ; routes chargées à la demande (`loadChildren`) ; les entrées de menu viennent du manifeste, plus écrites à la main dans `shell` | `eslint-plugin-boundaries` (ou dependency-cruiser) en CI, avec ligne de base |
| MOD-06 | **Retirer** un module : 1) désactiver (MOD-04) ; 2) vérifier pendant 2 semaines que rien ne l'appelle (journaux) ; 3) retirer le code ; 4) tables **gardées** (archivées ou exportées), jamais effacées tant que la durée légale court (10 ans pour les pièces comptables, `31`) | Liste de contrôle dans la PR de retrait |
| MOD-07 | Ce qui varie d'une société à l'autre est un **paramètre en table** (seuils, circuits de visa, types de documents), historisé, figé dans le document validé (`CHANGE-IMPACT.md`) ; jamais un `if société == …` | Revue ; recherche de noms de sociétés dans le code |
| MOD-08 | Drapeau de fonction temporaire (« sortie progressive ») : nom, propriétaire, **date d'expiration** ; après la date, la CI avertit. Un drapeau vit des semaines, pas des années | Fichier des drapeaux + contrôle de date en CI |
| MOD-09 | Contrats publics versionnés : API décrite en OpenAPI (audit A3) ; un événement porte une version ; retirer un champ = étendre puis contracter | Comparaison OpenAPI en CI |
| MOD-10 | Base de données **étendre puis contracter** : ajouter (colonne, table) → le code utilise le nouveau → le code n'utilise plus l'ancien → **dans une version suivante**, retirer l'ancien. Jamais renommer ni supprimer dans la même version que le changement de code | Revue des migrations ; `impact.py who <colonne>` = 0 avant suppression |
| MOD-11 | Chaque module se teste **seul** (`@ApplicationModuleTest`), en plus des tests d'ensemble | CI |
| MOD-12 | Nouveau module : fiche `docs/modules/<module>/spec.md` (déjà exigé par `CLAUDE.md`) + `README.md` + manifeste + ligne dans `IMPACT-MAP.md` régénérée | PR template |

## 4. Où en est HYDRA (mesuré le 13/12/2026)

| Couche | État | Écart principal |
|---|---|---|
| Front | Bon : **1 seul** import d'une fonctionnalité vers une autre (`users/user-status`) ; 67 routes à la demande | Menu écrit à la main dans `shell.component.ts` |
| Back | Paquets par module, mais aucune vérification ; 45 accès croisés ; classes géantes | Ajouter `verify()` avec ligne de base |
| Base | 3 tables à plusieurs écrivains ; `document_id` sans clé étrangère à plusieurs endroits | MOD-03 + `34` DOC-3 |
| Activation | Faite (T411, `docs/modules/organization/modules.md`) : douze parties, `org_module` ; tout est utilisé au départ | Une nouvelle permission se range dans `module_part` |

## 5. Arborescence cible

```
backend/src/main/java/tn/hydra/
  core/            organisation, user, role, project, document, audit, event, tenant
  <module>/        cash, purchase, stock, process, ticket, controle, …
    package-info.java      @ApplicationModule(allowedDependencies = "core")
    <Module>Module.java    manifeste : code, permissions, menu
    <sujet>/               …Controller, …Service, …Query, …Rules (BE-02, D149 ; modèle : cash/bank/)
frontend/src/app/
  core/  shared/
  features/<module>/
    <module>.routes.ts     chargé par loadChildren
    <module>.manifest.ts   entrées de menu, permissions requises
backend/src/main/resources/db/migration/   une migration touche les tables d'UN module
```

Le déplacement vers `core/` se fait **module par module**, pas en un seul gros changement.

## 6. Repartir de zéro ?

Non, pas pour tout. Réécrire une application qui marche fait perdre les règles déjà
découvertes, gèle les fonctions pendant des mois et recrée d'autres erreurs. La bonne méthode
est de **remplacer pièce par pièce** derrière les mêmes écrans : on construit le nouveau
module documents (`34`) à côté de l'ancien, on bascule les appels un par un (MOD-10), puis on
retire l'ancien. Repartir de zéro **pour un module précis** (documents) : oui, de cette façon.

## 7. Ordre de mise en place (détaille l'étape A4 de l'audit)

| Étape | Quoi | Effet |
|---|---|---|
| X1 | Spring Modulith `verify()` + ligne de base des écarts actuels | Plus aucun nouvel accès croisé côté serveur |
| X2 | `eslint-plugin-boundaries` côté front + ligne de base | Plus aucun import croisé côté écran |
| X3 | Contrôle des clés étrangères entre préfixes de tables + ⚠ de `IMPACT-MAP.md` plafonné | Plus de nouveau couplage en base |
| X4 | Manifestes + `org_module` + menu construit depuis les modules | Activer / désactiver par société |
| X5 | Module documents cible (`34`, DOC-1…8) | Premier module construit selon ces règles |

## Sources

- [Spring Modulith — référence (modules, `verify()`, événements)](https://docs.spring.io/spring-modulith/reference/2.1.0-SNAPSHOT/appendix.html)
- [Martin Fowler / Pete Hodgson — Feature Toggles](https://martinfowler.com/articles/feature-toggles.html)
- [GitLab — Package boundaries (ligne de base des écarts)](https://docs.gitlab.com/development/fe_guide/package_boundaries/)
- [eslint-plugin-boundaries](https://www.npmjs.com/package/eslint-plugin-boundaries)
- [Nx — Enforce module boundaries](https://nx.dev/docs/kb/enforce-module-boundaries.md)
- [Prisma — Expand and contract](https://www.prisma.io/docs/orm/prisma-migrate/workflows/expand-and-contract)
- [GitLab — Avoiding downtime in migrations](https://docs.gitlab.com/development/database/avoiding_downtime_in_migrations)
