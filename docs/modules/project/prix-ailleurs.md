# « Ce prix ailleurs » (T240, D327)

Who gains: the gérant, the bureau and who buys, before a price is agreed. Today the old bordereaux are opened one by one.
Now: the page of an article → « Ce prix ailleurs »: sold to the client, paid to a subcontractor, lowest and highest, on the other chantiers.

| Rule | |
|---|---|
| **PX1** | **The same words and the same unit.** Capitals, accents, spaces and points do not count; a diameter, a class or a unit does. HYDRA never guesses that two works look alike (D160) |
| **PX2** | Only the chantiers this person sees. The price of the client needs `CLIENT_PRICE_READ`, the price of a subcontractor `SUBCONTRACT_READ` |
| **PX3** | Sold: bordereau in force, without provisional prices. Paid: contracts not archived |
| **PX4** | The quantity and the day are beside each price: 50 m and 5 000 m are not the same price |
| **PX5** | It is read by a person. No calculation uses it, nothing is filled alone |
| **PX6** | The 30 most recent. Nothing elsewhere: the block is absent |

Code: back `article/PriceElsewhere`, `GET /api/projects/{id}/articles/{articleId}/prices-elsewhere`; front `features/projects/price-elsewhere.component.ts`. Tests `PriceElsewhereTest`, `price-elsewhere.spec.ts`. No migration.
Not in it: the price of material (« Nos fournisseurs », T247), a page to search a price without an article.
