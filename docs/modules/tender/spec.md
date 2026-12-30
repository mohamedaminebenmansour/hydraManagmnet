# Module « Offres » (`tender`) — answer a public tender without a rejected offer (T36)

> Lessons: `docs/core/FIELD-LESSONS.md` part C (one real tender read completely), `docs/plan-metier/40` (a tender in text PDF), `docs/BORDEREAU-ANALYSIS.md`.
> Decision: **D176** (`39` §9.3). Written on the owner's words of 22/12/2026 (« do the 6 next step automatically and always as expert take best
> recommendation »): each choice is the recommended option, written here so the owner can change it. **Not built.** Every figure below is invented.

## 1. Purpose
A small company loses tenders for paperwork (one empty price, a late guarantee, a missing engagement) and loses days typing the bordereau again from Word to Excel.
This module makes the offer **without typing it again**, **refuses to call it ready while a cause of rejection remains**, and gives its prices to the chantier when it is won.
Phase: 1 and 2 (`docs/product/VISION.md` §3).

**What it is not** (said early, because these are where such modules fail): it does not send anything to TUNEPS (the person uploads and keeps the receipt), does not look for tenders,
does not calculate a cost from a library of outputs on the first day (§11, step S5), and never proposes a selling price by itself.

## 2. Today
Word file of the buyer → bordereau typed again in Excel → formulas by hand → prices in words typed by hand → printed or uploaded. In one real file, `SUM` ranges were wrong
four times and five prices were empty. The next tender starts from zero; the prices of the last one are in a file somebody has to find.

## 3. Roles and routines
| Role | When a tender is open | After the opening |
|---|---|---|
| Études de prix (or the gérant alone) | Imports the file, confirms the doubts, types the prices, prepares the documents | Types the prices read at the opening |
| Gérant | Decides go / no-go, sets the rabais, says « Prête » | Marks won or lost; won → the chantier |
| Finance | Asks the bank for the provisional guarantee, pays the stamp (ordinary payments) | Gets the guarantee back |

Time gained (DS-04), to measure on the first real offer: no typing of the articles, no formula, no price in words.

## 4. Permissions
| Permission | Libellé FR | Default roles |
|---|---|---|
| `TENDER_READ` | Voir les offres et leurs prix | Gérant, Direction, Ingénieur |
| `TENDER_WRITE` | Préparer une offre | Gérant, Ingénieur |
| `TENDER_DECIDE` | Fixer le rabais, déclarer l'offre prête, gagnée ou perdue | Gérant |

An offer is confidential until the opening: no other role by default, not even « Chantiers affectés » roles. Every reading of an Excel export is logged.

## 5. Records (first free migration number when S1 is built)
| Table | Fields | Notes |
|---|---|---|
| `tnd_tender` | buyer (party), reference, object, deadline (date **and hour**), opening, status, parameters (§6 TD9), rabais %, project (once won) | |
| `tnd_section` | position, number (text), title, **full text**, has a printed subtotal | The text says what the price includes (C3): never cut |
| `tnd_line` | section, position, article number (text), designation, unit as written, unit normalised, **unit wording** (« Le mètre linéaire »), quantity, unit price, note | A price is entered here and nowhere else |
| `tnd_cost_line` | line, kind (MO, MATERIAU, MATERIEL, SOUS_TRAITANCE), label, quantity per unit, unit cost, source | Sous-détail |
| `tnd_doubt` | line or section, words, state OPEN → CONFIRMED / CORRECTED, by, at | What the import was not sure of |
| `tnd_paper` | label, kind, mandatory, eliminates, person, due day, document, state | The checklist |
| `tnd_result` | company, amount, rank; optional price per article | The opening |

Status: PREPARING → READY → SUBMITTED → WON / LOST / CANCELLED; READY goes back to PREPARING at the first change.
**Choice: own tables, not `bordereau_version`.** That one requires a chantier, and its line has an ouvrage and a work nature that mean nothing before the job is won. Making the chantier
optional there would weaken every query of the market, stock and site modules. Won → copied once (TD10).

