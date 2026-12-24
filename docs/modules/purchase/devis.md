# Spec — « Devis »: supplier quotes, comparison, order (T134)

> **Step 1 built (T135, D258): typed quotes, names taught once, comparison. Steps 2 to 5 are not.** Owner's words of 24/12/2026: « i need to enter the devis from now and compare price », « we need collect data from beginning
> and make best architecture ». Needs seen before: `docs/plan-metier/27` §5.1, `26` R17, `10` M14-5. Every name and figure below is invented.
> Built differently from this text: the chantier is required (it decides who sees the prices); characteristics of a material wait for `docs/modules/stock/catalogue.md`; a paper that is itself wrong may be « Vérifié » with a written reason (DV3).
> The questions of §12 are answered before the step they concern.

## 1. Purpose
Three suppliers send three papers for the same pipes. Somebody types them again in Excel, compares, orders, and the file is lost: next year nobody knows what the pipe cost.
This feature keeps each quote, compares them on the same material, prepares the order (BC), and keeps **every price ever offered**.

**Two goals, one act.** The buyer gains today (no Excel, no order typed again). The company gains later (its own price history). The second never asks more work than the first needs: a field nobody uses today is optional.

**What it is not**: no estimate, no price forecast, no bordereau filled alone. These wait for the data (§11).

## 2. Roles
| Role | What changes |
|---|---|
| Buyer (or the gérant alone) | Enters or imports the quotes, links the names once, compares, presses « Préparer la commande » |
| Gérant | Reads why this supplier; approves the order as today |
| Finance | Finds the agreed price, transport and payment days on the order, before the invoice |
| Magasinier | Sees the delivery day promised |
| Chef de chantier | Says what is needed and for when; sees **no price** |

Permissions: `PURCHASE_READ` to read, `PURCHASE_WRITE` to enter and choose. No new permission. Prices follow the chantiers the person sees, as in `prix-fournisseur.md` PF5.

## 3. The way
Need (list of materials, quantities, day needed) → quotes → each line linked to a material → comparison → choice → **draft** order → approval (as today) → PDF → delivery → invoice.
A quote without a need is accepted (a price list received by mail): it feeds the history. An order without a quote stays possible.

## 4. Records
Money `numeric(18,3)`, `org_id` and isolation everywhere, nothing deleted.

| Table | Fields | Why |
|---|---|---|
| `price_request` | chantier, object, needed on, state OPEN / DECIDED / CANCELLED | One need, several quotes |
| `price_request_line` | item, quantity, unit | What must be compared: **the quantity is ours**, not the supplier's |
| `supplier_quote` | supplier, request (optional), number, day, valid until, discount %, transport INCLUDED / EXTRA / UNKNOWN and its amount, delivery days, payment days, printed total HT, document, **read by** TYPED / EXCEL / TEXT_PDF / AI, state DRAFT / CHECKED / CANCELLED | The paper as it was sent |
| `supplier_quote_line` | position, reference and **words of the supplier**, item (empty until linked), quantity, unit, unit price, discount %, VAT rate, printed line total, **what the reader read** (kept unchanged), doubt | What was read stays beside what the person confirmed |
| `supplier_item_name` | supplier, reference **and** words (normalised key), unit, item, **factor** between his unit and ours, who, when | « Many names »: taught once |
| characteristics of a material | family, DN, DE, PN, length, angle… : `docs/modules/stock/catalogue.md` (T136), not in S1 | Two valves are the same only when these are the same |
| `price_choice` | request line, quote line chosen, reason, order created | Why this supplier; also which quotes **lost** |

`item_alias` (V30) has no supplier and no unit: it stays the search help of the stock.

**Kept from the first day even if no screen uses it yet**: day, validity, quantity, discount, transport, promised delay, payment days, quote refused and why. They cannot be found again later.

## 5. Rules
- **DV1 — A quote is a photograph.** Once « Vérifié » it does not change; a correction is a new version that names the old one.
- **DV2 — Read is not confirmed.** Whatever read it, a quote is a draft until a person confirms it. A draft enters no comparison, no order, no history.
- **DV3 — The arithmetic is checked.** quantity × price − discount = line total, and Σ lines = total HT, to 0,005 per line. A line that does not fall right is a doubt; a quote with a doubt is not « Vérifié ».
- **DV4 — A name is linked by a person, once.** The same supplier with the same reference, the same words and the same unit is then linked alone, and it says so. The reference alone only proposes: one reference is printed for several lengths. HYDRA may **propose** a material with the same traits; it never links alone the first time.
- **DV5 — Different traits, different materials.** DN, PN, length, angle or type that differ are never proposed as the same.
- **DV6 — Same unit, or a factor.** A pipe sold by the bar of 6 m is compared by the metre: 60,000 the bar = 10,000 the metre. No factor = not compared, and said.
- **DV7 — Compared for our quantity.** Cost of a quote = Σ (our quantity × net unit price) + its transport. Never a sum of unit prices.
- **DV8 — What is missing is shown first.** A quote without all the materials is not ranked with the complete ones. Unknown transport is said, never counted as 0.
- **DV9 — No single mark.** The table shows cost, materials missing, day of delivery against the day needed, payment days, validity, and the past of the supplier. It is sorted by cost; the person decides.
- **DV10 — The past is calculated.** Days late (delivery against the day promised on the order), quantity received against ordered, both with **the number of deliveries counted**. Under five: « 3 livraisons seulement ». Never stars typed by hand.
- **DV11 — Not the cheapest = one sentence.** The reason is asked, and the person who approves the order reads it. It is a control of the company (`docs/modules/platform/controles.md`).
- **DV12 — Several suppliers.** HYDRA also shows the cheapest split, **with each supplier's transport**, and what it saves. The person chooses.
- **DV13 — The order is a draft.** « Préparer la commande » fills supplier, lines, prices, delivery day and transport. Number, approval and checks stay those of today (D135, D136, D231). HYDRA sends nothing to a supplier.
- **DV14 — An expired quote** may still be chosen, and it is said.
- **DV15 — Three kinds of price, never mixed.** OFFERED (quote), ORDERED (order), INVOICED (invoice). They are read from one place (`KnownPriceQuery.PRICES`, D183), each with its kind. « Prix connu » of an order keeps reading the last two only.
- **DV16 — The data belongs to the company that entered it.** No company sees, even as an average, what another one pays (§12 Q5).

