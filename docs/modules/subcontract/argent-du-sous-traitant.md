# All the money of a subcontractor, and who asks what to whom

> 24/12/2026, asked by the owner: workers by trade, driver, mechanic, chef d'équipe, chef de projet, requests that climb, configurable for each size of company, automatic / manual / hybrid.
> **Study: rules proposed, nothing coded.** Task **T161**. The order of work is in [`ROAD.md`](../../product/ROAD.md). Every figure is invented.
> Builds on `spec.md` (ST1–ST15), `contrat-signe.md` (SG1–SG5), `plan-metier/27` (options), `plan-metier/49` (account), `product/SUBCONTRACT-MODEL.md`.

## 1. In short
1. The account of the subcontractor is right for the simple case. **Six money lines of real life have no place in it**: our machines, our people, fuel, the repayment of an advance little by little, penalties, work paid by the hour.
2. The owner's chain is right: subcontractor → chef d'équipe → chef de projet → the person responsible. **But a request must stop at the first person who may decide**, otherwise the small company waits for people it does not have.
3. Company size changes **who** does an act, never **which** acts exist. So: one engine, three ready settings, everything changeable.
4. **The law of 2025 changes the risk.** If a subcontractor does not pay his workers, the company may have to pay them. A lawyer must answer two questions before the first real contract (§7).

## 2. Everything that moves between him and us
| # | Line | Who says it on site | Proof | In HYDRA today |
|---|---|---|---|---|
| + 1 | Work by quantity | Chef d'équipe, métreur | Attachement | Yes |
| + 2 | Extra work, not in the contract | Chef de projet | Signed avenant | Yes, by avenant |
| + 3 | Work by the hour (régie) | Chef d'équipe | Sheet of the day, signed | **No** |
| + 4 | Price higher, bonus, compensation for waiting | Chef de projet | Letter, avenant | Only by avenant |
| − 5 | Retention (guarantee) | Contract | Contract | Yes, with its release |
| − 6 | Material given | Storekeeper, chef d'équipe | Exit « Remis à » | Yes; returns: no |
| − 7 | Our machine works for him | Chef d'équipe | Hours of the day | **No**: only a machine paid to a renter |
| − 8 | Our people work for him: driver, pipe layer, labourer | Chef d'équipe | Hours of the day | **No** |
| − 9 | Fuel given | Storekeeper, driver | Exit, litres | Litres are noted, not linked to his account |
| − 10 | Somebody paid in his place | Finance | Payment | Yes |
| − 11 | His work repaired by us | Quality, chef de projet | Photo, notice, cost | **No** |
| − 12 | Penalty for delay | Chef de projet | Contract, dates | **No** |
| − 13 | Tax withheld when paying | Finance | Certificate | Waits for the accountant (T24d) |
| 14 | Advance, then its repayment | Chef de projet | Receipt, contract | Yes (T167, `avance-reprise.md`) |
| 15 | Payments | Finance | Bank, receipt | Yes |
| 16 | His invoice | Office | Photo | **Not joined to the account** (road, step 2) |

**The advance, in figures.** Work validated 40 000 · retention 5 % = 2 000 · pipes 3 000 · our excavator 20 h × 90 = 1 800 · fuel 400 → **due 32 800**. Already paid on work: 15 000. Advance paid at the start: 10 000.
- Today HYDRA takes back the whole advance at once: 32 800 − 15 000 − 10 000 = **7 800 to pay**.
- The contract says « 10 % of each situation », 4 000 this time: 32 800 − 15 000 − 4 000 = **13 800 to pay**, 6 000 of advance still open.
Both are correct arithmetic; only the contract says which one is right. HYDRA must ask it once, in the contract.

## 3. Rules of the money
- **AS1 — One account, one place.** Every line above is a line of the same account, with its proof. No second total anywhere.
- **AS2b (T182) — Said before the payment**: « 2 choses données à ce sous-traitant attendent une décision ». Without it his last situation was paid in full while the pipes given to him were not deducted yet (`cash/operation/SubcontractorDue`).
- **AS2 — The contract decides once**, for each kind of thing (material, machine, driver, fuel, lodging…): *he brings it · we give it free · we give it and deduct it, at this price*. Nothing said = « à décider », shown, never deducted (ST7).
- **AS3 — A deduction is told the same day**, not at the end. Sources agree: say it as it happens, with photo and hours, and give the time to answer [1][2]. A surprise at the last payment is a dispute.
- **AS4 — Three states**: proposed by HYDRA → accepted or contested → decided by the person with the right. A contested line stays visible and is not deducted until decided.
- **AS5 — Repayment of the advance**: all at once, a share of each situation, or fixed amounts. HYDRA proposes the amount, a person may change it with a reason.
- **AS6 — Fixed order of the calculation**: works → extra → retention → material, machines, people, fuel → paid for him → penalties → withholding → **due** → paid → advance still open → left (order corrected by D283: an advance is money he holds, not a deduction). Same order on the screen, the PDF and Excel.
- **AS7 — Penalty never automatic.** HYDRA counts the days and takes away the days stopped by us or by the client; a person decides. Default: off.
- **AS8 — Before each payment, one page « Relevé »**: he reads it, says yes or contests; the signed photo closes the discussion.
- **AS9 — Our costs and his work never mix**: his workers' hours have no cost for us (FJ14); our people lent to him have a cost **and**, if the contract says so, a deduction.

