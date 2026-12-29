# ROAD-11 — true money, his people seen, then a real month (28/12/2026)

> **The order of work is now `ROAD-12.md` (owner, 29/12/2026).** Parts A, B, C and C2 are merged; steps 23, 24 and 28 to 30 stay and are placed there. This page keeps the detail and the decisions.
> It replaced the order of ROAD-10, whose steps 1 to 10 are merged; its steps 11 to 20 are here, with the same task numbers.
> Asked by the owner on 28/12/2026: thirty steps by priority, coded by another account without waiting between them.

## 1. The decision
1. **Money first.** Not a new calculation: the few doors where an amount can still be forgotten or doubled.
2. **Then the people and machines of a subcontractor.** The office computer can write them; the phone almost cannot, and the page of the contract does not show them (§3).
3. **No new look.** The calm design stays. What is repaired is behaviour: a grey button that says why, « Voir » that opens the paper, one way to wait.
4. **Then three people, then one real month.** No new module before. A road that never meets a user proves nothing.

## 2. The thirty steps
Status here is the only place that says it for the whole road. One detail per task: the document in the last column.

### Part A — the money is true (`fix/road-11-a`, one session only)
| Step | Task | What | Finished when | Status | Detail |
|---|---|---|---|---|---|
| 1 | T350 | Small repairs of approvals and of the cash box | Each has a test that failed before | done | D361 below, branch `fix/road-11-d` |
| 2 | T295 | Money given back is counted, client and subcontractor | A refund changes what is left, once, on every page that shows it | done | `SECOND-OPINION-2026-12-27.md` |
| 3 | T293 | A payment keeps its photos and PDF, never a voice; a cancelled receipt puts its entry back « à vérifier » | The paper is one press from the money | done | same |
| 4 | T316 | Delivery above the order: recorded, the buyer decides | What came is written the same day; nobody is stopped at the truck | done | `REVIEW-DAILY-WORK-2026-12-27.md` |
| 5 | T324 | Same bon number: a warning with the other lines, never a refusal | Written before the save | done | `REAL-WORKFLOW-GAPS-2026-12-27.md` G4 |
| 6 | T325 | Empty box: « Quel était l'argent au départ ? ». Below zero: « Une entrée manque ? » | A new box says what to do | done | `ROAD-9.md` |
| 7 | T341 | A new chantier has its stock place; « Créer cet article » inside an order | First delivery without calling the office | done | `ROAD-10.md` step 12 |
| 8 | T351 | The invented month played again, with a refund, a delivery above the order, a price that comes later, works after the acceptance | HYDRA and the Excel agree to the millime | done | `INVENTED-MONTH.md` |

### Part B — his people and his machines (`feature/road-11-b`, cut from A; and one branch in `hydra_v0`)
| Step | Task | What | Finished when | Status | Detail |
|---|---|---|---|---|---|
| 9 | T352 | Page of a contract, tab « Sur le chantier »: his people by trade, his machines, day by day | The office reads the month of a subcontractor without opening a sheet | done | §3 |
| 10 | T353 | « Ce soir » and « Hier »: ours and his apart; « prévu, personne vu » | One line per subcontractor of the plan of the week | done | §3 |
| 11 | T354 | Phone, « Équipe »: add the people of a subcontractor who was not there yesterday | Two touches, without network | done | §3 |
| 12 | T355 | Phone, « Équipe »: the machines by touch, ours or his: a travaillé, en panne, en attente, pluie | The sheet of the web shows the same line | done | §3 |
| 13 | T292 | « Annuler cette quantité » on an accepted entry | With a reason, never erased; the next paper takes it back | done | `ROAD-9.md` |
| 14 | T315 | One named checker for the work of the site, one count | Same number on the home page, the bell and the e-mail | done | `ROAD-9.md` |

### Part C — the same behaviour everywhere (`feature/road-11-c`, cut from B)
| Step | Task | What | Finished when | Status | Detail |
|---|---|---|---|---|---|
| 15 | T343 | « Voir » opens the order: supplier, lines, prices | The approver decides without another page | done | `ROAD-10.md` step 15 |
| 16 | T319 | Page of a cash box: one balance, one list | One figure answers « combien il reste ? » | done | `REVIEW-DAILY-WORK-2026-12-27.md` |
| 17 | T318 | One question before closing a month or confirming an order | The result is written before the press | done | same |
| 18 | T356 | A grey button says why: `why` on `hydra-button`, words under it, never on hover only | The buttons of money, orders and site have their word; a guard counts the rest | done | §4 |
| 19 | T320, T321 | « Cette page n'est pas dans vos droits »; English text and codes gone | No silent return to the home page | done | `REVIEW-DAILY-WORK-2026-12-27.md` |
| 20 | T317 | A phone form asks before it loses text | Back, by mistake, loses nothing | done | same |
| 21 | T357 | One way to wait: `hydra-loading` with three shapes, the hand-made circles replaced | No page with two behaviours | done | §4 |
| 22 | T340 | A robot fills and saves every form of the menu | Its list of faults is empty, or written in `TASKS.md` | done | `ROAD-10.md` step 11 |

