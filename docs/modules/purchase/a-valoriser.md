# Spec — « À valoriser »: deliveries without a price (T37, lesson A8)

> Lesson: `docs/core/FIELD-LESSONS.md` A8. Decision **D171** (`39` §9.3). Written on the owner's words of 22/12/2026 (« make the 6 steps automatically and
> always take best action as expert »): each choice is the recommended option, written here so the owner can change it.

## 1. Purpose
A truck is received, nobody writes its price, and the invoice arrives two months later as a surprise. This page says what is already delivered and has no price.

## 2. Who
| Who | Can |
|---|---|
| `PURCHASE_READ`, on the chantiers they see | reads the list, exports it |
| `PURCHASE_WRITE`, on the chantiers they see | writes, changes or removes the price |
| Another company | nothing (every query starts with `org_id`) |

## 3. Rules
- **AV1 — What is here.** A line of a **posted** delivery, without an order or whose order line has no price, not fully invoiced. An order with a price is not here:
  « Rapprochement » already counts it.
- **AV2 — Quantity.** Delivered − invoiced (validated invoices). An invoice of an order line covers the oldest deliveries first.
- **AV3 — Written price.** HT, per unit of the delivery, three decimals. 0 = free of charge: the line leaves the list. Each change is logged (`PURCHASE_DELIVERY_PRICED`).
- **AV4 — It moves nothing.** No stock, debt or cost changes: the invoice decides. The page says how much is to come, it is not a cost of the chantier.
- **AV5 — Last known price.** The last price ordered from, or invoiced by, the same supplier for the same article and unit, in a chantier the person sees.
  Shown with its document and date. Copied only when the person taps « Reprendre ce prix »; never written alone.

## 4. Screen
`/stock/a-valoriser`, tab « À valoriser » of « Achats ». Two numbers that are also filters, the value of the written prices, the list, « Exporter Excel », and a panel
to write the price: open the line, tap « Reprendre ce prix », save = 3 taps.

## 5. Example
18 m3 of sand received without order; last order of the same supplier 45,500. After « Reprendre ce prix »: value 819,000 HT. An invoice of 18 m3 linked to the
delivery takes the line away.

## 6. Not covered
- An invoice typed **without a link** to the delivery or the order leaves the line on the list. That is wanted: there is nothing to compare.
- The written price is not yet compared with the price of the invoice (A9 compares orders and invoices). No line on the home page yet.
