# Spec — « Non vérifié » on the starting balances (T118)

> Decision **D246**, `docs/plan-metier/39-ARGENT-LECONS.md` §9.3. Owner's go of 23/12/2026. A balance copied from an old Excel looks as sure as a balance made by HYDRA. It is not, until a person compares it with a paper.

## 1. Purpose
Every balance typed at the start carries the mark « Solde de départ non vérifié ». A person removes the marks one by one. Click budget (DS-03): 1 from the home page to the list, 3 for one balance (open, write the paper, « Les montants sont justes »).

## 2. Rules
- **SV1 — The mark is the default.** No row in `starting_check` means « non vérifié ». It shows on the contract, the market, the box or bank, and in one line on the dashboard and « Vue d'ensemble » for all the balances the person sees.
- **SV2 — Four kinds**: start of a subcontractor's contract, start of a client market, opening gap of a box, balance typed at the first bank statement (a statement that gives its own balance is a proof: it is not in the list).
- **SV3 — Another person.** Who typed the balance may not verify it, except the owner of the company, who may be alone. The right is the one that already decides on this balance: `SUBCONTRACT_VALIDATE`, `MARKET_ISSUE`,
  `CASH_GAP_DECIDE`, `BANK_RECONCILE`, on the chantiers the person sees.
- **SV4 — The paper is named** (« attachement n°4 signé le 30/11 »). One balance at a time: there is no « tout vérifier ».
- **SV5 — A correction brings the mark back.** The check holds for one version of the balance. A check sent for an older version is refused.
- **SV6 — Taken back with a reason**, never erased. No amount changes on this page: a wrong amount is corrected on its own page.

## 3. Where
| What | Where |
|---|---|
| Back | `opening/StartingBalanceQuery` (list, Excel, count), `StartingCheckService`, `StartingBalanceController` `/api/starting-balances`; home line `START_CHECK` |
| Front | `features/depart/`: page `/soldes-de-depart` (opened from the home page, « État des comptes » and each mark), `<app-start-mark>`, the panel |
| Table (V130) | `starting_check` |
| Tests | `opening/StartingCheckTest`, `starting-balance.spec.ts` |

## 4. Not done
The quantities typed when a store opens have no mark: a count of the store verifies them. A photo of the paper cannot be joined: its name is enough for now.
