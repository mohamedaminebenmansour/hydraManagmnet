# Review: full working days with each role (27/12/2026)

A tester played the working day of each role in the running app and looked at the screens.
No product code was changed. This page lists what is wrong, what is good, and what to do next.

- **Version tested**: commit `36efee3f` (branch `feature/road-8-proof`, two commits ahead of `main` that day).
- **Data**: the demo company only, on localhost. All amounts below are demo amounts.
- **Screens**: computer 1440 px and phone 390 px, in Edge, in French.
- **Not in this review**: projects, folders, members, access settings, documents (another session tests them).
- **"Tried 2×"** means the problem was seen again in a second, separate try. **"Not tried"** means read in the code only.

## 1. The short answer

The money is right. One amount was followed from the order to the bank, one from the site to the client's
payment, one from a subcontractor's work to their payment: every page gave the same number, to the millime.
Double clicks never made two documents. The server refused every attempt we made without the right.

Three things must be fixed before real people use it:

1. a dot in a quantity erases the digits before it (**wrong number**, silent);
2. after a payment request, a message announces a cost that is already counted (**wrong message about money**);
3. one page shows program code instead of a sentence.

The next weakness is not a bug but a habit: **HYDRA often does not say who must act next**.

## 2. Ranked list of problems

### A. Wrong number, or wrong message about money

#### A1. A dot in a quantity erases the digits before it
- **Role, screen**: buyer. New order `/stock/commandes/new`, new invoice `/stock/factures/new`, new quote `/stock/devis/new`.
- **Steps**: open a new order, choose an item, type the quantity `12.5` with the keyboard.
- **Expected**: 12,5. **Seen**: the box keeps `5`.

| Typed | `12.5` | `0.75` | `1.500` | `1,500` | `12,5` | `1 250,5` |
|---|---|---|---|---|---|---|
| Kept | **5** | **75** | **500** | 1,5 | 12,5 | 1250,5 |

- **Why it matters**: the total follows the wrong quantity and nothing warns. The number pad of many keyboards types a dot.
  The money boxes on the same page accept both signs, so people will trust the quantity box too.
- **Where**: `<input type="number">` with a rewritten value:
  `frontend/src/app/features/stock/order/order-lines.component.ts:26`, `stock/invoice/invoice-lines.component.ts:30`,
  `stock/quote/quote-form.component.html`. Same kind of box, **not tried**: `stock/quote/need-form`, `quote-lines`,
  `quote-sheet`, `stock/catalogue/item-form`, `stock/invoice/match-rule`, `cash/request/requests`,
  `cash/forecast/tax-dialog`, `cash/state/alert-rules`.
- **Serious**: wrong number. **Sure**: very (order tried 3×, invoice and quote tried).
- **Fix**: one shared decimal box (text, comma and dot, like `shared/forms/money-text.ts`), used everywhere;
  a check in the build that refuses `type="number"` for a quantity.

#### A2. "Will count in the costs" after a payment that adds no cost
- **Role, screen**: finance, panel shown after "Envoyer … pour validation".
- **Steps**: pay a validated supplier invoice, or a validated subcontractor statement. Read the panel "Où c'est allé".
- **Expected**: "already counted in the costs, with the invoice". **Seen**: "Comptera dans les coûts … : +14 986,390 TND".
- **Proof**: `/couts` "Réalisé" was 72 965,000 before and after this payment was made. Same with an invoice of
  5 206,250 TTC: costs stayed 60 275,000 (they held its 4 375,000 HT already).
- **Where**: `frontend/src/app/shared/chain/chain-words.ts:45` (`COST`).
- **Serious**: the costs page is right, the message is wrong. Finance will think the cost is counted twice. **Sure**: very (tried 3×).
- **Fix**: announce a cost only when the payment has no invoice or statement behind it.

### B. Blocks or hides work

#### B1. The page "Saisies de terrain" shows program code
- **Role, screen**: everyone with site entries, `/terrain`, phone and computer. It is a main page of the site manager.
- **Seen**: under the title: `@if (onlyPapers) { Les papiers que … } @else { Livraisons, travaux … }`.
- **Where**: `frontend/src/app/features/field/field-list.component.ts:26` (a condition written inside a text attribute). Also on `main`.
- **Serious**: looks broken at first use. **Sure**: very (tried 2×). **Fix**: `[sub]="onlyPapers ? '…' : '…'"`, and a test on the text.

