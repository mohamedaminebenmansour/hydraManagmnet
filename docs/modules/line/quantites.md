# Tranchée : quantities of a trench (T378)

« Avancement », tab « Tranchée » (`/avancement?vue=tranchee`). The idea, the formulas and the sources: [`metre-tranchee.md`](metre-tranchee.md).
For who checks (conducteur, métreur, chef de projet, gérant). It answers: how many metres and m³ were dug here, how much in rock, and with which calculation?

| Rule | |
|---|---|
| TQ1 | The server calculates, from the plan of the line (`LineMath`), the rock (`RockPieces`) and the sand said by the site. The phone calculates nothing. Nothing is saved and nothing is billed from this page. |
| TQ2 | The sizes (width, bed, sand, sides, swelling, unit paid) are of the company. A new contract (client or subcontractor) gets **its own copy**. A later change of the company never changes a contract. |
| TQ3 | The trench is cut at each point of the plan and where the ground changes. Each piece shows its formula. |
| TQ4 | Without depth or diameter: metres only, « pas connu », and the page says what is missing and where. Never an invented depth, never a 0. |
| TQ5 | Rock is always apart: dug, and « dont accepté par le client ». Same metres as « Rocher ». |
| TQ6 | Sand: in rock and where the site said it (default), only where said, or everywhere. |
| TQ7 | The example of `metre-tranchee.md` §2 gives exactly 96,00 · 19,30 · 3,92 · 90,07 (`TrenchTest`, `378-trench.mjs`). |
| TQ8 | Read: who reads the sheets of the chantier. A contract appears only for who reads this contract. Change: « Réglages » for the company, the right to write this contract for a contract. Journal: `TRENCH_SETTING_CHANGED`. |

Code: `place/TrenchMath` (pure), `place/Trenches`, `place/TrenchSettings`, table `lin_trench_setting` (V232). Screen: `features/place/trench.component.ts`, `trench-settings.component.ts`.
The unit of the rock of a contract is the one of its rock article, once the office said it (`prix-du-rocher.md`, T401): « Dimensions » no longer changes it.
Not done (metre-tranchee §9): two pipes in one trench, manholes, bored crossings, another swelling for rock.
Choices: one swelling for all the soil; the pipe level is the outside bottom; the unit paid is only shown here, T380 uses it.
