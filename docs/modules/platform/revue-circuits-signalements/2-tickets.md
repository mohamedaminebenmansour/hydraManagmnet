# 2. Tickets (« Signalements »)

Tested on 28/12/2026 on `main` b91a5fc. **PR 328 is merged**, so its rule is in these tests: a ticket is changed by the gérant, by who made it, or by who has it. The others who read it can write a message.

## In short
- **Making a ticket is good.** Photo, kind, a few words: about a minute on a phone.
- **Checking a réserve is very good.** A photo « après » is asked, and the person who repaired is not offered « Vérifier et clore ».
- **The ticket has no driver.** If nobody is chosen at the start, nobody can be chosen later. The page « À écouter » (voices) already has « Confier à… ». The ticket does not.
- **There are three doors for the same thing.** « Signalements », « Avancement → Problèmes » and « À écouter ». The gérant can solve a problem in the second and not in the first.
- **Two of the five types do the job of something else.** « Demande » repeats « J'ai besoin de… », and « Visa de document » looks like an approval and is not one.

## A. Everything that exists in this part

| # | Service or feature | Where | Picture | Verdict |
|---|---|---|---|---|
| 1 | List: search, tabs « À moi / Sans responsable / À vérifier » | `/tickets` | [computer](screens/tickets-17-list.webp) · [phone](screens/tickets-17-list-phone.webp) | GOOD |
| 2 | Filters and kept views | same | [picture](screens/tickets-28-filters.webp) | GOOD |
| 3 | Export Excel | same | file opened: 13 columns, true dates, 6 lines of 6 | GOOD |
| 4 | Empty list | same | [picture](screens/tickets-02-empty-list.webp) | GOOD |
| 5 | Choice of the type | `/tickets/new` | [picture](screens/tickets-03-new-computer.webp) | IMPROVE |
| 6 | « Problème chantier » | `/tickets/new?type=PROBLEME` | [phone](screens/tickets-05-leak-filled-phone.webp) | IMPROVE |
| 7 | « Réserve » | form, photo asked, second person | [form](screens/tickets-18-reserve-filled.webp) · [photo asked](screens/tickets-19-reserve-needs-photo-phone.webp) · [waits](screens/tickets-19b-reserve-wait-second.webp) | PERFECT |
| 8 | « Demande » | form | [form](screens/tickets-24-demande-phone.webp) · [saved](screens/tickets-25-demande-saved-phone.webp) · [buyer](screens/tickets-26-demande-for-buyer.webp) | BROKEN |
| 9 | « Tâche », office, private | form | [form](screens/tickets-14-office-task.webp) · [received](screens/tickets-15-office-task-received.webp) | GOOD |
| 10 | « Visa de document » | form, own states | [form](screens/tickets-21-visa-form.webp) · [page](screens/tickets-22-visa-created.webp) | BROKEN |
| 11 | Page of a ticket | `/tickets/:id` | [phone](screens/tickets-07-leak-conducteur-phone.webp) · [gérant](screens/tickets-08-leak-gerant.webp) | IMPROVE |
| 12 | Solve, with photo and words | panel | [picture](screens/tickets-10-resolve-phone.webp) | GOOD |
| 13 | Verify and close, reopen with a reason | buttons | [verify](screens/tickets-12b-close-question.webp) · [reopen](screens/tickets-19c-reopen-asks.webp) | GOOD |
| 14 | Closed ticket | page | [picture](screens/tickets-13-closed-phone.webp) | IMPROVE |
| 15 | Give a ticket to somebody | – | [no button](screens/tickets-08-leak-gerant.webp) | BROKEN |
| 16 | Messages on a ticket | page | [box](screens/tickets-08-leak-gerant.webp) | IMPROVE: nobody is told (`3-notifications.md`) |
| 17 | Photos before and after, « Retirer » | page | [picture](screens/tickets-07-leak-conducteur-phone.webp) | IMPROVE |
| 18 | Problems: what comes back, hours, cost | `/avancement?vue=problemes` | [picture](screens/tickets-27-problems-of-site.webp) | IMPROVE |
| 19 | Voices: « Créer un problème », « Créer une demande », « Confier à… » | `/a-ecouter` | [panel](screens/tickets-32-voice-panel.webp) · [say](screens/tickets-29-say-phone.webp) | GOOD |
| 20 | Private task seen by another person | direct address | [picture](screens/tickets-16-private-not-mine.webp) | GOOD: « Page non accessible », then home |
| 21 | Meeting: open problems, decisions with a name and a date | `/reunion` | [picture](screens/tickets-33-meeting.webp) | GOOD (page read, no decision written) |
| 22 | Line on the home page and card « problèmes » | `/` | [picture](screens/tickets-01-new-phone.webp) | see `3-notifications.md` |
| 23 | Old addresses: `/close`, `/status`, `/files`, `/start` | `TicketController` | – | not tested as a screen: « start » has no button for me, the others belong to the visa type |
| 24 | Link document ↔ ticket | page of a document | – | not tested here: covered by the review of traces of 27/12 |
| 25 | Voice inside a ticket, « heard » | ticket made from a voice | – | not tested: the button was seen, not pressed |
| 26 | External person in charge | « Plus de détails » | [picture](screens/tickets-21-visa-form.webp) | seen, not tested |