#### B2. When two people decide at once, the second person is told nothing
- **Role, screen**: finance, gérant, chef de projet: decision lines on the home page and "Mes actions".
- **Steps**: open the same decision in two browsers. Accept in the first. Accept in the second.
- **Expected**: "Already decided by …". **Seen**: no message. The line disappears, or its button silently becomes the next step.
- **Cause**: the server answers with a good sentence (409). The page ties it to the line, then reloads the list without that line:
  `frontend/src/app/shared/approval/decisions.component.ts:112-120`.
- **Serious**: confusing, on money. **Sure**: very (site request and payment). **Fix**: show the sentence above the list.
- The page of a site entry does this well ("Cette saisie a déjà été vérifiée"): copy it.

#### B3. A client bill nobody has sent is on nobody's list
- **Steps**: make a décompte and leave it in draft; or issue it and do not note it as handed to the client.
- **Expected**: a line on someone's home page. **Seen**: nothing for the métreur, chef de projet, finance or gérant,
  even after "Voir tout". One bill of 100 708,280 TND was in this state.
- **Serious**: late money. This is the most expensive thing to forget. **Sure**: high (tried 2×, four roles).
- **Fix**: two lines, "Décompte à émettre" and "Décompte à déposer chez le client", with amount and age.

#### B4. "Mes actions" says it holds everything, and it does not
- **Seen**: the page says "Tout ce qui vous attend, au même endroit". It showed "En retard 0" to a person whose home page
  showed 2 late deliveries, 1 late work stop and 1 late paper.
- **Seen**: several lines read only "Saisie de terrain / Travaux à vérifier", with no quantity and no place. They cannot be told apart.
- **Seen**: the same 12 entries wait for the buyer, finance, the métreur, the conducteur, the gérant…
  "Qui bloque quoi" says "Acheteur Démo, Chef Chantier ou 7 autres". Work that waits for nine people waits for nobody.
- **Serious**: confusing. **Sure**: high (tried 2×).
- **Fix**: one named owner per kind of work, others as helpers; put the quantity and article in the line; one count for the
  home page, the bell and this page.

#### B5. The storekeeper cannot record what really arrived
- **Steps**: order 100, open the delivery, count 130, "Recevoir".
- **Seen**: refused: "Pour plus, demandez au bureau de changer la commande". A confirmed order cannot be changed simply.
- **Serious**: blocks work: the pipes are on the ground and HYDRA says no. **Sure**: very (tried 2×, 130 for 100 and 260 for 200).
- **Fix**: accept the count, mark "30 en trop", and let the buyer decide: keep, return, or correct the order.

#### B6. Text typed in a phone form is lost without a question
- **Steps**: daily sheet or site entry: type a note, then "Fermer", or the phone's back button. Open the form again.
- **Seen**: the note is gone, no question. (`/tresorerie/operations/new` is declared with a leave guard; these forms did not ask.)
- **Serious**: lost work on site. **Sure**: high (sheet by "Fermer", entry by back, problem form by a menu link).
- **Fix**: ask "Garder ce que vous avez écrit ?", or keep a draft on the phone.

#### B7. A month is closed for ever in one click, with no question
- **Steps**: gérant, `/clotures/2026-11`, "Valider et clôturer novembre 2026".
- **Seen**: closed at once. The closed page has no way to open it again. A sentence says so before the button, but a wrong tap is enough.
- **Where**: `frontend/src/app/features/periods/month-review.component.ts:210`.
- **Serious**: cannot be undone. **Sure**: medium-high (tried once, because a month closes once; the code has no question).
- **Fix**: one question that repeats the month and the totals. HYDRA already asks before "Dire que ce paiement est fait ?".

### C. Confusing

