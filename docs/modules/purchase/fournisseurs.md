# « Nos fournisseurs » (T247, D326)

Who gains: the buyer and the gérant, before a call or a negotiation. Today « he is always late » is a feeling; the papers know.
Now: Achats → Plus → « Nos fournisseurs ». Nothing is typed.

| Rule | |
|---|---|
| **NF1** | Facts, **never a mark** and never a ranking: who buys decides |
| **NF2** | Period: the last twelve months, or the dates of the filter. Orders by their day, deliveries by the day they came |
| **NF3** | « En retard »: an order confirmed or closed, with a promised day that has passed, and not everything was there on that day. No promised day = not judged, and it is said |
| **NF4** | « Refusé »: lines of the deliveries where something was refused at the gate. Lines are counted: metres and pieces cannot be added |
| **NF5** | « En hausse »: for one article in one unit, his last price of the period beside his last price before the period, or, when there is none, the first of the period. Same prices as D183 |
| **NF6** | Only the chantiers of the person, with the right `PURCHASE_READ`. The total is HT, of the orders found |
| **NF7** | Filters, pages, total, « Exporter Excel » with every column. A press opens his orders |
| **NF8** | « Nouveau fournisseur » (T437) makes one here, with the right and the panel of the order (`../cash/fournisseur-rapide.md`). He is in the list after his first order, and the page says so |

Code: back `purchase/supplier/`, `GET /api/purchase-orders/suppliers` and `/export`; front `/stock/fournisseurs`, `features/stock/suppliers/`. Tests `SupplierTest`, `suppliers.spec.ts`. No migration.
Not in it: what we owe him and when we paid (Trésorerie), a note written on a supplier.
