# The bank account of a transfer (T461)

A false RIB is the fraud that empties a company in one day: a message says « notre RIB a changé », somebody types it, the transfer leaves and never comes back.
The RIB of a third party (two people, never edited) is in `tiers.md` and V1.5. This page says what happens when a **transfer** goes to an account that is not sure.
Code: `cash/rib/AccountCheck.java`, SQL `hydra_account_doubt` and view `payment_account_waits` (V259), screen `features/cash/rib/payment-rib.component.ts`, tests `AccountCheckTest`, `AccountInTheSetsTest`.

- **CB-1 — Which payment.** Money that goes out, by `VIREMENT`, to a supplier or a subcontractor. Cash and cheques never. A line of the bank statement neither: the money is already gone.
- **CB-2 — What is not sure.** One of four: nobody validated a RIB (`NONE`); a new RIB waits for its validation (`WAITING`); the gérant typed it and validated it alone, without writing why (`OWN`);
  the RIB replaced another one less than **15 days** ago (`CHANGED`). The days are in the setting. A first RIB, typed by one person and validated by another, is sure.
- **CB-3 — A check like the others.** `PAY_ACCOUNT` in « Contrôles ». First day: a second person. Ready sets: small = a reason, medium and large = a second person. « Prévenir », « Bloquer » and « Ne rien dire » stay possible, with an amount.
- **CB-4 — The second person.** Anybody who may pay or validate a RIB, except who asked the payment and who typed one of the two accounts. They say how: the known number was called, the paper of the bank was seen, the third party said it in person.
  Who sends is not stopped. The gérant alone may pass, with a reason.
- **CB-5 — A reason.** In « Demander un motif », who sends writes it, and it speaks of the account of that moment.
- **CB-6 — The last moment decides.** HYDRA reads the account again when the money leaves, whatever the door (circuit, payment in a group, gérant). A check names the account it looked at, so a RIB changed after the check asks again.
  In « Demander un motif », the word written with the last yes is that second reason.
- **CB-7 — Who is told.** A line « virement : compte à vérifier » in « À faire ». Who already decides this payment is not told twice. The gérant gets the line when who decides may not check.
- **CB-8 — The two numbers.** The old and the new account are beside each other, the end in big letters. Who may not read a whole RIB sees « •••• 1234 ».
- **CB-9 — Kept.** `payment_account_check`: the doubt, the accounts, how, why, who, when, alone or not. Never changed, never deleted. It is also in « Contrôles passés » and in the history.

A company that asks a RIB for every transfer (`require_rib`) still gets its refusal when there is none.
A company that had chosen « Petite entreprise » before V259 gets « Demander un motif »; every other company gets the second person from the first day.
