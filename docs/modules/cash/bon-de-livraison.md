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

## 3. Rights
Reading the numbers: `CASH_READ` and the operation must be visible. The search looks only at payments the person may see: a double on a chantier hidden from the author
is seen by an approver with a wider view.

## 4. Address and migration
`GET /api/cash/movements/{id}/deliveries`; `deliveryRefs` in `POST /api/cash/operations` and `GET …/check`. Migration V94 (column, `hydra_bl_key`, view `facture_delivery_ref`).

## 5. Example
800 TND paid for « BL-0045, BL 46 ». A request of 350 TND for « bl 45 » says: « Bon de livraison BL-0045 : déjà payé 800,000 TND le … ». A request of 800 TND for « BL-0047 »
says nothing.

## 6. Not covered
Payments that do not come from the one form (tickets of a relevé de caisse, a payment created from a bank line). A payment whose nature is left empty and whose payee is
not a supplier. Old payments: they have no number.
