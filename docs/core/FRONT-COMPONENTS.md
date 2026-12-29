# Components, the money form and the filters

> **Status 20/12/2026 (T21).** Built in `frontend/src/app/shared/ui/`: page, button, panel, status, money, list-row, empty, error, tabs, icon, next. Built in
> `shared/forms/`: the second table of §1. The money form (§3) is built in `features/cash/operation/`. The rest is plan (D151). Part of `FRONT-V2.md`. Build a component only when the first screen needs it. See them all: `npm start`, then `/modeles` (development only).

## 1. Catalogue

All are standalone, `OnPush`, with `input()` / `output()`. States to show on the « Modèles » page: normal, empty, loading, error, not allowed.

### `shared/ui` — no business word, no HTTP
| Component | Job | Receives | Replaces |
|---|---|---|---|
| `hydra-page` | Title, one sentence, one main button, content. The tabs of the place are drawn by the shell | `title`, `sub`, slot `action` | Coloured banners, own layouts |
| `hydra-tabs` | Pages of a place, rare ones under « Plus » | `tabs`, `more`, `current` | Own tab bars |
| `hydra-tab-groups` | Groups above the tabs, for a place with many pages (« Argent », T58; « Chantiers », T138; not when the person has five pages or fewer) | `groups`, `current` | A second bar of tabs made by hand |
| `hydra-button` | `main`, `plain`, `danger`, `quiet`; busy state blocks the double click; with `link`, a real link. Grey: `why` says under it what to do (« Écrivez le motif. »), never on hover only; a guard refuses a new grey button without it (T356) | `kind`, `icon`, `label`, `busy`, `link`, `why` | Raw buttons |
| `hydra-panel` | Side panel, or small window with `kind="window"`; closes with Échap, asks before losing typing, also with « back » or reload (T317; `dirty`, or a text written in it when `dirty` is left out); on a phone its buttons take the whole width (T127) | `title`, `kind`, `dirty`, slot `foot` | Dialogs and full-page forms |
| `AskService` | A question before an action: `if (await asker.ask({ title, text, yes, no, danger }))`; `askWhy` asks a reason (`min` letters, `written` gives back a reason that could not be sent) | — | `confirm()` of the browser, `p-confirmdialog` |
| Messages (T138) | `MessageService.add({ severity, summary, detail })`, the same call as before, answered by `shared/ui/messages.service.ts`. **An error stays**: until it is closed, until the same act works, or until the page changes after 6 seconds. Success 5 s, warning 10 s. With a `hydra-panel` open, the error is written above its buttons. One `<p-toast>` only, in `app.component` (guard) | — | A second `<p-toast>`, a `life` on an error |
| `hydra-alert` (T138) | What happened, then what to do, where the person looks; it never leaves by itself | `tone` (info, wait, bad, ok), `title`, `text`, `closable`, a button inside | Alert classes made by hand |
| `hydra-peek` (T138) | A small card with more about what is read: mouse, keyboard or finger, from the bottom on a phone; Échap closes only it. Never the only place for something needed to decide | `label`, `(opened)` to ask the server then | `title`, `pTooltip` used as help |
| `hydra-bar` (T138) | How far something is (« Payé, en validation, reste »), each part also written. The amounts come from the server | `label`, `parts` | Bars made by hand |
| `hydra-loading` | The one way to wait (T357): nothing under one second, then the grey lines of a list, of a page (`shape="page"`), or a circle and a word for a small part (`shape="small"`). A guard refuses a wait made by hand | `shape`, `lines`, `text` | « Chargement… » and circles made by hand |
| `hydra-picture` (T138) | The drawing of a daily act, the same as in the phone app (`frontend/public/pictures/`): one drawing, one meaning, always with its word. Small signs stay `hydra-icon` | `name` | — |
| `hydra-status` | Colour + icon + word | `tone` (ok, wait, bad, info, off), `label` | Local tags |
| `hydra-ar` | The Arabic word under a French one, only when the person asked for it (`docs/core/arabe.md`) | `of` (the French word) | A second label written by hand |
| `hydra-money` | `12 345,678`, red with sign if negative, « — » if unknown (never 0) | `value`, `signed`, `unit` | Local pipes |
| `hydra-list-row` | Icon, title, detail, late mark, number, arrow (home, folders, settings) | `icon`, `title`, `detail`, `late`, `count`, `link`, `params` | Tiles and cards |
| `hydra-empty`, `hydra-error` | What happened, what to do, one button | `text`, `action` | `empty-state`, `load-error` |
| `hydra-steps` | Who approved, who is next, since when | `steps` | Process timelines |
| `hydra-next` | Box « Ce qui va se passer »: blocking lines first, each with a word | `lines` from the server | — |