**Count: 1 perfect, 10 good, 7 improve, 3 broken.** Lines 22 to 26 have no verdict: the reason is in the line.

## B. The cases, played

### S1. Water leak with photo, from the problem to closed
| Step | Who has it now | Told? | Clicks |
|---|---|---|---|
| Chef de chantier: photo, « Autre », words, chantier, save | **Nobody** (« Personne pour le moment ») | Nobody on a device. A line on the home page of the gérant and of the office: « Problème signalé, sans responsable. À confier à une personne » | 5 and one sentence |
| The conducteur opens it | he can only write a message | – | – |
| The gérant opens it | one button: « Annuler le signalement » | – | – |
| **Second leak, person chosen under « Plus de détails »** | Conducteur, in « Mes actions » | not told on his device in 22 s | 7 |
| « Marquer résolu », photo, words | Chef de chantier: « Réparé, à vérifier » | a line on his home page | 3 |
| « Vérifier et clore », « Oui, clore » | closed | – | 2 |

- The chantier must be chosen even when the person has only one.
- There is no kind « Fuite ». The chef takes « Autre », and the page « Problèmes » then shows **« Autre »** as the title of both leaks. The words « Fuite d'eau au regard R12 » are lost there.
- The page « Ce qui revient » (how often, how long, hours, cost) is a very good idea. It is useless while everything is « Autre ».

![The gérant cannot give it](screens/tickets-08-leak-gerant.webp)

### S2. Missing material: two ways, and only one works
| Way | What happens |
|---|---|
| « J'ai besoin de… » | Decided, bought, followed. « Attend la décision : … », « Accepté, à commander : … ». See `1-workflow.md` |
| Ticket « Demande → Matériel » : « Il manque 20 joints DN 200 » | Saved, waits for nobody. The buyer has no line and **cannot open it**. The magasinier has no line. No button makes a request or an order from it |
| Ticket « Problème → Matériel manquant » | Same as the leak without a person |

Three doors for one missing pipe. The chef cannot know that only one leads to the buyer.

### S3. A réserve that a second person must check
Works from start to end. Chef de projet makes it (« Visite du client », 15 days). Chef de chantier wants to close without photo: « Ajoutez au moins une photo après travaux. » With the photo he sees no « Vérifier ». The chef de projet and the gérant do. « Rouvrir » asks what is left to do. **Best piece of the module.**

### O1. A task between two office people, no chantier
Works. « Bureau (aucun chantier) » is the first choice, « Tâche privée » hides it from the buyer (tested). Faults: the page still shows « Photo avant » and « Photo après », says « Signalement envoyé », and offers **no way to give the task to another person**. « Marquer résolu » is not the word for a task: « Fait ».

### B2. A ticket that ends in a cost or a payment
**The link does not exist.** On « Problèmes », « Heures et coût » takes a number, and says « Le coût est une note : il n'entre dans aucun compte. » (read in the code). The payment form has no place for a ticket (tested). From a payment you cannot find the leak; from the leak you cannot find the payment or the order.

### Leaving, absence, two people
| Case | Result |
|---|---|
| Two people change the same ticket | The gérant changed the title; the chef de projet, who neither made it nor has it, was refused. The case « two people who may both change it » was tested on 27/12: the second erases the first |
| The person leaves | The leave window does not name tickets (see T2 of `1-workflow.md`). Not replayed with a ticket |

## C. Problems

