# 3. Notifications

Tested on 28/12/2026 on `main` b91a5fc, in the real app, with a push service and a mail box made for the test. Nothing left the test machine. A real phone was not used.

## In short
- **What exists works, and it is fast.** 3 to 20 seconds to a device, no name and no amount in the text, night and Sunday respected, a danger passes at any hour.
- **But only voices and payments speak.** Orders, site requests and tickets never send a notice. The person who must act is not told, and the person who asked is not told the answer.
- **The morning e-mail closes this hole once a day, and it is OFF in a new company.** The gérant must find it in the settings.
- **The counts do not agree.** The same person, at the same minute: 3 in the e-mail, 3 on the home page, 2 on the bell.

## A. Everything that exists in this part

| # | Service or feature | Where | Picture | Verdict |
|---|---|---|---|---|
| 1 | Company: allow notices, hours, Sunday | `/entreprise?onglet=emails` | [computer](screens/notices-01-company.webp) · [phone](screens/notices-01-company-phone.webp) | GOOD |
| 2 | Company: morning e-mail, on or off, hour | same | same picture | IMPROVE |
| 3 | Company: Monday report and its readers | same | same picture | GOOD |
| 4 | Example of my e-mail, « M'envoyer » | same | same picture | GOOD |
| 5 | My choice for this device, list of my devices | `/mon-compte` | [before](screens/notices-02-my-account-phone.webp) · [after](screens/notices-03-active-phone.webp) | GOOD |
| 6 | « Essayer maintenant » | same | received in less than 1 second, [picture](screens/notices-03-active-phone.webp) | PERFECT |
| 7 | Notice « danger » | device | received at a closed hour in 8 s, text in §B | PERFECT |
| 8 | Notice « message urgent » | device | received in 20 s, text in §B | GOOD |
| 9 | Notice « réponse » to a voice | device | received in 3 s, [the answer on the phone](screens/notices-05-answer-read-phone.webp) | IMPROVE |
| 10 | Notice « question » | device | not tested, because the time went to the kinds that hold money and work; read in the code: same path as « réponse » (`PushKind.java:7`) | — |
| 11 | Notice « paiement à décider » | device | received in 11 to 20 s, see [1-workflow.md](1-workflow.md) O3 | GOOD |
| 12 | Notice « demande refusée » | device | received in 16 s, see [1-workflow.md](1-workflow.md) O3 | GOOD |
| 13 | Quiet time of 10 minutes between two notices | server | played: an urgent message kept at night left with the danger, in one notice | GOOD |
| 14 | Morning e-mail, really sent | mail box | [picture](screens/notices-06-morning-mail.webp) | GOOD |
| 15 | Monday report, PDF | mail box | [picture](screens/notices-07-monday-report.webp) | GOOD |
| 16 | Morning e-mail: stop it for myself | `/mon-compte` | seen on the page, the choice is kept while the company is off; the stop itself was not played | — |
| 17 | Bell « n à faire » | top bar | [home of the chef](screens/notices-10-home-chefChantier.webp) | IMPROVE |
| 18 | « Mes actions » | `/mes-actions` | [gérant](screens/notices-11-todo-gerant.webp) · [chef](screens/notices-11-todo-chefChantier.webp) | GOOD |
| 19 | Home, gérant | `/` | [picture](screens/notices-10-home-gerant.webp) | GOOD |
| 20 | Home, finance | `/` | [picture](screens/notices-10-home-finance.webp) | GOOD |
| 21 | Home, achat | `/` | [picture](screens/notices-10-home-achat.webp) | GOOD |
| 22 | Home, conducteur | `/` | [picture](screens/notices-10-home-conducteur.webp) | IMPROVE |
| 23 | Home, chef de chantier (phone) | `/` | [picture](screens/notices-10-home-chefChantier.webp) | GOOD |
| 24 | Home, magasinier (phone) | `/` | [picture](screens/notices-10-home-magasin.webp) | GOOD |
| 25 | Home, new employee, first day | `/` | [home](screens/notices-13-new-employee.webp) · [first try](screens/notices-14-new-employee-need.webp) | IMPROVE |
| 26 | Notices in the phone app (Flutter) | `hydra_v0` | not tested, because there is no phone here | — |
| 27 | Notice for an order to approve | — | does not exist, waited 45 s | BROKEN |
| 28 | Notice for a site request: to decide, accepted, ordered | — | does not exist, waited 45 s | BROKEN |
| 29 | Notice for a ticket: given to me, answered, checked | — | does not exist, waited 45 s | BROKEN |

**Count: 2 perfect, 16 good, 5 improve, 3 broken. Not judged: 3.**

## B. Who is told of what
All lines were played with a device that had said yes. « Never » means: nothing came in 22 to 45 seconds, and the list of kinds in the code has no word for it (`notice/push/PushKind.java`, `PushQuery.java:19`).

