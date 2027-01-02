# Spec — « Contrôles »: what HYDRA does before an action (T96, T97, T103, T120)

> Decision **D229** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Owner's words of 23/12/2026: « make it flexible if something can change », « code only what you are sure of ». Each value of the first day is the recommended one and is
> changed on a screen. Used by `docs/modules/market/preuves-avant-facturation.md`, `docs/modules/subcontract/contrat-signe.md`, `docs/modules/purchase/controles-commande.md`. Questions left: `52` part W.

## 1. Purpose
A company loses money when a bill, a subcontractor's work or an order leaves too early. But each company is strict in its own way. So the **facts** are found by the module, and **what happens** is a setting of the gérant.

## 2. Rules
- **CT1 — One list of controls.** The controls are in eight groups: before a bill, before a subcontractor's work is validated, orders and deliveries, before the invoice of a supplier is validated (T124, D253), before a payment is sent, before an entry of the site is accepted (payment and site: T120, D249), before the month closes (T42, D306; T41, D309), and what is said before a chantier stops (T385, `trois-alertes.md`: two that only warn). The list is in the code (`guard/Control`), the settings are in the company.
- **CT2 — Four modes, and an amount.** « Ne rien dire », « Prévenir », « Demander un motif », « Bloquer ». « À partir de »: under this amount the control says nothing. It is shown only for a control that finds an amount in dinars (T346): `Control.WITHOUT_AMOUNT` names the others, and `ControlAmountTest` reads the modules to keep that list true. Some have one limit more (%, days).
  First day: everything warns; only « celui qui est payé certifie » blocks; « commande sans visa » starts at 1 000 TND. What is almost always a typing mistake asks a reason: a quantity 20 % above the bordereau (bill or site), a cheque number already used on the account.
- **CT3 — Said before, decided at the action.** The screen shows the points before the button. The server checks again inside the transaction of the action: a block refuses, a missing reason refuses, and nothing is half done.
- **CT4 — Who went on is kept.** Each control passed is written with the person, the day, the message and the reason. Never changed, never deleted. The gérant reads the list on the same page.
- **CT5 — Short lists.** The tests (with the words that propose them) and the clauses of a subcontract belong to the company: add, rename, « Retirer », « Remettre ». Nothing is deleted, because old papers use them.
- **CT6 — Rights.** Settings, lists and the list of CT4: `ORG_SETTINGS`. Everybody sees the points of the action they may do.

- **CT7 — The same point is read by the person who approves (T120).** What a check said of a payment, and the reason given, are written on the approval page under « HYDRA a signalé avant l'envoi ».

| T120 | Default | Says |
|---|---|---|
| `PAY_SAME` | warn, 7 days | same person, same amount, some days apart |
| `PAY_CHEQUE` | reason | the number of the cheque is already used on this account, for another person or another day (one cheque for several invoices of one person on one day is normal) |
| `PAY_PAPER` | warn | the number of the paper voucher is already used: on the same chantier always, on another one only for the same person or the same amount. Never a refusal: two chantiers may each have a voucher 63 |
| `PAY_ENDED_PAPER` (T410) | warn, or a reason, never a block | a paper of this supplier or of this subcontractor ended before the day of the payment (« Papiers à renouveler », DP10) |
| `PAY_CASH` | warn | cash above the limit of « Alertes » |
| `PAY_OVER_DUE` (T431) | warn | a subcontractor: more than what is left due to him on his account. When the amount is exactly 10, 100 or 1 000 times what is left, the question « Vouliez-vous dire … ? » comes first |
| `PAY_NO_PAPER` (T431) | warn | no paper at all with the request: no file, no invoice, no number |
| `PAY_ACCOUNT` (T461) | second person | a transfer to an account that nobody else validated, or changed less than 15 days ago (`docs/modules/cash/compte-bancaire.md`) |
| `PAY_OTHER_PERSON` (T431) | warn | paid « pour » a subcontractor, but received by another subcontractor or a person. A supplier paid in his place is usual: nothing is said |
| `PAY_ALONE` (T431) | warn | the same person asked, said every yes and pays. Seen at the last yes; the reason is the word written with it |
| `SUB_RETENTION_FREE` (T431) | warn | the retention is given back without the number of the PV |
| `SITE_OVER`, `BILL_OVER` | reason, 20 % | cumul far above the bordereau: often one zero too many |
| `BILL_ABOVE_SITE` (T200) | reason, 20 % | a décompte: the cumul is far above what the site accepted. An article the site never enters is not compared |
| `BILL_AFTER_ACCEPTANCE` (T349) | reason | a décompte adds works and its period ends after the réception provisoire |
| `SUB_OVER` (T200, T442) | second person, 20 % | an attachement: the cumul of a line is far above the quantity of the contract. It waits, and is owed nowhere, until another person confirms (`docs/modules/subcontract/au-dessus-du-contrat.md`) |
| `SUB_ABOVE_SITE` (T200) | reason, 20 % | an attachement: far above what the site accepted for this article (work whose author nobody named counts too) |
| `SUB_NOT_READY` (T42) | warn, 7 days | his first attachement, or his start is near: the contract, the answers, who brings what or the guarantee are missing |
| `SUB_TEXT_HOLES` (T179) | warn | the text of a contract is made while answers are missing: they stay « à compléter » in the paper |
| `MONTH_DELIVERY` (T42) | warn | closing the month: a delivery of the month has no validated invoice |
| `MONTH_ATTACHMENT` (T42) | warn | closing the month: an attachement that ends in the month is a draft |
| `MONTH_MESSAGE` (T42) | warn | closing the month: a message said in the month is not finished |
| `FUEL_GAP` (T41) | warn, 20 % | closing the month: a machine took more litres than its hours ask, or litres left the store and are on no sheet |
| `MONTH_EXCEL` (T42) | warn | closing the month: a difference with the Excel has no name |
| `SITE_TWICE` | warn | the same work or the same ticket the same day on the same chantier; never two stretches that are not at the same place (T436) |
| `SITE_PLACE` (T360) | reason, 60 days | a quantity does not say where it is, while metres of the same article are already placed on a line: the same metres could count twice; or the same article is already counted there under another step, or there are more metres than the place has (LI15) |
| `SITE_STRETCH` (T379) | reason, 5 % | the metres or a quantity accepted for a stretch are far from what the site said (VF6) |
| `ROCK_SELF` (T401) | block; never for the gérant | the person who writes the answer of the client is the one who measured the rock (`docs/modules/line/prix-du-rocher.md` RP4) |
| `SITE_SELF` (T350) | block; never for the gérant | the person who accepts an entry of the site is the one who sent it (`docs/modules/saisies-terrain.md` R13) |
| `DELIVERY_INVOICED` | warn | a delivery is cancelled after its invoice |
| `SUB_GUARANTEE`, `SUB_WORKERS_PAID` (T166) | warn, never more | before paying a subcontractor: nobody said if there is a guarantee, or if his workers are paid for a situation. The two modes that stop a person do not exist for them |
| `SUB_FACTS_OPEN` (T177) | warn | before « Marquer signé »: what nobody answered, and what is not written in the contract |
| `SUB_FACT_SELF_READ` (T177) | warn | the same person typed and read an answer that moves money |
| `SUB_ACCEPTS` (T177) | warn | an attachement is validated: who must sign it by the contract |
| `SUB_PAPERS_DUE`, `SUB_BEFORE_CLIENT` (T177) | warn | before paying him: the papers his contract asks each time; the part that waits for the client |
| `SUB_MATERIAL_LEFT` (T144) | warn, 2 % | before paying a subcontractor: he received more material than he laid or gave back |
| `SUB_CONTESTED`, `SUB_NOT_ANSWERED` (T169) | warn | before paying a subcontractor: he contests a line, or did not say yes to the statement of today |
| `INVOICE_CLOSED_MONTH` (T124) | warn | the invoice of a supplier is dated in a month closed by the company or by the chantier. Said while it is typed, because a draft keeps its date, and again before « Valider » |


