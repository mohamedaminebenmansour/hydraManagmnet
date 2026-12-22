# Module « Deux preuves » (`check`) — the controls engine (T38)

> Study: `docs/plan-metier/53-ROLES-PROBLEMES-ALERTES-VALIDATION.md` §5 and §7. Decision **D174** (`39` §9.3). Written on the owner's words of 22/12/2026 (« make the
> 6 steps automatically and always take best action as expert »): each choice is the recommended option, written here so the owner can change it. **S1, S2 and S3 built** (S3: `feature/checks-month`, V98, D181); one part of S3 left, see §11.

## 1. Purpose
Say, for one fact, what two different records of HYDRA say, side by side, and who must settle the difference. The owner already works this way in Excel (« Preuve 1 / Preuve 2 »).
A control is worth building only if its two sides are **typed by different persons or come from different papers**. Two sums of the same table always agree and prove nothing.

## 2. What changes against the study, and why
| Study `53` §7 | This spec | Why |
|---|---|---|
| A run « opens or updates an alert », stored | Calculated at each reading; only the **decision** of a person is stored | D159: repaired = gone. A stored alert goes stale and needs a second program to close it |
| Runs on events | No run on events | Calculated on reading, the result is already up to date. Events would add a queue to watch for nothing |
| Control as data, « a named query from an allow-list » | A control is **one Java class** with one fixed SQL per side; only its settings are data | A query name in a table that must match a query in the code is code with one more way to break. The compiler and a test check a class |
| Package `tn.hydra.control` | Package `tn.hydra.check` | One letter away from `tn.hydra.controle` (Excel archive): sure mistakes, for people and for AIs |
| W-10 « décompte ≠ account invoiced » | Kept only as paid against due | In HYDRA both come from the same lines (ST1): they cannot differ. The paper of the subcontractor against our account needs his amount typed first (§11 S3) |
| W-16 open advance more than N days | Not built again | Exists: alert `ADVANCE` (T29) and « Avances ouvertes » (T25). Only the **ceiling** per person is new |
| W-13 same amount, same beneficiary, 30 days | By delivery number first (D173) | Lesson A4: the amount alone gave many false alarms |

## 3. Roles and routines
| Role | Weekly | Monthly |
|---|---|---|
| Finance | « Deux preuves » filtered on « Pour moi »: open, settle or decide with a reason | Before the close: nothing red left |
| Gérant | Red lines on the home page | Reads the decisions of the month and who took them |

## 4. Permissions
No new right. A control names the right its proofs already ask for; a person without it does not see the control, not even its count. Settings: `ORG_SETTINGS`.
A decision: the gérant, the responsible person of the control or, when none is chosen, who validates payments (`CASH_POST`); **never the person who made the
operation in question**, except when nobody else in the company could decide. Without this exception a company of one person could never close a line, and would learn to ignore the page.

## 5. Records
- `check_setting` (org, code, active, limit, responsible user): only what a company changed, as `money_alert_setting`.
- `check_decision` (org, code, key, gap at that time, fingerprint of both proofs, reason 3–300, by, at, cancelled by/at): never edited, never deleted; a new decision is a new line.
- `check_month` (org, month, code, lines, open, decided, total gap): the picture taken when a month is closed (DC7). The only stored result, because a closed month must not change its story.

Every table: `org_id`, row security, change history. Money `numeric(18,3)`.

## 6. Rules
- **DC1 Shape.** Control = code, question in French, side A, side B, rule (`=`, `A ≤ B`, `A ≥ B`), tolerance, level, right, responsible. A line = key, label, amount A, amount B, gap, proofs of
  A, proofs of B. A proof = kind, id, number, date, amount, and the link to its page.
- **DC2 Three answers.** « D'accord », « Écart », « **Pas de preuve** ». A missing side is never counted as zero and never as agreement.
- **DC3 Exact.** Amounts to the millime, no approximate match of texts. The rule is printed under the result (D160).
- **DC4 One source.** A side reads the query of the module that owns the figure (`Account.of`, `AdvanceQuery`, `money_flow`…). Never a second SQL for a figure already on a page.
- **DC5 Decision.** « Accepté » with a reason hides the line from the home page and keeps it on the page. It comes back when the gap grows **or when a proof changes** (fingerprint).
  Before it is written the server reads the line again: if the gap is not the one the person read, the decision is refused.
- **DC6 Not a second alarm.** A fact is said in one place: what T29 already says stays an alert and is not a control.
- **DC7 Month.** « Valider le mois » (`MonthChecks`) lists the open red lines of the month as a **warning**; a company may make a control blocking (« Régler »; the gérant still
  goes on with a reason). The picture is stored at the close of the **company** month, not of a chantier. It counts all the money of the company, whoever closes; a person who does not see all of it reads a
  number of gaps without amount nor name. A month opened again and closed again has a second picture; the first one stays (`check_month`, never edited, never deleted).
- **DC8 Quiet at the start.** A new control starts from the first day of the current month, except in « Tout l'historique ». Hundreds of old lines on the first day would teach people to ignore the page.
  The number of older gaps is always written on the control, so nobody believes there is none. A line belongs to the month of its last payment.
- **DC9 Fast.** 200 lines at most per control on the page, worst first, with the real count and total. The home page asks for counts only.

