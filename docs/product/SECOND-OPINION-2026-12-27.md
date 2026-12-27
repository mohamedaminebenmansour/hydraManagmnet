# Second opinion on HYDRA, 27/12/2026

An independent review of branch `feature/road-8-proof` (commit `36efee3`), asked by the owner. No product code was changed.
Order of the review: money, then rights, then site entries and proofs. Most serious first below.

**The verdict.** The money core is solid: the market and subcontract accounts lock their rows, and the lists of proofs hold. The weak place is **purchase and stock**: a double click can put the same delivery in stock twice. Correct steps T290 to T293 before the trial month.

**How to read it**
- **Tried** = I wrote a test, ran it against the real server code and a PostgreSQL 16 database, and saw the wrong result. **Not tried** = I only read the code.
- File paths start at `backend/src/main/java/tn/hydra/`. Line numbers are those of commit `36efee3`.
- All names and numbers are invented. The tests are not in this pull request: it holds only this document. Each correction must bring its own test, which fails first.
- The results about rights and approvals are given to the owner outside GitHub, as asked. They are not in this list.

## 1. The bugs at a glance
| # | Bug | Serious | Sure | Proof |
|---|---|---|---|---|
| 1 | A double click on « Réceptionner » puts the goods in stock twice | High | Very | Tried: 8 times out of 8 |
| 2 | An invoice is « paid » by money that came **in** | High | Very | Tried |
| 3 | The same order line twice in one delivery note goes over the order | High | Very | Tried |
| 4 | An order already received can be cancelled | High | Very | Tried |
| 5 | Two old payment addresses forget the withholding tax | High if used | Very | Tried |
| 6 | A wrong quantity already accepted can never be set to zero | High | Very | Tried |
| 7 | A payment keeps a voice message as its paper, or no paper | Medium-high | Very | Tried |
| 8 | A delivery note of one chantier changes the order of another | Medium-high | Very | Tried |
| 9 | Two exits at the same moment make the stock negative | Medium-high | Very | Tried: 5 times out of 8 |
| 10 | Money given back is not seen in the client and subcontractor accounts | Medium-high | High | Tried |
| 11 | The advance of the client is paid back twice after a correction | Medium | Very on the numbers | Tried |
| 12 | Pieces and metres are added together in stock | Medium | Very | Tried |
| 13 | The supplier of an invoice can become another one than its order | Medium | Very | Tried |
| 14 | A payment can carry a date three years ahead | Medium | Very | Tried |
| 15 | A cancelled receipt leaves its site entry « accepted » | Low-medium | High | Tried |
| 16 | The history of a cancelled order hides its state before | Low | Very | Tried |

## 2. Money, purchase and stock

### 1. A double click on « Réceptionner » puts the goods in stock twice
- **Where:** `purchase/BonLivraisonService.java:378` (`post`). The status is read without a lock, and the row has no version number.
- **How:** order 100, delivery note 100, send « Réceptionner » twice at the same moment (double click, slow network, two people).
- **Wrong result:** both are accepted. Eight notes of 100 gave 1 600 in stock instead of 800.
- **Fix:** lock the note at the start (`select … for update`), or change the status with `where status = 'DRAFT'` and stop when no row changed. Add a unique index, so that one line of a note makes only one stock movement. Look at the other actions of purchase in the same way: none of these tables has a version number.

### 2. An invoice is « paid » by money that came in
- **Where:** `cash/movement/MovementWriter.java:163` (`updateMovement`), and the view `payment_allocation_state` (migration `V70__invoice_payment.sql`).
- **How:** make a draft payment OUT of 700 on an invoice of 700. Change the draft into money IN. Post it.
- **Wrong result:** the bank received 700, and the invoice says « paid 700, left 0 ». The supplier is never paid.
- **Fix:** when a draft is no longer OUT, remove its link to the invoice and its withholding. The view must count only OUT. Add the same rule in the database.

### 3. The same order line twice in one delivery note goes over the order
- **Where:** `purchase/BonLivraisonService.java:595` (`checkHardCap`), called for each line at 332, 422 and 679.
- **How:** order 100. One note with two lines on the same order line, 80 and 80. Post it.
- **Wrong result:** accepted, 160 in stock for 100 ordered. Each line is compared only with notes already posted, never with the other line of the same note.
- **Fix:** add up the lines of the note by order line, then compare. Lock the order while checking: two notes posted together have the same hole (this second part: not tried).

### 4. An order already received can be cancelled
- **Where:** `purchase/PurchaseOrderService.java:465` (`cancel`). The action « Corriger » refuses this case; « Annuler » does not.
- **How:** order 100, receive 100, cancel the order.
- **Wrong result:** the order is « cancelled », the 100 stay in stock, and the invoice that comes has no living order to compare with.
- **Fix:** refuse when a posted note exists. Offer « close the rest » for what will not come.