### Example (one test)
Need: 1 000 m of pipe, 1 valve.

| | Pipe | Valve | Transport | Cost |
|---|---|---|---|---|
| FRN-A | 10,000 | 500,000 | 600,000 | 10 000 + 500 + 600 = **11 100,000** |
| FRN-B | 12,000 | 400,000 | included | 12 000 + 400 = 12 400,000 |
| Split | FRN-A | FRN-B | 600,000 | 10 000 + 600 + 400 = 11 000,000 |

FRN-A is the best single supplier. The split saves 100,000 and makes two orders. A sum of unit prices (510 against 412) would have chosen FRN-B, 1 300,000 dearer.

## 6. Reading a quote: one door, several readers
```
file ─► QuoteReader ─► draft lines ─► checks (DV3) ─► person confirms (DV2) ─► history
         ├ typed by hand     step 1
         ├ Excel             step 3
         ├ text PDF          step 3   position of the words, exact, nothing leaves the server
         └ AI                step 5   scans and photos
```
All the readers give the same draft. Nothing after the door knows which one was used: adding AI later changes neither the tables, the checks, nor the comparison.

**Rules of the AI reader** (it needs a new decision: D160 (e) asks for the owner's words **and where the data goes**):
- it copies what is on the paper; it never chooses a supplier, links a material, or fills a price that is not written;
- off by default, switched on by each company, which reads where its papers are sent;
- its lines pass the same checks and the same confirmation; when it is stopped, everything else works;
- it is measured before it is offered: the lines corrected by people, kept since step 1 beside what was read, say how often it is wrong.

## 7. Screens
| Screen | For | Main act |
|---|---|---|
| « Achats » → « Devis » (list) | Buyer | « Ajouter un devis »; filters supplier, chantier, state, validity; total; Excel |
| A quote | Buyer | The paper on one side, the lines on the other, doubts first; « Vérifier » |
| « Comparer » | Buyer, gérant | One row per material, one column per quote; « Préparer la commande » |
| Page of a material, tab « Prix » (step 4) | Buyer | Curve per supplier and kind of price; no forecast |

Click budget: a quote of a supplier already known, all names linked = file, « Vérifier ». Three quotes to a draft order = « Comparer », choose, « Préparer la commande ».

## 8. Excel
Import from a model (reference, words, quantity, unit, price, discount) through `imports`; export of the comparison and of the list.

## 9. Steps (one branch each)
| # | Content | Useful alone because |
|---|---|---|
| **S1** | Quote typed by hand, with its paper; names, factor, traits; need; comparison | The Excel comparison disappears, the history begins |
| **S2** | Choice, reason, draft order, **order as a PDF** | No order typed twice |
| **S3** | Excel and text PDF readers (after decision Q1) | Less typing |
| **S4** | Prices of a material; past of the supplier | Needs some months of S1 |
| **S5** | AI reader (after decision Q2) | Scans and photos |

Not here, their own tasks: need sent from the phone, « le ciment finit jeudi » (stock), estimate (`tender`).

## 10. Tests
DV1 to DV16, one each, the example of §5 to the millime; rights 200 / 403; another company sees nothing; the same quote twice (supplier + number + year) is said; two people choosing at the same moment make one order.

## 11. What this data allows later, and when
| Later | Needs |
|---|---|
| « Ce prix est 12 % plus haut que le dernier » | 2 prices of the same material |
| Real delay of a supplier | 5 deliveries with a promised day |
| Price of a line of the bordereau, with its source | Real prices, and the hours and machines of `docs/modules/field/feuille-du-jour.md` |
| « Si les tuyaux montent de 10 %, la marge passe de … à … » | The line above; arithmetic, no forecast |
| A forecast of prices | Years of prices, and proof that it beats « the last price » |

## 12. Questions to the owner
| # | Question | Recommended |
|---|---|---|
| Q1 | May HYDRA read a **text** PDF by exact rules, without AI, a person confirming? (a change of D160 (c)) | Yes, quotes only |
| Q2 | AI reader: which service, in which country, may supplier prices go there, who pays? (D160 (e)) | Decide at S5; nothing before depends on it |
| Q3 | Which materials first? | Pipes, valves and fittings, cement, steel |
| Q4 | How many quotes before an order, and from what amount? | Warn under 2 quotes from 5 000 TND |
| Q5 | One day, prices of several client companies together? | Not without the written agreement of each one. Then only averages of at least five companies, never a supplier's quote, and a lawyer reads the clause first |
| Q6 | Ten real quotes of different suppliers to measure S3? | Kept on the owner's PC, never in this repository |
