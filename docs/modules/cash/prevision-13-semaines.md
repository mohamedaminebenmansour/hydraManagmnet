# Spec — « Prévision » : the money of the next 13 weeks, and the tax dates (T31, M4)

> Study: `docs/plan-metier/50-VOIR-L-ARGENT-ARBRE-TABLEAUX-ALERTES.md` §3.3 (point bas), §3.4, §5 (A1, A13), §7. Decision of this build: D162.
> Written and built on the owner's words of 20/12/2026 (« make the steps automatically and always take the best recommendation »):
> every choice below is the recommended option, written here so the owner can change it. Open questions: `52` K-09, N-02, N-06.

## 1. Purpose
On Monday, in a quarter of an hour, the gérant and finance must see **when** the money will be short in the next three months, and why: which invoices,
which payments waiting for a visa, which taxes, which salaries, which client money is expected. Doc 50 §3.4: « Argent d'aujourd'hui + encaissements
attendus − sorties prévues, semaine par semaine ». HYDRA already knows most of the exits (invoices, payments in the approval circuit, operations dated later);
a person adds what HYDRA cannot know (the client décompte expected, the salaries), and the tax dates are a calendar of the company.

## 2. Who sees what
| Who | Can |
|---|---|
| `BANK_READ` and `CASH_READ` (gérant, finance) | Read « Prévision » (tab of « Argent ») and its Excel; see the point bas on the dashboard and in the Monday PDF |
| … with `CASH_SUBMIT` | Add, change, remove a line « prévue à la main » |
| `ORG_SETTINGS` | Change the tax calendar (« Échéances fiscales ») |
| A person who must count a box first (D154) | The weeks without the starting amount and without the point bas (the page says why) |
| Another company | Nothing (row security; every query starts with `org_id`) |

A person who sees only some accounts or chantiers reads the forecast **of that part** (same rule as the dashboard, TB6), and the page says so.

## 3. Rules
- **PV1 — Thirteen weeks, Monday to Sunday.** Week 1 is the current week, from today to Sunday; week 13 ends on the 13th Sunday. Each week shows Entrées,
  Sorties, and the balance at its end. Dates are those of Tunis.
- **PV2 — The start is the money of today**: banks + boxes + money on the road (TB6), counting only the operations dated today or before. An operation already
  entered with a later date (a traite, a cheque post-dated) is a line of its week (source « Déjà saisi, daté plus tard »), not a part of the start.
- **PV3 — Every line names where it comes from**, and nothing is typed twice:

  | Source | What | When |
  |---|---|---|
  | Facture | Validated supplier invoice, what is left to pay (same list and same amount as « À payer ») | Its due date |
  | Facture sans échéance | Same, without due date | Invoice date + 30 days, written « échéance supposée » (`52` N-06) |
  | Paiement en circuit | Payment waiting for its visa (draft in a running circuit). The invoice already counts it out of its « reste » | Its date |
  | Déjà saisi | An operation posted with a date after today | Its date |
  | Décompte client (T65) | What is left on each issued décompte and on the advance | « Attendu le », else filing + real delay of this client |
  | Retenue ou caution (T65) | Retention kept by the client, money blocked for a caution | Date said, else final acceptance + 4 months |
  | Commande sans facture (T413) | An order signed whose invoice has not come, TTC (PV12) | Expected delivery + delay of the supplier |
  | Impôts et CNSS | One date of the tax calendar (PV5) | The calendar day |
  | Prévu à la main | A line typed by a person: client money expected, salaries, a loan, a rent… | The date the person chose; monthly if asked |

  Transfers between accounts of the company are neither in nor out.
- **PV4 — The past is not hidden.** An invoice, a payment or a line typed by hand whose date is passed goes into week 1, marked « en retard » (or « date passée :
  à mettre à jour » for a typed line): money that should have moved and did not is the first thing to look at. A monthly line counts only its coming dates.
