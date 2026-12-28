# ROAD-10 — true words, nobody forgotten, one way to pay (28/12/2026)

> **The order of work is now `ROAD-11.md` (28/12/2026).** Steps 1 to 10 are merged; steps 11 to 20 are placed there. This page keeps their detail and the decisions D352, D353.
> Asked by the owner on 28/12/2026. Ten steps now, then ten steps later, with the test by three people in the middle.

## 1. Why these steps
Five reviews of the running application (27 and 28/12/2026) found few missing functions and many small lies: a request « Terminée » that is not
ordered, a payment that waits for a person who left, a door that leads nowhere, a refusal nobody understands. These come before any new page.

## 2. The steps
Status here is the only place that says it for the whole road; the detail of a task is in `TASKS.md`.

| Step | Task | What | Finished when | Status |
|---|---|---|---|---|
| 1 | T334 | **Nobody who left.** No new step to a closed account; a person who is there first | A payment asked after a departure reaches somebody, or says why not | done |
| 2 | T335 | **True words on a site request.** « Commande à valider », « Commandé », « Livré » | « Terminée » only when delivered or answered | done |
| 3 | T336 | **« Confier à… »** on a ticket; who has it on the phone list; the leave window gives the work to somebody | A ticket without a person gets one in two touches | done |
| 4 | T337 | **Fewer wrong doors.** « Lancer un processus » removed, empty requests closed, two types leave the choice of a new ticket | No « Demande à traiter » without a paper | done |
| 5 | T323 | **Price list import.** Best header, article on two rows, refusal without quantities | A two-row list keeps numbers, units, quantities | done |
| 6 | T338 | **Dinars or millimes?** One question, never a change by itself | `45500` typed for `45,500` is asked | done |
| 7 | T291 b | **One way to pay.** The two old addresses are removed | Every payment keeps the withholding tax | done |
| 8 | T297 | **Unit of the article, dates years ahead** | Refused on the server and beside the box | done |
| 9 | T303 | **Rights that match the work** | The gérant of a company already there accepts the change | done |
| 10 | T339 | **Two notices**: « C'est à vous », « Votre demande a une réponse » | Order, request, payment and ticket reach a device | done |
| 11 | T340 | Robot that types in the forms | Every form of the menu is filled and saved by the robot | later |
| 12 | T341 | Stock place for a new chantier, and « Créer cet article » inside an order | First delivery without calling the office | later |
| 13 | T325 | Starting money of the cash box | An empty box says what to do | later |
| — | **T231** | **Test with three people**: a site manager, a finance person, the owner of the company | Each does five tasks without help | later |
| 14 | T342 | What blocked them, nothing else | The same people do it again without help | later |
| 15 | T343 | « Voir » opens the order: supplier, lines, price | The approver decides without another page | later |
| 16 | T344 | One list of problem kinds, with « Fuite » | Same words on the ticket, the map and the voices | later |
| 17 | T345 | The journal shows before and after | Fewer lines with « — » | later |
| 18 | T292 | Cancel an accepted quantity | With a reason, never erased | later |
| 19 | T315 | One named checker, one count | The same number on the home page, the bell and the e-mail | later |
| 20 | T346 | Settings tell the truth; the morning e-mail proposed in « Mise en route » | A new company answers once | later |

## 3. How
- Two branches: `fix/road-10-a` (steps 1 to 5), then `fix/road-10-b` cut from it (steps 6 to 10). One commit per step, or more. **Merge the first one first.**
- For each step: a test that fails on the code of today, the smallest repair, the related tests, the application played on 1440 px and 390 px.
- No new module before T231 (ROAD-9 §4 stays true).

## 4. What was found and chosen
One paragraph per step, written when the step is finished.

**Step 1 (T334).** A new step goes to an active account; somebody who is there comes before somebody absent. When nobody of the role is left, « le travail est fait » is passed when a visa still comes after it, and written « Passé : personne n'a le rôle… ». When no visa comes after, or for the last step that pays, the gérant has it and reads why: money never leaves unseen. Steps already open are not moved here; step 3 gives them to somebody when a person leaves. Test `NobodyWhoLeftTest`.

**Step 2 (T335).** No later migration had replaced the view of V153, so V197 writes it again. The code `SERVE` stays until the end and a new column `stage` says « Commande à valider » or « Commandé »: every reader that asks « is it finished? » (evening, voices kept, « déjà demandé », the file of a chantier, the phone) becomes right without a change, and the buyer loses the line in « À faire » once the order is sent. « Livré le … » needs every line of the order to be received. An order closed before the end serves only what came, and the rest is to order again. Who serves may still end it with a word, for companies that do not write their deliveries. One old check of `SiteRequestTest` said that a confirmed order ends the request: it now continues until the delivery.

