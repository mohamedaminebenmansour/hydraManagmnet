# 7. HYDRA role by role: problems, clicks, time, and what to do

22/12/2026. **Opinion and proposals, not approved.** Checked on `main` at `6812a4a`, on the pictures of every page taken by the screen
robot (invented company) and in the code. No user was watched: nothing here replaces the trial.

## In short

1. HYDRA is strong for finance and the gérant, and **weak for the person who holds the first information: the site manager**.
2. The problem is not missing modules. It is **too many pages per person**: 43 for the gérant, 32 for finance, 30 for the site manager.
3. The site manager has four big buttons on the phone. **« Bon de caisse » is not one of them**, although cash is what V1 is about.
4. The next money idea is **« On nous doit »**: public clients pay late, so recovering money is worth more than another dashboard.

## How to read the tables

- **Proof**: `R` = seen in real records (`docs/core/FIELD-LESSONS.md`). `S` = trade knowledge from `docs/product/roles/`, to confirm in the trial.
- **HYDRA**: ✔ done · ◐ in part · ✘ missing.
- **Who decides**: `Auto` = HYDRA does it by a written rule. `Mixed` = HYDRA proposes, a person confirms. `Person` = a person decides.
  No AI in any of them (D160).

## Problems by role

### Gérant
| # | Problem | Proof | HYDRA | Next step | Who decides |
|---|---|---|---|---|---|
| 1 | Does not know the cash today without calling | S | ✔ home page | — | Auto |
| 2 | Is called for every small decision | S | ◐ limits exist | Ready limits at setup, no rule to build | Mixed |
| 3 | Approves without seeing the reason | R | ◐ one page per payment | Approve from the list: who, why, amount, proof | Person |
| 4 | Learns the loss of a site at the end | S | ◐ margin without salaries or own machines | Cost against work done, per lot (T63) | Auto |
| 5 | Forgets retentions, cautions and unpaid décomptes | S | ◐ total « On nous doit » | List by age, with the next action (T65) | Mixed |
| 6 | An advance is not deducted | R | ✔ subcontractor and per person | — | Mixed |
| 7 | A supplier is paid through a subcontractor | R | ✔ « Pour qui ? » | — | Person |
| 8 | Money of one company pays another | R | ✔ current account | — | Person |
| 9 | Something is stuck and nobody says so | S | ✘ | Red line « Personne ne peut agir » (T60) | Auto |
| 10 | Everything depends on one accountant | S | ✔ history, month close | Substitute checked before each absence | Person |

### Finance and control
| # | Problem | Proof | HYDRA | Next step | Who decides |
|---|---|---|---|---|---|
| 1 | Receipts arrive late or never | R | ◐ photo from the site | One list of what is missing, per person | Auto |
| 2 | Same payment typed several times | S | ✔ one form | — | Mixed |
| 3 | Bank lines without explanation | R | ✔ exact matches alone, the rest proposed | — | Mixed |
| 4 | The site cash box never balances | R | ✔ blind count, relevé, same refill | — | Person |
| 5 | Invoice paid without delivery | R | ✔ order, delivery, invoice compared | — | Mixed |
| 6 | Payment with no reason or document | R | ◐ | Every payment has a source (T57) | Mixed |
| 7 | Typed totals are wrong | R | ✔ all calculated | — | Auto |
| 8 | Tax dates kept in memory | S | ✔ calendar in the forecast | Rates confirmed by the accountant | Mixed |
| 9 | Several pages for the same balance | seen | ✘ four pages | Argent in three groups (T58) | — |
| 10 | Must look in many lists for what is left | seen | ◐ home page lines | One page « À régler » with the money of each line | Auto |

### Site manager
| # | Problem | Proof | HYDRA | Next step | Who decides |
|---|---|---|---|---|---|
| 1 | Loses paper tickets | R | ◐ photo, but no direct button | « Bon de caisse » on the home page | Person |
| 2 | Does not know which tickets were accepted | S | ◐ in the list of entries | « Mes tickets, mon avance » (T56) | Auto |
| 3 | Waits for the refill | S | ✔ refill of the same amount | Show « recharge envoyée » in T56 | Mixed |
| 4 | Writes the journal at night, or never | S | ✘ | One-minute sheet, if the trial asks for it (T59) | Mixed |
| 5 | Has no network | S | ✘ entry lost if the page closes | Keep the entry on the phone and send again | Auto |
| 6 | Orders material by WhatsApp, forgotten | S | ✘ no request exists | Request in three taps, after the trial | Mixed |
| 7 | Receives less than ordered | S | ✔ photo, matched by the office | — | Mixed |
| 8 | Machine days known only by them | R | ✘ no place to write them | With T59 | Person |
| 9 | 30 pages that are not for them | seen | ✘ | Five pages: home, my entries, my box, problems, site | — |
| 10 | Is asked for data and gets nothing back | S | ✘ | Rule: each entry gives an answer the same day | — |

