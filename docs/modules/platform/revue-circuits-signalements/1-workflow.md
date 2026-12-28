# 1. Workflow (approval circuits)

Tested on 28/12/2026 on `main` (first d55e1c0, then b91a5fc, the merge of PR 328), in the real app, with three invented companies:
**P** (« Petite » orders, « Souple » payments), **M** (« Moyenne », « Équilibrée »), **G** (« Structurée », « Stricte »). Computer 1440 px, phone 390 px.
« Tested » = done in the app. « Read in the code » = only read. Pictures are in `screens/`.

## In short
- **The engine is strong.** Two people cannot decide twice, a running request keeps its circuit, a missing person is written and not hidden, silence never becomes a yes.
- **The daily screen is good.** « Mes actions » lets a gérant refuse with a reason in 2 touches on a phone.
- **The weak part is around it:** what people are told, what « Voir » shows, what happens when a person leaves, and an old « launch / build a process » area that nobody needs.

## A. Everything that exists in this part

| # | Service or feature | Where | Picture | Verdict |
|---|---|---|---|---|
| 1 | Home: what waits for me | `/` | [phone](screens/workflow-09-home-gerant-phone.webp) | GOOD |
| 2 | « Mes actions »: list, tabs, search, filters, Excel | `/mes-actions` | [computer](screens/workflow-05-my-actions-computer.webp) · [phone](screens/workflow-05-my-actions-phone.webp) | GOOD |
| 3 | Decide in the line: accept, refuse with a reason | `shared/approval/` | [reasons](screens/workflow-12-refuse-reasons-phone.webp) | GOOD |
| 4 | « À la place d'un autre » (gérant acts for someone) | `/mes-actions` | [picture](screens/workflow-31-absent-gerant.webp) | GOOD |
| 5 | Approval page of a payment | `/processus/etapes/:id/validation` | [computer](screens/workflow-27-desk-gerant.webp) · [phone](screens/workflow-07-desk-phone.webp) | IMPROVE |
| 6 | « Voir » on an order or a request: the timeline page | `/processes/:id` | [picture](screens/workflow-24-order-voir.webp) | BROKEN |
| 7 | Hub « Processus » | `/processus` | [finance](screens/workflow-06-hub-computer.webp) · [gérant](screens/workflow-06-hub-gerant.webp) | IMPROVE |
| 8 | « Lancer un processus » by hand | `/processes/start` | [form](screens/workflow-40-start-process.webp) · [result](screens/workflow-49-started-by-hand.webp) | BROKEN |
| 9 | Builder of a rule | `/processes/builder(/:id)` | [new](screens/workflow-41-builder.webp) · [phone](screens/workflow-41-builder-phone.webp) · [open](screens/workflow-42-builder-open.webp) | IMPROVE |
| 10 | « Qui bloque quoi » | `/qui-bloque` | [computer](screens/workflow-39-who-blocks-left.webp) · [phone](screens/workflow-39-who-blocks-left-phone.webp) | PERFECT |
| 11 | What one person blocks | `/qui-bloque/:who` | [computer](screens/workflow-43-blocked-items.webp) · [phone](screens/workflow-43-blocked-items-phone.webp) | IMPROVE |
| 12 | Who decides an order (size of the company, levels, limits) | `/entreprise?onglet=commandes` | [choice](screens/workflow-01-size-choice-computer.webp) · [effect](screens/workflow-02-size-effect-computer.webp) · [phone](screens/workflow-01-size-choice-phone.webp) | GOOD |
| 13 | « Personnaliser » the levels | same | [picture](screens/workflow-44-levels-edit.webp) | GOOD |
| 14 | « Essayer » an invented order | same | [picture](screens/workflow-02-size-effect-computer.webp) | PERFECT |
| 15 | Who validates a payment | `/entreprise?onglet=paiements` | [before](screens/workflow-03-payment-circuit-computer.webp) · [chosen](screens/workflow-04-payment-circuit-chosen.webp) | GOOD |
| 16 | Controls (warn, ask why, block) | `/entreprise?onglet=controles` | [picture](screens/workflow-45-controls.webp) | IMPROVE |
| 17 | « Règles » of a chantier: people, replacement, switches | chantier → Plus → Règles | [picture](screens/workflow-62-site-regles.webp) | IMPROVE |
| 18 | « Processus » of a chantier | chantier → Plus → Processus | [picture](screens/workflow-62-site-processus.webp) | IMPROVE |
| 19 | Responsibles in « Équipe » | chantier → Équipe | [picture](screens/workflow-62-site-equipe.webp) | IMPROVE |
| 20 | Payment refused: page, correct, send again | `/tresorerie/operations/:id` | [refused](screens/workflow-15-refused-payment-page.webp) · [correct](screens/workflow-16-correct-and-resend.webp) · [sent](screens/workflow-17-sent-again.webp) | GOOD |
| 21 | Take back my request | same | [question](screens/workflow-20-take-back-dialog.webp) · [after](screens/workflow-21-after-take-back.webp) | PERFECT |
| 22 | Order that waits, order approved | `/stock/commandes/:id` | [waits](screens/workflow-61-same-order-waits.webp) · [approved](screens/workflow-34-order-approved.webp) | IMPROVE |
| 23 | « J'ai besoin de… » and its circuit | `/besoins` | [form](screens/workflow-51-need-filled-phone.webp) · [followed](screens/workflow-54-need-followed-phone.webp) · [served by](screens/workflow-56-buyer-need-panel.webp) | IMPROVE |
| 24 | Late steps: reminder, replacement, level above | `chain/LateSteps` | [reminder seen by the gérant](screens/workflow-39-who-blocks-left.webp) | GOOD |
| 25 | A person leaves the company | Personnes → Sécurité | [picture](screens/workflow-38-leave-dialog.webp) | IMPROVE |
| 26 | Payment modes and the printed bon | `/tresorerie/reglages-paiement` | [picture](screens/workflow-63-pay-settings.webp) | GOOD |
| 27 | Approve several easy payments at once | `/api/my-actions/decisions/approve` | – | not tested: my payments all had a warning (no paper), so the button never came |
| 28 | Reassign a waiting step | `POST …/steps/:id/reassign` | – | **no screen calls it** (searched in `frontend/src/app`). See P6 |
| 29 | Project templates on/off | in « Règles » (line 17) | [picture](screens/workflow-62-site-regles.webp) | IMPROVE |
| 30 | Export Excel of the lists | buttons seen on every list | [picture](screens/workflow-43-blocked-items.webp) | files not opened here |
| 31 | Contracts, letters, documents in a circuit | – | [letters](screens/workflow-48-letter-new.webp) | **does not exist**, see O2 |