| What happens | Who must know | Notice now | Next morning e-mail (if on) | Right? |
|---|---|---|---|---|
| Danger said by voice | who listens to voices | 8 s, any hour | yes | yes |
| Urgent voice | who listens | 20 s | yes | yes |
| Voice answered | who spoke | 3 s | no need | yes |
| Payment to approve | the approver | 11 to 20 s | yes | yes |
| Payment refused | who asked | 16 s | « Bon de paiement à compléter » | yes |
| Payment accepted | who asked | never | no | improve: a payment is urgent for finance |
| Order to approve | the approver | **never** | yes | **no** |
| Order approved or refused | the buyer | **never** for « approved » | no | **no** |
| Site request to decide | the site manager | **never** | yes | **no** |
| Site request accepted, ordered | the person on site | **never** | no | **no** |
| Ticket given to me | me | **never** | yes | **no** |
| Message on my ticket | the other side | **never** | no | **no** |
| Ticket solved, to check | the checker | **never** | yes | acceptable |
| A step is late | the approver, then the gérant | **never** | « dont n en retard » (read in the code) | **no** for a payment |
| Backup or server problem | the owner | outside this review | — | see the foundation check |

**Simple rule to copy everywhere:** *it is now your turn* = one notice. *Your request got its answer* = one notice. Everything else waits for the home page and the morning e-mail.

## C. Problems

| Id | Problem, steps, expected and real | Picture | File | Who is hurt | Size | Task |
|---|---|---|---|---|---|---|
| N1 | **Orders, site requests and tickets are silent.** Create an order, a request and a task; keep the devices of the gérant, the site manager and the assignee open. Expected: one notice each. Real: none in 45 s. | §B | `notice/push/PushKind.java:4`, `PushQuery.java:19` | site and office | M | new (same as P2) |
| N2 | **The answer never comes back to the site.** « Accepté, à commander » and « Commandé » are written on the request; the person is not told. They will telephone. | [1-workflow.md](1-workflow.md) B1 | `PushQuery.java` | chef de chantier | S after N1 | new |
| N3 | **The morning e-mail is off by default** and nothing asks the gérant to turn it on. It is the only message that covers orders and tickets. | [picture](screens/notices-01-company.webp) | `NoticeService.java`; `/mise-en-route` | everybody | S | new (also in the setup review) |
| N4 | **Three counts.** Chef de chantier: e-mail 3, home 3, bell 2 (tickets are not in the bell). Gérant: e-mail 16, bell 11. Expected: one number. | [home](screens/notices-10-home-chefChantier.webp) · [mail](screens/notices-06-morning-mail.webp) | `NoticeWords.java`, `home-lines.ts:139`, bell of the shell | everybody | M | near T315 |
| N5 | **An empty request stays in the home page for ever.** « Lancer un processus » made a request with no paper and no amount (P9). It is now « Demande à traiter 1 » on the home page and in the e-mail of two people. | [home](screens/notices-10-home-chefChantier.webp) | `home-lines.ts:139`, `NoticeWords.java:19` | chef, gérant | S | with P9 |
| N6 | **The e-mail opens the home page only.** « Commandes à valider 7 » is not a link. On a phone this is 2 more touches, and 2 more for each one. | [mail](screens/notices-06-morning-mail.webp) | `NoticeLetter.java` | all approvers | S | new |
| N7 | **A new employee without a chantier sees a dozen buttons that go nowhere.** The form says well « Demandez au bureau de vous ajouter », but only after the touch, and nobody in the office is told. | [home](screens/notices-13-new-employee.webp) · [form](screens/notices-14-new-employee-need.webp) | `features/home` | new people | S | new |
| N8 | **The words « Qui écoute ? » on a phone of the site.** The answer of the office is under the tab « Répondu », after a big blue message about who listens. The site wants its answer first. | [phone](screens/notices-05-answer-read-phone.webp) | `/a-ecouter` | chef de chantier | S | T322 |
| N9 | **A device that was lost stays in the list with no name.** Four lines « Chrome sur Linux, depuis le 28/12 ». Which one is lost? Show the last time it was used. | [picture](screens/notices-03-active-phone.webp) | `/mon-compte` | everybody | S | new |
| N10 | **« 7 personnes l'ont fait » says who can be told, not who cannot.** The gérant should see the names that said nothing yet. | [picture](screens/notices-01-company.webp) | `/entreprise?onglet=emails` | gérant | S | new |
| N11 | The page of the conducteur shows 11 buttons before the first thing to decide. | [picture](screens/notices-10-home-conducteur.webp) | `features/home` | conducteur | S | T322 |

## D. Older findings, on today's main

| Finding | Today |
|---|---|
| W3 of the traces review: nobody is told about a ticket or an answer | **still there** (played, 45 s) |
| Setup review: morning e-mail and Monday report off by default | **still there** |
| Second opinion and foundation check: a ticket of a person who left stays theirs | **still there**, see [2-tickets.md](2-tickets.md) |
| « Notifications do not work » (heard, in no report) | **wrong** for voices and payments: every notice that exists arrived |

## E. What the experts say
- **UX/UI:** the texts are short, private and calm. Do not add ten new kinds. Two sentences are enough: « C'est à vous » and « Votre demande a une réponse ».
- **Site manager:** the site does not read e-mail. A notice, or nothing. N2 is the first repair.
- **Finance:** an order of 15 500 TND waits like a small ticket: in silence.
- **Workflow architect:** the notice must come from the *step*, not from a list of subjects. One rule for all three circuits, instead of one line of SQL for each.
- **Auditor:** good: `notice_sent` keeps who was told and when. An approver cannot say « I was not told ».
- **Spring Boot and database:** the clock reads every 20 s and writes before sending, so two servers cannot send twice. Keep it.
- **They disagree on one point:** the site manager wants a notice for each ticket message; the designer refuses. Our choice: only the first message after silence of 10 minutes, which the quiet time already does.