## 4. Workers, machines, mechanic
HYDRA has « Métiers et engins » (trade or machine, cost of an hour from a date, own or hired) and the sheet of the day. Missing: for whom it worked, who drives, what a breakdown costs.
- **OM1 — A trade and a number, not a name.** « 4 poseurs, 8 h ». Names of our own employees come only if the company asks and after the declaration of personal data. **Never the names of the subcontractor's workers.**
- **OM2 — Ready trades, changeable**: chef d'équipe, poseur, soudeur PEHD, maçon, ferrailleur, coffreur, manœuvre, conducteur d'engin, chauffeur, mécanicien, topographe, gardien.
- **OM3 — Each line of the sheet says for whom**: our work, or lent to ST-A. One press, default « our work ». This is the only new question on site.
- **OM4 — The driver is a line of people, apart from the machine**: otherwise he is counted twice. Sources ask the same: operator in labour, machine in equipment [3].
- **OM5 — A hired machine is checked with its invoice**: hours of the sheets against hours invoiced, the gap shown. Hours of breakdown are shown apart.
- **OM6 — Breakdown**: photo and « En panne » by the driver or chef d'équipe → the mechanic sees it → parts are ordinary expenses with the machine named → « Réparé ». HYDRA then says the days lost and the cost of the year per machine.
- **OM7 — The mechanic has one screen**: machines stopped, what is missing, done. No amount.
- **Not now**: pay slips, CNSS declarations, GPS of machines, maintenance plan.

## 5. The request that climbs
**One button on site: « J'ai besoin de… »** material · machine · people · money · other. Photo or voice, quantity, for when. The chef d'équipe also types for the subcontractor (« demandé par ST-A »).

```
ST-A asks ──► Chef d'équipe ──► Chef de chantier* ──► Chef de projet ──► who acts:
              « vraiment utile ? »   « déjà chez nous ? »   « dans le budget ? »   material: storekeeper, then buyer
              * if the company has one                                              machine, people: planning · money: finance
```
- **DM1 — It stops at the first person who may decide** for this kind and this amount. 20 couplings in the store: the chef d'équipe is enough. 600 m of pipe: chef de projet, then the buyer.
- **DM2 — A level nobody holds is passed over**, and written « pas de chef de chantier ». A person who is asker and next level is passed over too. **The last visa is never passed over**: somebody else, or the gérant.
- **DM3 — A request ends as something**: exit from the store, transfer, order, day of a machine, money sent, or a refusal with a reason. It never moves money or stock alone.
- **DM4 — HYDRA answers first what it knows**: in stock here · at another chantier · already ordered, arriving on… · more than the need of the bordereau · contract: he must bring it himself.
- **DM5 — Urgent = act now, explain after.** Danger, water leak, people blocked: the chef de chantier acts within a limit; the reason and the paper are asked within 2 days.
- **DM6 — Silence never means yes.** After the delay: reminder → replacement → the level above. Money is never approved by a delay.
- **DM7 — The asker sees where it is and who has it**, on one line, and never an amount he may not see.

## 6. Automatic, hybrid, manual
| Way | What HYDRA does | Where it is allowed |
|---|---|---|
| **Automatic** | All conditions are true: it passes alone and writes which rule | Small acts without money: exit under a limit, in stock, in the contract |
| **Hybrid** (default) | Checks everything. All green: one press. One doubt: it goes to the next person with the reason | Requests, attachements, orders, payments |
| **Manual** | Each level reads and signs | What the company wants to look at |

- **VA1 — Money never leaves automatically**, in any setting. HYDRA prepares, a person sends.
- **VA2 — The four modes exist: nothing, warn, ask a reason, block** (« Contrôles », D229). New rules of this page join that list; no second list.
- **VA3 — Block little.** In hospitals, where this was measured, hard stops work better than warnings, but people then type false data to pass, and one study found 73 % of warnings ignored [4][5]. So: block only what cannot be repaired; a reason for what is serious; a warning for the rest; and each month HYDRA says which warning is always ignored, to remove it.
- **VA4 — Proposed to block at first**: the payee certifies his own work (exists) · approving one's own payment (exists, except the gérant) · the same invoice paid twice.
- **VA5 — Three levels of setting**: company → chantier → contract; the nearest wins. A signed contract keeps its settings (FLX-03, FLX-04).
- **VA6 — A change of rule shows its effect before saving, and never touches a request already started** (D244).
- Every decision is a written rule; no learned model (D160).

## 7. Company size
| Act | **Petite**: 1 to 5 in the office | **Moyenne**: 6 to 30 | **Structurée**: more, or several chantiers |
|---|---|---|---|
| Asks | Chef d'équipe or chef de chantier | Chef d'équipe | Chef d'équipe |
| Useful? | Gérant | Chef de chantier or chef de projet | Chef de chantier, then conducteur |
| Budget? | Gérant | Chef de projet | Chef de projet, direction above a limit |
| Buys | Assistant | Buyer | Buyer, comparison of quotes |
| Checks the invoice | Assistant | Finance | Finance, then control |
| Pays | Gérant | Finance prepares, gérant approves | Finance; gérant above a limit |
| Levels before a payment | 2 | 3 | 3 or 4 |