**Count: 3 perfect, 10 good, 12 improve, 2 broken.** Four lines have no verdict (27, 28, 30, 31: not tested or not existing; the reason is in the line).

## B. The cases, played like real people

The four questions: **who** has it now, **told** how and how fast, **journal**, **clicks**.

### O3. A payment to approve (company M, 12 500 TND)
| Step | Who has it | Told? | Clicks |
|---|---|---|---|
| Finance sends it | Chef de projet | Yes: « Un paiement attend votre décision. » after 20 s | form |
| « Travail fait » | Finance | **No** (they began it) | 1 |
| Finance « Envoyer » | Gérant | Yes, 11 s | 1 |
| Gérant refuses « Montant à revoir » | Finance | Yes, 16 s: « Une de vos demandes a été refusée. » | **2** |
| Finance corrects to 11 000 and sends | Chef de projet again | (in the 10 minutes of silence) | 3 |
| Finance takes it back | Finance, removed from the chef de projet | – | 2 |
| Sent again, three yes | Finance: « Exécuter » | **No** | 1 each |
| « Exécuter » | Nobody: paid | – | 1 |

- **Good:** the new bon says « Remplace le bon BP-2026-0001 de 12 500 TND, soit 1 500 TND de moins. Motif : … ». [picture](screens/workflow-17-sent-again.webp). This is better than most tools.
- **Good:** the correction page explains what will happen, with names and the bank balance after. [picture](screens/workflow-16-correct-and-resend.webp)
- **« Send back »** is not a separate button. Refusing does the same thing, and the reason is read by the asker. This is right: one button less. The word could say it: « Refuser (à corriger) ».

![Refuse with a reason, phone](screens/workflow-12-refuse-reasons-phone.webp)

### The same payment in three companies
| Amount | P « Souple » | M « Équilibrée » | G « Stricte » |
|---|---|---|---|
| 900 | finance alone | finance alone (not played) | chef de projet first |
| 3 000 | finance alone | not played | chef de projet first |
| 12 000 | finance, then gérant, then finance | chef de projet, finance, gérant, finance (played to the end) | chef de projet first |

### Orders
| Case | Result |
|---|---|
| 60 000 TND, company G | Chef de projet, then Direction, with the reason « Au-dessus de 10 000 TND, la limite de « Chef de projet » ». Tested up to Direction |
| 5 500 TND, company M | Chef de projet, then gérant, because the 30-day total is above 10 000. The order page explains it. **The line to decide does not** (P5) |

