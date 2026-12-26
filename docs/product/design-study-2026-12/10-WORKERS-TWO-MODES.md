# Site and management: two modes, where it can fail, how many touches

> 26/12/2026. Study only: no code, no decision number. Asked by the owner: two modes, one for management and one for site; the problems of the idea; how many touches and how much time for a subcontractor.
> Try it: [canvas, last row](https://claude.ai/artifact/F4su5Vd6Pvr58DKtTLWCsH). The phone there counts touches and seconds by itself. All names and amounts are invented.

## 1. My answer
1. **Two modes is right**, and it is already in the plan of the app (`hydra_v0`, `docs/PLAN.md` §2: Chantier and Gestion). The role opens the right one. A small boss who does both gets one switch.
2. **The danger is not the number of touches.** It is who profits. If the chief types and only the office gains, I expect the chief to stop, even with one touch.
3. **So start with his own money**: who came, what I gave, what is left to pay on Saturday. That replaces his notebook. Diesel, breakdowns and the rest come after.
4. **Names of workers cannot start tomorrow.** Personal data needs a declaration first (O12). Numbers by trade can start now, and exist already.
5. **Time in the app: about 5 to 9 minutes a week** for 12 workers, 82 touches. This is calculated, not measured (§5).

## 2. Who does what
| | Chantier: say what happened | Gestion: see and decide |
|---|---|---|
| Workers | Present, absent, half day; a new man: first name and trade | Rate of a day, from which date; who may see it |
| Money | « Avance »: who, how much | Left to pay, loan accepted or refused, week paid |
| Diesel | Machine, litres | Litres for one hour, compared with the usual |
| Machine | « Panne »: which one | Days lost, cost. The mechanic has their own screen (« Réparé »), no amounts |
| Network | Never needed | Needed to decide |
| Never shows | A rate, a total | A second typing of the same fact |

**« By type » is a good idea**: the trade is chosen from a list the company can change (poseur, soudeur, manœuvre…). A special worker is one more trade. Start with pay by the day; pay by piece (a weld, a metre) is a later step.

**Five buttons, not ten.** The drawing shows the home of a **small boss**: Présence, Avance, Gasoil, Panne, Dire. A site manager keeps the home of today (Travail, Livraison, Problème, Papier, Dire, and « Équipe »). The role chooses the five; the company can change them.

## 3. Where the idea can fail
| # | Problem | Why it is real | Answer |
|---|---|---|---|
| 1 | The chief works, others profit | An old rule of shared software: it fails when one person does the work and another gets the benefit (Grudin, 1988, from memory, not read again) | First function = his own money |
| 2 | Names of workers | Personal data, law 2004-63. HYDRA rule OM1: a trade and a number, never a name | Numbers now; names after O12 |
| 3 | The company manages the subcontractor's men | Lending workers is forbidden since 2025: fine of 10,000 dinars, doubled for a company. One condition of a legal service contract: his workers are **not under the authority of the client** ([summary of a payroll seller, read][L1]) | His list is private. The company sees « 12 présents » and « ouvriers payés : oui » |
| 4 | Advance and loan are mixed | A cash loan from the employer comes back only by **one tenth of the wage due** at most ([art. 150, read][L2]) | Two words. « Avance » = days already worked. « Prêt » = tenths, calculated |
| 5 | One person marks and pays | A man who is not there can be paid. In India photo and position did not stop cheating, and honest workers lost pay (`hydra_v0`, `docs/RESEARCH.md` §2) | A second person sees the number of the day. No following by position |
| 6 | The forgotten day | An empty box read as « absent » steals a day | Empty = « pas dit ». The pay shows these days first |
| 7 | Too much on day one | Salary, diesel, mechanics, special workers together | Two buttons for two weeks, then one more |
| 8 | HYDRA becomes a payroll | Payslip has nine compulsory items, and a register signed at each pay ([art. 143, 144, read][L2]). Decision already taken: no full payroll | HYDRA says « reste à payer » and gives the list. The accountant makes the payslip |

**A mistake to avoid from China.** A system for 5 million workers in one province tied presence to pay. Some workers still wanted cash; part of the wage was then promised in cash, outside the system, and sometimes never paid ([ILO study, extracts read][C1]). So « avance » and cash must be **inside** HYDRA from the first day, or its total is false.

**Pay rule to keep in mind.** Workers paid by the hour or day are paid at least **once a week**; once a month on far sites only with written permission of the inspector ([art. 140, read][L2]). So the pay screen is by week. A worker who cannot sign needs two witnesses (art. 144): one photo of the signed paper is simpler than twelve signatures on a phone. A photo does not replace the register.

These are readings of a beginner in law. **The lawyer decides** (§7).

## 4. What other apps teach
| App | What it does | Take | Leave |
|---|---|---|---|
| [Laborbook][M1], more than 1 million downloads (India) | P, A, ½ on each day; the advance on the same line; report by WhatsApp; « 5 to 50 workers » | Three states and the advance beside. It targets exactly the small boss | Ads |
| [PagarBook][M2], more than 10 million | Payments, loans, overtime, slip shared, correction asked by the worker | « What is owed » first; correction with a trace | Late fines, selfie, position: control before help |
| [Yojo][M3] | One touch per worker, half day, works without network on one phone | Offline | One touch per worker: 12 touches for a team where all came |

HYDRA can be faster: « Tous là », then touch only who is missing. Why not tick everybody before he looks? Because he would send without looking, and the pay would be false. One touch keeps it an act.

These are the pages of the sellers: they show what exists, not that it works. I found **no independent study** of such an app with small construction teams.

## 5. Report: a subcontractor with 12 workers
Touches were counted on the pressable phone. Seconds are calculated.

| Task | Touches | Expert | On site | Times a week |
|---|---|---|---|---|
| Everybody is here | 3 | 8 s | 16 s | 4 |
| Two absent, one half day | 7 | 17 s | 34 s | 2 |
| Advance of 50 TND | 5 | 12 s | 24 s | 3 |
| 40 litres of diesel | 5 | 12 s | 24 s | 5 |
| Machine broken | 3 | 8 s | 16 s | 1 |
| New worker, 4 letters | 9 | 18 s | 37 s | 1 |
| Pay the week, with one photo | 4 | 11 s | 21 s | 1 |
| **One week** | **82** | | **5 to 9 min** | 17 |

**Method.** 1.3 s for each touch (1.1 to aim, 0.2 to press) and 1.35 s for each decision, from the [Keystroke-Level Model][T1]. Its limits: made for a computer, for an expert, without mistakes, error about 21 %. « On site » is twice that; the double is **my assumption**. The week adds 5 to 10 s for each time the phone is taken out (assumption too).

**Not inside**: looking who is there, counting the notes, reading 12 lines of pay.

**Where time is really lost**
1. **The first day**: 12 names is 4 to 7 minutes of typing. He may stop there. So the office types his list, or he starts with « 4 manœuvres, 2 poseurs ».
2. **Correcting on Saturday**, when a day was forgotten. So one reminder in the evening, only if nothing was said that day.
3. **Typing twice.** If the paper continues after two weeks, the app is extra work. Fix a date to stop the paper, after one pay period where both gave the same total.

I do not say how much time he **gains**: nobody has measured his notebook.

## 6. Make him want it
| When | What he gets |
|---|---|
| First minute | His team is already there. No form |
| Every day | « C'est gardé », also without network |
| First Saturday | The amount for each man, with the calculation open. No more argument |
| Every month | His own list as a paper or by WhatsApp |

Order I advise: **weeks 1 and 2** Présence and Avance. **Week 3** pay. **Then** diesel, then breakdowns. Add one only when the last one is used 8 days of 10 (same number as the gate of the app).
One helper on site the first two mornings. Refused: ranking of people, fines for lateness, selfie, position all day.

## 7. What can be done, and what waits
| Now, no lawyer needed | Waits |
|---|---|
| The test of §8 | Names, rates, advances by person: O12 |
| « Équipe » by trade (exists in the app) | Private space of the subcontractor: O12, and questions H-13 and H-14 of document 52 |
| Later, small: litres of a machine on the phone (exists on the web sheet, FJ13) | |
| Later, small: « Panne » on the phone (exists on the web, `/engins`) | |

**Five questions for the lawyer**
1. Names, days, advances and pay of our workers: which declaration, and who files it?
2. A subcontractor keeps the names of his men in HYDRA: is he the one who declares? What must HYDRA guarantee?
3. Is « 12 présents » and « ouvriers payés : oui » enough distance from lending of workers in construction?
4. Money for days already worked: is it outside the tenth of article 150?
5. Is a photo of the signed sheet useful as proof beside the register?

## 8. Test: 20 minutes, three subcontractors
1. Open the first board of the row on a phone or a computer. Do not explain.
2. Say one task at a time. The board writes touches and seconds.
3. Then time the same task in his notebook. This gives the real comparison.
4. Ask one question: « What would you stop writing on paper? » If the answer is « nothing », the idea is not ready.

Good: 6 tasks of 7 without help, and less than twice « On site ». Otherwise change the screen, not the person.

## 9. Sources and limits
Read: [L2 Labour code, articles 139 to 150][L2] (version of 1996 on a private site), [T1][T1], store pages [M1][M1] [M2][M2] [M3][M3]. Read, but a seller's summary: [L1][L1]. Extracts only: [C1 ILO, China][C1].
Not verified: the official text of law 2025-9, its use in construction, article 151, real touch times on a phone. Not done: any test with a real person.

[L1]: https://paie-tunisie.com/412/fr/360/publications/nouvelle-loi-relative-aux-contrats-de-travail-n-9-2025-du-21-mai-2025
[L2]: http://www.jurisitetunisie.com/tunisie/codes/ct/Ct1130.htm
[C1]: https://www.ilo.org/media/376111/download
[M1]: https://play.google.com/store/apps/details?id=com.laborbook&hl=en
[M2]: https://play.google.com/store/apps/details?id=com.gyantech.pagarbook&hl=en
[M3]: https://yojoapp.com/en/features/attendance-tracking/
[T1]: https://en.wikipedia.org/wiki/Keystroke-level_model