### Project manager, engineer and métreur
| # | Problem | Proof | HYDRA | Next step | Who decides |
|---|---|---|---|---|---|
| 1 | Types quantities again from paper | S | ◐ site quantities not proposed in the attachement | Propose them, never copy them alone | Mixed |
| 2 | Previous total copied by hand | R | ✔ calculated | — | Auto |
| 3 | Overrun found too late | S | ✔ client market control | — | Auto |
| 4 | Pays more than the measured work | R | ✔ subcontractor account | — | Mixed |
| 5 | Pipe delivered, laid and counted never compared | R | ◐ | Per diameter, each month (T41) | Auto |
| 6 | Extra works without a written trace | S | ✘ | « Signalement » with a photo now, register later (T64) | Person |
| 7 | Cannot prove a delay of the client | S | ✘ | Same register | Person |
| 8 | Site page opens on folders | seen | ✘ | Open on progress, money and problems | — |
| 9 | Planning file never updated | S | ✘ | Not now | — |
| 10 | Letters and minutes spread in mailboxes | S | ◐ folders per site | — | Person |

### Buyer
| # | Problem | Proof | HYDRA | Next step | Who decides |
|---|---|---|---|---|---|
| 1 | Incomplete request (« des tuyaux ») | S | ✘ | Request with article, size, quantity, date | Mixed |
| 2 | Same article at two prices the same day | R | ◐ last price shown | One dated price per supplier (T37) | Auto |
| 3 | Order number used twice | R | ✔ | — | Auto |
| 4 | Delivery late, nobody knows | S | ✔ home page line | — | Auto |
| 5 | Delivery without a price | R | ✔ « À valoriser » | — | Mixed |
| 6 | Order not linked to its invoice | R | ✔ | — | Mixed |
| 7 | Need known too late | S | ✘ | With requests | Mixed |
| 8 | Prices compared from memory | S | ◐ | History per article on the order line | Auto |
| 9 | Small purchase needs the same path as a big one | S | ✔ limits | Good defaults | Mixed |
| 10 | Three filter rows before the data | seen | ✘ | One « Filtres » button on every size | — |

### Storekeeper
| # | Problem | Proof | HYDRA | Next step | Who decides |
|---|---|---|---|---|---|
| 1 | Exits not written | S | ◐ long form | « Sortie » in three fields: article, quantity, site | Person |
| 2 | Similar pipes confused | S | ◐ text only | Diameter and pressure in large letters | Person |
| 3 | Material taken by a subcontractor, not deducted | R | ✔ « Remis à » | — | Mixed |
| 4 | Stock never right | S | ◐ | Five articles to count per day, later | Mixed |
| 5 | Article created twice | S | ◐ | Search before « Nouveau » | Mixed |
| 6 | No ready-made role | seen | ✘ | One role template | — |
| 7 | Transfer between sites forgotten | S | ✔ | — | Person |
| 8 | Loss on site invisible | R | ◐ | With T41 | Auto |
| 9 | Place of the machines unknown | S | ✘ | With T59 | Person |
| 10 | Delivery note lost | S | ✔ photo | — | Person |

### Accountant (outside)
| # | Problem | Proof | HYDRA | Next step | Who decides |
|---|---|---|---|---|---|
| 1 | Receives a bag of papers | S | ✔ month export | — | Auto |
| 2 | Paper missing for a bank line | R | ✔ bank line and payment linked | — | Mixed |
| 3 | Invoice made backwards from the money received | R | ◐ rule written, invoices not finished (T35) | Finish T35 | Auto |
| 4 | Withholding tax on subcontractors | S | ◐ (T24d) | Needs the rate, `52` H-15 | Mixed |
| 5 | Figures change after the declaration | R | ✔ month closed | — | Person |
| 6 | Paid date and approved date mixed | R | ✔ bank date | — | Auto |
| 7 | Export must be typed again in their software | S | ◐ Excel | Ask for the import format of their software | Auto |
| 8 | Private expenses mixed with the company | R | ✔ current account | — | Person |
| 9 | Rules change in the year | S | ✔ dated settings | — | Person |
| 10 | Questions by phone | S | ✘ | A list of questions, only if they ask | Person |