### 5. Two old payment addresses forget the withholding tax
- **Where:** `cash/PaymentFacade.java`, behind `POST /api/cash/movements/submit-payment` and `POST /api/payables/{factureId}/pay` (`cash/payable/PayableController.java`).
- **How:** a supplier with a 1 % rule, an invoice of 2 000. Pay it by each of the three addresses.
- **Wrong result:** `/api/cash/operations` pays 1 980 and keeps 20 for the State: right. The two others pay 2 000 and keep nothing. They also skip the checks made before a payment.
- **How far it goes:** no screen calls these two addresses today. But a ticket accepted from the site uses the same code: whether it can miss a withholding is **not tried**.
- **Fix:** delete the two addresses. Make the site ticket go through the same door as every payment.

### 8. A delivery note of one chantier changes the order of another
- **Where:** `purchase/BonLivraisonService.java:665-679` and `421-433`. The order line is checked only when the note itself names an order.
- **How:** on chantier PRJ-A, a note **without** an order, with a line that names an order line of PRJ-B. Post it.
- **Wrong result:** the goods are in the store of PRJ-A, and the order of PRJ-B says « 40 received ».
- **Fix:** an order line is allowed only when the note names its order.

### 9. Two exits at the same moment make the stock negative
- **Where:** `stock/StockService.java:673` (`requireNonNegative`): it adds up, then writes, without a lock.
- **How:** 10 in stock, two exits of 10 at the same moment.
- **Wrong result:** both accepted 5 times out of 8: stock −10.
- **Fix:** one lock per article and place during the action (`pg_advisory_xact_lock`, already used elsewhere in HYDRA).

### 10. Money given back is not seen in the accounts
- **Where:** `market/MarketQuery.java:54` counts only IN. `subcontract/AccountQuery.java:253` counts only OUT.
- **How:** client billed 1 000, pays 1 500, SOC-A gives 500 back. Subcontractor receives 3 000 in advance and gives 3 000 back.
- **Wrong result:** the client account still says « received 1 500, 500 too much ». The subcontractor account still says « paid 3 000 », with a false alarm « above the limit ».
- **How sure:** the numbers are certain. A cancellation (« Contre-passer ») is counted well: only a real return of money is missed. The document of the module says nothing about this case.
- **Fix:** count the opposite movement of the same party on the same chantier as a minus, and show it on its own line.

### 11. The advance of the client is paid back twice after a correction
- **Where:** `market/Decompte.java:42-43`: the repayment of one décompte never goes below zero.
- **How:** advance to repay at 10 %. Bill 10 000 of work, take the 10 000 back in the next décompte, bill them again in the third.
- **Wrong result:** 1 000 + 0 + 1 000 = 2 000 repaid, for 10 000 of work. The client keeps 1 000 too early. The total advance is never passed, so it corrects itself at the end of the market.
- **Fix:** calculate the repayment on the cumulated work, then subtract what was already repaid. It may then be negative.

### 12. Pieces and metres are added together in stock
- **Where:** `stock/StockService.java:639`: any unit is accepted for a movement.
- **How:** an article in « ml »: enter 6 « barre », then 100 « ml ».
- **Wrong result:** 106 ml.
- **Fix:** refuse a unit that is not the one of the article, or convert with a factor written on the article.

### 13. The supplier of an invoice can become another one than its order
- **Where:** `purchase/FactureService.java:320-323` (change). The creation checks it at 208; the change does not.
- **How:** invoice made from an order of F-1. Change its supplier to F-2.
- **Wrong result:** accepted. The order is of F-1, the debt is to F-2.
- **Fix:** put the check in one method, used by both.

### 14. A payment can carry a date three years ahead
- **Where:** the creation of a payment in `cash/movement/MovementWriter.java`: no upper limit on the date.
- **How:** type 2029 instead of 2026.
- **Wrong result:** accepted and posted. The payment is missing from the month where the money left.
- **Fix:** refuse a date after today for a posted payment. A planned payment stays a draft.

### 16. The history of a cancelled order hides its state before
- **Where:** `purchase/PurchaseOrderService.java:483-487`: the status is changed first, then written in the history.
- **Wrong result:** the history always says « DRAFT/CONFIRMED ».
- **Fix:** keep the old status before the change.

## 3. Site entries and proofs

### 6. A wrong quantity already accepted can never be set to zero
- **Where:** `field/SiteEntryService.java:192` (`work`), `field/SiteEntryIntake.java:137` (`checkCorrection`), and the database rule `done_quantity > 0`.
- **How:** the office accepts 100 ml by mistake: a duplicate, or the wrong chantier. Then try to undo it.
- **Wrong result:** each way is refused. Refuse: « déjà vérifiée ». Correct with 0: « supérieurs à 0 ». Correct on the right chantier: not allowed. The 100 ml stay in the work done, and in the list of proofs of the next paper (road 8). The only way left is to type a tiny quantity, which is a false fact.
- **Fix:** an action « Annuler cette quantité » with a reason. It writes a correction of zero, never erases. The next attachement and décompte then take the quantity back, as they already do for a correction.

