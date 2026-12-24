# 5. Foundation: messages, details, warning lights

23/12/2026, at the owner's request. **Proposal, not approved. No application code.** Task **T107**. It completes `1-COMPONENTS.md`; it does not replace `FRONT-V2.md` (D151).
**24/12/2026: the owner said yes to five small steps before the trial (D261).** From this page they take `hydra-alert`, `hydra-peek` (both built) and « where a message goes »; the lights (§4) and the replacement of old pieces (§5, step 4) still wait.
**24/12/2026 (D266): the owner accepted the style decisions, with four lights instead of eight, after the trial.**

## 1. Why
Counted on `main` c0dd9ff, folder `frontend/src/app/features`:

| Subject | Today | Aim |
|---|---|---|
| Buttons | `hydra-button` 223, `<p-button` 183, `pButton` 156, plain `<button` 147 | `hydra-button` only, except inside shared pieces |
| Alerts | 39 class names made by hand, 127 uses | `hydra-alert` |
| Errors in a corner message (toast) | 196, in 103 files; they leave by themselves | 0: the error stays beside the act |
| Help on hover | 66 `title`, 33 `pTooltip` | `hydra-peek`, or visible text |
| Icons | about 796 raw `pi pi-`, 184 `hydra-icon` | `hydra-icon` only |

Already there, to reuse: `hydra-history` (17 pages), `hydra-grid` (35 files), `hydra-error`, `hydra-next`, `hydra-field`, the colour and size guards.

## 2. New pieces

| Piece | Folder | Receives | Rules |
|---|---|---|---|
| `hydra-alert` | `shared/ui` | `tone` (info, wait, bad, ok), `title`, `text`, one action | What happened, then what to do. `role="alert"` for bad, `status` for the others. No timer |
| `hydra-error-summary` | `shared/forms` | list of { field, sentence } | Top of the form after sending. Same words as under the field. Each line moves the focus to its field |
| `hydra-peek` | `shared/ui` | a template, loaded on opening | Mouse (330 ms), keyboard focus, touch (sheet at the bottom). Échap closes. The mouse can enter it. Never the only place for what is needed to decide |
| `hydra-light` | `shared/ui` | `icon`, `name`, `state` (off, wait, bad, unknown), `value` | Not a gauge. State by colour **and** word. Opens a peek |
| Trade icons | `shared/ui/icons.ts` | name by meaning | SVG in the same `hydra-icon`: pipe, valve, manhole, tank, pump, trench, pressure test, meter, digger, fuel, cement, worker |

`shared/ui` knows no business word and makes no request. The lights of a role are chosen in `features/home`.
A peek asks the server for its content with the rights of the reader: a hidden amount is absent from the answer, not masked on screen.
One function turns a server refusal into a sentence and says where it goes (field, form, page). Pages stop writing their own.

## 3. Where a message goes

| Situation | Where | Leaves |
|---|---|---|
| Wrong field | Under the field | When corrected |
| Form sent with mistakes | Summary + under each field | When corrected |
| Refused by the server | `hydra-alert` beside the button, typing kept | Next try |
| Page not loaded | `hydra-error`, never an empty list | When loaded |
| It worked | « Où c'est allé »; toast only for a small act (« Copié ») | By itself |
| No network | « Gardé sur ce téléphone », with the number waiting | When sent |

## 4. Warning lights, by role
Four at most (D266), fixed places, above « À faire ». Off = checked and well. Dashed = not measured; never shown as well.
The server returns the state and the time of the check, from the same query as the page it opens: no second calculation.
Chosen by **permission**, never by the name of a role. The code between brackets is today's `HomeQuery` or `AlertKind`.

| Role | Can be read today | Added on 23/12/2026 | To build |
|---|---|---|---|
| Gérant | Bank gap [GAP], 13 weeks [FORECAST_LOW], decisions, client owes, site overdrawn [SITE_CASH], stuck [STUCK], taxes [TAX_DUE] | Contract clock (PR 226) | — |
| Finance | [GAP], [STATEMENT], [BANK], [INVOICE_LATE], [NO_PAPER], [ADVANCE], [NOT_COUNTED] | Withholding certificates (PR 225) | — |
| Chef de projet | [MARKET_CHECK], [PURCHASE_ORDER], [SUB_ATTACHMENT], [SUB_ADVANCE], [TICKET], [TO_CLASS] | Contract clock (PR 226), missing test (PR 227) | — |
| Chef de chantier | Refused tickets and receipts to add (T56), [DELIVERY], [MY_TICKETS] | Own box: count, money on the way (PR 223), missing test (PR 227) | Daily journal (T59) |
| Achats | [DELIVERY], [TO_PRICE], [INVOICE_DRAFT], [CHECK_GAP], [ORDER_TO_FIX], waiting for approval | — | Price above the last one, needs of the sites |
| Magasinier * | [DELIVERY], [MY_TICKETS] | — | Low stock, count due, machines, fuel, cement and steel, loans |
| Métreur * | [MARKET_CHECK], [SUB_ATTACHMENT], [SITE_ENTRY], [CHECK_GAP], [MY_TICKETS] | Missing test (PR 227) | Done but not billed, bill of the month |

\* No ready role has this name in the migrations. To create, or to give through rights: owner's decision.
**To check before building:** money alerts need `CASH_READ`; a role in this table may not have the right to its light. Do not widen a right for a light.
Daily, weekly and monthly work stays in `docs/core/ROLES-ROUTINES.md`; the home page links to it by permission.

## 5. Order

| Step | Content | Touches | Done when |
|---|---|---|---|
| 1 | The pieces of §2, shown on `/modeles` in every state | New files, `icons.ts`, `/modeles` | Keyboard, phone and screen-reader names tested; no page changed |
| 2 | Guards: plain `<button`, `pButton`, `severity: 'error'` in a toast, `title=` as help, own alert class | `tools/guards` | A new one fails the build; what exists is accepted and may only go down |
| 3 | Lights for the gérant and the site manager | `features/home`, one read on the server | Each light equals the count of the page it opens; other company 403 |
| 4 | Replace place by place: Argent, Achats, Chantiers, Stock, Réglages | One place, one PR | Counts of §1 go down; no money test changed |

PR 221, 223, 225, 226 and 227 are merged: nothing technical holds steps 3 and 4 any more. The counts of §1 were made before them: count again.

## 6. Adoption: how to know
Trial of 4 weeks on one site. Targets are proposals; nothing is measured yet.
- 8 cash tickets in 10 sent the same day; under 30 seconds each.
- Every payment approved in HYDRA before the money leaves. The gérant uses it first.
- No red light older than 3 days; otherwise the person or the limit is wrong.
- The five timed tasks of `docs/plan-metier/51`, part F, before and after step 3.

## 7. Questions for the owner
1. ~~Style: the seven decisions of the [style guide](../../core/maquette/guide-de-style.html).~~ Answered (D266): yes to six; four lights, not eight.
2. Create the roles Magasinier and Métreur, or give their rights to an existing role?
3. The limits that turn a light orange or red: keep today's values for the trial?