## 6. Rules and calculations
- **TD1 — Reading the Word file.** The file is read exactly (tables, merged cells); no model guesses (D160). A line that has a unit **and** a quantity closes the article opened by the last number
  above it, so one article may take two rows (C2). Three layouts are tried, in this order: two rows per article, one row per article, Excel. The one that finds the most complete articles is
  shown **with its name**; the person can choose another one. A scanned PDF is refused with a sentence: ask the buyer for the Word file, or use the Excel model.
- **TD2 — Counted twice.** A second, simpler reading counts the rows that have a unit and a quantity, per série. Both counts are shown; a difference is a doubt, never hidden.
- **TD3 — Doubts are confirmed one by one**: unknown unit, a hole or a repeat in the numbers, a quantity 0, an article without words, a printed total ≠ calculated. An offer with an open doubt is not « Prête ».
- **TD4 — Amounts.** Unit price: 3 decimals at most. Line = round(quantity × price). HT = Σ lines. Rabais = round(HT × %). Net HT = HT − rabais. TVA = round(net HT × rate). TTC = net HT + TVA.
  To the millime, half up, like the market module (MK1). The rabais never touches the unit prices (C5).
- **TD5 — Words are generated**, never typed: each unit price after its wording, the TTC « arrêté » and the five amounts of the engagement, by `common/AmountInWords`. The words win over the figures at the
  opening, so a wrong word is a wrong price.
- **TD6 — Sous-détail: one price, one place** (C9). Cost = Σ cost lines. Cost price = cost × (1 + overheads %). **What remains = unit price × (1 − rabais %) − cost price.** K = unit price ÷ cost.
  What remains is shown **after the rabais**: a rabais decided the last evening is exactly where a margin disappears. Negative = orange, with the loss at the market quantity; not blocked.
- **TD7 — « Prête » is refused** while one of these exists, each with a link to the line: empty or zero price (the usual cause of rejection), open doubt, eliminating paper missing, guarantee that ends before the
  offer does, deadline passed. A real price of zero does not exist: write 0,001, or say in the note that it is included elsewhere.
- **TD8 — The countdown** goes to the deadline of the buyer, date and hour of Tunis. Home line for who prepares: « Offre : 3 jours, 2 points à régler ». Nothing on the phone of others.
- **TD9 — Parameters typed once**: TVA, provisional guarantee (amount, days), final guarantee %, retention %, advance %, penalty per day and its cap, duration, validity of the offer, firm or revisable price
  with its formula as text. No default is silent: a value not read in the file is asked.
- **TD10 — Won.** « Créer le chantier » creates in one action the chantier, its bordereau version « Initial » (**draft**, with the prices, or after rabais if the contract says so: asked) and the market with the
  parameters of TD9. The person checks and activates. The offer is then frozen. Done twice: refused, with a link to the chantier.
- **TD11 — Price memory.** Beside a price: the last prices of the same article (same unit, same words once accents and spaces are removed) in our offers, with the tender and its date, ours and those read at an
  opening kept apart. Said, never applied alone (same rule as PF3). No average: an average of two years and two regions is a number nobody can defend.

**Example, to the millime** (test of S2). « Pose PEHD DN110 » 120 ml × 35,500 = 4 260,000; « Regard » 8 u × 412,750 = 3 302,000. HT **7 562,000**; rabais 3 % = 226,860; net HT 7 335,140;
TVA 19 % = 1 393,677; TTC **8 728,817**. Words of the first price: « Le mètre linéaire : trente-cinq dinars cinq cents millimes ».
Sous-détail of the first: cost 26,000, overheads 8 % → cost price 28,080; K = 1,365; what remains = 35,500 × 0,97 − 28,080 = **6,355** per ml (7,420 without the rabais).

