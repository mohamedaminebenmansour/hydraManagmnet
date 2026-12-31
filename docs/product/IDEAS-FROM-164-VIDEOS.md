# What 164 long videos of construction software teach (31/12/2026)

> Idea for later. **Not approved for code; it changes no order of work.** Written by claude (account2) at the owner's request.
> The text of 164 videos over 20 minutes was collected (124 hours, about 60 products). Selected parts of each were read and all were searched by subject. No product was tried, and many videos are made by sellers.
> « HYDRA today » was read in the documents and in part of the code on `main` at `9275ec19`. Check it again before starting.
> Before: [ERP comparison](ERP-COMPARISON-2026-12-27.md), [ideas of 22/12](planning-2026-12-22/5-IDEAS-FROM-VIDEOS.md). The numbers in the examples are invented.

## 1. The lesson
The complexity is behind, one gesture is in front. A person says one fact once, and it reaches every module: some directly, some later.

| Fact | Directly | Later | Missing in HYDRA |
|---|---|---|---|
| Metres are laid | proofs, materials, subcontract, week | client bill, cash, margin, next offer | the real speed in the next offer |
| The client asks for extra work | request to the client, proof | bill, cash, margin | the accepted amount is added to the bill by hand (TP8); it is not in the forecast |
| A delivery is short or damaged | order, site day | invoice, cash, week | nothing big: order, delivery and invoice are compared |
| A paper ends (insurance, tax, CNSS) | office list | payment | the reminder at the moment of payment (VL2) |
| A machine stops | site day, week | cost, cash, next offer | regular maintenance by hours |
| An order is signed | materials, « Engagé » | cash forecast, week | the 13 weeks start at the invoice (VL3) |

## 2. How complex becomes simple
| Way | Seen | HYDRA today |
|---|---|---|
| Quantity said, percent calculated | [InEight, 29:00](https://www.youtube.com/watch?v=_NQX_TGh74s&t=1740s) | yes |
| A proposed quantity, one tap accepts | [HeavyJob, 17:33](https://www.youtube.com/watch?v=JEoh1R0VNQQ&t=1053s) | articles only |
| Copy yesterday, change what is different | [Procore, 86:17](https://www.youtube.com/watch?v=TXkLDyTfzbc&t=5177s) | yes, never a quantity (FJ3): safer |
| Hide what the role does not use | [HeavyJob, 11:00](https://www.youtube.com/watch?v=JEoh1R0VNQQ&t=660s) | by role; not yet by company (`../core/MODULE-RULES.md` MOD-04) |
| Only the problems, silence when all is well | [Sage 300, 11:42](https://www.youtube.com/watch?v=qm80zIrA3-M&t=702s) | yes |
| A total opens its lines | [Archdesk, 21:14](https://www.youtube.com/watch?v=wuBdvaSDHkE&t=1274s) | yes, and « Le dossier » goes to the photos |
| A link in place of an account | [JobTread, 8:42](https://www.youtube.com/watch?v=M2A1D_SA67Y&t=522s) | no: signed paper and its photo |
| A model that learns from each surprise | [Buildertrend, 51:53](https://www.youtube.com/watch?v=njOsjTt001o&t=3113s) | no: wait for the third chantier |

## 3. Ideas, after the first weeks of real use
| # | Idea | HYDRA today |
|---|---|---|
| **VL1** | **Final cost in four parts**: spent · ordered, not invoiced · still to buy (said by a person, once a month) · extra works waiting. A copy is frozen each month, with one sentence saying why it moved | TB13 is a rule of three: « si le reste coûte comme le début » |
| **VL2** | **An ended paper is said when paying** the supplier or subcontractor it belongs to: say nothing, warn, or ask a reason ([Sage Intacct, 18:44](https://www.youtube.com/watch?v=DsJPmviKlFs&t=1124s)) | `dated_paper` and the payment checks exist, not connected |
| **VL3** | **Signed orders in the 13-week forecast**, marked « commande sans facture », with an expected date | not a source of PV3 |
| **VL4** | **Real cost of an extra work**: its hours and materials, beside the accepted price ([Procore, 18:56](https://www.youtube.com/watch?v=Hm5tKN88j_w&t=1136s)) | photo, quantity and price only |
| **VL5** | **One review when 40 % is billed**: prices that lose money, orders still to sign, extra works not requested. At 80 % it is too late ([17:26](https://www.youtube.com/watch?v=cCJBlXugv4o&t=1046s)) | the numbers exist, not the moment |
| **VL6** | **Equal or not equal** at the end of a chantier: accepted work, client bills, money received, retention ([ZeroSwitch, 23:08](https://www.youtube.com/watch?v=c-HGvo8giZE&t=1388s)) | eight closing steps (FC1), no such check found |

**Example of VL1** (thousands of TND, HT). Market 500, 40 % billed, 180 spent. Today: 180 ÷ 0,40 = 450, so a margin of 50. Four parts: 180 + 120 ordered + 190 still to buy + 15 extra works = 505, so a loss of 5.
An amount is in one part only: when the invoice arrives it moves from « ordered » to « spent » and the total does not change ([25:08](https://www.youtube.com/watch?v=JzLajbijf_U&t=1508s)). Before code, say how a delivery without invoice, a part invoiced and a signed subcontract are counted.

## 4. Further away
- **Can we afford this tender?** The largest amount of our own money, and its week, before the offer ([Levelset, 23:14](https://www.youtube.com/watch?v=O2mmnDDUOBQ&t=1394s)). Already described in `../plan-metier/12-ESTIMATION-SIMULATION.md`.
- **« Plus jamais »**: a solved problem is added to the starting list of the next chantier. After the third chantier.
- **A link for the subcontractor** to accept or contest his statement. When three of them say they would use it, and after a security study.
- **Quiet pages**: after 60 days the owner sees which pages nobody opened and may hide them. Never by person.
- **The price that learns**: the real cost of the last chantiers beside the price typed. It never changes the price alone.
- **What a forecast does not know**, in one line: deliveries without invoice, salaries not entered.

## 5. Not to copy
One menu per module (one product shows 38). Drawn approval circuits (one demo [could not add a step in the middle](https://www.youtube.com/watch?v=AC4a2dL4pc4&t=1589s)). Formal registers of questions and submissions. GPS that follows workers. Numbers written by AI (D160).

## 6. The hard truth
A researcher gives, for bought software, [44 % success, 36 % disappointing, 20 % failed](https://www.youtube.com/watch?v=G_8vTpcJ0uo&t=2487s), with his own definition of success. Another company [used about 30 % of its system after two years](https://www.youtube.com/watch?v=oHnOguA2HtE&t=90s).
So the first measure is not the number of modules: did the evening message arrive every day this week? « L'essai » already measures it.
