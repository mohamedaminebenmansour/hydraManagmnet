# Easy to change — plan (T46–T51, T14, T22)

> Asked by the owner on 22/12/2026: « when I ask you to change something, you can easily do it », for every AI, for the workflow, the money and the design of the screens.
> Decision **D184** (proposed; accepted when the owner merges this page). Numbers measured on `main` on 22/12/2026. Companion page: `docs/core/WHERE-TO-CHANGE.md`.

## 1. The goal, in numbers
A change is easy when it touches few files and a test says if something broke. Today, the target, and how we know:

| A change the owner may ask | Today | Target |
|---|---|---|
| Change who approves, or an amount | No code: a screen | Same |
| Add a control « Deux preuves » | One class | Same |
| Change a rule of a payment | `cash/movement/`, 10 classes of at most 370 lines (T14; `CashService` had 2 206) | One class of at most 400 lines |
| Change how an approval moves | `process/run/`, 12 classes of at most 390 lines (T14; `ProcessService` had 3 334) | One class of at most 400 lines |
| Change the main colour everywhere | 1 line, `$brand` in `_tokens.scss` (T49); old screens still keep fixed colours of other kinds | 1 file, 0 fixed colour |
| Change the shape of every button or field | About 86 screens follow, about 107 do not | `shared/ui` and `shared/forms` only |

## 2. What is already good (do not rebuild it)
- Calculations as pure classes with fast tests: `Decompte`, `Gaps`, `RuleMatcher`.
- One class per control (`check/`), one « handler » per kind of thing to approve, approval rules stored as data.
- Screens do not talk to the server directly: 7 of 193 components do; the others use a service. So the look and the services are **already mostly separate**.
- Tokens, shared pieces and three guards on GitHub: file size, colours, impact map.

**Conclusion: no rewrite, no new framework, no separate small servers.** HYDRA stays one application in modules. We finish the move that has started.

## 3. What makes a change hard today
1. **Two big old classes.** Money and workflow both pass through them. Tests call some paths often (`createMovement` 33 times, `postMovement` 18)
   and others almost never by name: `updateMovement` once; `requestVoid`, `reassignStep` and `cancelInstance` never. Some are also reached through the server address: T46 starts with the exact list.
2. **`cash` and `process` know each other** in both directions, and no tool refuses a new link of this kind (rule BE-01 is checked by hand).
3. **Two generations of screens.** 71 % of the fixed colours are in five places: Argent 500, Chantiers 487, Contrôle Excel 406, Processus 401, Stock 334. Also 3 457 fixed sizes, and PrimeNG used directly in 134 files.
4. **32 components are over 300 lines**: the look and the logic are in the same file, so a design change can break an action.
5. ~~The blue is written twice~~: once since T49. The lighter and darker ones are calculated, PrimeNG reads them, and the build refuses a colour on which white words cannot be read.

## 4. Steps
One step = one or more small pull requests. In A, **nothing changes for the user**: a pull request that moves code never changes a rule.

