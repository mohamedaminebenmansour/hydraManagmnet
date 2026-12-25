# Spec — Three quantities side by side (T158)

> Decision **D291** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3), road step 19. Invented figures only.

## 1. Purpose
A company loses money without seeing it: it owes its subcontractor 1 000 m and bills the client 900. One table per chantier shows, for each article:
**bordereau · done on site · due to subcontractors · billed to the client**, and says each gap in words with the button that corrects it.
Who: gérant, métreur, conducteur, finance. Tab « Quantités » of the chantier, and the same gaps on the page of an article.

## 2. Rules
- **TQ1 — Read, never stored.** Each column comes from its own page: active bordereau, `site_work_done`, validated attachements (`AccountQuery`), issued décomptes (`MarketQuery`). The totals are the ones of these pages, in one test.
- **TQ2 — A column needs the right of its page.** Done: `SITE_DAY_READ`, `SUBCONTRACT_READ` or `COST_READ`. Due: `SUBCONTRACT_READ`. Billed: `MARKET_READ`. Prices of the client: `CLIENT_PRICE_READ`. Without the right the column and its gaps are absent. With none of them the page is refused.
- **TQ3 — A gap has words, a quantity and a button.** Due and not billed · done and not billed · done by a subcontractor and not in his attachement · in his attachement and not accepted on site · billed and not accepted on site · above the bordereau.
- **TQ4 — One press opens the draft**: the décompte of the client or the attachement, with the quantities of the site already proposed. HYDRA writes nothing alone.
- **TQ5 — HYDRA does not compare what cannot be compared.** Two lines of one contract on the same article (trench and laying), or another unit: the amount is counted, the quantity is not, and the row says why.
- **TQ6 — Two subcontractors on one article** may share the work, or do two different works. When the sum is above what is billed but none of them is alone, HYDRA asks instead of accusing.
- **TQ7 — A line of a contract without article** is shown at the end, with its amount: the total stays equal to the contracts.
- **TQ8 — Before HYDRA**: the starting positions of the market and of the contracts are counted on both sides (SD10). A chantier that accepts no quantity on site gets no gap about the site, and a lump sum (« forfait », « ens ») is never said missing on site.
- **TQ9 — Total in money, not in quantity**: metres and cubic metres are not added. Amounts are without the client's VAT; a contract with prices VAT included is named.

## 3. Where
Back `article/QuantitiesQuery`, `article/QuantityGaps` (pure), `GET /api/projects/{id}/quantities[?articleId]`, `/export`. Front `features/projects/quantities.component.ts` (`/projects/:id?onglet=quantites`), `article-gaps.component.ts`.
No table, no new right, no setting. Tests: `article/QuantitiesTest`, `quantities.spec.ts`.

## 4. Not now
Gap in the home page (it would repeat the checks of the market) · forecast of the last quantity · comparing the quantity of the drawing.
