# Spec — A person who holds company money does not leave in silence (T37, lesson A11)

> Lesson: `docs/core/FIELD-LESSONS.md` A11. Decision **D179** (`39` §9.3). Written on the owner's words of 22/12/2026 (« do the 6 next step automatically and always
> as expert take best recommendation »): each choice is the recommended option, written here so the owner can change it.

## 1. Purpose
On real records a box was refilled, then its holder left with his final pay. Nothing shows the box was counted and closed.

## 2. What is refused in the lesson, and why
The lesson says « block the final pay until the box is counted ». HYDRA has no payroll and no « final pay »: it cannot know that a payment is the last one. A hard block would either
stop normal salaries or be bypassed with another label. And a block on closing the account would keep a dismissed person inside the application. So: **say it at the two moments that
matter, and never lose the box afterwards.**

## 3. Rules
- **LV1 — Closing the account** first shows what the person still holds: boxes in his name, cash gaps not decided, cash tickets not checked, advances not justified.
- **LV2 — Nothing held: one click.** Something held: the server refuses a silent closing (`STILL_HOLDS`). « Couper l'accès maintenant » stays possible and is written in the journal.
- **LV3 — The box is not forgotten.** A box whose holder has no account is a line of the home page (« Caisse sans responsable ») for who manages boxes, until it has a new holder.
  Changing the holder already asks for the count of the day (D144).
- **LV4 — Paying a holder** says, before sending and on the approver's screen, that he still holds a box with money in it. A warning, never a refusal.
- **LV5 — Same person, by the name.** A payee and an account have no link. The names are compared without case, accents or word order. Two people with one name give a warning too
  many; that is why LV4 does not block.
- **LV6 — An amount is said only to who may read the box**; without the right, the box is named without its balance.

## 4. Data, API, tests
Tickets and approvals that wait for the person: T336, `docs/modules/process/README.md` §3.

No migration. `GET /api/users/{id}/held`, `POST /api/users/{id}/deactivate` `{cutNow}` (`USER_DEACTIVATE`). Code: `cash/count/HeldMoney`, `user/DepartureService`,
`features/users/leave-dialog.component`. Tests: `user/LeavingPersonTest`, `leave-dialog.spec.ts`.

Click budget: gérant, account closed: 2 clicks from the person's panel when nothing is held.
