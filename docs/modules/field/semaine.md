# « La semaine »: what the chantier promises, what can stop it, what was done (T228, T234, T235, D314)

The paper that the conducteur writes on Friday or Monday for the teams. Why: HYDRA told only what had already happened. Plan and research: `docs/product/ROAD-4.md`.

| Rule | |
|---|---|
| **SW-1** One line = one work | The work (an article of the bordereau or simple words), who (one of our teams or one subcontractor), the days touched, a quantity if one is known. Five to ten lines a week: not a planning software, no bars, no links between tasks |
| **SW-2** Who writes, who answers | Who holds `FIELD_CHECK` on the chantier writes. Who leads the team (or replaces them) answers for its work. Who reads the sheets reads the week. No new right |
| **SW-3** « Il manque » | What is missing before the work can start, and who takes care of it. Said on the page, on « Accueil » of the day and on the printed paper |
| **SW-4** Never erased after its answer | A work without an answer may be removed; with one it stays, else erasing would make the count better |
| **SW-5** « Ce qui peut bloquer » | Read where it is written, never typed again: machine down, stop open, request without an answer, delivery expected. Each line only for who sees it on its own page. Only for this week and the next ones |
| **SW-6** Taken again once | « Les reprendre ici » copies what was not finished the week before. Pressed twice, copied once |
| **SW-7** The quantity done is read | From the entries of the site for this article, in the same unit, Monday to Sunday. Nobody types it here |
| **SW-8** A cause when it is not done | From a short list of the company (« Entreprise », « Contrôles »). « Promis et fait » counts the works of eight weeks, never a mark for a person or a team |

**Accueil**: « Prévu aujourd'hui », for the team of who leads it and for who checks the chantier. A chantier that wrote its week in the last four weeks and not this one is said to who writes it.
**Table** (V184): `site_week_task`. **Code**: back `field/plan/` (`WeekPlan` reads, `WeekTasks` writes, `WeekBlocks`), `/api/site-week`; front `features/field/week/`, page `/semaine`. Tests: `WeekPlanTest`, `week.spec.ts`.
**Click budget**: a work with an article and a team, 5 touches; « Fait », 1; « Pas fait » with its cause, 2.