- **PV5 — The tax calendar is a setting of the company**, with dates and amounts that a person may change. Until the company saves its own, HYDRA uses the
  defaults below, marked « à confirmer avec votre comptable » (`52` K-09). An amount left empty is written « montant à saisir » and counts **0**; the page
  and the sentence say how many dates have no amount, because a forecast that silently forgets the TVA lies. A day after the end of a month is its last day.

  | Échéance (default) | Months | Day | Source |
  |---|---|---|---|
  | Déclaration mensuelle (TVA, retenues à la source) | every month | 28 | [Tunisie Numérique, 28/10/2026](https://www.tunisienumerique.com/impots-28-octobre-2026-dernier-delai-declaration-mensuelle-entreprises/) |
  | CNSS (déclaration et cotisations du trimestre) | January, April, July, October | 15 | doc 09 (CNSS 2025), to confirm |
  | Acompte provisionnel (IS) | June, September, December | 28 | Code IRPP/IS art. 51, to confirm |
  | Déclaration annuelle IS | March | 25 | [allAfrica, 28/02/2026](https://fr.allafrica.com/stories/202602280039.html), to confirm |

- **PV6 — Client money is placed at the date chosen by a person**, never at the contractual date (doc 50 §3.4): public clients pay late. Client décomptes
  are read from the markets since T65 (`docs/modules/market/argent-attendu.md`, AA1–AA11): without a date they are **outside** the weeks, in « Argent attendu, sans date », and the sentence says it.
  An entry whose date is passed is no longer counted (AA5), unlike an exit (PV4).
- **PV7 — Point bas** = the lowest balance at the end of a week, and its week (the first one when two are equal). It is compared with the **sum of the minimums** of the accounts this person sees
  (`Régler les alertes`, 0 when none):
  below → red « sous le minimum »; less than one average week of exits above it → orange « proche du minimum »; else green. Colour always with icon and word.
- **PV8 — A1 on the forecast**: a red point bas is the money alert `FORECAST_LOW` (« Prévision sous le minimum »), red, for those who see all the bank (AL3: finance,
  and the gérant since it is red). Amount: point bas − minimum; date: the Monday of that week. Like `LOW`, no minimum set on any account means no alert
  (the page still says « sous zéro »). Doc 50 A1 is one alert: when an account is already under its minimum today (`LOW`), that one is shown, not both. It is calculated each time, postponed and switched off like every alert (D159).
- **PV9 — A13 « Déclaration ou cotisation dans 7 jours »**: one orange alert `TAX_DUE` per calendar date within the limit (default 7 days, a setting), for finance.
  Its amount is the calendar amount, or none. Postponing it is kept per date (the same tax next month is another alert). Only once the company **saved**
  its calendar: an alert on a default date nobody confirmed would teach people to ignore alerts.
- **PV10 — Only what a person types is stored**: the lines « prévue à la main » and the calendar. Everything else is read again each time, so a paid invoice leaves
  the forecast by itself and the real replaces the planned (doc 50 §3.4). No model, no guess from the past (D160): each figure says its rule.

- **PV11 — « Essayer une autre date » (T66, D186).** A line may be tried in another of the 13 weeks, to see what the point bas becomes: drag its card, or choose it in the
  list and use « Une semaine plus tôt / plus tard ». The server calculates the same rules (PV1, PV2, PV7) with the line on the Monday of the new week (today in week 1) and
  **stores nothing**: no invoice, no payment and no typed line changes, and the Excel, the dashboard, the PDF and the alerts keep the real forecast. A trial moves dates, never
  amounts, so the last balance does not change. Movable: invoices, payments waiting for their visa, single typed lines. Fixed: taxes, operations already entered with a later
  date, monthly lines (salaries, rent: change them in their form). A blue band says it is a trial, with « Annuler le dernier » and « Revenir à la prévision »; a line above the export says that the Excel is the real forecast.

- **PV12 — A signed order is money that will leave (T413).** Ordered − validated invoices (`order_left`, the same figure as « Coût à la fin »), with the usual TVA of the supplier, else the one of the company, − what was paid on it before
  any invoice. Day: the delivery expected (today when it is passed or missing) + the delay of the supplier, 30 days when nobody wrote it. Always « échéance supposée », movable in a trial, never in « À payer »: nothing is owed yet.
  It leaves by itself when its invoice is validated or when the order is closed.

Example (PV2–PV7). Monday 05/01, 100,000 in the banks and boxes. Invoice of 30,000 due 08/01 (week 1), a payment of 10,000 waiting for its visa dated 02/01
(week 1, « en retard »), salaries 25,000 every month on the 30th (week 4), client money 60,000 expected on 20/01 (week 3), déclaration mensuelle 28/01 without
amount (week 4, « montant à saisir », counts 0). Ends of week: 60,000; 60,000; 120,000; 95,000 (weeks 4 to 7); 70,000 from week 8 (salaries on 28/02, the
last day of February); 45,000 in week 13 (salaries on 30/03). Point bas 45,000, week 13. One average week of exits =
(30,000 + 10,000 + 25,000 × 3) / 13 = 8,846.154. Minimum of the accounts 30,000: 15,000 above, more than one week of exits: green. Minimum 40,000: 5,000 above:
orange. Minimum 50,000: red, alert `FORECAST_LOW` of −5,000.

## 4. Screens

### 4.1 « Prévision » (`/tresorerie/prevision`, tab 3 of « Argent », `BANK_READ`)
1. The sentence (built by rules, like TB2): « Point bas prévu : 45 000 TND la semaine du 30/03, au-dessus du minimum. », then what is missing:
   « 2 échéances fiscales sans montant. », « 1 facture sans échéance : date supposée. », « 1 ligne à la main dont la date est passée. ».
2. Three figures: **Aujourd'hui** (start, with the oldest statement), **Point bas** (amount, week, state), **Dans 13 semaines** (the last balance).
3. **Le solde, semaine par semaine** (T66): one column per week, red under the minimum, a dashed line for the minimum, the lowest week named; the exact figures of the week
   pointed at are written above. Under each week, its three biggest lines as cards; « +N » opens the others. In a trial a mark shows the balance before it. On a phone: the
   columns and the list with its two buttons, no cards.
   Then **Les 13 semaines**: a table (week, dates, Entrées, Sorties, Fin de semaine), the point bas line marked, totals of the entries and exits. A week opens its lines.
4. **Les lignes**: every line of every week (Date, Semaine, Source, Libellé, Tiers / chantier, Entrée, Sortie, Note). Filters: week, source, direction; search;
   total of the filtered lines; « Exporter Excel » (weeks and lines). A line opens its invoice, its payment or its operation; a typed line opens its form.
5. Buttons: « Ajouter une prévision » (`CASH_SUBMIT`): direction, label, amount, date, « chaque mois jusqu'au » (optional), chantier, note.
   « Échéances fiscales » (`ORG_SETTINGS`): the calendar, one line per échéance (label, months, day, amount, active), « Revenir aux dates par défaut ».

On a phone (390 px): sentence, figures one under the other, weeks as cards (dates, in, out, end), lines as cards.

### 4.2 Elsewhere
- Dashboard (T30): the sixth figure « Point bas sur 13 semaines » (amount, week, state), opening « Prévision »; « On nous doit » becomes a line under the figures.
  The sentence adds the point bas when it is orange or red.
- Monday PDF (TB9): a band « 13 semaines »: the 13 ends of week, the point bas in bold.
- « État des comptes » and the home page: the alerts `FORECAST_LOW` and `TAX_DUE` with their action (« Voir la prévision », « Voir les échéances »).

Click budget (DS-03): gérant, home → Prévision: 2 clicks (Argent, Prévision) or 1 from the dashboard figure; → the lines of a week: 3.

## 5. API (`tn.hydra.cash.forecast`)
| Route | Right | Does |
|---|---|---|
| `GET /api/cash/insight/forecast` | `BANK_READ` and `CASH_READ` | start, weeks, lines, point bas, sentence, minimum |
| `GET /api/cash/insight/forecast/export` | same | Excel, two sheets: « Semaines », « Lignes » |
| `POST /api/cash/insight/forecast/try` | same | PV11: `[{key, week}]` → sentence, weeks, lines, point bas; nothing stored; a fixed or unknown line: 409 |
| `POST /api/cash/insight/forecast/items` | + `CASH_SUBMIT` | add a typed line |
| `PUT /api/cash/insight/forecast/items/{id}` | same | change it (version checked) |
| `DELETE /api/cash/insight/forecast/items/{id}` | same | remove it (archived, kept in the history) |
| `GET /api/cash/insight/forecast/taxes` | `BANK_READ` or `ORG_SETTINGS` | the calendar, defaults when the company saved nothing |
| `PUT /api/cash/insight/forecast/taxes` | `ORG_SETTINGS` | replace the calendar |

Migration V86: tables `cash_forecast_item` and `tax_calendar_item` (row security per company, history like every money table); the `code` check of
`money_alert_setting` accepts `FORECAST_LOW` and `TAX_DUE`.

## 6. Tests
`ForecastTest` (through the real server): the example of §3 to the millime (weeks, point bas, states); a paid invoice leaves the forecast; a past invoice is in week 1
« en retard »; an invoice without due date at +30 days; transfers count nothing; a post-dated operation is a line, not the start; monthly lines; tax dates with and without
amount, last day of a short month, saved calendar replaces the defaults; `FORECAST_LOW` appears under the minimum and goes when a client line is added; `TAX_DUE`
within 7 days only; rights (finance without `BANK_READ`: 403; without `CASH_SUBMIT`: no line; without `ORG_SETTINGS`: no calendar change); another company sees nothing.
PV11: the example with the invoice in week 3, weeks and point bas to the millime, the forecast read again is the same, fixed lines refused, another company refused.
Front: `forecast.spec.ts` (words, week table, form checks, links exist in the routes).

## 7. Not in this step
Forecast per account or per chantier, saved scenarios (a trial lives on the page only, PV11), other amounts in a trial, public holidays, e-mail.

## 8. Acceptance (owner, by hand, with the demo money `HYDRA_DEMO_MONEY=true`)
1. Argent → « Prévision »: « Aujourd'hui » equals « Argent disponible » of the dashboard (no post-dated operation in the demo).
2. The invoices of the lines are those of « À payer », same amounts.
3. Add « Salaires » 25,000 every month: each month's week goes down by 25,000; remove it: back.
4. In « Régler les alertes », give the main bank a minimum above the point bas: the red alert « Prévision sous le minimum » appears on the home page.
5. « Échéances fiscales »: give the déclaration mensuelle an amount: the week of the 28th goes down; the sentence no longer counts it as missing.
6. Drag a client line four weeks later: the band shows the new point bas; « Revenir à la prévision »: everything is as before.