### A. Before real data enters
| Task | What | Done when |
|---|---|---|
| **T46** Safety net | Tests that write down what the money and the workflow do today, first on the paths almost without test (§3.1), refused cases included | Every public method that writes in the two classes has a normal case and a refused case |
| **T14** Split the two classes | `CashService` in 4 parts: accounts, write a movement, validate and reverse, read. Then `ProcessService` in 5: models, conditions, running a request, reading, who approves. The old class stays as a door that only calls the new ones, so no caller changes. One part = one pull request | No class of the two over 400 lines; no existing test modified |
| **T47** Guards | `tools/guards/guards.py`, like the size guard (only PrimeNG pieces that HYDRA replaces; sizes of text, spaces and corners): no new link between modules in both directions; no SQL in a controller; no new direct use of PrimeNG or fixed size in `features/` (the number may only go down); T138: one place for messages, and no version of PrimeNG, its themes or PrimeIcons that must be paid; T312: no new raw box for a decimal (`hydra-number-input`, `hydra-money-input`); T356: no more grey `hydra-button` without `why`; T357: no wait made by hand (`hydra-loading`); T460: no sentence cut by a single `\` in a template, the page would show its code | GitHub refuses a pull request that breaks it |
| **T48** Trial change | A real change asked by the owner, for example one more approval step for one nature of payment. Count the files | Done on 22/12/2026, see §4.1 |

#### 4.1 Result of the trial (T48, 22/12/2026)
| Change asked | Files of the app | How we know |
|---|---|---|
| One more approval for a payment of 10 000 TND or more | **0**: the gérant does it in `/processus` | `ApprovalTrialTest.oneMoreApproval_above10000_isASetting` |
| The approval page offers no « Approuver » on one's own request, and says why | **4**: `StepRights`, `StepApproval`, `ApprovalDesk`, `approval-desk.component.ts` | `ApprovalTrialTest.thePage_offersNoApproval_onOnesOwnRequest` |

What we learned: the rule « nobody approves their own request » was written in `StepApproval` and in `MyActionsSql`, and the page did not know it, so it showed a button that the server refused.
It is now in `StepRights` for the page and the approval. **One copy stays** in `MyActionsSql` (it reads many lines in one query): change both together, `tools/hydra/links.json` reminds it.

### B. The look, place by place (can run during the trial)
| Task | What | Done when |
|---|---|---|
| **T49** One theme | The blue in one place only; the small window and the question are in `shared/ui` (menu and message of PrimeNG are used nowhere, so nothing was built for them); `/modeles` shows every piece in every state | Changing the blue = 1 line |
| **T22** Old screens | In this order: Argent, Stock, Chantiers, Processus, Contrôle Excel. Same actions, new pieces. Pictures before and after, on a computer and a phone | The colours of the place are at 0 |
| **T50** Look apart from logic | Only for a screen over 300 lines, when T22 touches it: `x.store.ts` keeps the data and the actions, `x.component.ts` keeps what we see | A design change of this screen does not open the store |
| **T51** Trial of the design | Change colour, corners and button shape in a test branch, look at every page with the screen tests, throw the branch away | Only `S/_tokens.scss` and `F/shared` changed |

Order: T46 → T14 → T47 → T48, then V0 with real data. T49 may start beside them: it touches other files.

## 5. Rules, once a part is done
- **Design request**: only `frontend/src/styles` and `frontend/src/app/shared` change. If a screen must change, only its template. Never a service, never the server.
- **Rule request** (money, workflow): the rule class, its test, and the page that explains it. Never a second copy of the rule in a screen: the screen asks the server.
- **A rule that changes with time** gets a start date. Old records keep the rule they were made with.
- **Test first**: the owner's example with numbers becomes a test, then the code changes.
- **Every AI** starts at `AGENTS.md`, then finds the place in `WHERE-TO-CHANGE.md`. A pull request that moves a file corrects that page; GitHub checks it.

## 6. What the owner does
Describe the situation with one example and numbers; one change at a time; decide the rule; merge soon; say which features nobody uses.

## 7. Refused, and why
- **Everything configurable « just in case »**: each option doubles what must be tested and makes the screens harder. A setting is added when a second company really needs another value.
- **Splitting HYDRA in several servers**: money, stock and approval must succeed or fail together; one person could not run it.
- **Rewriting the screens at once**: months without value and many new errors. Place by place, with pictures.

## 8. Risk and cost
Step A shows nothing new on the screens and delays real data. It is done now because a mistake costs nothing while the data is fake. This replaces the earlier order « T14 after the trial month ».
If the owner prefers to start V0 at once: do T46 only, then T14 after the trial. The tests are useful in both cases.

## 9. How an AI knows what to look at (research of 22/12/2026)
| Question of the AI | Answer | Kept true by |
|---|---|---|
| Where is the work now? | `python tools/hydra/hydra.py now` | Read live from git, GitHub and `TASKS.md`; says when a task is « in progress » but its branch is merged |
| Where do I change this rule? | `docs/core/WHERE-TO-CHANGE.md` | `tools/where/where.py`, on GitHub |
| If I change this, what else? | `python tools/hydra/hydra.py also <files>` | Read live from the code; written links in `tools/hydra/links.json`, checked on GitHub |
| Did I forget something? | `hydra.py check` | GitHub refuses the pull request |

Why tools and not more pages:
- A study of instruction files for AI (arXiv 2602.11988) finds no general gain in success and over 20 % more cost. Precise commands and unusual rules are followed; descriptions of the code do not help. So `AGENTS.md` stays short and gives **commands**.
- OpenAI describes the same lesson (« Harness engineering », 2026): one big manual failed; a short map, plans kept in the repository, and automatic checks whose error says how to repair. One company's own account, not a measured proof.
- « These files often changed together » (change coupling) is a known signal, better on an old project than on a young one, and wrong with big commits. So it is only a **hint** here: commits over 20 files are left out, and it never blocks.
- AI does worse on code written by AI: up to 13.1 % fewer tasks solved (arXiv 2606.21804, abstract read only); size and error handling are part of it. That supports T46 and T14.

**Limits.** The tool sees names in the code. It does not see a rule repeated in other words, nor a class reached only through a page address. The real protection is a test: a link is written in `links.json` only when a test cannot hold it. `MUST` is only for what is always true: too many false alarms, and everybody ignores it.