### `shared/forms` — fields that know how to help
| Component | Help given |
|---|---|
| `hydra-field` | Label, « facultatif », help, origin of a filled value, error under the field |
| `hydra-stretch` | « Où, sur la ligne »: what « Jusqu'où ? » said that day in one press, else a line, a step and two points (T360) |
| `hydra-money-input` | Accepts `1250,5` and `1 250,500`; shows 3 decimals; a 4th decimal is refused, never rounded |
| `hydra-number-input` | A quantity, a percentage, a factor: accepts `2.5` and `2,5`; one decimal too many is refused, never rounded (`decimals`, 3 by default; 0 for a whole number, a comma is then refused). A page reads `wrong()` before it saves (T333). Never `type="number"` with `[value]` for a decimal: it loses digits (T312) |
| `hydra-pick` | One choice in a list with search: accents ignored, keyboard, finger. Same piece for third party (`remote`: search on the server), chantier and account. `remember="chantier"` puts the last choice of this device first (T138) |
| `hydra-date-input` | Always jj/mm/aaaa; `quick="past"` adds « Aujourd'hui » and « Hier », `quick="due"` « Aujourd'hui » and « Fin du mois » (T138) |
| `hydra-choice` | Two to four choices side by side, icon + word |
| `hydra-control-points` | What the company's checks say before an action, with the reason when one is asked; `mayGoOn(points, reason)` tells if the button may be pressed (`docs/modules/platform/controles.md`) |
| `hydra-reason-button` | An action that takes something back and needs a written reason |
| `hydra-photos` (T127) | Several photos: the camera first and wide on a phone, each one shown small, « Retirer »; `max`, `hint`, `pdf`. Every form of the site uses it |
| `hydra-paper` (T246) | The one paper of a record: « Voir le papier », give it, replace it. The page sends it after its record with `sendPaper` |
| `hydra-file-input` | Photo on a phone, drop on a PC; reduces photos; 50 Mo |
| `leaveGuard` | A page with typing not sent asks before leaving: `dirty()` on the page. `backGuard` is on every page by itself, for the panels (T317) |
| Native `date`, `select`, text with class `hy-input` (`styles/_forms.scss`) | The phone shows its own calendar, list and keyboard |

### `shared/list` — exists, to extend
`hydra-chain` (T71): the steps of a record, `app-record-chain` reads them. `hydra-filter-bar`, `hydra-grid`, saved views. **T222**: `listState()` (`shared/list/list-state.ts`) does the rest of a list page (address, read, pages, Excel, errors): use it for every new list. **T70**: one line (search, states as buttons, « Filtres », total, Excel), the other filters and the views in a panel that comes from the bottom on a phone (`hydra-panel kind="sheet"`); on a phone a row is a card of four lines at most, and « Tout voir » opens the rest (`cardOf`; `card` on a column when the usual place is wrong). Built with T23: a column can carry a second value (`sub`), and on a phone each row is a card (state first, then label and value). Built with T28: `hydra-tree-grid`, a table whose rows open (keyboard of the W3C tree grid, fixed titles, « Voir plus »; on `/modeles`). To add: status buttons with counts, default view per role (§4), several rows → one action.

## 2. One pattern for all lists and all forms
- A list row opens the **panel**, not a page. The list stays behind, with its filters.
- A form is a **panel in one column**. Two fields share a line only if they are read together (amount and account).
- Errors are shown under the field, in one sentence that says what to do. If HYDRA already knows it will refuse, it says so before typing.
- The main button says what happens: « Envoyer pour validation », « Enregistrer », « Payer ». Never « OK ».
- Each save sends a unique key, so a double click or a lost network never creates two operations.

## 3. « Nouvelle opération » — one form for all money

Opened from anywhere (« Nouvelle opération »), from an invoice (« Payer »), from a box (« Transférer »). Three choices on top:
**Payer · Encaisser · Transférer**. From an invoice the choice is already made and not shown.

### Fields
| Field | Payer | Encaisser | Transférer | Filled by HYDRA from |
|---|---|---|---|---|
| Who | yes | yes | — | Never guessed. Typing an invoice number finds its supplier |
| Invoice | through « who » | — | — | If one open invoice: proposed, not chosen |
| Amount | yes | yes | yes | Left to pay of the invoice. **Without an invoice: empty, always** |
| From / to | yes | yes | two accounts | Last account used **by this person** for this kind |
| Chantier | yes | yes | — | The invoice, then the order. Otherwise empty: to choose |
| Designation | yes | yes | automatic | See below |
| Date, means, reference, lot, file | « Plus d'options » | same | same | Today; usual means of this supplier; lot of the order |