## 7. The first controls
| Code | Question | Side A | Side B | Rule | Default |
|---|---|---|---|---|---|
| `ST_PAID` (W-10) | Avons-nous payé un sous-traitant plus que son travail ? | Due on validated attachments + advance cap of the contract | Paid + in circuit | A ≥ B | red, 0 |
| `DOUBLE_PAY` (W-13) | La même livraison est-elle payée deux fois ? | The delivery or its invoice, amount | Living payments that name it (`hydra_bl_key`) | A ≥ B | red, 0 |
| `TWO_PERSONS` (W-14) | Un gros paiement a-t-il été vu par deux personnes ? | Amount the persons cover: the limit for one person, any amount for two | Amount paid | A ≥ B | red, 5 000 TND |
| `ADVANCE_CAP` (W-16) | Une personne garde-t-elle trop d'avances ? | Ceiling per person | Open advances (`AdvanceQuery`) | A ≥ B | orange, 1 000 TND |

Details that decide if they are right:
- **ST_PAID** is one line per contract and reads `Account.Lines` (state « Trop payé »): the same sentence as the page of the contract.
- **DOUBLE_PAY** needs V94. Only a **validated invoice** gives the amount of a delivery (net to pay, withholding taken off). A price written on the delivery is HT and a payment is TTC:
  comparing them would show a false gap of the VAT. A delivery without an invoice is « Pas de preuve » with its payments listed, not a gap.
  Deliveries and payments that touch each other are **one group**: one payment of 900 for two deliveries of 400 and 500 is compared with 900, not twice with 900 (`DeliveryGroups`).
  Payments of material or machine days without any number are counted below the list, not shown as doubles. Known limit: a supplier who starts his numbers again each year may put two
  deliveries in one group; the two papers and their dates are shown, and the gap will be accepted with a reason (S2).
- **TWO_PERSONS** counts different persons among the author, who validated, `process_step_instance.completed_by` and `process_step_approval`. Both sides are money, so the gap (what one
  person paid above the limit) can be added up. It looks **after** the payment, only at payments above the limit; the visa rules stay what stops it before. A company whose gérant works
  alone switches it off in one click: a control nobody can pass is noise.
- **ADVANCE_CAP**: a subcontractor is not counted here, his cap is in his contract (ST10). An open advance is today's situation: it has no month and stays until it is justified.
- One responsible person per **control**, not per line: the filter « Pour moi » would hide or show everything, so the page says « Suivi par … » and the home line goes to that person.

Example `ST_PAID`: due 42 000,000, cap 5 000,000, so A = 47 000,000. Paid 44 000,000, in circuit 4 500,000, so B = 48 500,000. Gap 1 500,000, red.
Example `DOUBLE_PAY`: invoice of delivery BL-0045, 800,000. Payments 800,000 (12/12) and 350,000 (20/12), so B = 1 150,000. Gap 350,000, red.

## 8. Screens
Page `/deux-preuves`, under « Plus » of the place « Argent » (opened weekly, the four main tabs stay). Entry also from the home card « À surveiller » and from « Valider le mois ».
1. Top: one sentence per control with its count (« 2 sous-traitants payés au-delà de leur travail, 3 100,000 TND »). A control without a gap says « D'accord » and the number of lines checked:
   an empty page must be told apart from a control that did not look.
2. A control opened: table (label, preuve 1, preuve 2, écart, depuis, responsable, état), filters Pour moi / Tout, chantier, period, state; total of the filtered rows; « Exporter Excel ».
3. A line opened: two columns, « Preuve 1 » and « Preuve 2 », each document with its number, date, amount and link; the rule in words; « Accepter l'écart » with the reason. On a phone the two
   columns follow each other.
4. « Régler » (`ORG_SETTINGS`): on or off, limit, responsible person.

Click budget: finance, from home to both papers of a gap: 2 clicks. Decide: 2 more.

## 9. Address
`GET /api/checks` (counts), `GET /api/checks/{code}` (lines, filters, page), `GET /api/checks/{code}/line?key=` (both proofs), `GET /api/checks/{code}/export`, `POST /api/checks/{code}/decisions`, `DELETE /api/checks/decisions/{id}` (cancels, keeps the
line), `GET` and `PUT /api/checks/settings`.

## 10. Links
Reads `cash`, `subcontract`, `purchase`, `process`. Nobody reads it except the home page and `period`. It writes no money and changes no document. The Excel archive module (`controle`) is not
touched: its own rules and line ids stay as they are; running these controls on imported data is a later question, after its data can be keyed the same way.

## 11. Steps
| # | Branch | Content | Migration | Tests |
|---|---|---|---|---|
| S1 | `feature/checks-base` | Engine, page, `ST_PAID` and `DOUBLE_PAY`, Excel | none | Both examples to the millime; « Pas de preuve »; another company and a hidden chantier see nothing; page and contract give the same figure |
| S2 | `feature/checks-decisions` | Decisions, settings, home card, `TWO_PERSONS`, `ADVANCE_CAP` | next free number | A decision comes back when the gap grows and when a proof changes; the author cannot decide on his own operation; 1 person seen twice is 1 person |
| S3 | `feature/checks-month` | Month close, picture: **built**. Left: amount of the subcontractor's own paper against our account (W-10, first half): it needs a new field on the attachment, so its own branch | next free number | The picture does not move after the close |

Later, one class each: W-04 to W-08 (T41), W-11, W-12, W-15, W-17 to W-20. A control enters only with its two independent proofs named (§1).

## 12. Acceptance (owner, by hand)
1. Pay a subcontractor beyond his work and his cap: one red line, two columns, the same amount as on his page. Validate one more attachment: the line is gone without any click.
2. Pay the same delivery twice: one line with both payments. Reverse one: gone.
3. Accept a gap with a reason: it leaves the home page. Make one more payment: it is back.
4. Close the month: the page of the month shows how many gaps were open and who accepted which.

## 13. Open questions
- `53` Q-53-3: above which amount are two persons needed, and is it the same for cash and bank? Until answered: 5 000 TND for both, a setting.
- Ceiling of advances per person: 1 000 TND until answered, a setting.
