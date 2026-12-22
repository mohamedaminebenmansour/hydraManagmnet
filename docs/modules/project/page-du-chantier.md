# Spec — the page of a chantier (T72)

> Decision **D202** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Design study of December 2026 (`docs/product/design-study-2026-12/`, step 5). The owner delegated the
> choices: each one is the recommended option, written here so the owner can change it.

## 1. Purpose
`/projects/:id` opened on folders. The gérant and the chef de projet come to know three things: how far is it, what is wrong, how is the money. The page now opens on them;
« Dossiers » is a tab. `/projects/:id/tableau` opens the same page. Nothing here writes, except the team and the access to folders, as before.

## 2. Rules
- **PC1 — Three facts, never one mark.** Time gone (planned dates), works billed (issued décomptes over the market, HT with HT), articles started (accepted quantities over
  the active bordereau). They are shown one above the other and never mixed in one « % d'avancement ». A missing one says what to fill, never 0 %.
- **PC2 — Say what was checked.** Under « Problèmes » the page lists what the server looked at. « Aucun problème trouvé » is about that list only. A part without its right is
  absent from both.
- **PC3 — The problems**, in this order: planned end passed (open chantier), paid more than received (the alert A12, same limit), articles over the quantity of the market,
  « Problème » and « Réserve » tickets not closed, field entries to check. Three names at most, the worst first; one click to the lines.
- **PC4 — Rights.** Money: `CASH_READ`. Quantities: `FIELD_CHECK` or `MARKET_READ`. Tickets: `TICKET_READ`. Entries: `FIELD_CHECK`. Each one **and** the chantier
  (`hydra_sees_project`). No new right.
- **PC5 — One tab, one read.** Each tab reads its data when it opens. The address keeps the tab (`?onglet=dossiers|ouvrages|bordereau|equipe|processus|regles`), so « retour » and a link work.
- **PC6 — A button the server would refuse is absent**: change the team (`PROJECT_ASSIGN` or `PROJECT_WRITE`), access to a folder (`PROJECT_ASSIGN` or `PROJECT_MANAGE`), pay (`CASH_READ` and `CASH_DRAFT`).
- **PC7 — The list (T73)**: `/projects` shows the same problems, one label per chantier (« Fin dépassée + 2 »), those with the most first, closed chantiers last. The list and the page
  must never disagree: `SiteListTest` compares them. A filter on a problem that the person may not read finds nothing. Nothing is written when no problem is known.

## 3. Code and tests
Back: `cash/dashboard/SiteStateQuery`, sent as `state` in the answer of `GET /api/cash/insight/dashboard/projects/{id}`. No table, no migration.
List: `SiteListQuery`, `GET /api/sites` and `/api/sites/export` (`PROJECT_READ`), front `features/projects/sites`, form `site-form`, test `SiteListTest`, `sites.spec.ts`.
Front: `features/projects/site-page` (title and tabs), `site-folders`, `site-team` with `member-panel`, `site-processes`, `site-cash`; `features/cash/dashboard/site-state`.
Tests: `SiteStateTest`, `site-state.spec.ts`, `site-page.spec.ts`.

## 4. Removed, and not in this step
- Removed: « Ajouter un dossier » (it only said « à implémenter »); the four coloured shortcuts (Achats and Stock are in the menu, Argent and Dossiers are on the page).
- « Ouvrages », « Bordereau » and « Règles » keep their old look (T22). `bordereau-tab` must be split first.
- The done quantities are not shown in the bordereau tab: the line « au-delà de la quantité » opens « Saisies de terrain ».
