# Marchés clients — start page

**What it does.** One market per chantier with its client (maître d'ouvrage), its prices taken from the active bordereau, its rates
(TVA, retenue de garantie, retenue à la source, retenue de TVA) and its start advance. A décompte takes the quantities of the period from
the signed attachement; the server calculates the cumul, the lines A to J down to the net, and says when a cumul goes past the market
(« avenant à prévoir »). An issued décompte is frozen. The account says what the client owes, what came in and what is left. Decision D167 (T27).

**Pages.** `/marches` (tab « Marchés clients » of « Chantiers »), `/marches/:id` (tabs Compte, Travaux, Décomptes, Encaissements).

**Code.**
- Back `backend/src/main/java/tn/hydra/market/`: `Decompte` (the calculation MK1 and the account MK3, pure), `MarketQuery` (list, Excel,
  lines, décomptes, receipts), `MarketService` (market), `DecompteService` (preview, draft, issue), `MarketDetail` (page, Excel of one
  décompte), `MarketAccess` (rights, header), `MarketController` (`/api/markets`).
- Tables (V91): `mkt_market`, `mkt_decompte`, `mkt_decompte_line`. Trigger `hydra_mkt_guard`: an issued décompte and its lines are frozen;
  the client, the rates and the advance are locked once a décompte is issued.
- Front `frontend/src/app/features/market/`.
- Rights `MARKET_READ`, `MARKET_WRITE`, `MARKET_ISSUE`.

**Rules not to break.**
- Money received is **read** from `cash_movement` (IN, posted, not reversed, same client and chantier). This module never writes money,
  never touches `cash_pot`, and never makes an invoice from a payment (MK7).
- An article is keyed by n° + designation, so a new bordereau version (avenant) keeps the cumul of an article.
- Rounding: each line to the millime (HALF_UP), then sums. The spec example MK2 is the test (`DecompteTest`, `MarketTest`).
- Same words in the screens (`market-words.ts`) and in Excel (`MarketWords.java`).

**Read.** `spec.md` (MK1–MK7, example, acceptance), `docs/plan-metier/39-ARGENT-LECONS.md` §9.3 D167.
Open questions: `docs/plan-metier/52` J-01, J-02, J-05, K-02, K-03 (rates of the tax withholdings to confirm by the accountant).

**Next.** T40 (W-04/W-05: client quantities against site measures and subcontractor attachements), T35 (invoices issued), profit per
chantier on the dashboards (T30 waits for this module).
