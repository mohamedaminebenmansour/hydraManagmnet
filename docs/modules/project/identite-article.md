# Spec — one identity for the article (T87)

> Decision **D210** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). The owner asked on 23/12/2026 to go on with the recommended option at each step. Written on
> `docs/product/planning-2026-12-22/10-HOW-IT-WORKS-TOGETHER.md` and on the default of `52` U-05: HYDRA proposes, a person confirms.

## 1. Purpose
Five modules speak of the same article (« 2.1 Tuyau PEHD DN200 ») and each kept its own key: section + n° on site and in the costs, n° + designation in the market, nothing in the
subcontract. A name corrected in a new version of the bordereau cut the history in two. Now the article is a row with an id. Its name, number, section and price are what a version says of it.

## 2. Rules
- **AR1 — One article per chantier and per priced line of a version.** Two lines of one version are always two articles, even with the same words. A title or a line without quantity and price has none.
- **AR2 — Same writing = same article, without a question.** Same section, number and designation (case and spaces ignored) in another version that is not a draft. A copied line keeps its article.
- **AR3 — HYDRA only proposes.** Fixed rules on the words, no learned model, the surest first: same words written otherwise or in another section · same name, other number · same number, other
  name · close name in the same section. The unit must agree, and a figure that differs (DN200, DN250) is never « close ». The rule is named on the screen.
- **AR4 — A person answers**: « Le même article » or « Un autre article ». Never an automatic merge. Only proposals whose words are identical may be answered together.
- **AR5 — Activation waits only for what matters**: an unanswered proposal about an article already billed, laid, paid on or subcontracted stops the activation. The others wait without stopping.
- **AR6 — An answer can be changed** while the new article has no work of its own, also on the active version. After that, the two histories are real and are not mixed (`ARTICLE_USED`). An archived version is not changed.
- **AR7 — An article that left the bordereau keeps everything** that was recorded on it, and the page says so.
- **AR8 — A subcontract line may say its article.** Optional: the contract may be cut differently from the bordereau. It fills the number, name and unit left empty, and changes nothing the person wrote.
- **AR9 — What a decision fixed stays fixed**: the lines of an issued décompte keep their words and price (MK11).

## 3. Data (V105)
`project_article` (id, chantier; RLS, history). `bordereau_line.article_id`, `article_rule` (`NEW`, `IDENTICAL`, `COPIED`, `CONFIRMED`, `SEPARATE`), unique per version. The trigger `trg_bordereau_line_article` applies
AR1 and AR2 whatever writes the line. `cost_key`, `site_entry`, `mkt_decompte_line`: `article_key` now holds the id of the article as text, and `article_id` is read from it with a foreign key.
`sub_contract_line.article_id`. Views: `bordereau_article` (`article_key` = the id), `project_article_use` (billed, laid, expenses, contracts).
Old data: each old key was moved to its article. An old key that fits several articles is left as it was and shown as before: HYDRA does not choose.

## 4. API and screen
| Address | Right | Says |
|---|---|---|
| `GET /api/projects/{id}/bordereau/articles` | read the chantier | articles of the active version, to choose from |
| `GET /api/projects/{id}/bordereau/versions/{v}/articles` | read the chantier | proposals, articles gone, answers given |
| `PUT` same address, `[{lineId, articleId}]` | change the bordereau | the answers; `articleId` null = another article |

Tab « Bordereau » of the chantier: a sentence and one button when there is something to say, nothing otherwise. Panel « Articles à confirmer »: new line, old article, what is recorded on it, two buttons. One click per article.
« Comparer » shows « Renommé » with the old name. Contract form: « Article du bordereau » under each line.

## 5. Tests
`project/article/ArticleRulesTest` (rules alone), `ArticleIdentityTest` (rename, activation, second draft, undo, five modules together), `bordereau-articles.spec.ts`.

## 6. Not in this step
One old article split into two new ones, or two joined into one: said « un autre article », the old one keeps its history. Client against subcontractor quantities by article (now possible). Purchases and stock by article (`32` ART).
Article identity in the offline Excel tool « Contrôle »: its keys do not change.
