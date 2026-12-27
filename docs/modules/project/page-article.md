# Spec — Page of an article (T115)

> Decision **D242** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Goal in the owner's words: « see each article, how much cost, time, money, material, machines ».

## 1. Purpose
One page per article of the bordereau: planned, done, billed, spent, hours, who did it, material, documents. 1 click from the tab « Bordereau » (« Tout voir »). It only reads.

## 2. Rules
- **PA1 — No second calculation.** Each figure comes from the page that owns it: `MarketQuery` (billed), `cost_part` (spent), `site_work_done` (done), `site_day_line` (hours), `sub_contract_line`.
- **PA2 — The article is its identity** (T87): a new version of the bordereau keeps the page. An article that left the bordereau, or that is stopped, says so.
- **PA3 — Each part has the right of its own page.** Price of the client `CLIENT_PRICE_READ`, billed `MARKET_READ`, spent `COST_READ`, subcontractors `SUBCONTRACT_READ`, material `STOCK_VIEW`,
  hours `SITE_DAY_READ`, quantity done and by whom `SITE_DAY_READ` or `SUBCONTRACT_READ` (`COST_READ` gives both; DP-23: a person from outside never sees another company). Without
  the right the part is absent, not zero. The page itself: `PROJECT_READ`, and the chantier must be one the person sees.
- **PA4 — Done = accepted.** What waits for the check is shown beside, never added.
- **PA5 — Spent** by nature, with every document and its share. « Pour 1 unité » = spent ÷ done.
- **PA6 — Hours are a guide, not an expense.** Hours × cost of an hour is shown apart and is never added to « Dépensé »: wages and rentals already pass through payments, and would count twice.
- **PA7 — Result** = billed − spent, without tax, shown when something is billed. When the quantity done and the quantity billed differ, the page says to read it with care.
- **PA8 — Material** = the recipe of the article for 1 unit × planned quantity. « Reçu » is for the whole chantier and says so: a stock exit has no article yet.
- **PA9 — No planned cost** yet: the estimate per article is a later step (`docs/plan-metier/40`).
- **PA10 — « Image sur le téléphone »** (T140): the only thing changed here, with the right to change the chantier (`docs/modules/field/images-telephone.md`).
- **PA11 — « Ce prix ailleurs »** (T240): the same work on the other chantiers, rules in `prix-ailleurs.md`.

## 3. Where
Back `article/ArticlePageQuery`, `GET /api/projects/{id}/articles/{articleId}`. Front `features/projects/article-page.component.ts`, `/projects/:id/articles/:articleId`. No table, no new right.
Tests: `field/SiteDayTest.theArticlePage_saysEverything_toWhoMaySee`.
