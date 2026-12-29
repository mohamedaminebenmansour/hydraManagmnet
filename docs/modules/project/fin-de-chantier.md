# The end of a chantier (T306)

> Close a chantier, open it again, delete one that was created by mistake.
> Back: `project/SiteEndService`, `SiteEndQuery`, migrations V211 and V215. Front: `projects/site-end.component.ts`. Tests: `SiteEndTest`, `site-end.spec.ts`.

| # | Rule |
|---|---|
| FC1 | **« Fin du chantier »** on the page of the chantier, for `PROJECT_WRITE`. It says what is not finished (orders, visas, signalements, requests, entries, deliveries, bills in draft). This does not stop the closing: a person decides. The state is no longer a field of « Modifier ». |
| FC2 | **Closed = no new work.** The database refuses, with one sentence (`SITE_CLOSED`, function `hydra_site_takes`), whatever page, phone or import writes: person of the team, ouvrage, bordereau, article, order (new, sent or approved), request, need, price request and offer, material approval, journal, week task, team, meeting, test, extra work, stop, contract, market, stock exit, signalement, map line and point, document and revision. |
| FC3 | **The money still due goes on**: payments, receipts, invoices, bills of an existing market, deliveries of an order already given, withdrawals of the retention, letters. The papers of « Administratif », « Achats » and « Finance » (codes `01…`, `05…`, `06…`) are accepted, V215: a letter, a delivery slip, a signed statement, an invoice. Plans, photos and tests are not. The pages of the money offer the closed chantiers, « PRJ-A (clôturé) » (`moneyCarriers`); the other lists do not. |
| FC4 | **A fact noted before the closing is kept**: a site entry noted at 10:00 on a phone without network and sent after a closing at 11:00 goes in (`captured_at` before `project.closed_at`), **with its photo, its voice, its problem and its team** (V215): the server says the hour of the phone for that save (`ChangeContext.notedAt`). A photo often waits for a Wi-Fi. |
| FC5 | **Open again**: `PROJECT_MANAGE` (the gérant by default), from the page of the chantier. The old way (`PUT /api/projects/{id}` with `ACTIF`) follows the same rule. |
| FC6 | **Delete only when nothing is written**: `PROJECT_MANAGE`, with a confirmation. HYDRA says what stops it (« 2 commandes, 1 document »). What the creation writes alone (folders, team, store, COMMUN) does not count, nor the box that HYDRA makes when somebody opens the money, while nobody holds it and nothing moved in it. `PROJECT_DELETED` stays in the journal with the name. |

**A new table with `project_id`**: add its words to `SiteEndQuery.WRITTEN` (a test refuses otherwise), and ask « is it new work? »: if yes, add the trigger `site_open` in its migration: `create trigger site_open after insert on my_table for each row execute function hydra_site_open()`.

Choices the owner may change: an order written before the closing can be cancelled, not sent nor approved; a delivery of an order already approved is still received; a chantier with a person in its team but nothing else can be deleted.
