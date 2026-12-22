# Spec — Delivery notes on a payment (T37, lesson A4)

> Lesson: `docs/core/FIELD-LESSONS.md` A4. Decision **D173** (`39` §9.3). Written on the owner's words of 22/12/2026 (« make the 6 steps automatically and
> always take best action as expert »): each choice is the recommended option, written here so the owner can change it.

## 1. Purpose
« Same payee, same amount » gave many false alarms on real records: a quarry delivers the same lorry at the same price every week. It also missed the real double:
the same delivery paid with another amount, or paid once alone and once with its invoice. The number of the delivery note tells them apart.

## 2. Rules
- **BL1 — The payment names its deliveries.** « N° du bon de livraison », one or several separated by a comma (20 at most). Column `cash_movement.delivery_refs`,
  frozen once validated.
- **BL2 — Asked for materials and machine days** (nature « Matériel » or « Location ») paid without an invoice: the number, or the reason why there is none. For any other
  payment of a supplier without an invoice the field is shown, optional. An advance has no delivery yet: not asked. The server refuses the same thing as the form.
- **BL3 — One paper, several spellings.** « BL-0045 », « bl 45 », « N° 45 » are the same number. One function compares: `hydra_bl_key`.
- **BL4 — The number decides, not the amount.** Same supplier and same number in another living payment (paid, or waiting for a visa): said, with its amount, date and
  number. When both payments name their deliveries and none is common, « même montant » is no longer said. When one has no number, it still is.
- **BL5 — Paid alone, then with the invoice.** The delivery of a validated invoice is known (`facture.bl_id`): said when the delivery is paid alone, and when the invoice is
  paid after the delivery.
- **BL6 — Said, never blocked.** A delivery may be paid in two parts. The person who asks reads it in « Ce qui va se passer »; the person who approves reads it on the bon
  card, with « Sans numéro de bon de livraison » and its reason. The printed bon carries the numbers.

Second part (D182, 22/12/2026, « do the 6 next steps automatically, as expert take best recommendation »): the same number on the two other ways money leaves.

- **BL7 — On a ticket of a relevé de caisse**, for « Matériel » and « Location ». Asked, never required: a hardware shop gives no delivery note. The number is written on the
  payment when the relevé is validated. Another ticket being prepared with the same supplier and number is said too.
- **BL8 — The supplier of a ticket is a name written by hand.** It is compared with the third parties by the rule used everywhere (`hydra_party_name_key`), and only when exactly
  one has this name. None or two: « Numéro gardé, mais pas comparé », with the reason. HYDRA never guesses who it is.
- **BL9 — On a payment created from a bank line**, once the supplier is chosen (« Payé à »); a number without a supplier is refused. A proposal keeps both, and the second person reads
  the same warning before validating. Money received has no such field.

## 3. Rights
Reading the numbers: `CASH_READ` and the operation must be visible. The search looks only at payments the person may see: a double on a chantier hidden from the author
is seen by an approver with a wider view.

## 4. Address and migration
`GET /api/cash/movements/{id}/deliveries`; `deliveryRefs` in `POST /api/cash/operations` and `GET …/check`. Migration V94 (column, `hydra_bl_key`, view `facture_delivery_ref`).

Second part: `deliveryRefs` on the lines of `/api/cash/batches/{id}` and on `POST /api/bank/lines/{id}/create-movement`; `GET /api/bank/deliveries?partyId&refs` (`BANK_RECONCILE`).
Migration V99 (columns `cash_batch_line.delivery_refs`, `bank_line.proposed_delivery_refs`; functions `hydra_party_by_name`, `hydra_delivery_party`).

## 5. Example
800 TND paid for « BL-0045, BL 46 ». A request of 350 TND for « bl 45 » says: « Bon de livraison BL-0045 : déjà payé 800,000 TND le … ». A request of 800 TND for « BL-0047 »
says nothing.

## 6. Not covered
A ticket sent from the site: its number is typed at the office, on the relevé. A payment whose nature is left empty and whose payee is
not a supplier. Old payments: they have no number.