A file stays visible, not folded, when the company's rules ask for a proof (no invoice).

**Rule of the sure value.** People rarely correct a value already written. So HYDRA writes a value only when it comes from a document
(invoice, order); a habit (last account) is written with its origin beside it; a guess is only a **suggestion to click**.
A wrong chantier typed by HYDRA would be worse than an empty field.

### Designation
1. With an invoice: « Facture F-112, solde » or « Facture F-112, versement 2 ». Written, can be changed.
2. Without: up to 5 suggestions from 2 letters, from the operations of the same supplier, then of the same chantier, then of the company.
   Most recent and most frequent first. Only from operations this person may read.
3. Free text always possible. No artificial intelligence here: the company's own history is enough, and it can be explained.

### What the server does, not the person
Number of the bon, who must approve, control of the RIB, money left on the invoice, month open, second person above the limit.
All shown in « Ce qui va se passer » **before** sending. Two warnings, never blocking: same supplier and same amount within 7 days;
a request already waiting on the same invoice.

### API (built, package `tn.hydra.cash.operation`, decision D156)
- `GET /api/cash/operations/who` payees and invoices · `/prepare` sure values with their origin · `/labels` suggestions · `/check` « Ce qui va se passer ».
- `POST /api/cash/operations` sends or keeps a draft, with one key per form; `POST …/{id}/cancel` gives up. The **existing** services write the money.
- Balance after and account balances only with the right to read that account.

### Click budget
| Task | Today | Target |
|---|---|---|
| Pay an invoice in full, from « À payer » | 2 (line, Envoyer) | **2** (line, Envoyer) |
| Pay without an invoice | same | 5 fields (who, amount, account, chantier, designation), account already filled, + 1 click |
| Transfer bank → box | same | 3 fields + 1 click |
| Cash voucher of a site, on a phone | Terrain mode | photo + amount + 1 tap |

### Accepted when
The new form does everything the old one does (list checked line by line against `movement-form`), then the old one is deleted in the same step.
Tests: prepared values per case, right 403, other company, double sending, closed month, approval unchanged. Existing money tests untouched.

## 4. Filters: the right view already open

Each list opens on the **default view that fits the person's rights**, shown as ordinary filters they can remove. Search is always first.

| List | Status buttons | Promoted filters | Opens on |
|---|---|---|---|
| À payer | À payer · En validation · Payées | Chantier, échéance | Finance: « À payer », late first. Gérant: « En validation » |
| Opérations | Toutes · À compléter · À valider | Account, chantier, period, kind | This month |
| Banque | À expliquer · Rapprochées | Account, period | « À expliquer », oldest first |
| Caisses | — | Chantier | Own box for a holder, all for finance |
| Commandes | À valider · En cours · Reçues | Supplier, chantier, period | Achats: « En cours ». Chef de projet: « À valider » |
| Factures | Brouillon · Validées · Payées | Supplier, chantier, period | Finance: « Brouillon ». Comptable: last month |
| Réceptions, stock | — | Chantier, article, period | Chef de chantier: their chantier |
| Saisies de terrain | À vérifier · Acceptées · Refusées | Chantier, kind, person | « À vérifier », oldest first |
| Signalements | Ouverts · Fermés | Chantier, priority, person | HSE, QA: « Ouverts », their chantiers |
| Documents | — | Type, date, state | Folder last opened |
| Journaux | — | Person, action, period | Today |

**How (T19, D155):** the filter is in the **menu link** (`tab.opensOn` in the module manifest: a right and the filter), never hidden in the page: it shows in the address,
« Tout effacer » really clears it, a copied link gives the same list. When the view is empty but the list is not, the page says how many lines exist and offers « Tout afficher » (T45). Built: Commandes « En cours » (`PURCHASE_WRITE`), Factures « Brouillon » (`INVOICE_WRITE`), Saisies « À vérifier »
(`FIELD_CHECK`); Banque, À payer and Signalements already opened on the work. The other lines of the table need filters their pages do not have yet: T22.

The view is chosen from **permissions** (example: who may approve opens on « En validation »), since the code never reads a role name.
A person can save their own view as the default. Filter rules FB-01 to FB-07 of `FRONT-FOUNDATION.md` §3 apply.
The chosen chantier stays the same from one list to the next until removed.

## 5. Search everywhere (Ctrl K)
One field: pages (old names too), suppliers, invoices, orders, bons, chantiers, documents. An exact amount finds operations.
8 answers, grouped, only what the person may read. It also starts the main acts (« payer », « réceptionner »).
Pages and acts come with S3. Records come after S5: they need the rights of S0 on each kind of object.
