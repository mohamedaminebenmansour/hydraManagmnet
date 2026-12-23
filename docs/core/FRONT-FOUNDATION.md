# Front foundation: five page types, one shell, shared components

> 18/12/2026: the new menu, look, components and order of work are in `FRONT-V2.md` (plan, D151). Once the owner approves it, it
> replaces §1, §4, §5 and §7 of this page. §2, §3 and §6 stay.

Design **before** code (plan `36`, D105). This page fixes the structure every screen uses, so
new modules look and behave the same and can be added or removed (`MODULE-RULES.md` MOD-05).
It builds on `UX-RULES.md` (icons + words, click budget), `DESIGN-RULES.md` (Bureau / Terrain,
colours with one meaning) and `VIEWS-RULES.md` (grid, cards, Excel round trip). It does not
repeat them.

## 1. The shell (same on every page)

```
┌───────────────────────────────────────────────────────────────────────────┐
│ HYDRA │ Société ▾ │ Projet ▾ │  🔍 Rechercher partout (Ctrl+K)  │ 🔔 3 │ 👤 │
├──────────┬────────────────────────────────────────────────────────────────┤
│ Mes      │  Fil d'Ariane : PRJ-B › Achats › BC                            │
│ actions  │  ┌──────────────────────────────────────────────────────────┐  │
│ Projets  │  │                 page (one of the 5 types)                │  │
│ Achats   │  │                                                          │  │
│ Caisse   │  └──────────────────────────────────────────────────────────┘  │
│ …        │                                                                │
└──────────┴────────────────────────────────────────────────────────────────┘
```

| Rule | Content |
|---|---|
| SH-01 | Left menu is **built from the module manifests** and the user's permissions, never written by hand. Since T18: six places with tabs (`core/modules/places.ts`, `FRONT-V2.md` §3) |
| SH-02 | Company and project selectors set the **scope**; every list respects it; the choice is in the URL |
| SH-03 | Global search (Ctrl+K) opens from anywhere (`36` FIL-06) |
| SH-04 | The bell opens « Mes actions », the home page (`36` NOT-B) |

## 2. The five page types (adapted from SAP Fiori floorplans)

Every screen is one of these. A new screen that fits none needs an ADR.

| Type | Use when | HYDRA examples | Must have |
|---|---|---|---|
| **Mes actions** (worklist) | Process a queue of items one by one | Visas waiting, receipts to record, vouchers to justify | Tabs = « À faire / En retard / Fait » ; one main button per row ; empty state « Rien à faire » |
| **Liste** (list report) | Find and act in a large set | Projects, BC, tiers, documents, cash movements | Filter bar (§3), saved views, total of filtered rows, Exporter Excel, bulk actions |
| **Fiche** (object page) | See / edit one object | A BC, a project, a tiers, a payment order | Header (number, status, amounts, main actions) ; tabs **Détails · Lignes · Documents · Historique · Discussion** — the last three are the same component everywhere |
| **Assistant** (wizard) | Long or rare task, 3 to 8 steps | Import a bordereau, create a project, payment order, month closing | Steps visible, back without loss, summary before validation, draft saved |
| **Tableau de bord** (analytical) | Understand and decide | DAF view: planned / committed / spent / paid per lot (`35` §3) | Cards → click opens the filtered Liste behind the number |

Rule: **a number on a dashboard is always a link** to the filtered list that makes it.

## 3. Filter bar (one component for all lists)

```
[🔍 Rechercher…] [Statut ▾ 3] [Projet ▾] [Période ▾] [Montant ▾]  + Plus de filtres   Vue : Mes BC à viser ▾  ⋯
 Puces :  (Statut : En visa ✕) (Projet : PRJ-B ✕)  Tout effacer                       128 lignes · Exporter Excel
```

| Rule | Content |
|---|---|
| FB-01 | Text search + 3 to 5 promoted filters chosen by the module + « Plus de filtres » |
| FB-02 | Each active filter is a removable chip ; « Tout effacer » |
| FB-03 | Status filter shows the **count** per status |
| FB-04 | Views: name, filters, columns, sort ; personal or shared with a role ; HYDRA ships a default view per role |
| FB-05 | Filter state in the URL (copy link = same list) |
| FB-06 | Live update (no « Appliquer » button) unless the query is slow (> 1 s), then manual |
| FB-07 | Server-side filtering ; the component sends a filter object, never SQL or column names outside the list's allow-list |

## 4. Shared components (build once, in `shared/`)

| Component | Replaces | Notes |
|---|---|---|
| `hydra-page` | Ad-hoc layouts | Title, breadcrumb, actions area, the 5 types as variants |
| `hydra-filter-bar` | Per-screen filters | §3 |
| `hydra-grid` | 83 hand-made tables (audit E-02) | Server pagination, column chooser, total, export, empty / loading / error states |
| `hydra-record-header` | — | Number, status badge, key amounts, main actions |
| `hydra-history` | — | Before → after, who, when, why (`36` TRA-05) |
| `hydra-documents` | Per-module uploads | Registry documents linked to the record (`34`) |
| `hydra-discussion` | — | Comments and mentions on any record |
| `hydra-status` | Coloured text | Colour + icon + word (`DESIGN-RULES.md` §4) |
| `hydra-money` | Number pipes | `numeric(18,3)` shown as `12 345,678 DT`, negative in red with sign |
| `hydra-empty`, `hydra-error` | — | Says what happened and what to do |

## 5. Theme: tokens, not overrides

PrimeNG 21 uses three token levels: **primitive** (palette), **semantic** (primary, surface,
focus ring), **component** (button, input). HYDRA defines one preset with `definePreset` on top
of Aura and changes **semantic** tokens only. Overriding PrimeNG with CSS classes is the last
resort and needs a comment saying why. Colours keep one meaning each (`DESIGN-RULES.md` §4).
Logical CSS properties everywhere (`margin-inline-start`, not `margin-left`) so Arabic (right to
left) works later without rewriting.

## 6. Technical rules for every screen

| Rule | Content |
|---|---|
| FE-A | Standalone component, `ChangeDetectionStrategy.OnPush`, signals for state |
| FE-B | No `subscribe` without cleanup (`takeUntilDestroyed`) |
| FE-C | No `any` in new code ; DTO types generated from OpenAPI once A3 is done |
| FE-D | A feature imports only `core/` and `shared/` (`MODULE-RULES.md` MOD-05) |
| FE-E | Each list states its click budget for the daily task (`UX-RULES.md` §2) |

## 7. Clickable mock-up

The shell and the five page types, with anonymised data (13/12/2026): private Claude page
"HYDRA — maquettes du socle" (owner's account). Show it to one SOC-A user per role before coding;
write what they say in `docs/modules/<module>/spec.md`.

## 8. Before coding a screen

1. Pick the page type (§2) and the default view per role.
2. Draw it on top of the shell (a clickable mock-up is enough).
3. Show it to one real user at SOC-A; note what they look for first.
4. Then code it with the shared components only.
