# A paper becomes something (T148, D267, D268, V147)

One photo leads to one invoice, one delivery, a filed paper, or a refusal with its reason. The person who sent it sees which one.
It is step 1 of the money plan (D267, `docs/core/MONEY-PLAN.md`, on branch `docs/design-plan` until it is merged): the paper enters HYDRA once, by the person who has it in hand.

## 1. Rules
- **PA1: handing in moves nothing.** No debt, no stock, no payment. A photo is asked; everything else is optional.
- **PA2: a paper of an invoice is never only « classé ».** It becomes an invoice, it joins one already typed, or it is refused. The same for a delivery. Only « Autre papier » is filed.
- **PA3: the wrong kind is changed, not refused.** « Ce n'est pas le bon type » gives the paper to the person who can use it; the history keeps the change. Only while the paper waits.
- **PA4: a cancelled invoice or delivery gives its papers back** (trigger `hydra_paper_back`): they wait again, nobody photographs them a second time.
- **PA5: same supplier, same number: the photo joins the first invoice**, in one press. The first proof of the invoice stays; the second is found on the page of its paper.
- **PA6: the invoice stays a draft.** Comparison, validation and payment are those of every invoice. The invoice, its link and the decision are one transaction.
- **PA7: the sender reads the number and the state, never an amount.** The photo of an invoice shows prices: it is seen by who sent it and by who has `INVOICE_READ`.
- **PA8: salaries, CNSS and taxes do not enter here.** The form says so. They wait for the private access of the money plan, step 4.
- **PA9: the photos and the PDF follow the money, all of them, never a voice** (T293, `field/EntryPapers`). The first one is the paper of the payment, of the receipt or of the invoice; the others stay beside it.
  A photo that arrives after the decision, because the network was bad, is added. It never takes the place of a paper already there. The relevé of the box does the same.
- **PA10: a cancelled receipt gives its entry back** (T293, V204): a delivery written by the site is « à vérifier » again, like a paper (PA4). The history keeps the first decision.

## 2. Who
| Act | Right |
|---|---|
| Hand in a paper, see one's own papers | `PAPER_SEND`, on one's chantiers (no need of the right to add documents) |
| Invoice: create, join, refuse | `FIELD_CHECK` + `INVOICE_WRITE` |
| Delivery: receive, join, refuse | `FIELD_CHECK` + `STOCK_MOVE`, member of the chantier |
| Other paper: file, refuse; change the kind | `FIELD_CHECK` (and the right of the present kind) |

By default `PAPER_SEND` is given to each role that has `FIELD_CREATE`, and to quality, HSE, document control and direction. The company changes it in « Rôles et accès ». Not given: outside accountant, subcontractor.

## 3. Where
- Table: `site_entry` (`kind = 'PAPER'`, `paper_kind`, `facture_id`, `bl_id`). Several papers may show one invoice.
- Back: `field/PaperBecomes` (what it becomes), `SiteEntryService` (the decision), `purchase/FactureService.create` (unchanged). `POST /api/field-entries/{id}/accept` takes `paper: {invoice | factureId | blId}` or `reception`; `POST /{id}/paper-kind`; `GET /of-invoice/{factureId}`.
- Front: tile « Déposer un papier » (`home-acts.ts`), `/terrain?nouveau=PAPER`, `/terrain/:id` (`paper-choices.component.ts`), `/stock/factures/new?paper=<id>` (photo beside the form), « Venu du papier… » on the invoice.
- Phone: `POST /api/mobile/entries` accepts a paper from who has `PAPER_SEND`; `result` says « Facture … » or « Livraison … ».
- Tests: `field/PaperToInvoiceTest`, `field/EntryPapersTest`, `field.spec.ts`, `invoice.spec.ts`, `home.spec.ts`.

## 4. Open
- The button of the phone app (`hydra_v0`) for quality, HSE and direction: the server is ready.
- Document control hands papers in and does not file them: it has no `FIELD_CHECK`. A company that wants it gives the right.
- Papers filed before V147 stay « classé »: nobody knows any more what they became.
- No automatic reading of the photo (D160).
