# 4. Audit (« Journal »)

Tested on 28/12/2026 on `main` b91a5fc, with the traces that our own tests left (333 lines in the medium company).

## In short
- **HYDRA remembers very well.** The database itself writes before, after, who and when, for every business table. « Historique » on the pages shows it in clear words.
- **The page « Journal d'activité » shows it badly.** 145 of the 333 lines are « Connexion ». Of the 188 others, **111 have an empty « Détails »**. The facts are in the database. The page drops them.
- **There are three pages for « what happened ».** One is enough.

## A. Everything that exists in this part

| # | Service or feature | Where | Picture | Verdict |
|---|---|---|---|---|
| 1 | Journal: the list | `/audit` | [computer](screens/audit-01-journal.webp) · [phone](screens/audit-01-journal-phone.webp) | IMPROVE |
| 2 | Journal: filters (what, action, person, dates, kept views) | same | [picture](screens/audit-04-filters.webp) | GOOD |
| 3 | Journal: search | same | number, reason and French words found; an amount is not | IMPROVE |
| 4 | Journal: « Tout voir », side panel | same | [picture](screens/audit-05-line-panel.webp) | BROKEN |
| 5 | Journal: empty result | same | [picture](screens/audit-06-nothing.webp) | PERFECT |
| 6 | Journal: Excel | same | file opened: 6 columns, true dates, all lines, hour of Tunisia | GOOD |
| 7 | Journal des événements | `/evenements` | [picture](screens/audit-02-events.webp) | IMPROVE |
| 8 | « À regarder ce mois » | `/a-regarder` | [picture](screens/audit-03-to-look.webp) | GOOD |
| 9 | « Historique » of an order | `/stock/commandes/:id` | [open](screens/audit-10-order-cancelled.webp) | GOOD |
| 10 | « Historique » of a payment | `/tresorerie/operations/:id` | [picture](screens/audit-13-payment-VOID.webp) | GOOD |
| 11 | « Historique » of a ticket | `/tickets/:id` | [picture](screens/audit-20-ticket-history.webp) | GOOD |
| 12 | « Historique » of the settings | `/entreprise` | [picture](screens/audit-11-settings-mail.webp) | IMPROVE |
| 13 | « Historique » of a person | `/users`, side panel | [picture](screens/audit-14-person.webp) | GOOD |
| 14 | « Historique » on the other pages | 29 places | present in the code of 29 screens; opened on the 5 above only | — |
| 15 | Steps of a circuit: who, when, why | page of the payment, of the order | [1-workflow.md](1-workflow.md) | GOOD |
| 16 | Change made outside HYDRA | « Historique » | played: the page says « SQL direct » and no person | PERFECT |
| 17 | Who may open the journal | `/audit` | finance is sent to the home page, without a word | IMPROVE |
| 18 | Opening or downloading a file | — | no word for it in the list of 488 actions (read in the code) | — |

**Count: 2 perfect, 8 good, 5 improve, 1 broken. Not judged: 2.**

## B. « Who, what, when, before, after »: does the trace answer?

| Case played | Who | What | When | Before and after | Where |
|---|---|---|---|---|---|
| Hours of the notices changed | yes | yes | yes | yes, in « Historique »; « — » in the journal | [picture](screens/audit-11-settings-mail.webp) |
| Order approved, then replaced | yes | number | yes | state yes; **the reason « Prix changé » is only in the journal**, not on the order | [picture](screens/audit-10-order-cancelled.webp) |
| Payment refused, corrected, sent again | yes | yes | yes | yes, with « Remplace BP-2026-0001 » and the reason | [picture](screens/audit-13-payment-VOID.webp) |
| Ticket title and person changed | yes | yes | yes | yes on the ticket; « — » in the journal | [picture](screens/audit-20-ticket-history.webp) |
| Ticket state changed | yes | **not which ticket** | yes | « — » in the journal | [picture](screens/audit-01-journal.webp) |
| Step done in place of someone | yes | yes | yes | yes on the page; « — » in the journal | [1-workflow.md](1-workflow.md) T1 |
| Voice received, taken, answered | yes | **not which voice** | yes | « — » in the journal | [picture](screens/audit-01-journal.webp) |

## C. Problems