### Part C2 — ten repairs before the three people (`fix/road-11-e`, then `feature/road-11-f` cut from it)
Asked by the owner on 29/12/2026, coded without waiting. **These ten come before step 23.** They take the work of steps 25, 26 and 27 forward.

| Step | Task | What | Finished when | Status | Detail |
|---|---|---|---|---|---|
| C2-1 | T358 | Money paid to, or given back by, a subcontractor from the box of a chantier when no chantier was said | The preview, the page of the contract, what is left to pay and the cost of the chantier say the same | done; the ordinary way was already right, only a draft moved to the box was wrong | `docs/modules/cash/argent-rendu.md` |
| C2-2 | T314 | A décompte ready to issue or to hand in is on the home page and in « Mes actions »; a second decision shows the sentence of the server | Same number in both, for who may do it | done | `ROAD-9.md` |
| C2-3 | T306 | Delete a chantier only when it is empty; a closed chantier refuses new work, money still due is paid and received; the gérant opens it again | Each writing path is checked | done | `docs/modules/project/REVUE-2026-12-27.md` point 7 |
| C2-4 | T308 | A stopped account leaves the chantier, its work keeps its name; phone and « Fonction » of a new person are kept | Nothing typed is lost | done | same, point 9 |
| C2-5 | T346 | Each setting shown does what it says; the morning e-mail is proposed in « Mise en route » | A new company answers once | done | `ROAD-10.md` step 20 |
| C2-6 | T307 | Add a document: the file first, title and type proposed, French messages | The file is never lost after an error | done | `REVUE-2026-12-27.md` point 8 |
| C2-7 | T309, T332 | A document is renamed, its type and state changed, approved, found with Ctrl K; an approval waits for a file being uploaded | Inside the rights of the person | done | same, point 10 |
| C2-8 | T344 | One list of problem kinds, with « Fuite », for tickets, map, voices and phone | The company edits it; old tickets and an old phone keep their word | done | `ROAD-10.md` step 16 |
| C2-9 | T345 | The journal shows before and after in words | Never a code, an id or a secret | done | `ROAD-10.md` step 17 |
| C2-10 | T359 | The grey buttons left say why (guard `grey` to 0); the robot plays the Excel imports and the forms of a contract, a market and an order | Its faults are repaired, or written in `TASKS.md` | done | `docs/core/SCREEN-TESTS.md` |

### Part D — real people (nothing starts alone)
| Step | Task | What | Waits for | Status |
|---|---|---|---|---|
| 23 | T231 | Three people, five tasks each, without help | the owner finds them | todo |
| 24 | T342 | What blocked them, nothing else; T322 (fewer choices) if they ask | step 23 | todo |
| 25 | T344, T345 | One list of problem kinds, with « Fuite »; a journal that shows before and after | — | moved to part C2 |
| 26 | T346 | Settings tell the truth; the morning e-mail proposed in « Mise en route » | — | moved to part C2 |
| 27 | T306, T308 | Delete an empty chantier, really close a finished one; remove a person who left | — | moved to part C2 |
| 28 | T326, T296 | Base of the taxes kept by the client; repayment of the advance after a correction | accountant | todo |
| 29 | T327 | Chantier worked for a main contractor, first step of `docs/modules/market/titulaire.md` | owner, accountant | todo |
| 30 | T232 | One real month beside the Excel, same totals to the millime | agreement, lawyer, private repository, server (O6, O9 to O12) | todo |

Step 29 weighs more than its place says: if the trial chantier works for a main contractor, do it **before** step 30.

## 3. His workers and his machines: what exists, what is missing
Read in the code on 28/12/2026, not played.

| Question | Today | Repair |
|---|---|---|
| Who writes his people? | Our chef d'équipe or chef de chantier, on the sheet of the day: a trade, a number, the hours, the contract. Never a name (OM1) | keep |
| On the computer | Any line of people or machine can be given to a contract of the chantier | keep |
| On the phone | « Équipe » repeats his people **only if they were on the last sheet**; a trade added by hand is always ours. No machine at all | T354, T355 |
| Where does the office read it? | « Pointage » shows his people on their own lines, « Heures par métier » shows them apart. The page of his contract shows nothing | T352 |
| His machines | A line can carry his contract; the page of a machine leaves these lines out of our figures, and nothing else shows them | T352 |
| « Ce soir » | The people of the day are one total, ours and his together | T353 |
| The subcontractor himself | No access. What he says comes by voice or by our chef | T180, when three of them want it |

**Rules for T352 to T355**
- **SC1** Nothing is typed twice: these pages read `site_day_line.contract_id`. No new table for the people.
- **SC2** Never a name, a wage or a cost of his people or of his machines (OM1, FJ14, AS9).
- **SC3** A fact, not a judgement: « 14 jours, 62 présences, 496 h, 180 ml acceptés ». No mark, no ranking, no automatic deduction.
- **SC4** A day without a sheet is said « pas de fiche », never « absent ». Rain and breakdown keep their reason (PT-4).
- **SC5** « Prévu, personne vu »: only when the plan of the week names him that day **and** a sheet of that chantier exists. Shown to who follows the chantier. No message is sent to him.
- **SC6** The phone receives the contracts of the chantier: name of the company, trades and machines already used. Never an amount, never a contract of another chantier. An older phone keeps working (PT-12): new fields are optional on both sides, with the shared JSON examples.
- **SC7** Our machine lent to him stays a separate answer (FJ17): it is money, so it is said again each day.

