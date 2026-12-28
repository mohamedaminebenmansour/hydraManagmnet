# Spec — Caisse chantier : tickets checked as one batch, refill of the same amount, open advance per person (T25, C3)

> Study: `docs/plan-metier/49-UNE-SEULE-CHAINE-COMMANDE-STOCK-ST-DECOMPTE-BANQUE-CAISSE.md` §3 (« Par la caisse, trois cas »), §6, §7, §10 (T25).
> Decision of this build: D164. Written and built on the owner's words of 21/12/2026 (« yes and automaticly again », after « make the steps automatically
> and always take the best recommendation »): every choice below is the recommended option, written here so the owner can change it.
> Open questions: `52` F-01 (one box per holder?), F-05 (who counts), D-03 (paper above which amount), new F-10 (ticket cap).

## 1. Purpose
On a chantier, the chef d'équipe pays small things in cash every day: a sandwich for the team, 20 litres of gasoil, a padlock, a taxi. Today each paper becomes a
« bon de caisse » that the office accepts **one by one**, each with its own visa (V1.8, R4): a week of 40 tickets is 40 decisions and 40 visas for 3 % of the money
(`49` §7: « ne pas numériser les petits tickets un par un »). The box then waits to be fed, and the amount sent is typed by hand, so it rarely brings the box back
to its fixed float.

T25 does three things:
1. **Relevé de caisse**: the tickets of one box are checked **together**, line by line, and validated in one click. One validation is the visa of the batch.
2. **Recharge du même montant**: the validation proposes the transfer that brings the box back, for **exactly** the amount validated. Never typed, never a cost.
3. **Avance ouverte par personne**: money given to a person « à justifier » is followed per person (given, returned, justified, still open, since when) and is
   closed by tickets (a relevé of the person) or by the money given back.

## 2. Who does what
| Who | Can |
|---|---|
| Chef de chantier, holder of the box (`FIELD_CREATE`) | Photographs each ticket in « Saisies de terrain » → « Bon de caisse », as today. Nothing more to learn. Sees afterwards « Payé (relevé RC-…) » or « Refusé : motif » |
| Finance, treasurer (`CASH_DRAFT`, sees the box) | « Nouveau relevé »: HYDRA brings every ticket of the box still waiting; adds tickets typed from paper with the photo of the stack; ticks, sets the nature |
| Finance, gérant (`CASH_POST`, sees the box) | « Valider le relevé », and send the refill (the source account needs its right, as any transfer) |
| `CASH_READ` | Reads the relevés and « Avances ouvertes » of the boxes and chantiers they see |
| Another company | Nothing (row security; every query starts with `org_id`) |

## 3. Rules
- **CB1 — One relevé = one box, one chantier.** A relevé belongs to one cash box (never a bank account). Its chantier is the chantier of the box; an office box
  chooses it (default « Siège »). A box has at most **one relevé being prepared** at a time. Number `RC-2026-0001`, given at validation (F8: no number for a draft).
- **CB2 — What goes in.** At creation, and with « Reprendre les tickets du terrain », HYDRA adds every « Bon de caisse » of the chantier still waiting, written
  by the holder of the box (by anyone when the box has no holder), and not in another relevé. A person may also **type** tickets from paper (date, libellé,
  bénéficiaire, nature, montant) and attach the photos of the tickets to the relevé. A ticket of the terrain may be taken out: it goes back to « Saisies de terrain ».
- **CB3 — Checked line by line, saved at once.** Each line is « retenu » by default. Unticked = refused, with a reason (the chef sees it and may correct with a new
  entry). The amount retained may be lower than the ticket, with a reason; both are kept. A retained line needs its nature; HYDRA proposes the nature last used
  for the same bénéficiaire in the company (D160: a count of past choices, never a guess), else nothing.
- **CB4 — Plafond par ticket.** A company setting, default **500 TND** (`49` §7: 29 % of the bons were under 500 DT and made 3.5 % of the money). A ticket above
  it never enters a relevé: a terrain ticket above it stays in « Saisies de terrain » (checked alone, the relevé page says how many), and a typed ticket above
  it is refused: « Au-dessus du plafond : passez par un bon pour paiement ». A check « CAP » still blocks the validation if the setting is lowered meanwhile.
- **CB5 — Validation: all or nothing, by a second person.** The validator has `CASH_POST`, is **not the holder** of the box, and, when the relevé has typed lines,
  is **not who typed them**. The gérant may, and it is logged (`ownCheck`). Each retained line becomes one payment from the box: type `REAL`, mode espèces, its
  nature, the chantier, the date of the ticket, posted at once with its number `OP-…` (the relevé is its visa; no visa per ticket). Its proof is the photo of the
  ticket, or the photos of the relevé for a typed line. Each ticket of the terrain becomes « Accepté » (with its payment) or « Refusé » (with the reason).
  Two people validating at the same moment: the second is told it is done.
