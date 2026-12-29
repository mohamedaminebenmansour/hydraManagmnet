# Spec — Sheet of the day, and quantities typed once (T59, T114)

> Decisions **D240** (quantities) and **D241** (sheet), `docs/plan-metier/39-ARGENT-LECONS.md` §9.3. Owner's go of 23/12/2026 for the seven steps before the trial. The task T59 waited for the
> trial; the owner asked for it now. Each choice below is the recommended option and can be changed. Questions left: `52` part X.

## 1. Purpose
The site manager says once, in about a minute, who worked, with which machines, on which article, and how much was done. The office checks the quantity once. After that nobody types it
again: it is proposed in the client's décompte and in the attachement of the subcontractor.
Click budget (DS-03): 1 to open the sheet from the home page, 2 to send the same team as yesterday (« Reprendre », « Enregistrer »), plus what changed.

## 2. The sheet
- **FJ1 — One sheet per chantier, per day and per team** (T162, `equipe.md`); a chantier without teams has one. A second one is refused (`DAY_EXISTS`); the person opens the first one. No sheet for a day to come.
- **FJ2 — Who writes.** `FIELD_CREATE`, on a chantier where the person may add an entry. The author changes the sheet, and who checks the entries of the chantier. Each change is in « Historique »;
  two people at the same time: the second one is told (`DAY_CHANGED`). A sheet sent twice by a bad network is one sheet (its id comes from the phone).
- **FJ3 — Copy, then change what is different.** « Reprendre l'équipe » copies people and machines of the last sheet. Never a quantity, never a photo, never the breakdown of yesterday.
  When our own people have names (`pointage.md` PT-10) they are already there; the button then brings what is missing: the people of the subcontractors, those without a name, the machines (T364). It adds, it never replaces, and it is offered once.
- **FJ4 — A trade, not a name of a person.** A line is a number of people of one trade, or a machine, with the hours of each. A new word joins the list of the company by itself.
- **FJ5 — One article for the day.** It goes to every line; a line may have another article, or the whole chantier.
- **FJ6 — No work, a reason.** Zero hours ask for one: breakdown, waiting, rain. A machine that worked a part of the day may have one too.
- **FJ7 — The quantity is an ordinary entry.** It goes to « Saisies de terrain » with the article already chosen, and it counts only after the check. The answer says what was sent and what is already accepted.
- **FJ7b — Where it is** (T360, `../place/lignes.md` LI8 to LI11). On a chantier with lines, « Où, sur la ligne » is proposed under the quantity: what « Jusqu'où ? » said that day is already chosen when there is one, else a line, a step and two points. Never obligatory. No touch more for who already said it.
- **FJ8 — Cost of an hour.** « Métiers et engins », for who has `COST_READ` and `COST_ASSIGN`. It counts from a day: a new cost never changes the
  hours of last month (`site_resource_rate`, `hydra_hour_cost`); before the first cost, the first cost counts. Empty = not known: the hours are counted, no amount is invented. The sheet never shows an amount.
- **FJ9 — Reading is its own right**, `SITE_DAY_READ`: who writes or checks on site, and direction, quality and safety. Rows: the chantiers the person sees.
- **FJ10 — The whole day of a chantier** on one page: sheet, quantities, photos, deliveries, stops, day before and day after, print. Nothing is typed for it. Deliveries need the right to see the stock;
  the photo of a delivery note needs the right to check it.
- **FJ11 — Without network** the sheet (not its photos) stays on the phone, with a button to send it.
- **FJ12 — A machine is ours or hired** (T116, V127), and hired from a supplier of the company. Empty = not said. A machine or a trade may be written in « Métiers et engins » before any sheet.
- **FJ13 — Litres of a machine**, on its line, optional, 5 000 at most. A quantity, not an expense: the fuel is paid by its own invoice. « Reprendre » never copies the litres.
- **FJ14 — Whose people.** A line is ours, or a subcontractor's with a contract on this chantier. Its hours are counted on the page of the article and shown apart; our cost of an hour never applies to them,
  because the contract pays them. The form shows the name of the subcontractor, never an amount.
- **FJ17 — Ours, lent to him** (T168, V159). The same choice of a line says it: our machine or our people, working for a subcontractor of this chantier (`lent_contract_id`, never together with `contract_id`).
  Default: our work. The hours keep our cost. The sheet shows no price. « Reprendre » never copies a loan: it is money, so it is said again each day. What it becomes on his account: `../subcontract/qui-apporte-quoi.md` QA-8 to QA-11.
- **FJ18 — Machines by touch** (T227). A machine the company knows comes with one touch. « A travaillé », « En panne », « En attente », « Arrêt pluie »: a stop turns the usual 8 hours into 0; hours that somebody typed stay (half a day).
  The breakdown itself is declared in « Engins » (`engins.md`); the page of the machines already shows what the sheets say. The counter: a photo of the sheet. Its number is not kept: hours are already on the line.
- **FJ15 — Conditions of the day**: ground, water, depth, access, weather, by touch, optional. The words are a list of the company (`site_condition`); a retired word stays on the sheets that carry it.
  « Reprendre » copies them except the weather. They explain later why one metre cost more than another; nothing is calculated from them today.
- **FJ16 — A phone that does not know the conditions erases none** (`conditions` null = leave them).

## 3. Quantities typed once
- **QT1 — Décompte.** Each line shows the cumul accepted on site until the last day of the period. « Prendre les quantités du chantier » writes, for the articles where the site has more than what
  is billed, the difference. The person reads it, changes it, and saves. Nothing is written by itself. The signed paper of the client stays the master (PF5): its button is beside.
- **QT2 — Attachement.** The same, with what was accepted **for this subcontractor**. When an article is in a running subcontract, the person who accepts says who did the work: our team or this subcontractor.
- **QT3 — No guess.** An accepted quantity without a name is shown on the attachement (« acceptés sans dire qui les a faits ») and is not proposed. Two lines of a contract on the same article, or another
  unit: nothing is proposed. Entries accepted before this step have no name.
- **QT4 — The article said on site is a proposal.** The person who checks may change it.

Example: the client was billed 100 ml. The site accepted 225 ml until 30/11. The button writes 125; the cumul becomes 225.

## 4. Where
Back `field/`: `SiteDayService` (writes), `SiteDayQuery` (list, form, Excel), `SiteDayStory` (one day), `SiteResourceService`, `SiteConditionService`, `SiteDayController` (`/api/site-days`); `subcontract/SiteWorkQuery`, `MarketQuery.site`.
Tables (V126): `site_day`, `site_day_line`, `site_resource`, `site_resource_rate`; `site_entry.asked_article_id`, `site_entry.contract_id`. V127: `site_condition`, `site_day_condition`, `site_resource.origin` and `supplier_id`, `site_day_line.fuel_litres` and `contract_id`.
Front `features/field/`: `days`, `day-form`, `day-rows`, `day-conditions`, `day-page`, `site-resources`, pages `/fiches` and `/fiches/:projectId/:day`.
Tests: `field/SiteDayTest`, `field/MachinesAndConditionsTest`, `site-day.spec.ts`, `day-conditions.spec.ts`, « the quantities of the site (T114) » in `market.spec.ts` and `subcontract.spec.ts`.

## 5. Not in this step
Names of workers and their pay (`RH`), the hire contract of a machine and its price, the stock of fuel, PDF of the day, photos kept without network, equal split of one line between two articles.