In all sectors together, 98,4 % of Tunisian private companies had fewer than 10 employees in 2021 [6]. The figure for construction alone was not readable. **So the small setting must work on the first day, without configuration**, and the big one is the small one with more levels.

**Trap found in the code, 24/12/2026.** Creating a role, or duplicating « Chef de chantier » into « Chef d'équipe », always gives a role for **the whole company** (`RoleService`, `scope_type 'ALL'`), and no screen changes it. The new chef d'équipe would see every chantier. To correct first (road, step 1).

## 8. The law: what must be asked to a lawyer
Read in comments and in the press, **not in the official text**: this is not legal advice.
| Point | What the sources say | For HYDRA |
|---|---|---|
| Lending workers is forbidden (law 2025-9, art. 28) | Fine of 10 000 DT, doubled for a company [7] | No screen to manage or pay the workers of a subcontractor. The model « Tâcheron: the company manages all » of `SUBCONTRACT-MODEL.md` §3 is **not built** before the lawyer's answer |
| A contract of works stays allowed if three conditions are true (art. 30) | Special technical skill · **not the permanent main activity of the company** · the workers are not under its orders [7][8] | **Question 1: a pipeline company that subcontracts pipe laying, is it allowed?** |
| Guarantee of 20 % of the contract (art. 30 quater) | Given by the subcontractor to a bank within 3 days; for wages and social contributions [9] | Paper of the contract: yes / no / not needed, amount, date |
| Wages not paid after 7 days | The company pays in his place, then takes it from the guarantee; workers and the social fund may turn to the company [7][9] | Before each payment: « ses ouvriers sont payés » yes / not said. Warn by default. No names, no amounts |
| Public contracts (decree 2014-1039, art. 88, 89) | Written agreement of the buyer before; the main company stays responsible; the buyer may pay him directly if the contract says so [10] | Agreement: exists (SG2). **Question 2: a direct payment must leave our debt without passing by our bank** |

An unfinished point: lending **our** driver with **our** machine to him is not the same as taking his workers; ask it in the same visit.

## 9. What not to do
- Eight levels for everybody: people go back to WhatsApp.
- A screen for each role with the same data: one page, and what each may see.
- Pay per worker of the subcontractor.
- A penalty or a deduction written by a machine.
- A setting for each doubt: a setting nobody changes is removed after the trial (DP-32).

## 10. Questions for the owner
| # | Question | Until the answer |
|---|---|---|
| 1 | Our excavator works for him: do you deduct it? At which price: our cost, or a rent? | « À décider » each time |
| 2 | The advance: taken back at once or little by little? | Asked in each contract |
| 3 | Has each chantier a chef d'équipe **and** a chef de chantier? | A missing level is passed over |
| 4 | Up to which amount may a chef de projet say yes alone? | 1 000 TND |
| 5 | Is your mechanic yours, or from outside? | Both possible |

## Sources
[1] [Procore, back charges](https://www.procore.com/library/construction-back-charges) · [2] [Archdesk, contra charges](https://archdesk.com/product/best-practices/contra-charges-and-back-charges) and [National Law Review](https://natlawreview.com/article/documenting-backcharges-construction-projects) ·
[3] [Workyard, equipment job costing](https://www.workyard.com/blog/how-to-track-construction-equipment-job-costing) (a seller) ·
[4] [Review of hard stops](https://pmc.ncbi.nlm.nih.gov/articles/PMC7646870) · [5] [Study of ignored warnings](https://pmc.ncbi.nlm.nih.gov/articles/PMC6748819) (both read as search summaries; hospitals, not construction) ·
[6] [INS, companies by size](https://ins.tn/statistiques/93) (815 804 of 828 821) ·
[7] [Paie-Tunisie, law 2025-9](https://paie-tunisie.com/412/fr/360/publications/nouvelle-loi-relative-aux-contrats-de-travail-n-9-2025-du-21-mai-2025) · [8] [CHA Expertise](https://chaexpert.com/modification-code-travail/) ·
[9] [Tuniscope on the order of 23/09/2025](https://www.tuniscope.com/article/414218/actualites/societe/decryptage-de-l-arrete-ministeriel-du-23-septembre-2025-sur-les-garanties-financieres-expliquant-l-article-30-quater-du-code-du-travail-492622) ·
[10] [Guide of public contracts 2015](https://pdfcoffee.com/guide-marches-publics-tunisie-pdf-free.html) (unofficial copy; the decree was reported under revision in 2026) ·
Roles on a site: [Onisep](https://www.onisep.fr/ressources/univers-metier/metiers/chef-cheffe-de-chantier) (France).

**What was not found**: how Tunisian companies really pass requests and pay tâcherons; hire of machines with driver in Tunisia; the official text of the law. The owner's experience and three visits are worth more than another search.
