# Spec — A wrong invoice is corrected (T459)

ROAD-16 step 19. Who: the person who writes the invoices (`INVOICE_WRITE`), alone. Budget: « Corriger », what was wrong, the right amount, « Remplacer la facture »: 2 clicks and 2 fields, and then the usual validation.

Before T459, an unpaid invoice was cancelled and typed again in full, and a paid one could not be corrected at all.

## Rules
- **CF1 — One act.** The right invoice is a new draft. The wrong one becomes « Annulée » in the same act: there is never a moment with two, or with none. An invoice is replaced one time; the right one can be replaced in its turn.
- **CF2 — Nothing is typed twice.** The form opens with everything of the wrong invoice: order, lines, taxes, dates. Its paper, who handed it in, its charge to a chantier and its machine follow. A tax that followed its rate still follows it.
- **CF3 — The old version is read.** Its page says what was wrong, who corrected it and when, with a link to the right one. The right one links to the old one.
- **CF4 — The money follows.** What was paid settles the right invoice, the oldest payment first, to the millime. The payment itself does not change: same amount, same bon, same day.
- **CF5 — Too much was paid.** What the right invoice does not need is a payment without an invoice: the account of the supplier shows it, and the next invoice or a refund uses it.
- **CF6 — What refuses, and says what to do.** A payment of this invoice that waits for its validation; an invoice with an « avoir »; an « avoir » itself; another supplier when it was paid; an invoice paid through the account of a subcontractor; withheld tax that no longer fits.
- **CF7 — A closed month.** The closed month does not reopen. The right invoice keeps the date of its paper, and the warning of a closed month is said as for any invoice.
- **CF8 — It is validated again.** The right invoice passes the same comparison and the same circuit as a new one.

## Code
`POST /api/factures/{id}/correct` `{ reason, invoice }`. Back `purchase/InvoiceCorrection`; V258 `facture.corrects_id`, `correct_reason`, function `hydra_invoice_now`. A payment that names the old invoice reads the last one with that function. Front `facture-form` (`?corrige=`), `invoice/invoice-again`. Tests `InvoiceCorrectionTest`, `invoice-again.spec.ts`, story `459-found-late`.
