# « Vouliez-vous dire 20 TND ? » (T338, ROAD-3 step 46)

In Tunisia people say prices in millimes: « 20 000 » is 20 dinars. Typed as it is said, it is a mistake of 1,000 times.

| Rule | What HYDRA does |
|---|---|
| MI1 | The amount is more than 5 times the largest usual one **and** divided by 1,000 it is usual again: HYDRA asks. A real large amount stays silent, because divided by 1,000 it is not usual either |
| MI2 | « Oui, 20 TND » writes the other amount. Nothing is ever stopped: this control only knows « prévenir » and « ne rien dire » |
| MI3 | **Usual** = the largest amount of the same kind: expenses accepted on this chantier (90 days, at least 5), payments of this box (90 days, 5), money sent to this box (180 days, 3), what a person receives by bank (1 year, 5). With fewer examples: the money the box should hold. Without it: no question. What was cancelled or corrected is not a habit |
| MI4 | « Entreprise », « Contrôles », « Dinars ou millimes »: off, or another number than 5 |
| MI5 | The same question where the amount is typed (« Bon de caisse », « Paiement », « Transfert ») and where the office answers a phone (« Saisies de terrain », « Demandes d'argent ») |

Changed from ROAD-3: the habit comes first and the money of the box second. A full box would hide the mistake.
Not said on an invoice (its amount is on the paper) and not on a payment **of** an invoice (HYDRA fills what is left to pay).
Who may not write on a chantier learns nothing about its amounts.

**As built**: `cash/UsualAmounts` (the arithmetic and the habits), `Control.THOUSAND`, `ControlGate.Point.instead`; `GET /api/field-entries/amount`; `/api/cash/operations/check` (`points`), `/api/cash/money-requests` (`points`); front `hydra-control-points` (`correct`). No table. **Tests**: `UsualAmountsTest`, `control-points.spec.ts`.
**Not done**: the question on the phone itself (`hydra_v0`, step 57).
