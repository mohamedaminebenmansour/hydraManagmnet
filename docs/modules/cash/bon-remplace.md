# Spec — A corrected bon says which one it replaces (T37, lesson A6)

> Lesson: `docs/core/FIELD-LESSONS.md` A6. Decision **D178** (`39` §9.3). Written on the owner's words of 22/12/2026 (« do the 6 next step automatically and always
> as expert take best recommendation »): each choice is the recommended option, written here so the owner can change it.

## 1. Purpose
On real records a bon said « hours up to day 24 » and the whole month was paid. The paper and the bank did not agree, and nothing said why.

## 2. What already held, and what was missing
In HYDRA the bon reads its amount on the payment, so the two cannot differ (D143). Two holes were left: a refused request could be edited, and the refused bon then showed the
new amount; and a corrected payment had a new bon with no link to the old one, so two papers for one debt could both look good.

## 3. Rules
- **BR1 — A new bon, not a version 2.** The number changes. « BP-0012 v2 » would put two papers with one number on the site; the old paper would still look valid.
- **BR2 — No reason to type.** The reason is the one already written: the words of the refusal, else the reason of the « contre-passation », else the reason of the cancellation.
- **BR3 — Said everywhere the bon is read.** On the bon's card (approver included): old number, old amount, the change (« soit 50,000 TND de plus »), the reason. On the PDF. On the old
  bon: « Remplacé par ». In the Excel list: « Remplace le bon ».
- **BR4 — One bon is replaced once**, and only when it is cancelled. A living bon must be reversed first (`VOUCHER_ALIVE`, `VOUCHER_REPLACED`): otherwise one debt is paid twice.
- **BR5 — What was judged does not change.** The amount of a payment that has a bon is frozen by the database (`HYDRA:VOUCHER_AMOUNT`).
- **BR6 — « Refaire ce paiement »** on a cancelled bon opens the money form with the same values, dated today, and sends it for approval again. An approval is never copied.
- **BR7 — « Corriger » on a payment that is done** (T459), for who may reverse (`CASH_VOID`) and ask (`CASH_SUBMIT`): the reason, then the form opens with the same values. The wrong payment is reversed first, today, also when its month is closed.
  If the person stops there, « Refaire ce paiement » stays on the old page: nothing is lost, and no wrong money stays in the accounts.
- **BR8 — The link follows the right invoice.** A payment done again is proposed on the last correction of its invoice (`hydra_invoice_now`, CF4 of `docs/modules/purchase/corriger-une-facture.md`).
- **BR9 — A ticket of a relevé has no bon.** Its payment is corrected the same way, one time; the photo of the ticket follows and the new bon names the old payment.

Clicks (story `459-found-late`): payment or ticket, 3 clicks and 2 fields, in an open or a closed month. A request not yet approved: 4 clicks and 1 field, by its author.

## 4. Data, API, tests
V258: `cash_movement.redoes_id` (BR9).
V96: `payment_voucher.replaces_id`, `replace_reason` (both or none, written once). `GET /api/cash/vouchers/{id}` → `links`; `POST /api/cash/operations` → `redoes`.
Code: `cash/voucher/VoucherReplace`, `features/cash/voucher/voucher-card`, `features/cash/operation` (`?redo=`). Tests: `cash/operation/VoucherReplaceTest`, `operation.spec.ts`.

Click budget: finance, from the reversed payment to the request sent: 2 clicks.