### 7. A payment keeps a voice message as its paper, or no paper
- **Where:** `field/SiteEntryService.java:228` (`lockPending`, takes the first file whatever it is) and `:188`; `field/SiteEntryFiles.java:56` (`add`).
- **How, a:** the phone sends a ticket with a voice and a photo, and the voice arrives first. Accept it.
- **Wrong result, a:** the only paper linked to the payment is the sound. The photo of the ticket is not linked. The same line gives its document to a delivery note.
- **How, b:** accept a ticket before its photo has arrived (« files coming »). The photo arrives after.
- **Wrong result, b:** the photo is on the entry, and the payment has no paper for ever.
- **Fix:** link **all** photos and PDF, never a voice. When a file comes after the decision, link it to what the entry became.

### 15. A cancelled receipt leaves its site entry « accepted »
- **Where:** `field/SiteEntryIntake.java:137`, and the cancellation of a delivery note.
- **How:** accept a delivery from the site, then cancel the note because the store was wrong.
- **Wrong result:** the entry says « accepted » and points to a cancelled note. It cannot be corrected, so the photo must be sent again as a new entry. An invoice paper whose invoice is cancelled seems to have the same problem (not tried).
- **Fix:** when the result is cancelled, put the entry back in « à vérifier », with a line in the history.

### What held
- Fifty entries, the same entry sent ten times at once, a damaged file: right.
- The same ticket accepted by two people at the same moment: one accepted, 6 times out of 6.
- Road 8: one metre is in one attachement and in one décompte; a validated list does not change; a décompte taken back frees its metres; a correction is said in the next paper.
- Two payments from one box at the same moment: the box never went under zero, 6 times out of 6.
- A décompte with another one after it cannot be taken back.

## 4. Dead code
Checked by searching the whole repository for each name.

| What | Why |
|---|---|
| `POST /api/cash/movements/submit-payment`, `POST /api/payables/{factureId}/pay` | No screen calls them (bug 5) |
| `cash/PaymentMethod.java` | Used nowhere; its own comment waits for a « step 2 » |
| `document/repository/ProjectRepository.java` | Used nowhere |
| `findMovementIdForProcess` in `cash/CashService.java` and `cash/movement/MovementApproval.java` | Called only by each other |
| Payment circuit model `FINANCE_ONLY` (migration V39) | Named only in its migration; a company circuit replaced it |
| `frontend/src/app/update_routes.py` | A script with a path of one PC, inside the application |

## 5. Duplicates
| What | Where | Do |
|---|---|---|
| The same rights helpers (`hasPermission`, `requirePermission`, `isProjectMember`, `requireProjectVisible`, `assertDocumentAccessible`) | `PurchaseOrderService`, `BonLivraisonService`, `FactureService`, `StockService` | One class `PurchaseAccess`, like `SubcontractAccess` |
| An amount written in words: about 25 methods `tnd`, `money`, `fmt` | cash, market, subcontract, withholding, letter, period | One class in `common` |
| « Who is signed in » | 47 classes | One small component |
| JSON written by hand for the history | 29 classes | Give a map to `EventLogService`, which writes the JSON |
| Three ways to pay an invoice, three ways to write a posted movement | `cash/operation`, `cash/PaymentFacade`, `cash/payable`; `cash/bank`, `cash/count`, `cash/movement` | One door, with all the checks |
| Six classes above 800 lines, the limit of the project | `StockService` 1 111, `TicketService` 1 052, `BordereauImportService` 1 048, `PurchaseOrderService` 874, `UserService` 869, `ControleExcelReader` 826 | Cut them when a bug makes you open them, not before |

## 6. Features to remove or stop
1. The two old payment addresses (bug 5).
2. Free text for the unit of a stock movement. The article already has its unit.
3. No new module before bugs 1 to 7 are corrected. The last roads added places, voices and proofs; purchase and stock, which feed them, did not get the same care.

## 7. Proposed tasks
Numbers are free at the time of writing (last used: T289). The owner decides. One task, one branch, one test that fails first.

| Order | Task | Bugs |
|---|---|---|
| T290 | Lock and count well in purchase and stock | 1, 3, 9 |
| T291 | Money in never pays an invoice; one single door to pay | 2, 5 |
| T292 | « Annuler cette quantité » on an accepted site entry | 6 |
| T293 | Every photo of the site follows the payment and the receipt | 7, 15 |
| T294 | Orders: no cancel after receipt, no line of another order, same supplier | 4, 8, 13, 16 |
| T295 | Money given back is counted for the client and the subcontractor | 10 |
| T296 | Repayment of the advance on the cumulated work | 11 |
| T297 | One unit per article; no posted payment in the future | 12, 14 |
| T298 | Remove the dead code of section 4 | |
| T299 | One class for rights in purchase, one for amounts in words | |

## 8. What this review did not do
- Read the code of the screens page by page. Only the calls to the server were searched.
- Read every module: tender files, letters, quality, machines and the import of Excel files were not reviewed in depth.
- Run the phone application, or a real phone.
- Measure speed.
- Check the tax rates. An accountant must confirm them.