### Subcontractor
| # | Problem | Proof | HYDRA | Next step | Who decides |
|---|---|---|---|---|---|
| 1 | Does not agree on the quantity | S | ✔ attachement | Signed photo of the paper | Person |
| 2 | Does not understand the deductions | R | ✔ PDF statement | — | Auto |
| 3 | Waits for payment without news | S | ✘ | The office sends the PDF; no account for now | Person |

Only three: the others are guesses. Ask two subcontractors during the trial.

## Clicks

Counted in the code on 22/12/2026, not timed. The camera of the phone adds two or three taps.

| Task | Now | Target | How |
|---|---|---|---|
| Gérant: cash today | 0 | 0 | — |
| Gérant: approve one payment | 3 | 2 | Approve from the list |
| Gérant: approve three payments | 7 | 4 | Same |
| Site manager: cash ticket | 3 + camera + amount | 2 + camera + amount | Direct button |
| Site manager: photo of a delivery | 2 + camera | 2 + camera | — |
| Site manager: is my ticket accepted? | 2, then search | 0 | T56 on the home page |
| Finance: check the tickets of a box | one relevé, lines already ticked | same | — |

## Time won

**Estimates, to be replaced by the timed tasks of `docs/plan-metier/51`, part F.** Assumed: a company with 2 sites, 20 tickets, 15 payments
and 100 bank lines a week. No independent measure was found; sellers of other software announce up to an hour a day per site manager.

| Role | HYDRA today, per week | After the steps below | Where it comes from |
|---|---|---|---|
| Finance | about 5 h | about 8 h | Typing tickets (1 h), bank lines (1 h 40), searching papers (2 h), month export |
| Métreur or engineer | about 2 h | about 4 h | Totals calculated, then quantities proposed |
| Buyer | about 1 h 30 | about 3 h | Prices, deliveries to follow |
| Gérant | about 1 h | about 2 h | Fewer calls, faster decisions |
| Storekeeper | about 30 min | about 1 h 30 | Short exit form |
| Site manager | **0, or a loss** | about 1 h 30 | No paper relevé, no calls about tickets |

The last row decides success: if the site manager does not enter the data, the hours of the other rows disappear.

## Three figures per role, not more

| Role | Figures on the home page |
|---|---|
| Gérant | Money available (proved or not) · lowest week of the next 13 · money owed to us and late |
| Finance | Lines left to explain, in TND · tickets not checked, age of the oldest · share of payments with a source |
| Site manager | Tickets waiting · tickets refused · refill on its way |
| Project manager | Work done % against money spent % · overruns · problems open for more than 7 days |
| Buyer | Orders late · deliveries without a price · price above the last one |
| Storekeeper | To receive today · difference of the last count · articles under the minimum (no minimum exists yet) |

Each figure opens its lines, and is compared with something: a limit, last month or a date. A figure nobody acts on is removed.

## What HYDRA does alone, proposes, or leaves to a person

| Level | For | Examples |
|---|---|---|
| **Auto** | Calculation and reminders; a mistake costs nothing | Totals, exact bank matches, late items, possible doubles |
| **Mixed** | HYDRA has a good rule but can be wrong | Nature of a ticket from past choices, bank match with a small difference, site quantity proposed in an attachement |
| **Person** | Money leaves, or a proof is signed | Payment, supplier's RIB, cash gap, attachement, month close |

Two additions worth making:
- **Control by sample.** Small tickets with a photo stay ticked in the relevé; HYDRA picks one in ten, by a written rule, to be checked against the paper.
- **« Pourquoi ? »** next to every proposal, with the rule in one sentence. People trust what they can check.

HYDRA never pays, approves or closes alone, even under a small limit.

## Other software

The products were read about, not used. Details in document [4](4-MARKET-COMPARISON.md).