- **CB6 — The box must hold the money.** The retained total must not exceed the balance of the box in HYDRA. Otherwise the validation is refused with what is
  missing (« La caisse n'a que 180,000 TND ; le relevé en retient 240,000 ») — untick lines, or decide the gap of the last count first. No box goes below zero.
- **CB7 — Recharge = retained total, to the millime.** The validation creates the transfer from the chosen account (default: the account that sent the last
  money to this box) to the box, type `INTERNAL`. It is sent at once when the validator may (amount within the self-post limit, or the gérant: T4); otherwise it
  waits on the relevé as « Recharge à envoyer » for another person with `CASH_POST`. It reaches the box when the holder clicks « Reçu » (T2). « Ne pas recharger »
  is possible (box being closed). A box not counted for too long receives nothing (T17), so its refill waits too. With a fixed float, the page shows the balance
  after the refill next to the float.
- **CB8 — An advance is given with the payment form.** « Payer » offers the type of money « Avance à justifier » (else « Paiement »). An advance needs a
  beneficiary, has no invoice, follows the visa of any payment, and is **not a cost**.
- **CB9 — Avance ouverte, per person.** For each beneficiary: given (advances paid) − returned (money received back, type « Avance à justifier ») − justified
  (tickets of a relevé of the person) = open. « Depuis »: the date of the oldest advance not yet covered (what came back pays the oldest first, same rule as the
  alert `ADVANCE`). Late after the days of the alert `ADVANCE` (default 30). Source: the view `money_flow` only (one source of money, D158).
- **CB10 — Justifier une avance.** A relevé may be made for a person with an open advance instead of a box. Its lines are typed (with the photos). It needs a
  cash box to pass through (default: the box the last advance came from, else the office box). At validation each retained line writes two operations in that
  box: the person brings back the amount (`IN`, type « Avance à justifier ») and the box pays the expense (`OUT`, `REAL`, its nature, its chantier). The box does
  not change, the advance goes down, the cost goes up. The retained total may not exceed the open advance (« Le relevé dépasse l'avance de 40,000 : payez le reste
  par un paiement »). No refill.
- **CB11 — One ticket, one way.** A « Bon de caisse » that is in a relevé being prepared cannot be accepted alone in « Saisies de terrain » (« Ce ticket est dans
  le relevé de la caisse … »). A ticket above the cap is accepted alone, as before (V1.8), with its visa.
- **CB12 — Nothing validated changes.** A validated relevé is frozen. A mistake is corrected on the payment (« Contre-passer », T3). A draft may be abandoned
  (its tickets go back to « Saisies de terrain »).
- **CB13 — One figure, one list** (T319). The page of a box or an account shows one balance: what is in it. Money on its way is a sentence under it, never added. Loans, guarantees and
  advances are behind « Voir le calcul ». One list of operations, between two dates; a transfer counted short shows what arrived, and what was sent under it.

## 4. Screens

### 4.1 « Relevés de caisse » (`/tresorerie/releves`, under « Plus » of « Argent », `CASH_READ`)
1. A sentence: « 3 caisses ont des tickets à vérifier (23 tickets, 1 840,500 TND). 1 recharge attend d'être envoyée. »
2. **À préparer**: one card per box with waiting tickets (box, holder, chantier, number of tickets, total, oldest), button « Préparer le relevé ».
3. **Les relevés**: table (Numéro, État, Caisse · porteur, Chantier ou personne, Tickets, Retenu, Recharge, Validé le). Filters: état, type (caisse / avance);
   search; pages; total of the filtered rows; « Exporter Excel ». A row opens the relevé.
4. Button « Nouveau relevé »: choose a box, or « Avance d'une personne » and the person.

### 4.2 One relevé (`/tresorerie/releves/:id`)
- Head: box, holder, chantier, balance of the box, fixed float; or the person and her open advance.
- The lines: ☑, date, photo, libellé · bénéficiaire, nature, montant du ticket, montant retenu, marks (« Au-dessus du plafond », « Sans photo », « Saisi au bureau »).
  Totals: tickets, retenu, refusé. A refused line asks its reason in place.
- « Ajouter un ticket » (typed line), « Photos des tickets », « Reprendre les tickets du terrain », « Abandonner ».
- « Valider le relevé »: a short window with the totals, the controls that pass or fail, the refill (account, « Envoyer maintenant », or « Ne pas recharger »).
- Validated: the payments with their numbers, the refill and its state (à envoyer, en route, reçue), who validated and when.

### 4.3 « Avances ouvertes » (`/tresorerie/avances`, under « Plus », `CASH_READ`)
Table: Personne, Donné, Rendu, Justifié, Ouvert, Depuis (date, days), État (à jour / en retard). Filters: état (ouvertes / toutes), search; pages; total of the
filtered rows; « Exporter Excel ». A row opens the person: each advance, return and justification with its number and its relevé, and the buttons « Justifier avec
des tickets » (new relevé of the person) and « Encaisser le retour » (the form, type « Avance à justifier », the person filled in).

### 4.4 Elsewhere
- « Payer » (the one money form): « Type d'argent » under « Plus d'options »: Paiement / Avance à justifier.
- « Saisies de terrain », one « Bon de caisse » still waiting: « Ce ticket se vérifie avec les autres tickets de la caisse » and « Ouvrir le relevé ».
- A box page: « Relevé de caisse » opens the relevé being prepared, or prepares one.

Click budget (DS-03): finance, 30 tickets of a box → validated and refill sent: Argent → Plus → Relevés → « Préparer le relevé » → (untick the refused, give
their reason) → « Valider le relevé » → « Valider » = **6 clicks** plus one per refused ticket, instead of 30 × 2 decisions and 30 visas. Chef de chantier: unchanged.
On a phone (390 px): cards instead of tables; the lines of a relevé as cards with the tick, the amount and the nature.

## 5. API (`tn.hydra.cash.batch`)
| Route | Right | Does |
|---|---|---|
| `GET /api/cash/batches` | `CASH_READ` | boxes with waiting tickets, relevés (filters, page, total), sentence |
| `GET /api/cash/batches/export` | `CASH_READ` | Excel of the filtered relevés |
| `POST /api/cash/batches` | `CASH_DRAFT` | new relevé of a box (with its waiting tickets) or of a person |
| `GET /api/cash/batches/{id}` | `CASH_READ` | the relevé, its lines, its controls, the refill proposal |
| `POST /api/cash/batches/{id}/lines` | `CASH_DRAFT` | a typed ticket |
| `PUT /api/cash/batches/{id}/lines/{line}` | `CASH_DRAFT` | retained or not, amount, nature, reason |
| `DELETE /api/cash/batches/{id}/lines/{line}` | `CASH_DRAFT` | remove a typed ticket, or give a terrain ticket back |
| `POST /api/cash/batches/{id}/collect` | `CASH_DRAFT` | « Reprendre les tickets du terrain » |
| `POST /api/cash/batches/{id}/files` | `CASH_DRAFT` | photos of the tickets |
| `POST /api/cash/batches/{id}/validate` | `CASH_POST` | CB5–CB7, CB10 |
| `POST /api/cash/batches/{id}/refill` | `CASH_POST` | send the refill that waits |
| `POST /api/cash/batches/{id}/cancel` | `CASH_DRAFT` | abandon a draft |
| `GET /api/cash/advances` · `/export` · `/{partyId}` | `CASH_READ` | open advances per person, Excel, one person |

Migration V88: tables `cash_batch`, `cash_batch_line`, `cash_batch_document` (row security per company, history); `company_profile.cash_ticket_cap`
(default 500); series `RC` of the numbering.

## 6. Tests
`CashBatchTest` (through the real server, as `hydra_app`): the example of §8 to the millime (3 tickets, one refused, refill 230, box back to its float 1 000);
two persons (the holder cannot validate; typed lines need another person; the gérant may); the cap; the box balance; validated once even by two people;
the ticket in a relevé cannot be accepted alone; the refill is never a cost and the cost of the chantier is the tickets only; refill above the limit waits for
another person; advance given with the form, returned in part, justified by a relevé, open amount and « depuis »; a relevé above the advance is refused; another
company sees nothing. Front: `batch.spec.ts` (words, totals, controls, links exist in the routes).

## 7. Not in this step
A relevé signed by the holder on the phone (phone app frozen, D123); one box per holder for several chantiers (`52` F-01); « payé par le porteur » when the holder
spends his own money (CB6 refuses instead); advances owed by a user after a count gap (they stay on the gap, D144); advances to a sous-traitant deducted on its
décompte (T24); a cap per holder per week.

## 8. Acceptance (owner, by hand)
Box « Caisse PRJ-B » held by the chef, fixed float 1 000, received 1 000.
1. The chef records three « Bons de caisse »: 80 (gasoil), 150 (outillage), 620 (pompe). In « Relevés de caisse », the box shows 3 tickets, 850.
2. « Préparer le relevé »: 3 lines; the 620 is marked « Au-dessus du plafond ». Untick it: reason asked. Nature « Carburant » and « Matériel » for the others.
3. The chef cannot validate. Finance validates: 2 payments `OP-…` (80, 150), box 770; refill 230 from the office box, sent; the chef clicks « Reçu »: box 1 000.
4. « Où va l'argent »: the chantier cost 230, the refill is a transfer (not a cost). The 620 waits in « Saisies de terrain », refused in the relevé with its reason.
5. Pay « Avance à justifier » 300 to ST-1 (visa as any payment). « Avances ouvertes »: ST-1, 300 open since today.
6. ST-1 brings back 60 (Encaisser, type « Avance à justifier »), then tickets 200: new relevé of ST-1, two typed lines, photo, validate: open 40.
7. A relevé of ST-1 for 50 more is refused: « dépasse l'avance de 10,000 ».
