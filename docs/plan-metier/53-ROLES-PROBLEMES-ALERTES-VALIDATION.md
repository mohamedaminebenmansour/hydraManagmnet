# 53 — Every role, its problems, the time they cost, and the guard-rails that stop them

_21/12/2026. Written from a fourth private study (study D: the global view of one subcontracted water-network project,
PRJ-D), from the three earlier studies (`core/FIELD-LESSONS.md` parts A–C) and from public sources (end of file).
No real name, no real amount: companies are SOC-A (main contractor), SOC-B (our company, the subcontractor),
ST-1…ST-3 (SOC-B's own subcontractors), CLIENT (the public owner). Percentages are real; amounts are not given._

Read with: `49` (one chain), `50` (seeing the money, alerts), `30` (notification levels), `20` (workflow),
`modules/subcontract/spec.md` (T24), `core/FIELD-LESSONS.md`.

## 0. In short

- In study D the company kept **six different records of the same project**:
  - the client's décomptes;
  - the main contractor's monthly account;
  - its subcontractors' décomptes;
  - the site's daily report;
  - the cash workbook;
  - the payment vouchers.

  Each one was correct inside itself. **The problems were all in the gaps between them.**
- **An automatic comparison of the six found about 500 checks.** About 10 % were real gaps and 17 % needed a human answer.
  The company's people had never seen most of them, because nobody can compare six files by hand every month.
- **Most gaps had the same root causes:**
  1. a number was typed again instead of being taken from its source;
  2. nothing was written before money moved (contract clause, deduction rule, guarantee share);
  3. one person measured, ordered and approved;
  4. nobody closed the month (stock count, cash count, account statement signed by the other side).
- **What HYDRA must add on top of `49` and `50`:**
  - a **controls engine**: one rule = « A compared with B, by key, with a tolerance, owned by a role » (§7);
  - the **gates** of §6, each a step of the existing workflow engine;
  - a **margin per price** check before a subcontract price is signed (§1).

## 1. Sales and purchases when you are a subcontractor yourself

Owners often think « we take 70 % of the profit ». They do not. In PRJ-D the contract says:

```
Vente (sale) of SOC-B for one client décompte
  = décompte HT × (1 − 5 % retenue de garantie) × 70 % × (1 + TVA) × (1 − 1 % retenue à la source)
Achat (purchase) of SOC-B = supplies the main contractor deducts + everything SOC-B pays (STs, materials, machines, fuel, salaries)
Gain = Vente − Achat           (+ SOC-B's share of the guarantee, released at réception définitive)
```

**What was found:**
- SOC-A keeps 30 % of the HT without doing the works. It also **resells the main supplies** (pipes, special parts, sand, fuel) to SOC-B and deducts them from SOC-B's share.
- In PRJ-D these deductions were **about half of SOC-B's sales**.
- SOC-B's gain on paper was **about 15 % of its sales**. Almost all of it came from one family (pipe supply: the client price × 66,5 % is far above the supplier price).
- **Labour prices lost money:**
  - SOC-B paid its own subcontractors **more than its own share** on two price series (sand bed, pipe laying);
  - terrassement and ouvrages covered the loss;
  - nobody had compared the prices before signing.

**Rules for HYDRA:**
- **R-53-01: the subcontract « vente » is computed, never typed.**
  - The formula above is a setting of the lead contract (share %, guarantee %, RS %, TVA), versioned.
  - The account with the main contractor (T26) applies it to each client décompte and shows Vente, deductions, advances and balance.
- **R-53-02: margin per price before signing a ST price.** For each bordereau price, HYDRA shows:
  - own share = client PU × (1 − RG) × share %;
  - minus what SOC-B supplies for that price;
  - minus the proposed ST price.

  A negative margin is a **warning on the ST contract screen**, with the price and the amount at stake at the market quantity. It is not a block: an owner may accept a loss on one price to win the job.
- **R-53-03: the guarantee share is a receivable from day one.**
  - The guarantee retained by the client is a receivable of SOC-A.
  - SOC-B's share of it is a receivable of SOC-B **on SOC-A**: a line in the lead account, with its release date.
  - In PRJ-D it was written nowhere, and it was worth about 5 % of SOC-B's sales.
- **R-53-04: Vente / Achat / Gain per project, monthly, in HT.**
  - The cash workbook mixes TTC and HT. The project view must show HT (TVA collected and deductible apart).
  - It must also say which costs are not yet known (open ST balances, unbilled deliveries). « No profit before T27 » (D161) stays.

## 2. Problems by role

« Time lost » is **our estimate for a company of 20–60 people running 3–6 projects**. It is based on what rebuilding PRJ-D took and on the surveys in §3. It is not a measurement: the point is the order of size, and where the time goes.

### 2.1 Owner (gérant)

| Problem seen | Why it happens | Time / cost | Guard-rail |
|---|---|---|---|
| Does not know the real gain of a project until the end | Six records, none complete; « payé » differs between two sheets of the same workbook | 1–2 days per project to rebuild, usually done only when something is wrong | R-53-04; project page from one ledger (`50` §3.2) |
| Pays advances « on profit » to a partner as if they were ST payments | No written agreement; the cash workbook has no « partner » account | Distorts the cost of the project by a two-digit percentage | Payment nature « avance sur bénéfice » → partner account, never project cost (A12) |
| Signs ST prices without comparing with own share | Prices negotiated on site, by phone | Loss on whole price series | R-53-02 |
| Balance due by the main contractor not chased | Nobody owns the lead account; the last statement is in an Excel sent by SOC-A | Months of unpaid balance; risk of loss | Alert W-01, owner = DAF (§5) |
| Learns about problems from the accountant, months later | No alert, only files | — | Controls engine + home « À faire » (T19) |

### 2.2 DAF / accountant

| Problem seen | Why it happens | Time / cost | Guard-rail |
|---|---|---|---|
| Three different « paid » figures per subcontractor | ST sheet, journal and vouchers kept apart; materials bought « for » the ST not deducted | 0,5–1 day per ST per month to reconcile; arguments with the ST | One ST account (T24): every payment, material and advance is a line « pour qui ? » |
| Header totals that hide rows (SUBTOTAL on a filtered sheet) | Excel | Wrong balance read by everyone | No typed or filtered total in HYDRA; totals are queries (A5) |
| Invoices without a link to a BC or BL; 80 % of payments cite no invoice | Cash paid first, paperwork later | ≈ 30 % of the accountant's month spent searching papers | Payment needs a document reference (A3, T37); 3-way match (T23) |
| Main contractor edits past months between two versions of his account | His file, his rules | No proof of what changed | Each received statement stored as a version; differences listed automatically (W-08) |
| Withholding tax maybe deducted twice; VAT added on one supply from one month on | No certificate filed; prices not tied to a contract | Small amounts, but each needs a letter | RS certificate is a required document per deduction (W-12); one price per supplier and article (A9) |
| Partner's personal bank account pays project costs | Speed | The company owes the partner money that is booked nowhere | Payment from a person's account = debt to that person (A12, T37) |

### 2.3 Project manager / engineer (chef de projet, ingénieur travaux)

| Problem seen | Why it happens | Time / cost | Guard-rail |
|---|---|---|---|
| Client paid more pipe than the site laid on some diameters | Client quantity taken from the plan; site quantity from the daily report; never compared | A deduction at the final métré that nobody expects | W-04: client cumulative ≤ site laid + tolerance, per price |
| Client décomptes above the market amount by a few percent | One price far over its market quantity (sand bed ≈ ×2) | Risk that the client refuses the excess without an avenant | W-05: price cumulative > 100 % / 110 % of market; market total > 100 % → avenant task |
| ST décomptes edited by typing numbers into formulas; a section moved from one ST to another, then counted twice | Excel; no measurement line per section | A small overpayment, found only by luck | Measurement lines with location (section, PK) and author; a section belongs to one ST (C5, T27) |
| Past ST décomptes repriced later | No freeze | Disputes | Décompte frozen once issued; change = new version with reason (A14) |
| The same price number used for two different works | ST price list built by hand | No link to the client price | ST price is chosen from the bordereau, or marked « hors bordereau » (R-53-02) |

### 2.4 Site manager (chef de chantier, conducteur de travaux)

| Problem seen | Why it happens | Time / cost | Guard-rail |
|---|---|---|---|
| Keeps the best record (daily report) but nobody uses it for money | It lives in his own workbook | His work is lost; the office re-types | Site entries are the source documents (A1, `saisies-terrain.md`) |
| Pieces billed by the supplier above what the site received from him | BL not signed per line; several suppliers mixed on one sheet | A few percent of the special parts | Reception per BL line, signed on the phone, before the invoice is matched (T23) |
| Stock at the end different from « supplied − laid » | No monthly count | Pipes missing, never found | W-06 monthly count of high-value items; gap = decision with a person (`31` §4) |
| Pays sand and machines « through » a subcontractor | Fast, cash on site | Costs land on the wrong account; no supplier invoice, no VAT | Payment « pour qui ? » + beneficiary must be the supplier (A10) |
| Signs alone: measures, orders, approves | Small team | Fraud risk; also honest mistakes nobody sees | Toxic pairs (`ToxicPairService`); amount thresholds (§6 G4) |

### 2.5 Storekeeper / equipment and fuel follower (magasinier, pointeur)

| Problem seen | Why it happens | Time / cost | Guard-rail |
|---|---|---|---|
| Cement and steel: delivered ≠ bought ≠ used | Cash lines give an amount, not a quantity; no issue note | Material lost with no trace | Issue note per ST / ouvrage; theoretical consumption from the bordereau (§4); W-07 |
| Fuel charged to the STs above fuel received | Fuel from two sources, allocated by hand | Small, but a dispute with each ST | Fuel ledger: received (litres) → issued per machine or ST; telematics later (§4) |
| Machine advances not deducted from the pointage | Advance paid by cash, pointage kept apart | One advance per machine per month | Open advance per person or owner, deducted automatically (A2, T25) |

### 2.6 Subcontractor (ST), worker, supplier

| Problem seen | Why it happens | Time / cost | Guard-rail |
|---|---|---|---|
| Does not know what he has been paid, what is deducted, what is left | He gets cash and a décompte with another company's letterhead | Disputes, slow work, threats to stop | ST statement (one page) sent monthly, signed by both (T24; portal later) |
| Paid late | Client pays late → main contractor late → SOC-B late (« domino », §3) | Cash stress; higher prices next time | Forecast (T31) shows the chain; partial payment rules written in the contract |

### 2.7 Main contractor and client (outside the company)

- **Main contractor:**
  - He sends his account as an Excel, changes it, and takes a client décompte at another amount than the client's own figure.
  - HYDRA cannot control him. It can keep each version, recompute his account (T26) and list the differences, with the client's figure as proof.
- **Client:**
  - His décompte is the reference for quantities and prices. It arrives as a PDF or .xls.
  - HYDRA must import it (cumulative per price) to run W-04 and W-05.

## 3. How much time goes, and why (public studies)

- **US survey of construction leaders (FMI with PlanGrid, 2018):**
  - **35 % of working time is non-productive**: per week, 5,5 h searching for project data, 5 h on conflict resolution, 4 h on rework;
  - miscommunication and poor project data cause **48 % of rework**.
- **UK and Ireland survey (Procore with Dodge):** about **18 % of project time is spent searching for information** and **28 % is lost to rework**.
- **Payment:**
  - US surveys: only about one contractor in eight says it is always paid on time;
  - academic work (UK, New Zealand) names the causes: contract issues, weak payment processes, disputes, retention and the « domino effect » down the chain.
- **What study D adds:**
  - In a small company, the « searching » is done by the owner and the accountant, at month-end or when a dispute starts.
  - Rebuilding one project's money took an expert several days with scripts. **The company's people cannot do it monthly by hand.** So they don't, and the gaps are found late, when the money is gone.

These are self-reported surveys from other countries; use them for size, not as Tunisian facts.

## 4. How large companies and ERPs solve it

| Problem | What large companies do | Source of the method | HYDRA place |
|---|---|---|---|
| Paying for goods not received | **3-way match**: order, receipt, invoice must agree before payment; tolerance per line | ERP standard (SAP, Dynamics, Sage); construction tools match at delivery on the phone | T23 done; add BL-per-line signature on site |
| Overspending a budget | **Commitments**: an order reserves budget; « availability control » warns or blocks when committed + actual > budget × tolerance | SAP PS AVC | `cost` module; G1 below |
| Retention mixed with discounts | **Retention is its own ledger**: receivable (from the client) and payable (to STs) apart, with a release date and condition | Construction ERPs, AP automation guides | T24c (ST side); R-53-03 (lead side) |
| ST bills drifting | **Fixed deduction order** on every ST bill: gross → previous → retention → advances → materials supplied (back-charges) → RS → net | Construction ERP RA-bill practice | T24 bon |
| Deducting materials from a ST | A **back-charge / contra** is valid only if the contract says so, with notice and evidence | Back-charge practice (US, UK) | G0: clause « fourniture par l'entreprise, déduite » required before any deduction |
| Material loss | **Material reconciliation**: opening + received = issued + closing; issued vs **theoretical** (bordereau quantity × ratio); tolerance (e.g. cement 2–3 %, steel 3–5 %), above it a root-cause note | Indian PMC practice; academic wastage studies | W-07, monthly |
| Fuel theft or mistakes | Fuel card or tank log + machine hours or telematics; alert on litres per hour out of range | Fleet and telematics practice | Fuel ledger (§2.5), later telematics |
| Petty cash | **Imprest float**: fixed amount, receipts for every exit, refilled by the amount spent, reconciled by someone else | Accounting controls | T25 done/review |
| One person doing everything | **Segregation of duties** and dual approval above a threshold; job-site audits | Fraud-control guides | Toxic pairs; G4 |
| Margin found too late | **Monthly WIP / cost-to-complete**: earned vs billed vs cost; « profit fade » analysis | Construction accounting (CFMA and others) | T30 after T27 |
| Quantity disputes | **Daily report signed the same day**, quantities with location, photos linked to the entry | Field-software practice | `saisies-terrain.md`, `37` offline |

## 5. The warning system: the alert catalogue

The levels come from `30`: **info**, **à faire**, **urgent**, **bloquant**. Each alert has a role that owns it, one action and a link to the proof (`50` §5: « one person, one action »).
Thresholds are company settings. Alerts already specified in `50` §5 are not repeated here.

| Code | Rule (A vs B) | Data | Owner | Level |
|---|---|---|---|---|
| W-01 | Balance due by the main contractor > 0 and not received N days after his statement | lead account (T26), bank | DAF | urgent |
| W-02 | Lead account takes a client décompte at an amount ≠ the client's figure | client décompte import, lead account | DAF | à faire |
| W-03 | Proposed ST price > own share of the same price (R-53-02) | bordereau, lead contract, ST contract | owner | à faire (on signing) |
| W-04 | Client cumulative quantity > site laid quantity + tolerance, per price | client décompte, site entries | engineer | urgent before réception |
| W-05 | Price cumulative > 100 % (warning), > 110 % (urgent) of market; market total > 100 % → « avenant » task | client décompte, bordereau | engineer + owner | à faire / urgent |
| W-06 | Stock calculated (received − laid − returned) ≠ counted, per article, at month close | stock, count | site manager | à faire; bloquant for month close above tolerance |
| W-07 | Issued vs theoretical consumption above tolerance (cement, steel, sand) | issue notes, bordereau ratios | storekeeper | à faire |
| W-08 | A received statement (main contractor, supplier) changed a closed month | document versions | DAF | à faire |
| W-09 | Supplier billed more than received from him, per article | BL lines, invoices | purchasing | bloquant on payment (T23 rule) |
| W-10 | ST décompte total ≠ ST account « invoiced »; ST paid > invoiced + open advance | ST account | DAF | urgent |
| W-11 | Material or machine bought « for » a ST with no deduction rule in his contract | payment « pour qui ? », ST contract | DAF | à faire |
| W-12 | RS deducted with no certificate after N days | deductions, documents | accountant | à faire |
| W-13 | Same amount, same beneficiary, similar text within 30 days (possible double payment) | payments | accountant | à faire |
| W-14 | Payment > threshold approved by one person only, or by the requester | approvals | owner | bloquant (rule) |
| W-15 | Payment from a person's own account for the company | payment mode | accountant | à faire (creates the debt) |
| W-16 | Advance open more than N days, or above ceiling, per person or ST | advances | DAF | urgent |
| W-17 | Fuel issued > fuel received; litres per machine-hour out of range | fuel ledger, pointage | equipment follower | à faire |
| W-18 | Guarantee share not recorded on a lead contract with retention | lead contract | DAF | à faire (once) |
| W-19 | Daily report not signed by the end of the next day | site entries | site manager | info → à faire |
| W-20 | Same price number used for two different works in ST prices | ST contract | engineer | à faire |

**Anti-fatigue rules (from `30`):**
- An alert opens once and closes when its cause is gone or a person decides, with a reason.
- An alert never repeats daily.
- The home page shows counts, not lists.

## 6. Validation gates (workflow)

Each gate is a step of the existing process engine (`ProcessService`, rules with conditions; `20`). **A gate is blocking only where the money would otherwise move on a false basis.**

| Gate | When | Checks (blocking in bold) | Who signs |
|---|---|---|---|
| G0 Contract | Before the first order or ST work | Share %, RG %, RS % set on the lead contract; **guarantee share line created**; ST contract: prices chosen from the bordereau, W-03 shown; **deduction clause** if SOC-B will supply materials | owner |
| G1 Order (BC) | Order sent | Budget line exists; committed + actual ≤ budget × tolerance (warn) | project manager; owner above threshold |
| G2 Receipt (BL) | Goods arrive | **BL lines signed on site**, quantities, photo of BL | site manager or storekeeper |
| G3 Invoice | Invoice arrives | **3-way match** (T23), price = contract price | purchasing |
| G4 Payment | Before money leaves | **Document reference** (invoice, décompte, bon); **two persons above threshold**, never the requester alone; open advances deducted | DAF + owner |
| G5 Attachement | ST measurement | Quantities with location; **≤ site laid quantity**; a section belongs to one ST | engineer + ST (both sign) |
| G6 Décompte | Issued (client or ST) | Arithmetic recomputed; **frozen after issue**; changes = new version with reason | engineer, DAF |
| G7 Month close | Each month | Cash counted (T25); stock counted for high-value items (W-06); ST statements sent; lead statement received and compared (W-02, W-08) | DAF; owner signs the month (`MonthReviewService`) |
| G8 Project close | Réception provisoire → définitive | Final métré vs client (W-04); stock returned or sold; guarantee release date set; all advances closed | owner |

## 7. Architecture: a controls engine

> **Built from `docs/modules/check/spec.md` (D174, 22/12/2026), which wins over this section:** calculated instead of stored, no run on events, package `check`.

In study D, about 500 checks were written as Python scripts, and every one had the same shape. HYDRA should have that shape as data, not as code per check.

```
Control
  code, title (FR), domain, owner role, level, tolerance (absolute, %)
  source A: a named query returning (key, value, evidence link)
  source B: same
  rule: equal | A ≤ B | A ≥ B | ratio in [x, y]
Run (per company, per chantier, per month or on event)
  → result per key: OK | GAP (amount) | NO DATA
  → a GAP above tolerance opens or updates an Alert (one per control + key), closed when OK again or decided
```

**Design rules:**
- **Sources are queries over the ledgers HYDRA already has:**
  - `cash` (payments, advances);
  - `purchase` (BC, BL, invoices, `match/`);
  - `stock`;
  - `subcontract` (T24);
  - client décompte (T27);
  - lead account (T26).

  No second copy of the data (`50` §9.1).
- **Every result carries its evidence:** document id and line for A and for B. The screen shows both side by side. This is the « Preuve 1 / Preuve 2 » the owner workbook of study D used, and the owner understood it at once.
- **Controls are seeded by HYDRA and switched on per company.** The thresholds are settings. A new control needs no migration, only a query name from an allow-list (no free SQL from users).
- **Runs on events** (`domain_event`: BL received, payment submitted, décompte issued) **and at month close.** `MonthChecks` already has the « blocks and warnings » list: it becomes the list of controls with level bloquant.
- **Imports count too.** The `controle` module (Excel archive) can run the same controls on old data. That is how a new customer sees, on day one, what this study showed by hand.

The controls engine joins things that exist (`event`, `period/MonthChecks`, `purchase/match`, alerts of T29). It is a new package `tn.hydra.control`, not a rewrite.

## 8. Order of work (proposal, for `TASKS.md`)

1. **T38 Controls engine, base:** the model of §7, five controls first (W-09 exists in T23; W-10, W-13, W-14, W-16), and the « deux preuves » screen. Spec first.
2. **T39 Margin per price and the subcontract vente (R-53-01, R-53-02, W-03):** needs T24 and T26.
3. **T40 Client décompte import and quantity controls (W-04, W-05):** part of T27.
4. **T41 Material and fuel reconciliation (W-06, W-07, W-17):** needs stock issue notes per ST / ouvrage.
5. **T42 Gates G0 and G7 as workflow templates** (`20` §9 ready models).

## 9. Questions for the gérant (add to `28`)

- **Q-53-1:** Should a negative margin on a ST price block the contract, or only warn? (Proposed: warn, with the owner's reason kept.)
- **Q-53-2:** Which tolerance for stock and material gaps per family? (Proposed defaults: pipes 0,5 %, cement 3 %, steel 5 %, sand 5 %.)
- **Q-53-3:** Above which amount does a payment need two persons? Is it the same for cash and bank?
- **Q-53-4:** Who owns the account with the main contractor: the DAF or the project manager?

## Sources (read 21/12/2026)

- [Construction Disconnected, FMI and PlanGrid (Autodesk summary)](https://www.autodesk.com/blogs/construction/construction-disconnected-fmi-report/); [press release](https://www.prnewswire.com/news-releases/new-research-from-plangrid-and-fmi-identifies-factors-costing-the-construction-industry-more-than-177-billion-annually-300689826.html)
- [Construction teams lose 43 days finding information (Procore and Dodge, UK and Ireland)](https://insitemagazine.co.uk/construction-teams-lose-43-days-finding-information/)
- [Three-way match (Archdesk)](https://archdesk.com/glossary/three-way-match); [Procore purchase orders](https://www.procore.com/fc/purchase-order); [Microsoft Dynamics three-way matching policies](https://learn.microsoft.com/en-us/training/modules/accounting-distributions-invoice-validation-dyn365-finance/5-three-match-policies)
- [SAP PS budget availability control](https://blogs.sap.com/2014/04/07/sap-ps-configure-budget-availability-control/)
- [Construction AP: progress billing, retention, ST invoices (Peakflo)](https://peakflo.co/blog/construction-ap-automation-progress-billing-retention); [Job costing, retention, subcontract valuation (Timeline)](https://timelinedigi.com/blog/construction-erp-job-costing-retention-progress-billing); [BOQ and RA billing (Syvasoft)](https://www.syvasoft.com/blog/construction-erp-project-costing-boq-subcontractor-billing)
- [Back charges (Levelset)](https://www.levelset.com/construction-contracts/back-charges/); [Back charges in construction practice (IBA)](https://www.ibanet.org/article/0f7095e7-35ac-40d1-9150-22fc36034c2b); [Contra charges (Archdesk)](https://archdesk.com/glossary/contra-charge)
- [Material reconciliation statement (InfraLens)](https://infralens.in/pmc/billing/material-reconciliation-statement); [Materials reconciliation (Archdesk)](https://archdesk.com/glossary/materials-reconciliation)
- [Fuel theft in construction (Transpoco)](https://www.transpoco.com/blog/fuel-theft-in-the-construction-industry-a-silent-drain-on-profits); [Telematics in construction (Geotab)](https://geotab.com/blog/telematics-in-construction/)
- [Internal controls against fraud in construction (LBMC)](https://www.lbmc.com/blog/internal-controls-fraud-construction/); [Antifraud checklist (Weaver)](https://weaver.com/resources/antifraud-checklist-construction-companies)
- [How to read a WIP schedule (CFMA)](https://cafe.cfma.org/blogs/michael-dedo/2026/07/06/how-to-actually-read-a-wip-schedule); [Profit fade analysis (CLA)](https://www.claconnect.com/en/resources/articles/profit-fade-analysis-helps-construction-companies-keep-projects-on-track)
- [Construction daily reports (Fieldwire)](https://www.fieldwire.com/blog/construction-daily-report/)
- [Causes of payment problems, New Zealand (AJCEB)](https://epress.lib.uts.edu.au/journals/index.php/AJCEB/article/download/4214/4542?inline=1); [Levelset payment report](https://levelset.com/blog/2019-national-construction-payments-report)