Before any control, the number fields read what people type: a dot is a comma (12.5 is 12,5, never 125) and thousands are written with a space whatever the language of the browser (`shared/forms/decimal-dot.ts`, `locale="fr-FR"`).

- **CT8 — Three ready sets (T433).** « Petite entreprise », « Entreprise moyenne », « Grande entreprise » (`ControlSet`), for the 25 checks where the size of the company matters. The others keep what the company chose; amounts and
  limits never change. The size chosen on the first day (`SizePlan`, ME-5) stays softer on purpose: nobody knows yet what the checks will say. Only the large set blocks more: the same cheque twice, one person who asks, approves and pays.
- **CT9 — The effect is read first.** Looking at a set changes nothing. The page says what it would have done in the last 30 days: how many times a reason would have been asked (the passages of CT4 without a written reason), how many times HYDRA
  would have refused, and each check that changes, the most frequent first. It counts what HYDRA wrote down: a check that was silent left nothing to count. Nothing changes before « Choisir ce réglage »; then each check is still changed alone.
- **CT10 — The advice.** Beside a check that only warns, when a word is not enough: « Conseillé : demander un motif », with the reason. In this order: the same payment twice, more than what he is owed, the same cheque, another person paid,
  no paper, a contested line. Never changed by HYDRA alone.

- **CT11 — A second person (T442).** A fifth mode, « Demander une deuxième personne », only where the module knows how to wait (`Control.maySecond`). The gérant may confirm alone, with a reason. First day: `SUB_OVER`, `PAY_ACCOUNT` (T461, the account of a transfer: `docs/modules/cash/compte-bancaire.md`), and `SUB_RETENTION_GERANT` (T443: the gérant confirms a retention given back).

## 3. Data (V119)
`control_rule` (company, code, mode, from, limit) · `control_pass` · `company_list_item`. No row in `control_rule` = the value written in `Control`. Isolation, history on all.

## 4. API and screen
`GET /api/controls`, `PUT /api/controls/{code}`, `POST|PUT /api/controls/lists/{TEST|CLAUSE}`, `PUT /api/controls/order-number`, `GET /api/controls/passes`. Screen: « Entreprise », tab « Contrôles ». The look of the numbers moved to « Logo et numéros » (T456).
On every other screen: `<hydra-control-points [points] [(reason)] />` and `mayGoOn(points, reason)`.

`GET /api/controls/sets`, `POST /api/controls/sets/{set}` (T433): the sets with their effect, the choice. No table: a set writes the same rules as a person. Test: `ControlSetTest`.

## 5. A new control
One line in `guard/Control`, then a `Found(control, amount, text)` given to `ControlGate.points` and `ControlGate.pass` by the module. No screen to write.
