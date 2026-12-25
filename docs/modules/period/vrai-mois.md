# The real month: HYDRA and the Excel side by side (T160, D288, V163)

« Clôtures » → the month → « Comparer avec mon Excel ». Code: `period/MonthCompare`, front `periods/month-compare.component.ts`.

| Rule | |
|---|---|
| **VM1** What is compared | For each box and account: in, out, balance at the end. For each chantier: what was paid for it. The office types only the total of its Excel |
| **VM2** A difference has a name | « Oublié dans HYDRA », « Pas le même mois »… Words are proposed; the company writes its own, and they come back in the list |
| **VM3** The name belongs to one difference | When the figure of HYDRA changes, HYDRA asks to check the name again. When the forgotten operation is typed, the difference disappears by itself |
| **VM4** What comes back most often | The names of all the months, counted. **Correct in this order** (road step 16) |
| **VM5** Nothing moves | Comparing corrects nothing and closes nothing. A difference without a name is said on « Valider le mois », it never blocks. Nothing typed, nothing said |

**Rights**: `PERIOD_CLOSE` and `CASH_READ`, and to see every chantier. The Excel for the accountant has the sheet « HYDRA et Excel ».

## The month of the owner, day by day
Before: the agreement O6, the private repository O9 and the backup restored once (`docs/runbooks/`). **No real data before them.**

| When | What | Who |
|---|---|---|
| Day 0 | Time the five tasks of `docs/plan-metier/51` F **without** HYDRA, with three people | owner, watching |
| Day 1 | « Mise en route »: people, banks and boxes with their balance, one chantier, its contracts | owner, one person of finance |
| Days 2 to 30 | One chantier only. Every operation in HYDRA the same day; the Excel goes on. Write each thing that blocked a person: who, which page, what they wanted | everybody of this chantier |
| Each Friday | Compare the boxes with the Excel; name each difference. 15 minutes | finance |
| End of the month | Compare everything, close the month, time the five tasks again | owner, finance |
| Then | Give the list « Ce qui revient le plus souvent » and the notes of what blocked: they are the next tasks, the most frequent first | owner |

**Decide with facts**: next chantier if every difference has a name and the five tasks take less time. If not, one more month on the same chantier.