## 4. Behaviour of the screens
- **T356.** The word says what to do: « Ajoutez la photo du bon ». With several missing things, better a blue button that shows the empty fields when pressed.
- **T357.** Under one second: nothing, the old content stays. Known layout: grey lines of that layout. Small or unknown: a circle and a word.
- 390 px and 1440 px, keyboard, a name of 40 letters, 200 lines, empty, error, no right.
- Not done here: a new look, icons alone, dragging, a live map of people, points or ranking.

## 5. Working without waiting
- Parts A, B, C follow each other, one session at a time: A and B both touch `subcontract` and `field`. Each branch is cut from the one before. **Merge A, then B, then C.**
- In `hydra_v0`: one branch, one pull request, merged **after** part B, because the server must know the new fields first.
- For each step: read the task and its document; a test that fails on today's code; the smallest repair; the tests of the modules `hydra.py also` names; the page played on 1440 and 390 px; one commit.
- If no test can fail, the problem is not proven: write « not found » in the status, go to the next step.
- Stop and ask only for: a rule of money that two documents tell differently, a deletion, a document of the law, an existing test that must change. Then continue with the next step that does not depend on it.
- Next free: `TASKS.md`. Migrations are numbered in the order of the merges.
- An open weakness of security is never described in a commit, a pull request or a document here.

## 6. The puzzle: what the data could give later
**Nothing here is built now.** It says which small facts to keep true today, so that these ideas are possible after a real month.

| Pieces already in HYDRA | Joined, they could say | Needs first | Danger |
|---|---|---|---|
| Hours by trade + conditions of the day + quantity accepted | How many metres a team lays in a day, by diameter, depth and ground | The article written on each sheet; two finished chantiers | An average of three days taken for a truth |
| Order price + delivery + invoice, by supplier | A price of today for each article, and which supplier delivers on the day said | One year, prices with their date and place | An old price in a new tender |
| The two lines above + the contracts signed | A first price for a new bordereau, with its proof line by line | A price list checked by a person | A tender won at a loss |
| Plan of the week + output + stock + orders | « Dans 6 jours il manque 200 ml » | The plan written every week | A false alarm each morning: nobody reads any more |
| Works accepted + expected payment of the client + dues of subcontractors | The week when the money is short | Step 28, dates of payment kept | A forecast shown like a balance |
| Photos + position + article + tests + piece | The file of the network as it was laid, given to the client | Position good enough, or measured by a person | A line on a map taken for a survey |
| Stops + service orders + letters + penalties | What one month of delay costs, and what can be claimed | A lawyer for the words | HYDRA giving legal advice |
| Several companies | The usual output and prices of the trade | Written agreement of each, at least five companies | Showing a company to its rival |

All stay calculations that name their rule (D160). Three habits to teach from the first day: **the article on the sheet, the reason of a stop, the date of each paper.**

## 7. Is it a product to sell?
- The reason to buy, in our judgement: the cash box, the subcontractor and the proof of the site told together. The rest only has to be good enough.
- What stops a sale today is not a missing function: no real month, no written agreement, no server for real data, a repository still public.
- A second company starts with ready settings (small, medium, large), never with code of its own.
- The price does not count people: with a price per person the site stays on WhatsApp. To test with three companies (T233).

## 8. Decision
- **D356** — The order of work is this page. His people and machines are read from the sheet of the day; the subcontractor gets no account before three of them ask for one.
- **D357** (T295) — Money given back is recognised by the third party and the chantier, never typed twice; a nature chosen makes it an expense. Rules AR1 to AR6: `docs/modules/cash/argent-rendu.md`.
- **D358** (T316) — More than the order is written once the person says it was counted; the buyer then keeps it (the order and its approval follow) or gives it back (the stock goes down when it leaves). Rules SU1 to SU7: `docs/modules/purchase/livre-en-trop.md`.
- **D359** (T324) — A paper voucher number already used is a warning, never a refusal, because each chantier numbers its own vouchers. « N° du bon papier » is the number on the paper, « N° HYDRA » the one HYDRA gives.
- **D360** (T325) — A box without enough money still refuses; it now asks what is missing. The first money counted in a box that never moved is its starting money, never a small gain, even under the tolerance. Rules CV1 to CV5: `docs/modules/cash/caisse-vide.md`.
- **D361** (T350) — A second person looks. A payment made from the bank keeps its mark until another person says « vu ». Who sent an entry of the site does not accept it (control `SITE_SELF`, the company may choose « prévenir »). Who made an order does not approve its new price. A refused price waits until it changes. Small missing amounts of a cash count have a total of 30 days. « À regarder ce mois » names every change of a circuit. The gérant is never blocked; it is written.
