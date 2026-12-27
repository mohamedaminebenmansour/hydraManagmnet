# Front V2 — simple screens, one menu per job, clean Angular

> **Status 20/12/2026: approved (D151). Built: S0 to S5 (rights, money gaps, Angular 21, menu + components + login, home page T19, one money form T21). Next: S6 to S9, place by place (T22).**
> Clickable mock-up: `docs/core/maquette/v2.html` (open it in a browser, change the role at the top).
> Companion pages: `ACCESS-MATRIX.md` (who sees what), `FRONT-COMPONENTS.md` (every component, the money form, the filters).
> Where this page and `FRONT-FOUNDATION.md` disagree, this page wins. The five page types, the filter bar rules (FB) and the
> technical rules (FE) stay valid.

## 1. In short

1. **Rights before looks** (step S0): each role gets only its own places, data and folders, proven by a test.
2. **Six menu entries at most**, two or three for many roles. Today: 25 for the gérant, 18 for finance, 9 for HSE.
3. **One money form** for paying, receiving and transferring, opened from anywhere, filled by HYDRA as far as it is sure.
4. **One set of components.** Screens are assembled from it; no screen draws its own table, button or colour.
5. **Step by step**: each step is one branch, usable when merged. The old screens keep working until replaced.

## 2. What we measured on 18/12/2026

Local run on invented data, one account per role, and counts in the code.

| Subject | Measured | Why it hurts |
|---|---|---|
| Menu | 25 entries (gérant), 18 (finance), 17 (chef de projet, comptable), 9 (HSE) | Two money hubs (« Trésorerie », « Espace Finance »), and tools mixed with jobs |
| Access | Nine menu entries for HSE, most of them not their work | Rights too wide: one right opens several jobs |
| Look | 2 966 colour codes written in screens (104 different), 36 gradients, 53 font sizes | Each page looks like another product |
| Home | A large coloured banner, then the same number of actions shown three times | The work starts below the middle of the screen |
| Money form | 893 lines, a full page in numbered sections | Long, and it asks what HYDRA already knows |
| Tables | 11 screens use the shared grid, 34 files still draw their own | Filters and totals differ from page to page |
| Angular | 119 components, 33 with `OnPush`; 15 test files; first load 639 kB for a limit of 500 kB | Slow on a site phone, risky to change |
| Theme | PrimeNG « Aura » unchanged, so buttons are green while the brand is blue | Green is reserved for « validé » |

## 3. The menu: six places, named after the work

A menu entry is a **place**; its pages are **tabs** inside it. Nothing disappears, pages move one level down.

| Place | Tabs | Replaces |
|---|---|---|
| **Accueil** | À faire · Mes demandes | Accueil, Mes actions, Processus |
| **Chantiers** | Liste ; in a chantier: Résumé · Terrain · Bordereau · Argent · Achats · Documents · Équipe | Chantiers, Saisies de terrain, Signalements, Coûts par lot, « Mes chantiers » |
| **Achats** | Commandes · Réceptions · Factures · Rapprochement | The four « Achats » entries |
| **Stock** | En stock · Mouvements · Articles · Emplacements | Matériel |
| **Argent** | À payer · Opérations · Caisses · Banque · Fin de mois · Contrôle Excel | Trésorerie, Espace Finance, À payer, Bons, Comptages, À expliquer, Clôtures, Contrôle caisse |
| **Réglages** (bottom) | Entreprise · Personnes et accès · Argent · Circuits · Journaux | Entreprise, Utilisateurs, Rôles, payment settings, both journals |

- « Saisies de terrain », « Signalements » and « Coûts » of **all** chantiers are tabs beside the Chantiers list, for those who follow several.
- « Contrôle Excel » is only a link to `/controle`. The Contrôle module stays separate: no shared table, no shared route.
- A « bon pour paiement » is the paper of an operation, so it is a filter and a column of « Opérations », not a place.
- Old addresses redirect to the new ones for one version, so saved links keep working.

