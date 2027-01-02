# ROAD-17 — the last ten steps before real people (02/01/2027)

> **The order of work from 02/01/2027**, asked by the owner. Close the last money risks, make HYDRA light, then **STOP**. **No new module.**
> After these ten steps nobody proposes a new function: the next work comes from what real people could not do.
> Steps 24 to 30 of ROAD-14 do not start. T397, T231 and T232 stay « todo ». The status is written here and in `TASKS.md` only.

## 1. The ten steps
Each group is one branch and one pull request (one more for the phone when it changes), one commit for each step. Group B starts when the checks of group A are green. Server before phone. The owner merges.

### Group A — `fix/last-risks`
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 1 | T461 | The bank account of a supplier or a subcontractor: validated by another person, and a transfer to an account that is not validated or that has just changed waits for a second person | The old and the new account are side by side; the gérant alone passes with a reason that is kept; cash and cheque are not concerned | review |
| 2 | T462 | Five wrong passwords no longer keep a known person outside | A known device enters, a stranger stays slowed down, the gérant is told; each proved by a test; the limit is never weaker | todo |
| 3 | T463 | A new company chooses its size on the first day and receives the matching ready set | New companies only; the others keep their choice; the same photo on two tickets asks a reason at least | todo |
| 4 | T464 | The two pages that open in 4.2 s and 4.3 s on a cheap phone | Under 4.0 s, same machine, same measure, five times; the limit does not move | todo |

### Group B — `chore/ready-to-begin`
| # | Task | What | Finished when | Status |
|---|---|---|---|---|
| 5 | T465 | The PC zip: smaller, its size and its SHA-256, `DEMARRER` checks it, `NOUVELLE-ENTREPRISE.bat` opens an empty company | The old trial is still there | todo |
| 6 | T466 | `docs/GO-LIVE.md`: from today to the first real company, then its first 30 days | Two pages in simple English | todo |
| 7 | T467 | `GO-LIVE.md` played word for word on an empty server in GitHub | Every step green, and the guide corrected where it was wrong | todo |
| 8 | T468 | Less to read: `TASKS.md` keeps what is open, the rest goes to `docs/archive` | Each rule that moved is listed; no rule is lost | todo |
| 9 | T469 | Dead code: only what is proved never used | One commit for each kind, checks green, the doubts in a list | todo |
| 10 | T470 | Everything played again, `docs/product/STATE-OF-HYDRA.md` | What is proved, what is not, what only real people can answer | todo |

## 2. Rules of this road
- Invented people, amounts, numbers and companies only: the repository is public. An open security gap is told to the owner only, never written here.
- A test is never changed or deleted to make it pass. An old test that a rule of steps 1 to 3 makes wrong is named in the pull request, and the other steps go on.
- An old migration is never edited. Every money rule is exact and names itself. No AI inside HYDRA (D160). French on the screens.
- What was not played is written « not played ».
