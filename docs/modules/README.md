# Modules — one folder per module

Working on a module? Open **its `README.md` only**, then the documents it names. Nothing else.

| Folder | Module | Pages |
|---|---|---|
| [`cash`](cash/README.md) | Trésorerie | `/tresorerie` |
| [`purchase`](purchase/README.md) | Achats (BC, BL, factures) | `/stock/commandes`, `/stock/receptions`, `/stock/factures` |
| [`stock`](stock/README.md) | Matériel | `/stock`, `/stock/stocks`, `/stock/mouvements` |
| [`subcontract`](subcontract/README.md) | Sous-traitants (contrat, attachements, compte) | `/sous-traitants`, `/sous-traitants/:id` |
| [`market`](market/README.md) | Marchés clients (marché, décomptes, reste à encaisser) | `/marches`, `/marches/:id` |
| [`letter`](letter/README.md) | Courriers (registre, numéro, cachet) | `/courriers` |
| [`tender`](tender/README.md) | Offres : répondre à un appel d'offres (**spécification seulement**) | — |
| [`cost`](cost/README.md) | Coûts par lot | `/couts`, `/couts/depenses` |
| [`field`](field/README.md) | Saisies de terrain, Fiches du jour, Ma caisse | `/terrain`, `/fiches`, `/ma-caisse` |
| [`place`](place/README.md) | Avancement : « Ce soir », lignes, ouvrages en morceaux, carte | `/ce-soir`, `/avancement` |
| [`proof`](proof/README.md) | Preuves du chantier : les saisies derrière un attachement ou un décompte | in `/sous-traitants/:id`, `/marches/:id`, `/dossier` |
| [`project`](project/README.md) | Chantiers, bordereau, ouvrages | `/projects`, `/projects/:id` |
| [`line`](line/README.md) | Tracés : le lieu des travaux (**spécification seulement**) | — |
| [`process`](process/README.md) | Circuits de visa, Mes actions | `/mes-actions`, `/processus` |
| [`ticket`](ticket/README.md) | Signalements | `/tickets` |
| [`document`](document/README.md) | Documents | `/projects/:projectId/folders/:folderId`, `/projects/:id/register`, `/documents/:id` |
| [`controle`](controle/README.md) | Contrôle caisse | `/controle` |
| [`check`](check/README.md) | Deux preuves (contrôles) | `/deux-preuves` |
| [`organization`](organization/README.md) | Entreprise et groupements | `/entreprise` |
| [`period`](period/README.md) | Clôtures, Valider le mois | `/clotures`, `/clotures/:month` |
| [`trial`](trial/README.md) | L'essai, Les soucis, Une fiche par rôle | `/essai`, `/soucis`, `/fiches-de-role` |
| [`user`](user/README.md) | Utilisateurs, rôles, connexion | `/users`, `/roles`, `/mon-compte` |
| [`platform`](platform/README.md) | Socle technique | `/`, `/audit`, `/evenements`, `/mise-en-route` |

## What is in a folder
- `README.md` — start page: what it does, where the code is, rules not to break, what to read, next step.
- `spec.md` — the full spec of a **new** module, from `docs/product/MODULE-SPEC-TEMPLATE.md`, accepted by the owner
  before any code.

Four specs written earlier stay in this folder, because applied migrations name their path and a migration is never
edited: `tresorerie.md` (cash), `couts.md` (cost), `saisies-terrain.md` (field), `terrain-mobile.md` (field, phone).

## Keep it true
- A change that adds a page, table, permission or rule updates the module's `README.md` in the same pull request.
- Who reads and writes each table: `docs/core/IMPACT-MAP.md` (generated).
- If a document and the code disagree, the code tells what exists today. Write the conflict in `TASKS.md`.
