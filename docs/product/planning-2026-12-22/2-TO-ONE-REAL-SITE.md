# 2 — From a private repository to one real site

Date: 22/12/2026. **Proposal**: the dates are estimates and depend on the written agreement with SOC-A.

**Do not load real data into the server that runs today.** Create a second, clean environment, prove that it can be
restored, then start with one closed month on one site.

## The owner's first hour

1. **GitHub Pro first.** On the free plan, [rulesets work only on public repositories](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-rulesets), and the protection of `main` depends on them.
2. **A payment method and a small monthly budget for GitHub Actions.** Private repositories have a [limited allowance](https://docs.github.com/en/billing/concepts/product-billing/github-actions). The week before this study had 291 runs of about 10 minutes; at that pace the allowance runs out, and nothing can be merged.
3. **Make `hydraManagmnet` private**, then `hydra_v0` (O9).
4. **Check that deployment still works**: merge one waiting pull request and look for a new deployment on Vercel and on Render.
5. **Turn on two-step login** on every account that serves the project.

## Two environments

| | Test (today's) | Real (new) |
|---|---|---|
| Data | Invented only | SOC-A |
| Place | Present services | Tunisia, document [3](3-HOSTING-TUNISIA.md) |
| Updates | At every merge | By hand, after a backup, about once a week |
| Passwords and keys | Its own | New ones, typed by the owner, never in a chat or the repository |
| Backup | Not needed | Every night, database **and** files, encrypted, second building in Tunisia |

A posted payment cannot be deleted, so test payments must never share a database with real ones.

To correct with this work: `JAVA_OPTS` in `render.yaml` is not read, because `backend/Dockerfile` starts `java -jar` directly.
The memory setting therefore has no effect, on any server. **Done in T54** (`docs/REAL-SERVER.md`).

## Order of work

| When | Owner | Helper |
|---|---|---|
| 22 to 24 December | First hour above. Signed agreement. INPDP question to a lawyer. Message to the providers | Lighter automatic tests |
| 26 to 31 December | Compare the quotes, order the real server, type the secrets | Separate test and real addresses. Memory setting. Manual updates. Nightly encrypted backup |
| 2 to 7 January | Choose one small site, one closed month, one finance person, one site manager | Restore test. Opening balances for subcontractors and clients. Daily site sheet. « My tickets and my advance » |
| 8 to 14 January | Watch both people work, 45 minutes each. Enter the closed month with finance | List every difference with Excel; fix HYDRA's errors |
| From about 15 January | Live month beside Excel, which stays the official record | Fix problems, one planned update a week, no new module |
| Mid-February | Decide: continue, extend or stop | Report on balances, time saved and use |

The hosting quotes can move the second line, and everything after it.

## Gate: no real data before all of these are true

- [ ] The agreement with SOC-A is signed (O6).
- [ ] Both repositories are private, and `main` still refuses a direct push (O9).
- [ ] The real environment has its own new passwords and keys, and no demo accounts.
- [ ] Last night's backup was restored into an empty database, HYDRA started on it, and a stored photo opened.
- [ ] A site manager's account cannot see another site, bank balances or prices.
- [ ] An alert reaches the owner when the server stops answering.
- [ ] A lawyer has confirmed the INPDP position.

## The agreement with SOC-A, to be checked by a Tunisian lawyer

- The owner of HYDRA owns the software and may sell it to other companies.
- SOC-A owns its data, used only for the trial and to correct HYDRA.
- Who can see the data, in which country it is hosted, and who controls the server.
- Excel stays the official record during the trial.
- At the end, SOC-A receives an export, and its data is deleted within an agreed time.
- Who takes part, and who checks the figures.

## What can wait

Several services, Kubernetes, automatic scaling, a separate log platform, the mobile app, tenders, the main-contractor account.
One application and one database are right for this size.