### O2. Approve a contract or a letter that belongs to no chantier
**Impossible today. Tested.** A letter can be written for « Siège », so the office is covered. But no letter, no contract and no document can be sent to somebody for a yes. The only attempt possible is « Lancer un processus »: it asks a chantier, then a money circuit, and loses the title typed by the user. The result says nothing about the contract: [picture](screens/workflow-49-started-by-hand.webp).

### T1 to T8
| Case | What HYDRA did | Verdict |
|---|---|---|
| **T1 absent** | With a replacement named on the chantier: the step goes to him at once (tested, Conducteur). Without: it goes to the **absent** person. The gérant sees it under « À la place d'un autre », and « Qui bloque quoi » says « Absent jusqu'au 07/01/2027 ». The asker sees nothing | IMPROVE (P7) |
| **T2 leaves** | The window says only what cash they hold: « ne tient ni caisse ni avance », while **3 orders waited for them**. After: « Personne ne peut agir », which is right. A new **order** skips the level, written. A new **payment** is still given to the account that is closed | IMPROVE / BROKEN (P3) |
| **T3 nobody has the role** | « Passé : personne n'a le rôle « Chef de projet » sur ce chantier », and the next level decides. Never a silent block | PERFECT |
| **T4 late** | Dates moved back in the database, then the real clock: after 2 days « Relancé », after 4 « personne ne remplace », after 6 the level above, with « Ce n'est pas un accord. » **Nobody receives a message** (P2) | GOOD |
| **T5 limit changed** | The running order keeps its limit (10 000), the new one uses 20 000 | PERFECT |
| **T6 two people** | Same second: one yes, the other « Cette étape a déjà été traitée par une autre personne. » On an open screen the line disappears **without a word** (P8) | GOOD |
| **T7 same person** | The chef de projet's own order skips their level: « Passé : c'est la personne qui demande. » They cannot approve it | PERFECT |
| **T8 amount changes after the yes** | Payment: refused, « faites-le refuser pour pouvoir le corriger ». Order: « Corriger » cancels it and makes a new draft, with a reason and a new circuit | PERFECT |

### S2 and B1. The site asks, the office answers
Chef d'équipe asks 120 m of pipe: **5 touches** and two fields. The request then says at each moment who has it: « Attend la décision : Chef Projet Un. », « Accepté, à commander : Achat Un. » This is the best idea of the whole workflow.

Two faults:
- The site is **not told** of the yes, of the order, or of the delivery. Only a refusal is told.
- « **Terminée** · Commandé, livraison prévue le 30/12/2026 » is shown while the order still waits for a yes (P1).

![Told « Terminée » too early](screens/workflow-60-need-says-done-too-early-phone.webp)

## C. Problems