## 7. Controls
| Control | Mode | Message FR |
|---|---|---|
| Prix vide ou nul | BLOCK « Prête » | « 2 articles n'ont pas de prix : l'offre serait rejetée. » |
| Doute de lecture ouvert | BLOCK « Prête » | « 3 points de la lecture restent à confirmer. » |
| Pièce éliminatoire absente | BLOCK « Prête » | « La caution provisoire manque : l'offre serait rejetée. » |
| Caution trop courte | BLOCK « Prête » | « La caution finit le 10/04 ; l'offre reste valable jusqu'au 18/04. » |
| Prix sous le coût, après rabais | WARN | « « Regard » : perte de 12,400 TND par unité après le rabais, soit 99,200 TND. » |
| Total imprimé différent | WARN | « Série 200 : le fichier dit 40 articles, 39 sont lus. » |

## 8. Screens
- **« Offres »** (`/offres`, tab of « Chantiers », right `TENDER_READ`): object, buyer, deadline, days left, points to settle, TTC, state. Filters, total of the filtered rows, « Exporter Excel ».
- **The offer** (`/offres/:id`): countdown and points to settle first (DS-06). Tabs **Prix** (grid like Excel: arrows, Enter, paste a column; the série text stays visible while pricing; one input colour),
  **Pièces**, **Paramètres**, **Résultat**. The sous-détail opens in the side panel. PC first; on a phone it is read only: nobody prices 60 articles on a phone.
- **Import**: file → layout found, counts per série, doubts → « Créer l'offre ». Nothing is saved before this button.
- Click budget: from the file to the first price typed, 4 clicks plus the doubts.

## 9. Excel out
« Exporter le bordereau »: one sheet like the table of the buyer (its printed subtotals where they were, C4), then parameters, sous-détail, engagement amounts, checks. Formulas, one input colour, protected,
no formula that changes with the language of Excel (C8). Marked « BROUILLON » on each page until the offer is « Prête ». The checks sheet and the application use the same list; a test compares them.
In: the same Excel (matching key: section + article number), previewed before anything is written.

## 10. Links
Gives: chantier, bordereau, market (TD10). Reads: `party`, `document`, `AmountInWords`. **Never writes money**: a bank fee or a stamp is an ordinary payment made in the money form. A guarantee given to a buyer
is a paper with a date here; following it after the job is won belongs to the market.

## 11. Steps
| # | Branch | Content | Useful alone? |
|---|---|---|---|
| S1 | `feature/tenders-import` | Tables, Word and Excel reading, doubts, list | Yes: the bordereau is never typed again |
| S2 | `feature/tenders-prices` | Price grid, amounts, words, controls, Excel export | Yes: **the first full offer** |
| S3 | `feature/tenders-papers` | Papers, deadline, « Prête », home line | Yes |
| S4 | `feature/tenders-won` | Won → chantier, bordereau, market; result of the opening | Yes |
| S5 | `feature/tenders-cost` | Sous-détail, K, price memory | After two real offers: only then is there a memory to read. Idea studied: [recettes.md](recettes.md) |

**Go / no-go before S1** (expert opinion): build it only if the company answers about one tender a month or more. Below that, the private Excel prototype does the job, and T38 S3 or T26 bring more money back.
S1 and S2 must price one **past** tender again and give the same total before anybody uses it for a real one.

## 12. Acceptance (in French, with an invented file)
1. Offres → Importer : un fichier Word de 12 articles en 3 séries, deux lignes par article. L'écran dit 12 articles, 3 séries, 2 points à confirmer.
2. Confirmer, saisir 11 prix. « Prête » est refusé et ouvre l'article sans prix.
3. Saisir le dernier, rabais 3 % : les montants et les lettres sont ceux de l'exemple du §6.
4. Exporter : la feuille ressemble au tableau de l'acheteur ; changer un prix dans l'Excel change le total, sans aucune erreur.
5. Gagnée → « Créer le chantier » : le bordereau du chantier a les 12 articles et leurs prix.

## 13. Open questions (`52`)
M-09 (past sous-détails and offers), M-10 and M-12 (Word or PDF, who prices, competitors' prices), **M-13** (how many tenders a year: decides S1), **M-14** (after a rabais, are the prices of the contract reduced one
by one, or is the rabais taken on each décompte?).