| Problem | How others solve it | For HYDRA |
|---|---|---|
| Site expense | [Ramp](https://ramp.com/construction/expense-management): a photo, and each person sees only their own sites and codes | Adapted. Take the direct button and the short choice; the automatic reading of the photo is excluded (D160) |
| Site journal | [Workyard](https://www.workyard.com/product/daily-reporting): crew hours already filled from time cards | Adapted later: « Comme hier », then correct |
| Margin of a site | [Graneet](https://independant.io/avis/graneet/): one page per site with budgets, purchases and margin | Adapted: this is the page to equal |
| Invoices | Best teams process [about half without anybody touching them](https://europe.thomsonreuters.com/us/guides/ardent-partners-2025-ap-metrics) | In part: automatic comparison yes, automatic payment no |
| Planning, plans | Fieldwire, Procore | Not now |
| Why sites refuse software | [Tools made for the office, too many steps](https://remato.com/blog/mobile-first-construction-software-adoption) (written by a seller) | This is the risk of HYDRA today |

None of the pages read describes the site cash box with its count, its tickets and its refill. This is where HYDRA is different.

## Ten ideas to work on, in order

| # | Idea | Task | When |
|---|---|---|---|
| 1 | Backup, restore and starting position, then a real month | T54, T55 | Now |
| 2 | Site manager: five pages, « Bon de caisse » button, « Mes tickets, mon avance » | T56, larger | Now |
| 3 | Decide from the list, with the amount, the reason and the proof | new | Now |
| 4 | Argent in three groups, one page per balance | T58 | Now |
| 5 | Every payment has a source | T57 | Now |
| 6 | Red line « Personne ne peut agir » | T60, first part only | Now |
| 7 | « On nous doit »: décomptes, retentions and cautions by age, with the next action | T65, larger | First after the trial |
| 8 | Cost against work done, per lot, with machine and worker days | T63 and T59 | After the trial |
| 9 | One page « À régler » for finance, with the money of each line | new | After the trial |
| 10 | Material request from the site to the buyer | new | After the trial, if asked |

## Ten bad ideas in HYDRA

| # | Idea | Why it is bad | Instead |
|---|---|---|---|
| 1 | Show each person every page they may open | A right to see is not a need: 30 pages for a site manager | Menu by job, the rest through the search |
| 2 | New modules before one real user (T26, T36) | Each one is built on guesses, then changed | Wait for the trial |
| 3 | Four pages of balances | Two pages can disagree, and trust is lost | One page per question |
| 4 | Let clients build their own approval circuits | Powerful, but one wrong circuit blocks payments | Three ready circuits; the builder only for us |
| 5 | Thirteen job roles built, nineteen planned | A small company has three to five people with many jobs | Four packs: gérant, office, site, accountant |
| 6 | Show the margin before salaries and machines are counted | It looks too good, and a gérant may decide on it | The site page already warns; the company dashboard must say it beside the figure too |
| 7 | Keep « Contrôle Excel » beside HYDRA without an end date | Two truths, twice the work | End it after two closed months without a difference |
| 8 | More charts, drag and drop and effects to look modern | Modern means fast to understand; a chart without a decision is decoration | One picture per decision, as in « Prévision » |
| 9 | A face for every worker and subcontractor | Many accounts, passwords and phones, little data | The site manager enters; the subcontractor gets a PDF |
| 10 | Feed of photos, voice notes, map and swipe (`docs/product/roles/`) | A copy of WhatsApp, which is already better at it | HYDRA keeps the proof and the status, WhatsApp keeps the talk |

Ideas 9 and 10 are written in the role documents, not built. Remove them from the plans.

## Small screen errors found on the pictures

- The header says « 1 à faire » when the list below has three lines, and « 4 » when there are eight: it counts only the visas and decisions of « Mes actions ».
- The main button of the finance person is « Nouvelle commande ». It should be the payment.
- « Espace Finance » still has its own green design (corrected 24/12, T138).
- « Paiements à valider : 3 » has no amount. The dashboard shows it, one tab further.
- « À payer » on a phone uses ten rows for one invoice. Four are enough: supplier, amount left, date, site.
- The storage warning is technical. Only the person who runs the server should see it.

## Sources, and how far each was read

Search summaries only, for the pages linked above. Late payments of public clients:
[La Presse, 24/03/2026](https://www.lapresse.tn/2026/03/24/batiment-et-travaux-publics-un-secteur-a-bout-de-souffle-en-quete-de-relance/).
Time lost searching for information, about 5.5 hours a week per person in an old American survey paid by a software seller:
[Autodesk and FMI](https://www.autodesk.com/blogs/construction/construction-disconnected-fmi-report/).