| # | Problem | Steps, expected / real | File | Hurt | Size | Task |
|---|---|---|---|---|---|---|
| **P1** | The site reads « Terminée » before the order is approved | Ask 4 valves, buyer prepares the order (10 000 TND) and confirms. Expected « Commande à valider ». Real: green « Terminée, livraison prévue le… ». Refuse the order: it goes back to « En préparation ». [site](screens/workflow-60-need-says-done-too-early-phone.webp) · [order](screens/workflow-61-same-order-waits.webp) | `V153__site_request.sql:98`, `need/SiteRequestQuery.java:294` | Site: stops looking for another way | S | new |
| **P2** | The person who must act is often not told | See `3-notifications.md` §B: orders, requests, reminders, and the payment that comes back to finance are never told on the device | `notice/push/PushQuery.java:19`, `process/WaitingFor.java:30` | Everybody | M | new |
| **P3** | A new payment waits for a person who left | Close the account of the chef de projet, ask a payment in company G: the step is given to the closed account. Orders do it right | `process/run/StepAssignee.java:112` (no test on active people) | Finance, supplier | S | new |
| **P4** | « Voir » on an order shows the circuit, not the order | « Voir » in the line. Expected: supplier, article, price. Real: one step and a date, « Étape 1 / 1 (0%) » although three steps exist. [picture](screens/workflow-24-order-voir.webp) | `process/process-timeline.component.ts:44` | Chef de projet, Direction | S | W6 of the new-site review: **still there**. The « 1 / 1 » is new |
| **P5** | The reason does not match the amount | A line shows 5 550 TND and « Au-dessus de 10 000 TND ». The missing words: « avec les autres commandes de 30 jours ». [picture](screens/workflow-33-already-decided.webp) | `process/chain/ApprovalChain.java:79` | Gérant | S | new |
| **P6** | « Nommer quelqu'un » cannot be done | « Qui bloque quoi » says « donner le rôle ou nommer quelqu'un », and no button does it. Only the gérant can decide himself | `process/blocked-items.component.ts` | Gérant | M | new |
| **P7** | An absence with no replacement is not asked | Mark a person absent: HYDRA does not say « 2 choses l'attendent, qui remplace ? » | `user/UserController.java` absence, « Mon compte » | Asker | M | new |
| **P8** | Line already decided by another: it vanishes with no word. « Fait » stays 0 after I decided | Open the list on two devices. [picture](screens/workflow-33-already-decided-phone.webp) | `shared/approval/decisions.component.ts`, `my-actions.component.ts` | Chef de projet | S | new |
| **P9** | « Lancer un processus » makes an empty request | Choose « Demande du chantier », type « Contrat du dépôt central ». The title is lost; the chef de chantier receives « Demande du chantier », without content. [picture](screens/workflow-50-by-hand-in-list.webp) | `process/start-process.component.ts:368` | Everybody who receives it | S | new: remove the page |
| **P10** | The builder says « Bon de commande : Bientôt disponible » | It has worked for weeks in Entreprise → Commandes | `process-builder.component.html:41,46` | Gérant | S | new |
| **P11** | Six words for one yes | List: « Travail fait », « Envoyer », « Valider », « Exécuter ». Approval page: always « Approuver ». Timeline: « Valider l'étape ». And « Refuser » / « Rejeter » / « Refusé » / « Rejeté » on one page | `approval-desk.component.ts:200`, `decision-words.ts:47` | Beginners | S | T321 |
| **P12** | On the phone, « Pourquoi ? » opens under the edge of the screen | Touch « Refuser » on the first line: nothing seems to happen. [picture](screens/workflow-11-refuse-asks-why-phone.webp) | `shared/approval/decision-row.component.ts` | Gérant on a phone | S | new |
| **P13** | The order page names the wrong people | « chef de projet, puis Direction » is fixed text, for every company | `stock/bc-detail.component.ts:75` | Buyer | S | W5 → T321: **still there** |
| **P14** | Technical words on the payment page | « Voir le workflow », « Processus lié », `CHEF_PROJET`, `process rejected`; steps without names: « Étape validée » ×3. [picture](screens/workflow-15-refused-payment-page.webp) | `cash/movement-detail.component.html:149,171`, `cash/movement/MovementApproval.java:194` | Finance | S | T321: **still there** |
| **P15** | « Règles » and « Processus » of a chantier show « — » for every paper, and « Aucun » for people who do decide | Six lines « — / Visa Gérant ». [picture](screens/workflow-62-site-regles.webp) | `projects/project-rules-tab.component.html:110` | Gérant | M | W7 / T304, partly |
| **P16** | The refusal « Complétez d'abord la fiche Entreprise » comes after « Enregistrer », with no link | New company, choose a size, save | `entreprise/size-circuit.component.ts` | New company | S | new |
| **P17** | Leaving: the window forgets the approvals and signalements | See T2. [picture](screens/workflow-38-leave-dialog.webp) | `users/leave-dialog.component.ts` | Gérant | S | new |
| **P18** | « Comman… » is cut in the small square; « Montant à décider seul » and « Plusieurs validations » say nothing to the reader. [picture](screens/workflow-23-order-to-approve-computer.webp) | `shared/approval/decision-row.component.ts:55`, `decision-words.ts:16` | Everybody | S | new |

**Empty state, error, keyboard.** Empty lists speak well (« Rien à faire. Tout est à jour. »). Errors shown are sentences in French, except P14. The refuse box opens with the keyboard and « Entrée »: read in the code, not tried. Loading was too fast here to judge.

## D. Findings of the older reports about this part, on today's main
| Report | Finding | Today |
|---|---|---|
| New site | W5 fixed text on the order | still there (`bc-detail.component.ts:75`) |
| New site | W6 « Voir » shows the circuit | still there |
| New site | W7 « Règles » says « Aucun » | still there for the gérant when the role is found by itself; other roles not replayed |
| Setup alone | Own models are in Accueil, not in Réglages | still there (`/processus`) |
| Setup alone | « Order without visa: from » exists twice | still there, read in the code only |
| Setup alone | Changing a circuit says what it changes | true, seen: « Aucune commande ces 30 derniers jours : rien à comparer. » |
| Daily work | B4 « Mes actions » does not hold everything | see `2-tickets.md` §D |
| Daily work | C4 « À payer » falls when a payment is only asked | not replayed |
| Daily work | 45,500 TND goes through four decisions | depends on the choice: « Souple » and « Équilibrée » need one (finance) up to their limit |
| Daily work | English « process rejected » | still there |
| Second opinion | 16. History of a cancelled order hides its state before | not replayed here; see `4-audit.md` |
