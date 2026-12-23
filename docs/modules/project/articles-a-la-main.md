# Spec — articles changed by hand (T91)

> Decision **D218** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). The owner asked on 23/12/2026 how an article is added and deleted, and to « always make flexible things ». The recommended option was taken; each
> choice is written here so that it can be changed.

## 1. Purpose
An article comes from the bordereau: series, then articles. Until now one forgotten line meant importing the whole Excel again. Role that gains time: chef de projet. Page: chantier, tab « Bordereau ».

## 2. Rules
- **AM1 — The active bordereau never changes by itself.** A change asked on it goes in the newest draft that comes after it, or in a copy HYDRA makes at that moment. The person checks, then activates. Several changes share one draft.
- **AM2 — A series, and the next number proposed.** « 2.14 » after « 2.13 », « 101b » after « 101a »; nothing when it is not clear. The person can write another number, or a new series. The line goes at the end of its series, and takes
  the ouvrage of the series when there is only one.
- **AM3 — Lines copied from Excel** are read (n°, désignation, unité, quantité, prix), shown, corrected, then saved. All or none. 200 at once; a whole bordereau is imported.
- **AM4 — Provisional price.** The client has not signed it: the article can be chosen on site, in a cost, in a décompte, but its amount is outside the market (market, costs by lot, forecast base) until « Prix signé par le client ». A
  décompte with it gives a warning, never a refusal. A bill already issued keeps its price (MK11).
- **AM5 — Never used: removed. Used: never deleted.** Used = in a décompte, a site entry, a cost or a subcontract. The refusal says what is recorded. The old version keeps the line removed.
- **AM6 — Stop.** At once, in every version, with a reason. A stopped article is no longer offered for a site entry, a cost or a contract; what was done can still be billed, and a document that names it can still be saved. « Reprendre » undoes it.
- **AM7 — A quantity is not lowered below what is billed.** The décompte is corrected first.
- **AM8 — Avenant alert.** HYDRA compares the market with the first version that was active, in plus and in minus, and warns from a limit written on each chantier (20 % by default, empty = never). It does not block.
- **AM9** — A new Excel version comes from the client: its prices are no longer provisional. Its articles keep their identity (AR2) and their stop.

## 3. Data (V111)
`bordereau_line.provisional`, `add_reason` (`FORGOTTEN`, `AMENDMENT`, `NEW_PRICE`); `project_article.stopped_at`, `stopped_by`, `stop_reason`; `project.amendment_alert_rate`.
View `bordereau_article`: `amount` is null for a provisional price; new columns `provisional`, `stopped`.

## 4. API (`/api/projects/{id}/bordereau`)
| Address | Right | Says |
|---|---|---|
| `GET /versions/{v}/hand` | read the chantier | series and next number, marks of the lines, change of the market |
| `POST /hand/read` | change the bordereau | lines pasted from Excel, not saved |
| `POST /hand/add`, `/hand/remove`, `/hand/price` | change the bordereau | the version that received the change |
| `POST /articles/{a}/stop`, `/articles/{a}/resume` | change the bordereau | — |
| `PUT /limit` | change the bordereau | limit of AM8, null = never |

## 5. Screen
A bar above the lines: what the draft changes, the alert, « Ajouter un article ». « Ajouter » beside each series. « Ouvrir » on each line: what is recorded, price, « Retirer » or « Arrêter ». Click budget: one article = 2 clicks and the typing.

## 6. Tests
`project/article/ArticlePasteTest` (numbers and text alone), `ArticleHandTest` (market, costs, contract, rights, two companies), `bordereau-hand.spec.ts`.

## 7. Not in this step
Rights stay those of the bordereau: Achats cannot change it. Moving a line to another series. Split or join articles. Back-pricing bills issued at a provisional price: take the quantity back in the next décompte, then count it at the signed price.