**Step 3 (T336).** The server already changed the person of a ticket; nothing on the page offered it, and it accepted somebody who had left or who does not see the chantier. Now « Confier à… » shows the people who may have it: two touches, and it is written in the timeline. It respects `TicketAccess`: given by the gérant, who made it, or who runs the chantier. On a phone the card of the list shows « Responsable ». The leave window counts open tickets and approvals; the gérant gives them to one person, each thing only to who may do it, and what is left stays counted. An approval is not given to the person who asked for it. Closing the account is never blocked by this work: the access can always be cut at once.

**Step 4 (T337).** « Lancer un processus » asked for a chantier and a kind, then sent a request with an invented number: the person who received it could open nothing. The page and its three links are gone; the old address opens « Processus ». V198 closes the empty requests still waiting, only those that belong to no payment, order, request, signalement, document or contract; the reason is on the request and in the journal; nothing is deleted. « Demande » and « Visa de document » are no longer offered for a new signalement; the server says which types are offered, still accepts all of them, and the old ones open as before. The choice shows « J'ai besoin de… ».

**Step 5 (T323).** The reader took the first row with two known words as the header, so a title « Appel d'offres N° … » beside « Sous détail de prix » lost every quantity. Now the best of the first 50 rows wins. An article on two rows keeps its number, unit, quantity and price. A header « Désignation et prix en lettres » no longer hides the price column. A file without any quantity is refused with a sentence, and nothing is stored. The reading of the workbook is now in `BordereauSheetReader`. The example file of the tests gives exactly the same 53 lines as before, compared cell by cell with the old code.

**Step 6 (T338).** The work of `chore/two-companies` (two commits, taken alone) is brought to the code of today, with a new task number. An amount far above what is usual here, that becomes usual when it is divided by 1,000, is asked: « Vouliez-vous dire 20 TND ? ». One press writes the other amount; nothing is changed or stopped by HYDRA. With no habit yet there is no question. The phone does not ask yet: the office sees the question when it answers.

**Step 7 (T291b).** The two old addresses are gone; an invoice, an advance and a cheque all leave by `/api/cash/operations`. No screen used them, and the phone (`hydra_v0`) never pays: it sends a ticket that the office accepts. That ticket did not look at the withholding: it now goes through the same calculation (`PaymentFacade`), and the person who accepts sees « Retenue à la source… La caisse a donné… » and can say « Sans retenue ». The tests of the old addresses moved and keep their checks. Left as they are: the draft addresses `POST` and `PUT /api/cash/movements`, which pay nobody.

**Step 8 (T297).** The server took « 6 barre » for an article counted in metres, and the stock added 6 metres. No declared rule says how many metres a bar has, so another unit is refused, with the unit to use, in a stock move, an order and a delivery; an empty unit takes the one of the article, and « ML » is « ml ». `stock/ItemUnit` is the only place that compares two units. The line of the order says it before the save. An order already confirmed in another unit is cancelled and made again. A payment dated more than six months ahead is refused where it is posted (`cash/movement/MoneyDay`), and the field says it; a draft keeps any date, a post-dated cheque stays possible, and money received is still only warned. Test `UnitAndDayTest`.

**Step 9 (T303).** **D352.** The chef de chantier could not open the plans and the magasinier could not file a delivery note. Now the sub-folders have their own usual people (`FolderDefaults.ALSO`, no row written): the rest of « Technique » and « Achat » stays closed, the prices too. A new company has it at once. In a company already there nothing opens until the gérant accepts: a line on the home page, the list of what would open, « Accepter » or « Garder mes accès ». « Peut déposer » is ticked for a person added to a chantier from now on; the people already there are not touched. Test `FolderEditionTest`: each role, two companies, the choice of the company and of a chantier.

**Step 10 (T339).** **D353.** Until now a device was told of a payment to decide and of a refusal; an order, a request and a signalement waited in silence, and nobody was told « yes ». Two notices are added: « C'est à vous » and « Votre demande a une réponse » (accepted, ordered, closed). Both are read from the step and from the last person who acted, so every circuit is told, also a new one. Payments keep their own words, « Un paiement attend votre décision ». PT1 to PT10 stay: no name, no amount, the hours of the company, ten minutes of quiet, never twice; only PT3 changed (`docs/modules/platform/prevenu.md`). A step or a signalement given later is new for the person who receives it. Test `TurnNoticeTest`.

## 5. Decisions
- **D352** — HYDRA may open a sub-folder to the role that works with it. A new company has it at once; a company already there only when its gérant accepts. A choice of the company or of a chantier always wins.
- **D353** — A person is told when a step, a request or a signalement reaches them, and when what they asked has its answer. The rule PT3 of `docs/modules/platform/prevenu.md` says it; the others do not change.