| # | Problem | Role, screen | Seen | Fix |
|---|---|---|---|---|
| C1 | One box, several truths | gérant, `/tresorerie/caisses/<box>` | A bank account that holds 12 000 shows "Réel −18 000,000" beside "dont non réel 30 000,000". The site box that held 3 950 showed "Réel −450,000". Tried 2× | Show one number: what is in the box. Put the rest behind "Voir le calcul" |
| C2 | Same list twice, different words | same page | The operations are listed twice; one says "Brouillon", the other "En attente". A transfer of which 1 400 arrived shows +1 500 here and +1 400 in "Ma caisse". Tried once | Keep one list, with the amount received |
| C3 | "Argent disponible" includes money on its way | gérant, dashboard | 147 000,500 against 145 500,500 "in banks and boxes": the 1 500 in transit. Not explained. Seen at 2 moments | Write "dont 1 500 en route" |
| C4 | "À payer" falls when a payment is only **asked** | finance, gérant | 19 534,700 became 14 328,450 before anyone approved. Seen on 2 invoices. It is by design ("Payé ou en circuit") | Show both: "Dû" and "dont en circuit" |
| C5 | Corrected site entry forgets its article | conducteur, métreur | After "Corriger", the checker must choose the article and who did the work again. Tried once | Copy both from the first entry |
| C6 | The new problem is hidden in "Ce soir" | all, `/ce-soir` | "Pump broken", sent minutes before, was inside "et 4 autres choses". Tried once | Newest and "Urgent" first |
| C7 | "Ce soir" does not say the work is unchecked | all, `/ce-soir` | "298,5 ML" = 238,5 + 60, both still waiting for a check. Tried once | Add "à vérifier" |
| C8 | Past delivery date accepted | buyer, new order | 15/12 accepted on 27/12 with no word; after confirming, the order is "late, remind the supplier". Tried 2× | Ask "This date is past, is it right?" |
| C9 | No question before an order is final | buyer | "Confirmer" freezes the order in one click | Repeat supplier and total, then confirm |
| C10 | A page without the right sends you home, silently | chantier, magasin, finance (`/clotures`) | No sentence. A person who gets a link from a colleague thinks HYDRA is broken. Tried 8 pages × 2 roles | "Cette page n'est pas dans vos droits. Demandez à …" |
| C11 | Finance sees no "month closing" | finance | Only the closing right opens it, so finance cannot see what blocks the month, and finance is the one who can fix it | Let finance read the page, the gérant closes |
| C12 | A huge quantity is saved without a word on site | chantier, `/terrain` | 999 999 999 ML saved. The office check stops it well ("Motif demandé") | Ask at the entry too |
| C13 | Gap in a cash box: a reason is optional | gérant, `/tresorerie/ecarts` | "Le détenteur explique, le gérant décide", but the decision form is open with no explanation, and "Motif (facultatif)" | Make the reason required |

### D. Words and looks

- `process rejected` (English) in the steps of a refused payment. "Valider (poster)" on a draft operation.
- "liste 52, J-02" and "liste 52, K-02": our own document numbers, shown to users
  (`features/market/decompte-form.component.ts:32`, `market-form.component.ts:57`).
- "Rien" as the picture of a payment with no paper; "Montant à décider seul"; "Rejeté" on one page, "Refusé" on another.
- Messages write "1500.000 TND" and "1000 TND"; everywhere else it is "1 500,000 TND".
- The thousands space is almost invisible in tables ("5206,250").
- "FORFAIT" goes out of its card in the décompte form.
- "Loss" of material is confirmed with "Sortie enregistrée".
- "Jusqu'où ? Dites où l'équipe est arrivée" and "Travail réalisé" are on the home page of finance and of the buyer.
- A transfer form offers the source account as destination, and refuses only at the click.
- A picture chosen as a bank statement shows unreadable signs instead of "this is not a statement".
- Received money is dated the day it was sent, not the day it arrived.

## 3. What works well (keep it)

**Numbers followed from start to end**

| Path | Result |
|---|---|
| Stock: 280 + 90 received − 150 − 20 out − 3 lost | 197, exact |
| Invoice 5 206,250 → owed → approved → bank | same total on 4 pages, bank exact |
| Subcontractor: statement 2, fuel 450,000 deducted → 14 986,390 asked, approved, paid | left 0,000, exact |
| Client: 342 004,995 due − 306 450,995 received | 35 554,000 on every page |
| "Qui bloque quoi": total of money waiting | equals the sum of its lines |

**Behaviour**
- **Double click or slow network**: one document only, on orders, deliveries, invoices, payments, requests, sheets, problems, décomptes.
- **Correction after a signed paper** is the best part of HYDRA. The signed décompte n°3 did not move. The correction said it goes
  into the next one, and the form of n°4 opened with "2 100 au lieu de 2 150 ML".
