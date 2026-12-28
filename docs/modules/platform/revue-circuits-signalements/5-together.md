# 5. Together: ticket or workflow?

## The answer
The idea of the owner is **right, with three corrections**.

| Idea | Verdict | Correction |
|---|---|---|
| Ticket = something is wrong or needed; one person must act; no chain | Right | **1.** « Needed » is too wide. Material, machine, people or money needed is already « J'ai besoin de… », and it needs a yes. So: *something is wrong, or something must be done* |
| Workflow = a paper or an amount needs a yes, in order, from the right people | Right | **2.** The yes stays on the paper. The user never opens « a workflow »: he opens the order, the payment, the letter, and sees who has it |
| Notification = tells a person; never holds the work | Right, and true today | Closing a notice loses nothing: the work stays in « À faire » |
| Audit = remembers; nobody works in it | Right | « À regarder ce mois » is not the audit. It is a control list, with things to explain. Keep it, under Argent |
| A réserve | — | **3.** A second person who *checks a work* is not a workflow. He looks at a photo; he does not authorise. A réserve stays a ticket |

**The question to ask, in one line:** *« Can the person do it now, without permission? »* Yes: ticket. No, someone must allow it: workflow.

## A. Real cases

« Today » says what HYDRA does now. Lines marked (t) were played in the app; the others are our reasoning from the screens.

| # | Case | Who | Ticket | Workflow | Why | Today |
|---|---|---|---|---|---|---|
| 1 | Water leak on a pipe | site | **yes** | – | One person repairs now | (t) works; no kind « Fuite » |
| 2 | Asphalt sunk, client complains | site | **yes**, réserve | – | A second person checks the work | (t) works very well |
| 3 | 20 joints missing | site | – | **yes** | It costs money: « J'ai besoin de… » | (t) works; « Demande » is a dead end |
| 4 | Machine broken | site | **yes** | later, if a part is bought | Someone must act now | own page for machines (not played) |
| 5 | A machine is needed for 3 days | site | – | **yes** | Hire = money | (t) choice exists in « J'ai besoin de… » |
| 6 | Two workers needed tomorrow | site | – | **yes** | The conducteur decides | choice exists |
| 7 | Question on a plan: « DN 200 or 250? » | site | **yes**, a question | – | One person answers | « Dire » or « Demande › Information » |
| 8 | Danger: trench not shored | site | **yes**, urgent | – | Never waits for a yes | (t) notice in 8 s |
| 9 | Accident with a wounded person | site | **yes** | – | Act first; the paper comes after | voice « danger » |
| 10 | Stop of the works by the client | site + office | – | – | It is a fact with a date and a letter, own page | page « Arrêt » (not played) |
| 11 | Extra work asked by the engineer | site + office | – | **yes** | It changes the contract | page « Travail en plus » (not played) |
| 12 | Delivery with 3 broken pipes | site | **yes** | – | The buyer must call the supplier | (t) type exists; **no link to the delivery** |
| 13 | Delivery larger than the order | site + office | – | **yes**, the buyer decides | It changes what we pay | T316 |
| 14 | Order of 700 TND | office | – | – | Under the limit: free, only written down | (t) works |
| 15 | Order of 15 000 TND | office | – | **yes** | Amount over the limit | (t) works; silent |
| 16 | Price changed after the yes | office | – | **yes, again** | The yes was for another amount | (t) works |
| 17 | Payment of a supplier invoice | office | – | **yes** | Money leaves | (t) works well |
| 18 | Invoice with a wrong amount | office | **yes** | the payment waits | One person calls the supplier | no link ticket → invoice |
| 19 | Letter to the client asking for days | office | – | **yes** | The company is engaged by a signature | (t) impossible today |
| 20 | Contract of the depot, no chantier | office | – | **yes** | Same | (t) impossible today |
| 21 | « Call the insurance before Thursday » | office | **yes**, task | – | One person, no yes | (t) works |
| 22 | Prepare the tender file, 6 things to do | office | **yes**, tasks | the price needs a yes | Things to do, then one yes | tasks one by one |
| 23 | A plan to approve before pouring | both | – | **yes** | The paper is « bon pour exécution » or not | « Visa de document » is not one |
| 24 | Leave of an employee | office | – | later | A yes, but no rule in HYDRA yet | does not exist; do not build before the real month |
| 25 | The IT, a printer, a phone | office | **yes**, task | – | One person | (t) works |
| 26 | Leak that needs a 4 000 TND repair | both | **yes** | **yes** | The ticket holds the leak; the order holds the money | (t) **no link** |
| 27 | A payment refused: « wrong amount » | office | – | same one | It comes back to who asked. Never a ticket | (t) works |
| 28 | A cash box with 40 TND missing | both | – | – | A count with a reason, kept in the audit | own page (not played) |

**Count: 10 tickets, 12 workflows, 2 both, 3 neither, 1 later (no rule exists yet).** No case needs a third kind of object.

## B. What each type becomes
See [2-tickets.md §E](2-tickets.md). In short: **keep** Problème, Réserve and Tâche; **remove from the choice** Demande and Visa de document. Three doors stay:

| Door | Words on the button | Object |
|---|---|---|
| Something is wrong | « Problème » | ticket |
| I need something | « J'ai besoin de… » | request, with its circuit |
| Something to do | « Tâche » | ticket without photo words |

## C. Without a chantier

