# Recipes: from an article to its price, and back from the site (idea for later)

> **Idea of the owner (30/12/2026), studied, not approved, not planned.** It changes no order of work and has no task number. It details step S5 of [spec.md](spec.md) §11.
> Read first: `spec.md` TD6, `docs/plan-metier/40` §6 (objects of the sous-détail), `docs/core/FIELD-LESSONS.md` C9 to C11. Every figure below is invented.

## 1. The idea, in the owner's words
Understand an article and cut it in sub-articles, not always: workers, machines, stock. Add the terrain, the transport, the road that exists or must be made, the losses, and the price when the work starts later.
Keep the problems met and how often. Give the payment form optional details. Compare the plan with the site afterwards, so the next bordereau is nearer to the truth.

## 2. What others do
| Way | Seen at | Kept? |
|---|---|---|
| **Recipe**: one article made of parts for one unit; one quantity typed, all parts follow | [Archdesk](https://archdesk.com/product/best-practices/assemblies-and-composite-items) | Yes |
| **Two quantities**: what the client pays, and what is bought with the loss | [Archdesk](https://archdesk.com/product/best-practices/estimates-that-calculate-themselves) | Yes |
| **Output of finished jobs**: similar jobs listed, a person takes out the unusual ones and keeps or changes the figure | [HCSS](https://www.hcss.com/?p=35553) | Yes, the most useful |
| **Trench calculator**: depth, width, pipe, bedding → digging, pipe to buy, sand | [InEight](https://learn.ineight.com/Estimate/Content/15-Calculators/14%202%20Trench%20Calculator.htm), [AGTEK](https://agtek.com/products/underground/) | Yes |
| **Named risks**: chance × cost, and the rise of prices, each on its own line, apart from the margin | [Archdesk](https://archdesk.com/product/best-practices/contingency-and-risk-allowances) | Yes |

These are pages of the sellers, read on 30/12/2026, not tests of the products.

## 3. Example: one metre of pipe
| Part | Calculation | Cost (TND) |
|---|---|---|
| Pipe | 1,03 m (loss 3 %) × 20 | 20,600 |
| Digger | 0,04 h × 60 | 2,400 |
| Workers | 0,5 h × 5 | 2,500 |
| Sand | 0,1 m³ × 30 | 3,000 |
| Transport | per metre | 1,500 |
| **Cost** | | **30,000** |

Difficult access, rock and rise of prices are lines added under it, never hidden inside a part.

## 4. What exists, what is missing
| Need | Today |
|---|---|
| Material for one unit of an article | `item_need.per_unit`, per chantier |
| Workers, machines, hours, with an optional article | `site_day_line` ([feuille du jour](../field/feuille-du-jour.md)) |
| Payment by nature, shared between chantiers and articles | « Nature » in the money form, cost key ([couts](../couts.md)) |
| Problems: how often, how long, cost, what worked | [problemes](../place/problemes.md) |
| Rock: its price, its cost, its history | T401 to T405, on the branch `docs/road-13` |
| **A recipe kept by the company and used again** | Missing |
| Conditions of the day: ground, water, depth, access, weather | `site_condition`, on the day sheet (FJ15); nothing is calculated from them yet |
| **Access and transport of a place, said before the work, for a price** | Missing |
| **Planned beside real, part by part** | Missing |

## 5. Rules proposed
- **RC1 — A recipe is optional.** An article without one keeps its price typed by hand. Start with the few articles that make most of the money (in one real tender, 33 of 129 made 80 %).
- **RC2 — Three inputs first.** The parts open on demand: a table with many cost columns was refused by its user (C11).
- **RC3 — Money is not quantity.** The bon says how much, to whom and, if wanted, the article and the nature. The day sheet says hours and metres. The stock says material. No worker count or hours of the team on the bon.
  Only for a hired machine or a day worker: an optional « 5 jours × prix », which must give the amount or say the difference.
- **RC4 — Empty is not zero.** Each result says its cover: « heures connues pour 60 % de la quantité ». Below a limit of the company, no output is proposed.
- **RC5 — Cases before averages.** The number of cases is always shown. Few cases: they are listed, no single figure. A person may take one out and says why.
- **RC6 — A map shows a road, a person says if a truck passes.** « Bonne route », « piste difficile », « accès à faire » (list of the company), with date and photo, kept for the next work there.
- **RC7 — Prices have a date and a source** (quote, last purchase). A start in some months is a line « hausse prévue », its percent typed by a person.
- **RC8 — Nothing enters alone.** HYDRA proposes a recipe when the words and the unit are the same, or a person has linked them; else « pas de recette connue ». A person accepts each price, and each change of a recipe after a chantier. Plain arithmetic, the rule is shown (D160).
- **RC9 — An accepted offer is a copy.** Changing a recipe never changes an old offer.

## 6. The circle
Bordereau imported → recipes proposed → prices dated, losses, access, risks → a person accepts → the chantier works with no extra form → planned beside real, with the reason → a person accepts the better recipe.

## 7. When, and the test before any code
After steps S1 and S2 of the module, and with finished chantiers to read. The first test is by hand: one finished article (about 100 m of pipe), written as planned, bought, used and paid.
What cannot be filled in says what HYDRA must collect first. If hours and metres cannot be found for it, a library of recipes would be guesses: do not build it yet.

## 8. Not known
- Whether the prices of a public contract are fixed or revisable, and by which formula: read each contract. The rule in the Tunisian text was not found; a new text is announced for early 2027.
- Usual losses and outputs of the company: only its own chantiers can say.
- Who may see the cost parts of an article: `COST_READ` proposed.