- **Rights**: 145 addresses read by the gérant were asked again as five other roles; the answers of the site,
  the store and the métreur were searched for amounts: nothing they should not see. Deciding a payment, posting an operation,
  creating a market or changing the payment settings without the right was refused.
- **Order visa**: HYDRA adds the orders of 30 days with one supplier, so splitting a big order does not avoid the visa.
- **No network**: "Pas enregistré. Pas de connexion internet", and the form keeps text and photo.
- **Refusals that help**: stock too low (gives what is left), over-payment, wrong opening balance of a bank file,
  same bank file twice, closed month, future date, letters in a number.
- **Daily sheet**: people are already "present"; 1 tap for an absence; opening it again the same day shows what was saved.
- No page was wider than the phone on the home pages of six roles, `/avancement` and `/ce-soir`.

## 4. Too heavy for a beginner

1. **A ticket of 45,500 TND goes through four decisions**: finance accepts, finance checks, gérant approves, finance confirms.
   The gérant can choose a lighter circuit, but a beginner will not find it. Start small companies with a limit
   (for example under 200 TND: one decision).
2. **One voice message offers eleven choices** (request, problem, reply, already known, several things, not understood, give to…, correct, close…).
   Show three; put the others behind "Plus".
3. **Material exit asks for four things** (item, quantity, article, who), and says what is missing **one at a time**. Say all at once.
4. **Four badges on one payment line** ("Sans justificatif", "Facture validée avec un écart", "RIB nouveau", "Montant à décider seul").
   When every line has them, nobody reads them. Show the worst one.
5. **The subcontractor page opens with five missing answers** before the amount can be trusted.
6. **The métreur's home** has site tiles (sheet, cash ticket, problem, delivery), not their work: décompte and attachement.

## 5. What could be removed

- The second list of operations on the page of a box, and the "Réel / non réel" cards (C1, C2).
- "Jusqu'où ?" and "Travail réalisé" from the home of finance and of the buyer.
- The right to check site work for the buyer and finance, by default (they stay possible in the settings).
- One of the two near-equal buttons on a site request ("Pas au dépôt : à commander" / "Préparer la commande").
- The words "liste 52, …" on forms.

## 6. What was not tested

- **Interest for late payment**: the demo has no bill handed over long enough ago. "Argent à réclamer" was only read.
- **A new subcontractor contract**, and the order visa up to its end (only the sending was seen).
- **Closing a month in spite of blockers** ("Clôturer quand même"): seen, not pressed.
- **A real microphone, a real GPS, a real phone, Safari and Chrome**: a fake microphone and position were used, in Edge.
- **Work saved offline and sent later**: the form keeps the text while open; closing the app with no network was not tried.
- **Many lines**: the demo is small. Speed with 10 000 operations is not known.
- **People**: a tester who knows HYDRA is not a site manager on their first day.

## 7. Proposed tasks (numbers to be given by the owner of `TASKS.md`)

| Order | Task | From | Size |
|---|---|---|---|
| 1 | One decimal box for every quantity: comma and dot, tested; no more `type="number"` | A1 | M |
| 2 | "Saisies de terrain": sentence instead of code, with a test | B1 | S |
| 3 | After a payment: say "already counted" when an invoice or statement exists | A2 | S |
| 4 | Second decision: show the server's sentence above the list | B2 | S |
| 5 | "Décompte à émettre" and "à déposer" on the home page and in "Mes actions" | B3 | M |
| 6 | One question before closing a month and before confirming an order; past delivery date asked | B7, C8, C9 | S |
| 7 | Phone forms: ask before losing text | B6 | M |
| 8 | Delivery above the order: record it, the buyer decides | B5 | M |
| 9 | Site work has one named checker; lines say quantity and article; one count everywhere | B4 | M |
| 10 | Page of a box: one balance, one list | C1, C2, C3 | M |
| 11 | "This page is not in your rights" instead of a silent return home; finance can read the month closing | C10, C11 | S |
| 12 | Words: English text, our document numbers, amounts in messages, home tiles of finance, buyer, métreur | D, 4 | S |

Tasks 1 to 4 should come before the test with three real people. Tasks 5 to 9 can be decided after watching them.