| Object | Today | Should it? | How the screen shows it |
|---|---|---|---|
| Tâche | **yes** | yes | « Bureau (aucun chantier) » (t) |
| Problème, réserve, demande, visa | no (`TicketService.java:228`) | a problem in the office is a task: no change | list « Choisir… » |
| « J'ai besoin de… » | no (column required) | **yes, for « Siège »** (paper, computer, fuel of the office) | only real chantiers are offered |
| Order | no (column required) | « Siège » is enough | — |
| Payment | yes | yes | « Siège » |
| Letter | « Siège » | yes | « Siège » (t) |
| Any circuit | no: a circuit must have a chantier (`process_instance.project_id`) | « Siège » is enough | — |

**One word is missing.** The same office is called « Bureau (aucun chantier) » in tasks and « Siège » in money. Use « Siège » everywhere. No database change is needed: « Siège » already exists as a line of the chantiers.

## D. When one starts the other
Today nothing links them: a ticket cannot name an order, and an order cannot name a ticket (tested, [2-tickets.md](2-tickets.md) B2).

| From | To | When | On the first | On the second |
|---|---|---|---|---|
| Ticket | Request or order | Button « Il faut acheter » on the ticket | « Commande BC-…, à valider par … » and later « livrée le … » | « Pour : Fuite devant le n° 12 » |
| Ticket | Payment | Small purchase of the repair | « Payé : … » (hidden from who has no right to amounts) | « Pour : … » |
| Delivery, invoice | Ticket | « Signaler un problème » on the paper | « Problème ouvert, chez … » | « Sur : livraison du … » |
| Circuit | Ticket | **Never by itself.** A refusal goes back to who asked, with its reason | — | — |

Two rules: **the ticket never waits for the yes** (someone can put a barrier now), and **the yes never closes the ticket** (the money is given, the leak still runs). The page « À écouter » already does « Créer un problème » and « Créer une demande » from a voice and says which: copy it.

## E. What the company changes alone

| Subject | Alone, today | Not possible alone |
|---|---|---|
| Who approves payments: three models | yes, « Entreprise › Paiements », with a trial before saving | – |
| Who approves orders: size and amounts | yes, « Entreprise › Commandes » | – |
| Who approves site requests | yes, same page | – |
| Own circuit, steps and roles | yes, « /processus »; the builder says « Bientôt disponible » for orders (P10) | a circuit on a letter, a contract, a document |
| Replacement of a person, per chantier | yes | one replacement for the whole company |
| Names and rights of the jobs | yes, « Rôles » | – |
| Kinds of problem | half: a list exists for the voices, the form has its own fixed one (K5) | the kinds in the ticket form |
| Hours of notices, Sunday, morning e-mail | yes | which subjects send a notice |
| What the journal keeps | no, and this is right | – |

## F. The target in one picture

```mermaid
flowchart TD
    A([I am on site or in the office]) --> Q{What happens?}
    Q -->|Something is wrong| P[Problème]
    Q -->|Something to do| T[Tâche]
    Q -->|"I need, I pay, I sign"| Y["Request, order, payment, letter"]

    P --> ONE[ONE person has it]
    T --> ONE
    ONE --> D["Done, with a photo if it is a repair"]
    D -->|réserve| C[A second person checks]
    D --> END([Closed])
    C --> END

    Y --> S1[First yes] --> S2["Second yes, if the amount is big"] --> OK([Accepted])
    S1 -->|"no, with a reason"| BACK[Back to who asked]
    S2 -->|"no, with a reason"| BACK
    BACK --> Y

    P -. "Il faut acheter" .-> Y
    OK -. "tells the ticket" .-> P

    ONE --> N(("Notice: C'est à vous"))
    S1 --> N
    OK --> M(("Notice: Votre demande a une réponse"))
    BACK --> M

    END --> H[("Historique: who, what, when")]
    OK --> H
```

For a new employee, in four lines:
1. Something is wrong: **Problème**. One person has it.
2. You need something or money goes out: **J'ai besoin de…**, or the paper itself. Someone says yes or no.
3. Your telephone tells you when it is your turn, and when you have an answer.
4. HYDRA remembers everything. You have nothing to do for that.

## G. The experts, and where they disagree

| Expert | Hard truth |
|---|---|
| UX/UI designer | Five types, two lists of kinds and three doors for one leak. The user chooses the *software*, not his problem |
| Construction site manager | I report, I ask, and then silence. After three days I telephone and I stop using it |
| Office and finance manager | Payments: the best part of the review. Orders: same money, half the care (no notice, wrong name of the approver) |
| Workflow architect | The engine is good and one. The screens around it lie a little: « Terminée » too early (P1), « Étape 1 / 1 » (P4), an empty request that cannot end (P9) |
| Internal auditor | Everything is written and almost nothing is readable in the journal (J1) |
| Spring Boot and database architect | Do not build a new « universal object ». One link table (ticket ↔ paper) and one notice from the step repair most of this review |
| Security | Notices and e-mails hold no name and no amount. Right, because a telephone lies on a table |

**Where they disagree**
- *Demande*: the site manager would keep it (« easy »); the workflow architect removes it (« it goes nowhere »). We remove it from the choice, and « J'ai besoin de… » takes « Autre chose ».
- *Approve letters now?* Finance yes; the architect wants the real month first. We say **after** the month: today a signature on paper does it.
- *Tâche*: the designer wants another page, the database architect the same table. Both are possible: same table, other door and other words.
