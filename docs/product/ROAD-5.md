# The next twenty steps: find it, see it earlier, give it

> 27/12/2026, claude. Asked by the owner: « use all experts to make 20 new steps as business man, architect and designer, and make the first 10 ». It follows [`ROAD-4.md`](ROAD-4.md); its ten steps not built were judged again here. Invented names and figures only.

## 1. The verdict
| Seen by | What is missing |
|---|---|
| **Business man** | HYDRA says the margin of the work already billed. It does not say **how the chantier will end** if nothing changes, while there is still time. A price paid to a subcontractor last year is not shown when the next one asks. And the client asks each month for a report that somebody types on Sunday |
| **Architect** | The figures exist. Each step below **reads** them; one table only is changed (a paper joined to two lists). No new right. A forecast is always called « prévision » and shows its calculation |
| **Designer** | More than a hundred pages. Nobody will learn them. The answer is not a better menu: it is **one box where a number is typed**, the pages of yesterday at hand, and no eleventh button on the home page |

## 2. What others say, and what we take
Read on 27/12/2026. Most pages are written by sellers.

| Seen | Where | HYDRA |
|---|---|---|
| Teams guess the final cost by hand while finance reads late figures | [SysGenPro](https://sysgenpro.com/erp/construction-erp-adoption-challenges-overcoming-resistance-and-process-gaps) | Step 3: one figure, one formula written under it |
| The site refuses a tool made for an office | [Procore](https://www.procore.com/jobsite/why-your-erp-is-not-a-construction-management-solution) | Nothing is added to the pages of the chef, except Arabic words (step 9) |
| Public clients pay late; companies leave the tenders | [Business News](https://businessnews.com.tn/2026/06/30/retards-de-paiement-la-ftapme-presse-letat-de-regler-les-creances-des-pme/1408243/), [Tunisie Numérique](https://www.tunisienumerique.com/marches-publics-le-changement-des-regles-regissant-les-transactions-par-cheques-en-2025-a-accentue-la-reticence-des-entreprises-rapport/) | Already there (« À réclamer », « Relancer »). A clean file each month (steps 5 and 6) leaves the client no reason to wait |
| A new decree on public contracts is being written | [Business News](https://businessnews.com.tn/2026/12/15/marches-publics-un-nouveau-decret-pour-accelerer-les-projets-et-soulager-les-entreprises/1433875/) | HYDRA states no rule of it. To read when it is published |

## 3. The twenty steps
| # | Task | Step | Who gains | State |
|---|---|---|---|---|
| 1 | T242 | **Chercher partout**: a number of cheque, invoice, order, delivery, letter, a name: one box finds the record | Bureau, finance | built, `feature/route-5` |
| 2 | T243 | **The pages of yesterday**: the same box, empty, shows the last pages opened on this device | All | built, `feature/route-5` |
| 3 | T244 | **« À la fin »**: what the chantier will leave if it continues like this, said while there is time | Gérant, chef de projet | built, `feature/route-5` |
| 4 | T145 | **« Matériel non posé »**: what is bought and not laid on 31/12, for the accountant | Comptable | built, `feature/route-5` |
| 5 | T239 | **The file of the works** for the client: one download with its list | Chef de projet | built, `feature/route-5` |
| 6 | T245 | **« Rapport du mois »** of a chantier: works, days, stops, tests, photos, no money, ready to print | Conducteur, client | built, `feature/route-5` |
| 7 | T246 | **The paper itself** joined to « Agréments » and « Papiers à renouveler » | Bureau, achats | built, `feature/route-5` |
| 8 | T247 | **« Nos fournisseurs »**: who delivers on the day, who refuses, whose price went up | Achats | built, `feature/route-5` |
| 9 | T248 | **Arabic, the rest of the site**: problems, week, my box, stops | Chef | built, `feature/route-5` |
| 10 | T240 | **« Ce prix ailleurs »**: what the same work was sold and bought on the other chantiers | Gérant, achats | built, `feature/route-5` |
| 11 | T224 | The touch pointage and « La semaine » in the phone app, without network | Chef | needs the phone project |
| 12 | T139 | Catalogue: Excel import by family | Achats | |
| 13 | T137 | Catalogue: HYDRA reads the words of the supplier, a person confirms | Achats | |
| 14 | T225 | Advances given to a person beside the days worked, never a pay | Bureau | after the owner answers Y-18 |
| 15 | T36 | « Offres »: price a tender from its bordereau | Gérant | after step 10; its spec is written |
| 16 | T180 | The personal link of a subcontractor | Sous-traitant | three who want it |
| 17 | T241 | The backup restored alone each month | Owner | needs the real server |
| 18 | T231 | Three people, five timed tasks, faults corrected | All | needs people |
| 19 | T232 | One real month beside the Excel | Company | needs the real server |
| 20 | T233 | What it saved, and the price tested with three companies | Owner | after 19 |

**Steps 18 to 20 are still worth more than all the others.**

## 4. How we know it is good
| Measure | Today | Goal |
|---|---|---|
| Find an invoice from its number | choose the right page, then search | 3 keys and « Entrée » |
| A chantier that will lose money | seen at the end | seen from the second décompte |
| The monthly report to the client | half a day of Word | 5 minutes: read, print |

## 5. For the next AI who reviews
One branch, `feature/route-5`, one commit per step. Try to break these: the search box shows a record that its page refuses; a forecast shown to somebody without the right on the costs; an amount in the report made for the client; a paper joined to a line that another company can open.