**Built in T18 (`core/modules/places.ts`, one `tab` per page in each `*.manifest.ts`):**
- Addresses did not change: the new menu opens the existing pages. An address moves when its place is redone (S6 to S9), with a redirect.
- « Opérations » does not exist as a list yet: the tab is « Vue d'ensemble » (the old « Trésorerie » page) until S6.
- The simple menu (D312) puts on « Chantiers » the list, « Ce soir », « Avancement », « Saisies », « Fiches du jour ». Voices, requests and problems that wait are in « Mes actions » (T289, D347); their registers are under « Plus ».
- Rare pages of a place without groups can wait under « Plus » at the end of the tabs (`more`).
- **« Argent » has three groups by moment (T58, D197)**, shown above its tabs; nothing is under « Plus » any more:
  **Chaque jour** (À payer, Caisses, Banque, Bons pour paiement, Relevés de caisse, Avances ouvertes, Vue d'ensemble) · **Contrôler** (État des comptes, Fin de mois,
  Contrôle Excel, Deux preuves, Comptages de caisse, Écarts de caisse) · **Décider** (Où va l'argent, Prévision, Espace Finance, Tiers).
  A group opens its first page; a group without a page for the person is not shown. A new page of « Argent » must say its `group` (tested), seven pages at most in one group.
- **Two pages change place with the person** (`otherwise`): « Réceptions » is under Stock for who sees no purchase (chef de chantier);
  « Journal » is under the person's name for who sets nothing (direction, comptable externe), so « Réglages » does not appear for one page.
- Tabs show on the pages of the menu only, not above a fiche, nor above Contrôle, which has its own.
- « Ctrl K » finds pages by new name, old name or place, and chantiers by name. The list « Mes chantiers » of the old menu is replaced by it.
- Phone: bar at the bottom with four places at most, then « Menu ». With five places, Achats is in « Menu ».
- **On a computer the menu can be narrowed (T67)**: « Réduire » at its bottom gives 84 px with the word under the icon, « Ouvrir » gives 228 px back. The browser
  remembers it (`hydra.menu.narrow`). Never icons alone, never opened by the mouse. The number « à faire » stays in both states.
- **« Ma caisse » (T68)** is the second tab of « Accueil », for who holds a box only (`boxHolderOnly` in the manifest, `docs/modules/field/ma-caisse.md`).
- **The number in the header** counts « Mes actions », the list it opens, and is asked again on each page. The home page adds other kinds of work (invoices, deliveries,
  signalements…), so its lines can be more; at 0 the header says « Mes actions », never « Rien à faire » (T67).

### Menu per role, after the new rights (`ACCESS-MATRIX.md` §3)
| Role | Places | Today |
|---|---|---|
| Gérant | Accueil, Chantiers, Achats, Stock, Argent, Réglages (**6**) | 25 |
| Direction | Accueil, Chantiers, Achats, Stock, Argent (**5**) | 14 |
| Chef de projet, conducteur | Accueil, Chantiers, Achats, Stock, Argent of their chantiers (**5**) | 17, 16 |
| Finance, comptable externe | Accueil, Chantiers, Achats, Argent (**4**) | 18, 17 |
| Achats | Accueil, Chantiers, Achats, Stock (**4**) | 15 |
| Bureau | Accueil, Chantiers, Achats (Commandes) (**3**) | 15 |
| Chef de chantier | Accueil, Chantiers, Stock (**3**); on a phone: 4 big buttons | 11 |
| Ingénieur, QA, HSE, contrôle documentaire | Accueil, Chantiers (**2**) | 11, 14, 9, 9 |
| Sous-traitant | Accueil, Chantiers: the documents shared with them (**2**) | 4 |

The menu is built from **permissions**, never from role names. A person with two roles sees the sum, once.

## 4. Main screens

| Screen | Content | Daily clicks |
|---|---|---|
| **Connexion** | Picture of the trade on one side, two fields on the other. Password managers must work (`autocomplete`). One message for a wrong e-mail or password | 1 |
| **Accueil** | « À faire aujourd'hui »: at most 6 lines, overdue first, each opens the filtered list. Money block only for those who hold the right. One main button for the role's most frequent act | 1 |
| **Liste** (all modules) | Status buttons, search, 3 to 5 filters, total of the filtered rows, « Exporter Excel », one action per row | 1 to find, 1 to act |
| **Fiche** | Number, state, key amounts, main action; tabs. Opens in a side panel from a list, full page from a link | 1 |
| **Nouvelle opération** | `FRONT-COMPONENTS.md` §3 | 2 from an invoice |
| **Mon chantier (phone)** | Four big buttons: Travail, Problème, Matériel, Réception (`DESIGN-RULES.md` §2) | 1 |

**Built in T19 (`GET /api/home`, package `tn.hydra.home`, `features/home/`), decision D155:**
- A line is there only for who may do the work **and** open its list. Its number is the total of that list: the server asks the query of the list, it never counts in its own way.
- New kind of line: `HomeQuery.ORDER` (place in the order) and `home-lines.ts` (words, icon, page). A kind of « Mes actions » also goes in `ACTION_TYPE_LABELS`; a test refuses a kind without words.
- The main button and the shortcuts come from rights (`home-acts.ts`). On a phone the main button is one of the four tiles.
- **« Bon de caisse » (T67)**: wide, first, 64 px, above the four tiles, for who has `FIELD_CREATE` and runs neither the purchases nor the company money
  (`cashTicketFor`). It opens the form of `/terrain` on « Bon de caisse »: one way only to record a ticket.
- **« À décider » (T69)**: payments and orders are approved or refused in the line, here and in « Mes actions » (`shared/approval/`, `docs/modules/process/decider-dans-la-ligne.md`).
- Amounts come from `cash_pot_leg`. An amount the person may not read is absent, never 0; if a box must be counted first, « Comptez d'abord ».

**The money form is a panel above any page (T71)**, with « Où c'est allé » after sending, and the chain on an order, an invoice, an operation: `docs/modules/cash/chaine.md`.

**The short menu of the site (T76)**: who writes field entries, receives and reports problems, and sees no purchase, money or cost, checks nobody and does not manage the stock (`worksOnSite`)
has five words instead of the places: Accueil, Mes saisies, Ma caisse (holder only), Problèmes, Chantier. On a phone with five, « Problèmes » is under « Menu »: the home page has its big button.
The places, their tabs and « Ctrl K » do not change (`core/modules/site-menu.ts`).

**The page of a chantier (T72)** opens on progress, problems and money; the folders are a tab: `docs/modules/project/page-du-chantier.md`.

**One line of filters, cards of four lines (T70)**: in `shared/list/` only, so every shared list follows (`FRONT-COMPONENTS.md`).

A screen shows **one** main button. Anything used less than weekly goes under « Plus d'options » or in the « ⋯ » menu, with a word.

## 5. Look: one set of tokens

| Token | Value | Use |
|---|---|---|
| `brand` / `brand-strong` / `brand-soft` | `#0369a1` / `#075985` / `#e3f1f9` | Main button, selected entry, links |
| `ink` / `ink-2` | `#12222d` / `#516472` | Text / secondary text |
| `ground` / `surface` / `line` | `#f6f8f9` / `#ffffff` / `#dfe6ea` | Page / cards / borders |
| `ok` / `wait` / `bad` / `info` + `-soft` | green / amber / red / blue | **States only**, always with icon and word |

- Font: Hanken Grotesk, shipped with the app (no outside request), figures of equal width. Sizes: 13, 15, 17, 26, 32. Nothing else.
- Touch: 44 px (`--hy-touch`), 64 px for the main buttons of the site (`--hy-touch-site`).
- Spacing: 4, 8, 12, 16, 24, 40. Corners: 8, 10, 14. One light shadow, for what floats.
- Light menu. No gradient, no coloured banner, no colour per module: the colour says **the state**, the place says **where you are**.
- Text contrast 4.5:1 at least, to check on the real screens.
- **Icons**: one file `shared/ui/icons.ts`, name by meaning (`pay`, `receive`, `transfer`, `approve`, `late`…), never by drawing.
  Always with a word; alone only in a dense table, with `aria-label`. An icon without a meaning in that file does not exist.
- PrimeNG is themed once with `definePreset` (semantic tokens only). Dark mode: not now; tokens make it possible later.

Where: tokens `frontend/src/styles/_tokens.scss` (`--hy-…`), PrimeNG `frontend/src/app/core/theme.ts`, icons `frontend/src/app/shared/ui/icons.ts`, font and its
licence (SIL OFL 1.1) `frontend/public/fonts/`. Dark mode is switched off: before, a computer in dark mode gave dark fields on light pages.
The old screens keep their own colours until they are redone; `tools/colors/colors.py` refuses a pull request that adds one.

## 6. Angular architecture

```
src/app/
  core/       session, HTTP, permissions, navigation (menu + route guard from one table), error messages
  shared/
    ui/       hydra-button, hydra-page, hydra-panel, hydra-status, hydra-money…  no business word, no HTTP
    forms/    money-input, party-picker, project-picker, label-suggest, date-input, file-input
    list/     filter bar, grid, saved views (exists: keep)
  features/<module>/
    data/        <module>.api.ts (HTTP) + models of this module only
    pages/       one page = one route = the only place that loads data
    components/  receive input(), send output(), know nothing of HTTP
    <module>.routes.ts   <module>.manifest.ts
```

| Rule | Content |
|---|---|
| FV-01 | Folders by **feature** first. `app.routes.ts` only lists the `<module>.routes.ts` files, loaded on demand |
| FV-02 | A feature never imports another one. What two features need goes to `shared/` or becomes a link |
| FV-03 | Page loads, component shows. State in `signal()`, values in `computed()`, no logic in the template, `OnPush` everywhere |
| FV-04 | Business calculation is done by the server (left to pay, who approves, allowed actions). The screen shows `allowedActions` |
| FV-05 | Only `shared/` imports PrimeNG. Screens use `hydra-…` components |
| FV-06 | No colour, font size or spacing number in `features/`: tokens only. Checked in CI like the file size (the count may only go down) |
| FV-07 | Component ≤ 300 lines, page ≤ 250, template above 80 lines in its own file. `core/services` and `core/models` move to the module's `data/` when the module is redone |
| FV-08 | Each `shared/` component: one unit test and its states on one page « Modèles » (development only) |

The pickers of `shared/forms` receive a search function from the page: they never call the API themselves.

**Why wrap PrimeNG (FV-05).** PrimeNG 22 changed its licence: free only under conditions (company size, revenue), paid otherwise;
version 21 is the last under the free MIT licence. With one layer of our own, replacing a component is a few files, not all the screens.
To re-read on the publisher's page before the upgrade.

**Angular version.** Versions 18 and 19 receive no more security fixes, and the support of version 20 ended in November 2026. Target:
**18 → 21 with PrimeNG 21**, one version at a time (T11). 21 is supported until about May 2027. The move to 22 is a separate decision,
because of the licence.

**Done in T11 (20/12/2026): Angular 21.2, PrimeNG 21.1.10.** The licence text inside each package was read, not only its label:

| Package | Version kept | Why not newer |
|---|---|---|
| `primeng` | `21.1.10`, exact | MIT. Versions ending in `-lts` are paid; 22 is the new licence |
| `@primeuix/themes` | `2.0.3`, exact | MIT. **3.x asks for a licence key**; HYDRA was on 3.0.1 by accident |
| `primeicons` | `7.0.0`, exact | MIT. **8.x asks for a licence key**; HYDRA was on 8.0.2 by accident. No icon we use is lost |

These three have no `^`: they never move by themselves, and Dependabot ignores their next major versions. Before changing one, read its `LICENSE.md`.
Since Angular 21, automatic screen refresh must be asked for: `provideZoneChangeDetection()` in `app.config.ts`. Do not remove it while
screens keep plain fields.

**Not chosen, on purpose**: micro-frontends and a global store (NgRx) — one team, one app, signals are enough. Drag-and-drop home
pages — people come to work, not to configure. A second design for small companies — rights and packs already do it.

## 7. Performance budget

| What | Limit | How |
|---|---|---|
| First load | ≤ 500 kB, today 639 kB | Routes per module, no business module at start, `@defer` for heavy tabs and charts |
| A list | Answer ≤ 300 ms on 50 000 rows, 50 rows per page | Filter, sort and total **in SQL**, one index per default filter, no query in a loop |
| A click | Reaction ≤ 100 ms | Pressed state at once; list kept on screen while it reloads |
| Typing in a search | Wait 300 ms, cancel the previous request | `switchMap` (FE-05) |
| Home | One request, ≤ 400 ms | `GET /api/home` returns counts already filtered by right |
| Suggestions | ≤ 150 ms, 8 answers at most | Index on normalised text; from 2 letters |

These are targets. None has been measured yet except the first load.

## 8. Order of the work

One step = one branch = one pull request the owner merges. Each starts with its own short plan.

| Step | Branch | Content | Done when |
|---|---|---|---|
| **S0** | `fix/access-matrix` | `ACCESS-MATRIX.md`: rights per job, route guards, folders, session rules, web headers | The test « role × data » passes for the 14 default roles |
| **S1** | `feature/v1-10-before-trial` | Money truths before the trial month (`docs/modules/cash/QUI-FAIT-FOI.md` §4) | The end-to-end month test passes |
| **S2** | `chore/angular-upgrade` | Angular and PrimeNG 18 → 21, the 3 old failing tests repaired | Build, tests, and a visit of every menu page by hand |
| **S3** | `feature/front-v2-shell` | Tokens, icons, `shared/ui`, « Modèles » page, new menu, login | **Done (T18)**: each role sees its places of §3 (`places.spec.ts`); addresses unchanged |
| **S4** | `feature/front-v2-home` | Home « À faire », `GET /api/home`, default view per role | **Done (T19)**: every daily task of `ROLES-ROUTINES.md` that exists in HYDRA in 1 click |
| **S5** | `feature/front-v2-money-form` | « Nouvelle opération », suggestions; replaces V1.9 step 2 and `movement-form` | **Done (T21)**: invoice paid in 2 clicks; `movement-form` and `pay-invoice-dialog` deleted |
| — | **Trial month** on one real project (T12; needs O6 and O9) | People learn the new form once, not two forms | Figures equal to the bank |
| **S6–S9** | one per place: Argent, Achats + Stock, Chantiers, Réglages | Lists and fiches on the shared components; old files deleted | FV-06 count of the place = 0 |

S0 does not wait for anything. S1 and S5 touch the money code: one account at a time (`TASKS.md`).

### How we know it is better
Same five tasks, before and after, with one person per role: pay an invoice, find a payment, approve, receive a delivery, find a
document. We note clicks, time and questions asked. A screen that is not faster is not finished.

### Risks
| Risk | Answer |
|---|---|
| Redesign without end | Place by place; nothing new is added to a place while it is redone |
| People lose their page | Redirects, and « Ctrl K » finds the **old name** too (« Trésorerie » → Argent) |
| A right removed blocks someone | `ACCESS-MATRIX.md` §3 lists each change; the gérant can give it back in « Personnes et accès » |
| Nice screen, wrong default | HYDRA writes a value only if it is sure, and says where it comes from (`FRONT-COMPONENTS.md` §3) |

## 9. Sources
- Angular style guide (folders by feature, presentation components, simple templates): https://angular.dev/style-guide
- NN/g, vertical navigation (visible, with words; no magic number of entries): https://www.nngroup.com/articles/vertical-nav/
- Angular support dates: https://ngdigest.co/en/tools/angular-version-support
- PrimeNG licence: https://dev.to/playfulprogramming-angular/ng-news-2617-primengs-new-licensing-and-a2ui-for-angular-4eik
- One-column forms, preset values: https://baymard.com/blog/avoid-multi-column-forms · https://baymard.com/blog/input-fields

« Six entries » and `OnPush` everywhere are our choices, not rules taken from these pages.
