# ROAD-9 — repair, then one real month (27/12/2026)

> **The order of work is now `ROAD-11.md` (owner, 28/12/2026).** This page keeps the detail of its tasks, its decisions and the gate.
> Written by Claude account2 from five reviews made the same day. The owner may change the order.

## 1. The decision
**Stop adding. Repair, simplify, then use it one real month in one company.**
The five reviews agree: HYDRA does more than its rivals on cash, subcontractors and proofs, but nobody has worked a full month with it.
A new module now makes it heavier and proves nothing. Target: usable every day about 24/02/2027.

| Review | Question it answers |
|---|---|
| `SECOND-OPINION-2026-12-27.md` | Which numbers can become wrong? (T290 to T299) |
| `../modules/project/REVUE-2026-12-27.md` | Chantier, folders, people, documents (T300 to T311) |
| `REVIEW-DAILY-WORK-2026-12-27.md` | One day of each job, screen by screen (T312 to T322) |
| `ERP-COMPARISON-2026-12-27.md` | HYDRA beside other products, what not to copy |
| `REAL-WORKFLOW-GAPS-2026-12-27.md` | HYDRA beside how the work is really done (T323 to T329, T331) |

## 2. How to work on it
1. Take the first `todo` of the lowest wave whose « waits for » is empty. Write your name on it in `TASKS.md`, in your branch.
2. First a test that fails on today's code. No failing test: the problem is not proven, say so and stop.
3. One lane = one session = one branch. **Two sessions never share a lane.** Money (lane M) is one session only.
4. `TASKS.md`, `docs/MAP.md`, `docs/core/IMPACT-MAP.md` conflict often: keep the lines of both sides.
5. A task is finished when it is merged and the owner has clicked it once.

| Lane | Files it owns |
|---|---|
| **M** money and purchase | `cash`, `purchase`, `stock`, `market`, `subcontract` |
| **P** chantier and documents | `project`, `document`, `process/ApprovalRuleService`, `features/projects` |
| **S** site | `field`, `place`, `hydra_v0` |
| **F** screens | `shared/`, texts, forms, other `features/` |

**Are parallel sessions a good idea?** Yes for two or three lanes that touch different files. No for more: each branch must be read,
merged and tried by one person, the owner. That person is the limit, not the machines.

## 3. The waves
Size: S = one file or two, M = one module, L = several modules. Status is in `TASKS.md`, not here.

### Wave 1 — the numbers and the rights are true (before any real data)
| Task | What | Lane | Size | Waits for |
|---|---|---|---|---|
| T330 | A document follows its chantier (D348) | P | S | |
| T290 | One truck enters once; stock never under zero; the order cap counts the whole note (D349) | M | M | |
| T294 | Received order not cancelled; line of its own order only; supplier of the invoice = supplier of the order | M | S | |
| T291 | a. A draft that pays an invoice stays money out. b. One single door to pay: the two old addresses keep no withholding; move the tests to `/api/cash/operations`, prove the site ticket keeps it too, then remove them | M | M | |
| T312 | One decimal box for every quantity: comma and dot | F | M | |
| T313 | Wrong words: cost message, code shown on « Saisies de terrain » | F | S | |
| T301 | « Règles » tells the truth | P | S | |
| T302 | Revisions never block | P | S | |
| T305 | Creating a chantier refuses mistakes | P | M | |
| T323 | Import of a real price list reads its quantities; refuse a list with none; two-row articles joined | P | M | T305 |
| T297 | a. A unit that is not the one of the article is refused or converted. b. A posted payment is not dated years ahead | M | S | T290 |

### Wave 2 — each person can do their day
| Task | What | Lane | Size | Waits for |
|---|---|---|---|---|
| T300 | Document list readable, first on a phone | F | S | |
| T303 | Default rights that match the work (plans for the chef de chantier, delivery notes for the magasinier) | P | M | T330 |
| T292 | « Annuler cette quantité » on an accepted entry, with a reason, never erased | S | M | |
| T293 | A payment keeps its photos and PDF, never a voice; a cancelled receipt puts its entry back « à vérifier » | S | M | T290 |
| T314 | Second decision: the server's sentence is seen. A décompte ready to issue or to hand in is on the home page and in « Mes actions » | F | M | |
| T315 | Work of the site has one named checker; one count everywhere | S | M | T292 |
| T316 | Delivery above the order: recorded, the buyer decides | M | M | T290 |
| T317 | A phone form asks before it loses text | F | M | T312 |
| T318 | One question before closing a month and confirming an order; past delivery date asked | F | S | |
| T306, T308 | Delete an empty chantier, close a finished one; remove a person who left | P | M | T305 |
| T307, T309 | Add a document in one step; rename, approve and find it | P | M | T302 |
| T319 | Page of a cash box: one balance, one list | F | M | |
| T320 | « Cette page n'est pas dans vos droits » in place of a silent return home | F | S | |
| T321 | Words: English text, document numbers, amounts in messages | F | S | |
| T324 | Same bon number on two sites: warn, do not block | M | S | |
| T325 | Box below zero: « Une entrée manque ? » with a button that writes it | M | S | |

### Gate — the real month (T231, then T12)
Three people try it for one hour each: a site manager, a finance person, the owner of the company. Then one real month beside the Excel.
**Pass:** same totals as the Excel to the millime, each person enters their day without help, no fact typed twice.
**Fail:** repair what they showed, nothing else, and do the month again.
Not in code, only the owner: agreement signed (O6), lawyer and personal data (O12), repository private (O10 then O9), server (O11), one backup restored.

### Wave 3 — money rules that need a person outside
| Task | What | Lane | Waits for |
|---|---|---|---|
| T295 | Money given back is counted, client and subcontractor | M | T291 |
| T296 | Repayment of the advance on the cumulated work | M | accountant |
| T326 | Base of the taxes kept by the client | M | accountant |
| T327 | The account with a main contractor (`docs/modules/market/titulaire.md`) | M | owner: which chantiers |
| T328 | Invoice to the client | M | accountant |
| T329 | Invoice shared by two sites, or issued for another company | M | accountant |

### Wave 4 — after the month, only what users asked
T304 and T310 (one place for who does what, folders of the company) · T322 (fewer choices: the day of each job on one page, the rest hidden until asked) ·
T298, T299, T311 (dead code, duplicates, unused addresses) · T332 (approving waits for an upload) · T331 (small gaps of the real workflow: bank sheet, due date of a « traite », profit paid, default folders).

## 4. Frozen until the gate is passed
New modules, tenders, price revision, BIM, a second chat, full accounting, any AI in the product (D160). A good idea becomes one line under wave 4.

## 5. Decisions
- **D348** — A folder never opens wider than its chantier. Every door of a document asks `FolderAccessService.mayOpen` or `assertAccess`, never `canAccessFolder` alone.
- **D349** — An action that enters or takes out goods waits for its turn: the reception, then its order, then the place. An order with a living reception is not cancelled: cancel the reception, or close the order.
- **D350** — A draft that pays an invoice cannot become money in or a transfer.

## 6. For the accountant and the owner (each blocks a task)
1. The base of each tax kept by the client (T326). 2. How the repayment of the advance is calculated after a correction (T296).
3. An invoice shared by two sites or issued for another company (T329). 4. Are workers paid from the site box? 5. Do your contracts have a price revision?
