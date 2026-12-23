# Planning of 22/12/2026 — start here

Studies made in one day for the owner, written so that another account can continue without the conversation.
Documents only: **no application code, no migration**. SOC-A is the pilot company (`AGENTS.md` §3).

| # | Document | Answers |
|---|---|---|
| 1 | [1-FOUNDER-REVIEW.md](1-FOUNDER-REVIEW.md) | Where HYDRA stands, what each role must give and gets back, what V1 is |
| 2 | [2-TO-ONE-REAL-SITE.md](2-TO-ONE-REAL-SITE.md) | The steps from a private repository to one real site, and the gate before real data |
| 3 | [3-HOSTING-TUNISIA.md](3-HOSTING-TUNISIA.md) | Which server, which size, which Tunisian provider (D185) |
| 4 | [4-MARKET-COMPARISON.md](4-MARKET-COMPARISON.md) | HYDRA against other construction software; drag and drop, animation, menu |
| 5 | [5-IDEAS-FROM-VIDEOS.md](5-IDEAS-FROM-VIDEOS.md) | What videos of other software and construction courses teach; content of the daily site sheet (T59) |
| 6 | [6-QUI-BLOQUE-QUOI.md](6-QUI-BLOQUE-QUOI.md) | Specification: who must act, on what, since when (T60) |
| 7 | [7-ROLE-REVIEW.md](7-ROLE-REVIEW.md) | Role by role: ten problems, clicks, time, figures, who decides; ten ideas to work on and ten bad ones |
| 8 | [8-VISION-REVIEWED.md](8-VISION-REVIEWED.md) | The owner's vision (phone, map, article, dangers) and what an expert keeps, corrects or drops |
| 9 | [9-ROADMAP-BASE-MONEY-MAP.md](9-ROADMAP-BASE-MONEY-MAP.md) | **What to do next**: base, money, map; three gates; who does what |
| 10 | [10-HOW-IT-WORKS-TOGETHER.md](10-HOW-IT-WORKS-TOGETHER.md) | How all the parts work together, a fault found in the client bill, and the order corrected (step zero: one identity for the article) |
| 11 | [11-REAL-SITE-FILE-AND-PLAN.md](11-REAL-SITE-FILE-AND-PLAN.md) | What the papers of a real network teach, ten corrections for the specification of the line, and the plan from today to the map |
| 12 | [12-STATE-2026-12-23.md](12-STATE-2026-12-23.md) | **Start here on 24/12/2026.** What was merged, what every session did, what was checked, two points to correct, the order from here |
| 13 | [13-IDEAS-FIRST-CONVERSATION.md](13-IDEAS-FIRST-CONVERSATION.md) | The first conversation of the owner (July 2026) reviewed: eleven ideas checked in the code, ten bad advices, the research, the order |

## The short version

1. **Prove HYDRA on one real site before adding modules.** The software is far ahead of the proof.
2. **V1 = money, easy for every role.** The other modules get only what money needs. Data must be very easy to give.
3. **Every payment has a named source**, or a written reason.
4. **Hosting is in Tunisia (D185)**: Next Step IT first, Focus as the second quote, OXAHOST as the fallback. HYDRA stays on PostgreSQL.
5. **Two environments**: today's stays for tests; real data goes to a new, clean one, after a tested restore.

## What is decided and what is not

| Subject | Status on 22/12/2026 |
|---|---|
| V1 principle: money first, easy data entry per role | Said by the owner |
| Every financial movement connects to a traceable business event | Agreed by the owner |
| Hosting in Tunisia, price is not the main criterion | Said by the owner |
| Provider order (D185) | Chosen at the owner's request; nothing ordered. The owner contacts the providers |
| Size: up to 50 users, 4 or 5 active sites, many papers and progress photos | Numbers from the owner |
| Steps and dates of document 2, site sheet, « my tickets », design proposals | **Proposals**, not approved |
| Split of `CashService` and `ProcessService` before or after the trial | **Decided: before real data** (D184, accepted by the merge of PR #160). These studies said after |
| Documents 5 and 6 (T60 to T65): the order of the ideas, and the three choices at the end of document 6 | **Proposals**, not approved, except T60: built (D196) |
| Document 7: the ten ideas and the ten bad ones | **Opinion**, not approved |
| Order: base, then money, then map; the money code does not stop | **Said by the owner** (22/12/2026, evening) |
| Documents 8 and 9: the cut of the base in three, the gates, T65 before the trial, T79 to T85 | **Proposals**, not approved |
| Document 10: T86 to T88, and the order it corrects in document 9 | **Proposals**, not approved. The faults of its §4 are tested |
| Document 11: T26 before the closed month under a main contractor, steps N1 to N5 | **Proposals**, not approved, made to change: defaults and questions in `52` part U |
| Document 13: the eleven ideas and their order | **Opinion**, not approved |

`TASKS.md` remains the work order. Do not start a proposal from this folder before it is a task there.

## For the next account

1. Read this page, then only the document your task needs.
2. Waiting on the owner: written agreement with SOC-A (O6), private repository (O9), the providers' answers, the choice of the trial site.
3. First useful work once the owner says go: document 2, « Order of work », column « Helper ».
4. If the repository is still public, keep names, amounts and account details out of it.