| # | Problem | Steps, expected / real | File | Hurt | Size | Task |
|---|---|---|---|---|---|---|
| **K1** | A ticket cannot be given to a person after it is made | Open a ticket without a person, as gérant. Expected « Confier à… ». Real: « Annuler le signalement ». The home page says « À confier à une personne » | `tickets/ticket-detail.component.html`, `ticket/TicketService.java` (actions) | Whole site | M | new (B1 of the review of traces): **still there after PR 328** |
| **K2** | « Demande » leads nowhere | See S2 | `ticket/TicketType.java` DEMANDE | Chef de chantier, buyer | S to hide it, M to convert | new |
| **K3** | « Visa de document » is not an approval | It asks no document and no approver, waits for nobody, and offers « Bon pour exécution » and « As-built » for a contract. [picture](screens/tickets-22-visa-created.webp) | `ticket/TicketType.java` VISA_DOCUMENT, `process/MyActionsSql.java:305` | Office | S | new: remove from the choice |
| **K4** | « Problèmes » shows « Autre » and loses the title | Two leaks in the list, both named « Autre ». [picture](screens/tickets-27-problems-of-site.webp) | `place/problems.component.ts` | Conducteur | S | new |
| **K5** | Two lists of kinds; no « Fuite » | The company can edit one list, and the ticket form uses the other | `ticket/TicketType.java:20` | Site | M | new (W10 of traces): **still there** |
| **K6** | The gérant solves a problem in one page and not in the other | « Avancement → Problèmes » has « C'est réglé »; `/tickets/:id` has not | `tickets/ticket-detail.component.html` | Gérant | S | new, with K1 |
| **K7** | No link ticket ↔ payment, order, request | B2 | – | Finance, conducteur | M | new |
| **K8** | On the phone the list hides who has the ticket | The column « Responsable » is not in the card. [picture](screens/tickets-17-list-phone.webp) | `tickets/tickets.component.ts` | Conducteur | S | new |
| **K9** | The only chantier is not chosen for you; « Pour qui » hides under « Plus de détails » | Form on a phone | `tickets/ticket-create.component.html` | Chef de chantier | S | new |
| **K10** | An office task speaks like a site problem | « Signalement envoyé », photos before and after, « Marquer résolu » | `tickets/ticket-detail.component.html` | Office | S | T321 |
| **K11** | Who repairs may also close, except for a réserve | W8 of traces | `ticket/TicketService.java` | Gérant | S | near T315: read in the code |
| **K12** | A closed ticket still takes messages and has no « Rouvrir »; « Retirer » is shown under every photo | [picture](screens/tickets-13-closed-phone.webp) | `ticket-photos.component.ts:24` | – | S | new (A6, A7): **still there** |

**Phone and keyboard.** Forms fit 390 px. The main button stays at the bottom. Keyboard: not tried. Loading: too fast to judge.

## D. Older findings, on today's main
| Report | Finding | Today |
|---|---|---|
| Traces B1 | No « Confier à… » | still there |
| Traces B2 | Leaving forgets the tickets | still there for the window |
| Traces W3 | Nobody told of an answer | still there (`3-notifications.md`) |
| Traces W8, W10, A6, A7, A8 | see K11, K5, K12, « Problèmes » / « Signalement » | still there |
| Traces | Who can change a ticket | **repaired** by PR 328 |
| Daily work B4 | « Mes actions » does not hold everything | better: problems and tasks are in it. Still absent: a « Visa de document », a « Demande » for the buyer |
| Foundation 27/12 | A second save erases the first | not replayed |

## E. What each type should become
| Type | Decision | Why |
|---|---|---|
| **Problème** | **Keep.** It is the ticket | Add « Fuite », a person, « Confier à… » |
| **Réserve** | **Keep** | The only type with a real rule: photo, second person |
| **Demande** | **Remove from the choice.** « Matériel, engin, personnes, argent » → « J'ai besoin de… ». « Information » → a question, which is a ticket with a person. « Décision » → a yes to ask, in the circuit | It repeats a better page, and leads nowhere |
| **Tâche** | **Keep, apart.** Same table, own words, own door « Tâches » for the office. Meeting decisions go into it | One person must act, no chain: it is a ticket. It must not look like a defect |
| **Visa de document** | **Remove from tickets.** Becomes a real circuit on the document or the letter | An approval needs a paper, a named person, an order and a trace |

Old tickets keep their type and stay readable. Nothing is deleted.
