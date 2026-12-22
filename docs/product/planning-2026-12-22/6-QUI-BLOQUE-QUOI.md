# 6. « Qui bloque quoi »: short specification

22/12/2026. **Built** (task T60, D196): the rules in force are in `docs/modules/process/qui-bloque.md`; this page is the proposal, kept as it was. All names and figures are invented.

« Qui bloque quoi » gives the gérant one page with every item that is waiting, the person who must act, and for how many days.
Nobody types anything more: HYDRA already holds the data.

## The need

Today, the gérant's « Mes actions » mixes decisions that are truly theirs with visas that a colleague should give.
It shows the step and the date, never the name of the person. Some waiting work is missing completely, such as cash that a site
manager has not confirmed or a box that was not counted.

So the gérant cannot answer two simple questions: *who should I call this morning?* and *is something stuck because nobody can act on it?*

## What the page shows

One line per person, the longest wait first.

| Qui | En attente | En retard | Le plus ancien | Argent concerné (TND) |
|---|---|---|---|---|
| Personne ne peut agir | 1 | 1 | 9 jours | 4 200,000 |
| Sami (contrôle) | 6 | 3 | 8 jours | 31 450,000 |
| Contrôle : Sami ou Leila | 2 | 0 | 2 jours | 1 900,000 |
| Vous | 3 | 0 | 1 jour | 52 000,000 |

A click on a person opens their items: what it is, the site, the amount, « Depuis », the reason for the delay.
A click on an item opens the page that already exists for it.

- **First line in red**: « Personne ne peut agir ». No active person has the right role on that site, or the only one made the request. The link leads to the site's team.
- **Filters**: site, type of item, late only. Paging, totals and « Exporter Excel » as on every list.
- **« Copier le message »** prepares a short polite text to paste into WhatsApp. HYDRA sends nothing by itself.
- **Home page**: one line, « 4 éléments en retard, dont 1 que personne ne peut traiter ». One click to the names, two to the items.

## Rules

1. **One definition.** The page reads the same items as « Mes actions ». An item leaves both at the same moment.
2. **A named person first.** If the step names someone, it is that person. If they are absent or inactive and have a substitute, it is the substitute.
3. **Otherwise, who may act.** One person: their name. Several: the role and the names, counted once as a shared line, never once per person.
4. **Never the requester.** Nobody approves their own request (D135), so the requester never blocks their own visa.
5. **« Vous »** counts an item only when it is assigned to the gérant or to their role, although the gérant may act on almost everything.
6. **« En retard »** follows the delays below. The page never invents one.
7. **Facts, not marks.** No score, no ranking over time, no history per person. A long wait may be the fault of a missing paper.
8. **Only the gérant** sees the page in the first version.

### Who and when, by type of item

These delays were read in the code on 22/12/2026.

| Item | Who must act | Late after |
|---|---|---|
| Payment, order or ticket visa | Person or role of the step | The delay set on the step, if any |
| Cash sent, not confirmed | Holder of the receiving box | 2 days |
| Surprise count | Person asked | 2 days |
| Regular count | Holder of the box | One more full period |
| Count or handover to sign | Holder, or new holder | 2 days |
| Cash gap to decide | Who may decide gaps (`CASH_GAP_DECIDE`), never the holder | 7 days |
| Supplier's RIB to approve | Who may approve RIBs (`RIB_APPROVE`), never who proposed it | 2 days |
| Site entry to check | Who may check it on that site | 2 days |
| Bank line not explained | Who closes the month (`PERIOD_CLOSE`) | Listed after 90 days, always late |
| Bank operation to check or approve | A second person with the right | No delay today |
| Refused payment or order to correct | The person who asked | No delay today |

A new case reached `main` the same day: a box whose holder has no account any more (`BOX_LEFT`, T37 A11, on the home page).
It belongs under « Personne ne peut agir ». Check the list again in the code before building.

## What exists and what to add

**Already there**: the items and most delays (`process/MyActionsSql`), roles per site, absences and substitutes, the shared list.
The « Règles » tab of a site loads its pending visas with the person and the days (`/api/projects/{id}/pending-approvals`), for one site and visas only.

**To add**

- One read-only query for the whole company, returning each waiting item with the people who may act. It shares its conditions with `MyActionsSql`; otherwise the two pages will disagree one day.
- One page, `/qui-bloque`, open to the gérant only.
- One line on the gérant's home page.

No new table, no new right, no change to any payment or visa. One branch in two steps: the query with its tests, then the page.

**Main risk**: `MyActionsSql` is written for one person at a time. Its conditions must move to a shared place without changing « Mes actions ».
The tests of T46 (`ApprovalLifeTest`, `PaymentLifeTest`) must pass unchanged. Wait until the split of `ProcessService` (T14) is finished.

## How we check it

1. A payment waits for Sami: it is under Sami, not under « Vous ».
2. Sami is absent with Leila as substitute: the payment moves to Leila.
3. Two people hold the role: one shared line, and the total counts the payment once.
4. The only person with the role made the request: « Personne ne peut agir ».
5. Someone approves the payment: it leaves this page and « Mes actions » together.
6. A colleague who is not the gérant opens the address: access refused.
7. For each person, the items under their name are also in their own « Mes actions ».

## Not in the first version

People outside the company (late suppliers, clients who have not paid), automatic reminders, a view for project managers.

## Choices for the owner

| Question | Recommendation |
|---|---|
| Who sees the page? | The gérant only, then project managers for their own sites after the trial |
| Which delay for the two types that have none? | 2 days for a bank operation, 7 days for a refused request. This also changes « Mes actions » |
| When do we build it? | Before the trial, so the trial shows where work gets stuck. The road of `TASKS.md` puts new ideas in stage 4 (after the trial), so this needs the owner's word |