| Id | Problem, steps, expected and real | Picture | File | Who is hurt | Size | Task |
|---|---|---|---|---|---|---|
| J1 | **The journal hides facts that it has.** Change the hour of the e-mail, open the journal. Expected: « Heure : 07:00 → 05:00 ». Real: « — ». The database holds `["07:00","05:00"]`, but the page and Excel only show single texts and numbers; a pair (before, after) or a yes/no is dropped. Same for « Signalement : état changé », whose `from` and `to` have no word. 111 of 188 lines. | [picture](screens/audit-01-journal.webp) | `audit/JournalWords.java:62`, `resources/audit/words.txt`, `audit-words.ts` | gérant, auditor | S | new (cause of W1) |
| J2 | **A line does not say which one, and has no link.** « Message du chantier reçu, Message du chantier, — ». The panel « Tout voir » repeats the same five words. The number of the object is known by the database. Expected: « Signalement “Fuite…” » with « Ouvrir ». | [picture](screens/audit-05-line-panel.webp) | `audit/JournalQuery.java`, `features/audit` | same | M | new (W1) |
| J3 | **Logins drown the work.** 145 of 333 lines. Expected: hidden by default, with a tab « Connexions ». | [picture](screens/audit-01-journal.webp) | `features/audit` | same | S | new |
| J4 | **Searching an amount finds nothing.** The page shows « Montant : 11 000,000 TND ». Type « 11 000 »: 0 line. The search reads the raw text of the database. | — (0 line, played) | `audit/JournalQuery.java:72` | finance, auditor | S | new |
| J5 | **Wrong name.** Changing the hours of the *notices* writes « Réglage de l'e-mail du matin modifié ». | [picture](screens/audit-01-journal.webp) | `notice/push/PushService.java:145` | gérant | S | new |
| J6 | **Three pages for one question.** « Journal d'activité », « Journal des événements », « À regarder ». The second lists « Signalement » without its title, for the gérant only. | [events](screens/audit-02-events.webp) | `features/events` | gérant | S | new (A5) |
| J7 | **One « Historique » for all the settings.** On the page of the e-mails we read models of letters and taxes. Expected: the history of this page first, « tout voir » after. | [picture](screens/audit-11-settings-mail.webp) | `<hydra-history kind="COMPANY">` | gérant | S | new |
| J8 | **The reason of a replaced order is not on the order.** | [order](screens/audit-10-order-top.webp) | `bc-detail.component` | buyer, auditor | S | new |
| J9 | **A page that is not in my rights sends me home without a word.** | — | routes | finance | S | T320 |
| J10 | A history line « CASH_DRAFT_CANCELLED » in capital letters on the page of a payment. | [picture](screens/audit-13-payment-VOID.webp) | words of the payment page | finance | S | T321 |

## D. Older findings, on today's main

| Finding | Today |
|---|---|
| W1: the journal does not say which document, which ticket | **still there**; the cause is J1 + J2 |
| W2: the journal search misses the payment number | **still there**: « OP-2026-0001 » gives 0 line, while « BC-2026-0003 » (2 lines) and « BP-2026-0001 » (1 line) are found |
| W7: the history of rights shows things that did not happen | not played again |
| W9: opening a file leaves no line, the document says it does | **still there** (read in the code) |
| A5: three pages for what happened | **still there** |
| A9: no word when a page is refused | **still there** (played as finance) |
| Journal filtered in English time, one hour wrong (`AuditService.java`) | **repaired** for the page and the Excel: `JournalQuery.java` uses Tunis |
| Second opinion 16: the history of a cancelled order hides its state | **not seen**: « Confirmé → Annulé », by whom and when, is shown ([picture](screens/audit-10-order-cancelled.webp)) |

## E. What the experts say
- **Internal auditor:** the memory is stronger than in most small ERPs, because the database writes it and not the screen. But an auditor who opens the journal sees « — » and concludes the opposite. J1 costs little and changes this.
- **UX/UI:** « Historique » (before crossed out, after in bold) is the model. The journal must speak the same way.
- **Finance:** « À regarder ce mois » is the best page of the four: four questions, a number, a link.
- **Database architect:** two stores have the same facts (`event_log` and `change_log`). Do not add a third. Hide « événements » and let it work for the machine only.
- **Site manager:** will never open it, and that is right.
- **They disagree:** the auditor wants logins in the journal; the designer does not. A tab satisfies both.
