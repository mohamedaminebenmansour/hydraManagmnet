# TASKS — what is being done now, by whom, what is next

Shared by the owner, Claude account1, Claude account2, GitHub Copilot and GLM.
How to use it: `AGENTS.md` §1. Status: `todo`, `doing`, `done`, `blocked`.
Update this file **in the same branch** as the work. Newest handoff note first.

**Current phase (29/12/2026): the chain from the photo to the money, then the site mode, then three people.**
**The order of work is `docs/product/ROAD-14.md`** (owner, 01/01/2027): thirty steps; 1 to 10 finish the chain, 11 to 16 are real people and one real month. ROAD-12 and ROAD-13 keep the detail of their tasks, no longer their order; the older ones are history.
**Next**: the twenty steps of ROAD-14 that the owner ordered on 01/01/2027, in six stacked branches: `fix/solid-base`, `feature/reports-and-quantities`, `feature/month-money`, `feature/ready-for-one-company`, `feature/gestion-and-subcontractor`, `feature/real-cost`. Status in `docs/product/ROAD-14.md`. Steps 11, 13 and 16 are for the owner and real people: nobody else marks them done. For the owner at the same time: its §6.
Next free on 01/01/2027: task **T414**, decision **D366**, migration **V234**.

## Road (what we build, and when; the detail is in each task)

| Stage | What | Finished when | Tasks |
|---|---|---|---|
| 1 Easy to change | Tests of today's behaviour, two big classes split, guards | A real workflow change touches 5 files or fewer | T46, T52, T14, T47, T48 |
| 2 V0, one real site | Repository private, backup restored once, agreement signed; one month of real payments beside the Excel | The month gives the same totals as the Excel | O5, O6, O9 to O12, T53 to T57 |
| 3 One look (beside stage 2) | One theme, old screens place by place | Changing the look touches `styles` and `shared` only | T49, T22, T50, T51, T58 |
| 4 What the month teaches | Only what real users asked for, the most frequent first. Likely: material and fuel, contract gate | Each item comes from a real case, written with numbers | T41, T42, T24d, T26 |
| 5 Sell and bid | Invoices issued (after the accountant), then tenders | One real invoice and one real tender checked by a person | T35, T36, T39 |

A new idea does not enter stage 1 or 2: write it as a task in stage 4.
`main` is protected: every change goes through a pull request with green `backend` and `frontend` checks.
This file is the work order. Decisions on money: `docs/plan-metier/39-ARGENT-LECONS.md` §9.3.
One account works on the money code at a time (T12). Free tasks for the other account: T1, T10.
Every task names its module: open `docs/modules/<module>/README.md` first.

## Owner tasks (only the owner can do these)

| # | Task | Status | Note |
|---|---|---|---|
| O1 | Merge PR #59 `fix/a0-security-deps` (tests green; 1 conflict in `docs/MAP.md`: keep both sides) | done | Security updates, `render.yaml`, change-impact map |
| O2 | Merge PR #58 `chore/audit-architecture` (clean, tests green) | done | Audit corrections |
| O3 | Merge PR #60 `chore/plan-docs-architecture` (1 conflict in `00-INDEX.md`: keep both, `| 33 |` above `| 34 |`) | done | Doc 33 |
| O4 | Merge `chore/shared-work-board` (this file and `AGENTS.md`) | done | PR #57 |
| O5 | Database backup in Supabase before F1 | skipped | Free plan has no backups; F1 has no effect on the live app (owner role bypasses RLS). Needed before F2 |
| O6 | Written agreement with SOC-A (ownership of HYDRA, the analysis tool, data use) | todo | Before any real data is loaded (`35` §7) |
| O7 | Frankfurt server: copy the 8 secrets to `hydra-api-fra`, or decide to stay on Oregon | todo | Does not block F1 |
| O8 | Decide keep / finish / close: `feature/approval-rules`, `feature/bordereau`, `feature/ouvrages`, `chore/cleanup` | todo | T1 says: close the four, nothing is lost. Deleting a branch is the owner's |
| O9 | Make the GitHub repository private, after checking that Render and Vercel still deploy | todo | Before any real data (with O6) |
| O10 | GitHub Pro **before** the repository becomes private (else the protection of `main` stops), and a small monthly limit for Actions | todo | After T53 |
| O11 | Send the message to the two Tunisian providers (D185, planning document 3); ask the price for 4 processors and 16 GB beside the 8 / 32 GB | todo | Nothing is ordered before the written answers |
| O12 | Ask a lawyer: declaration to the INPDP, and the agreement with SOC-A (with O6) | todo | Can take weeks: start now |
| O13 | Answer `docs/plan-metier/52-QUESTIONS-GERANT-PAR-CATEGORIE.md` part U (14 questions on the network and the order of the plan), one at a time, in any order | todo | Each has a default. U-01, the trial site, comes first: it changes the order |

## Work tasks

| # | Task | Owner | Status | Branch / PR | Depends on |
|---|---|---|---|---|---|
| T1 | Read the 4 old branches (read-only) and give a keep / finish / close verdict for each. **Verdict: close the four**, handoff note of T1 | account2 | done (PR #201) | `chore/review-docs-40-42` | — |
| T2 | **F1** Database roles and RLS policies | account2 | done | `fix/s0-rls-policies` (PR #71) | O1 |
| T3 | **F2** Switch to `hydra_app` (+ replace all secrets, pre-login SECURITY DEFINER functions); transaction scope deferred to F2b (D130) | account2 | done | `fix/s0-tenant-context` | T2 |
| T4 | **F3** History of every change (trigger on every table, « Historique » tab on BC) | account2 | done | `feature/s1-history` (PR #80) | T3 |
| T5 | F4 One record per third party (tax id, duplicate check, merge) | account2 | done (PR #81) | `feature/s2-referentials` | T4 |
| T6 | **F5** Permissions by tool and scope | account2 | done (PR #82) | `feature/s3-permissions` | T5 |
| T7 | **F6** Page shell, module registry, shared table | account2 | done (PR #83) | `feature/front-shell-grid` | T6 |
| T8 | **F7** Approvals, « Mes actions », bell | account2 | done (PR #84) | `feature/f7-approvals-actions` | T7, O8 |
| T9 | **F8** Numbering and validation lock | account2 | done (PR #85) | `feature/f8-numbering-lock` | T8 |
| T10 | Review docs 40–42 against `35`: consistent, nothing for V1, one part against D160 (`docs/plan-metier/40-42-VERDICT.md`) | account2 | done (PR #201) | `chore/review-docs-40-42` | — |
| T11 | **S2** Upgrade Angular and PrimeNG 18 → 21, one major version at a time (`ng update`). Not 22: PrimeNG 22 changed its licence (`docs/core/FRONT-V2.md` §6) | account2 | done (PR #113) | `chore/angular-upgrade` | T3 |
| T12 | **Money V1**, in the order of `39` §9.3 (D137): V1.0 cumulative visa threshold, V1.1 ledger core, V1.2 bank import, V1.3 invoice → payment, V1.4 cash box | account2 | V1.0–V1.8 merged (PR #86, #87, #90 to #97); left: the trial month, waits for O6 | — | T9 |
| T13 | Automatic check in GitHub: a new file over 800 lines is refused, a file already over the limit may not grow (BE-04, FE-08) | account2 | done (PR #99) | `chore/size-guard` | — |
| T14 | Split `CashService` (4 of 4 parts) and `ProcessService` (5 of 5) in small steps, same behaviour, before real data (D184, `docs/core/EASY-TO-CHANGE.md`) | account2 | done (PR #180) | `chore/split-process-decide` | T12, T13 |
| T15 | **Money V1.9**: step 1 automatic « bon pour paiement » + payment modes per company; step 2 (short payment form) moved to T21 | account2 | step 1 done (PR #107) | `feature/v1-9-bon-paiement` | T12 |
| T16 | **S0** Rights per job, route guards, folders, session rules, web headers, test role × data (`docs/core/ACCESS-MATRIX.md`) | account2 | done (PR #109) | `fix/access-matrix` | T15 |
| T17 | **S1** Money V1.10, gaps before the trial month (`docs/modules/cash/QUI-FAIT-FOI.md` §4, D154) | account2 | done (PR #112) | `feature/v1-10-before-trial` | T16 |
| T18 | **S3** New front, base: tokens, icons, shared components, menu in six places, login (`docs/core/FRONT-V2.md`) | account2 | done (PR #114) | `feature/front-v2-shell` | T11, T16 |
| T19 | **S4** Home « À faire » per role, default view per list | account2 | done (PR #115) | `feature/front-v2-home` | T18 |
| T21 | **S5** One form for all money; replaces `movement-form` and V1.9 step 2 (`docs/core/FRONT-COMPONENTS.md` §3) | account2 | done | `feature/front-v2-money-form` | T17, T18 |
| T22 | **S6–S9** Place by place: Argent, Achats + Stock, Chantiers, Réglages | claude | done | T208, T209, T210, T211 | T21, trial month |
| T23 | **C1** Invoice against delivery: invoiced, received and ordered compared per line; warns or blocks per company (`docs/plan-metier/49-UNE-SEULE-CHAINE-COMMANDE-STOCK-ST-DECOMPTE-BANQUE-CAISSE.md` §10). Fix 20/12: invoice without order follows the rule, access out of the controller, gap said once | account2 | done | `feature/c1-invoice-match` | T17 |
| T24 | **C2** Subcontractor account, short version: contract, measured work, material and bills « for whom? », advances, guarantee → bon (`docs/modules/subcontract/spec.md`, D163) | claude | done (PR #129) | `claude/project-thread-9tuxvw` | T18, T23 |
| T24b | **C2** Subcontract: avenant, « Remis à » on stock exits, home lines (spec ST13–ST15, D165). **Merge PR 130 (T25, V88) first**: this one adds V89 | claude | done | `claude/project-thread-9tuxvw` | T24, T25 |
| T24c | **C2** Subcontract: « Pour qui ? » on the payment form, retention released by réception définitive or bank guarantee (spec ST16–ST17, D166, V90). Same PR as T24b | claude | done | `claude/project-thread-9tuxvw` | T24b, T25 |
| T24d | **C2** Subcontract. Built: alert « Avance d'un sous-traitant au-dessus du plafond » (`SUB_ADVANCE`, V102, D207), branch `feature/subcontract-advance-alert`, in review. **Waits**: RS on the bon (accountant, `52` H-15), ST portal (owner, H-11, H-14) | account2 | blocked | `feature/subcontract-advance-alert` | T24c |
| T25 | **C3** Cash tickets checked as one batch, refill of the same amount, open advance per person (`docs/modules/cash/caisse-chantier.md`, D164) | claude | done | `claude/project-thread-0y9bl5` | T17, T21 |
| T26 | **C4** Account with the main contractor (a second kind of client market). **Spec written**: `docs/modules/market/titulaire.md`, D177; accountant answers K-15, K-16 before S1 | — | todo | `feature/c4-lead-account` | T24 |
| T27 | **C5** Client market and décompte: lines A–J, account « Reste à encaisser », Excel of the décompte (`docs/modules/market/spec.md`, D167, V91). Quantity checks W-04/W-05 are T40 (PR #135) | account2 | done | `feature/c5-client-decompte` | T24 |
| T28 | **M1** Money tree « Où va l'argent »: four views, same lines as Excel, path of one payment (`docs/plan-metier/50-VOIR-L-ARGENT-ARBRE-TABLEAUX-ALERTES.md` §2, §9). D153 approved. Spec first. Fix 20/12: rights checked once per chantier (V84) | account2 | done | `feature/m1-money-tree` | T17, T18 |
| T29 | **M2** State of each bank and box, alerts with one person and one action, thresholds per company. Fix 20/12: the gérant home counts the alerts followed by the team | account2 | done | `feature/m2-accounts-alerts` | T19, T28 |
| T30 | **M3** Company and chantier dashboards, Monday summary as PDF. No « profit » before T27 (`docs/modules/cash/tableaux-de-bord.md`, D161) | claude | done | `claude/project-thread-ipcqs4` | T29 |
| T31 | **M4** Forecast over 13 weeks, tax dates as settings, A1 on the forecast, A13 (`docs/modules/cash/prevision-13-semaines.md`, D162) | claude | done | `claude/project-thread-ipcqs4-forecast` (stacked on #127) | T30, due dates filled |
| T31b | **UX1** Fixes of the UX review of 20/12 (problems 1–10), T23 and T28 points: tabs, blue buttons, dates jj/mm/aaaa, grid totals and selection, site face on a phone. Left: Arabic/RTL, labels of old forms (Entreprise, mouvements) | claude | done (PR #122) | `claude/project-thread-vk1ja2` | T28, T29 |
| T32 | Screen tests on GitHub: every page of the menu, three people, computer and phone, real server and demo company (`docs/core/SCREEN-TESTS.md`) | account2 | done (PR #124) | `chore/screen-tests-v2` | — |
| T34 | Fix what the screen tests found (`KNOWN` in `frontend/e2e/screens.spec.ts`): « Processus » calls an admin-only address for people who may not manage models; no h1 on Chantiers, Signalements, Contrôle Excel, Événements; Entreprise and Journal 6–9 px too wide on a phone. Seen on the pictures: empty « Argent » card on the home page of the chef de chantier (he sees no balance, D154: no card); « Processus » still in the old style (dark banner, green buttons) | account2 | done (PR #125) | `fix/screen-findings` | T32, after PR #122 |
| T33 | Invented money data in the demo company (banks, cash boxes, payments, invoices), so the screen tests photograph full money pages | claude | done (PR #126) | `claude/project-thread-wttndr` | T32 |
| T35 | **Invoices issued (25-B, short)**: issued from a décompte / situation, never from a payment; one series per company, number at issue; locked once issued, avoir to correct; mandatory mentions checked; amounts in words (one tested function); rounding per line and per rate (`core/FIELD-LESSONS.md` part B, `45` §4.4). **Spec written** (`docs/modules/sales/spec.md`, D170). **S1 in review** (V92, `feature/invoices-issued-s1`); S2 waits for `52` K-08, K-10, K-11, K-12 | account2 | blocked | `feature/invoices-issued` | T27 |
| T36 | **Tenders (new module « Offres »)**: Word bordereau import (two rows per article, merged cells), pricing grid, sous-détail, engagement amounts in words, checks, Excel export like the official table (`core/FIELD-LESSONS.md` part C; C11: three inputs and a margin per article). **Spec written** (`docs/modules/tender/spec.md`, D176); owner answers M-13 before S1; a private prototype exists on the owner's PC | — | todo | `feature/tenders-spec` | T35 step S1 (the words function exists: `cash/voucher/AmountInWords`) |
| T37 | **Money gaps found on real records** (`core/FIELD-LESSONS.md` A2, A4, A6, A8, A9, A11, A12): BL number required on bons for material and machine days; advances of machine owners and suppliers; bon versioned when the paid amount differs; « à valoriser » list; one price per supplier and article; final pay blocked while the person's box is not counted; payment from a partner's account books a debt. Each one: spec line, then one branch. All merged except A11 (`feature/leaving-person`) and the home line of A8 (`feature/to-price-home`) | account2 | done | PR #154, PR #159 | T24d, T25 |
| T38 | **Controls engine, base**: control = A vs B by key with tolerance and owner role; runs on events and at month close; « deux preuves » screen; first controls W-10, W-13, W-14, W-16 (`plan-metier/53` §5, §7). Built: four controls, month close, D174 | account2 | done | see `docs/modules/check/README.md` | T29 |
| T39 | **Road step 38.** Margin per price, for a direct client (`docs/modules/market/marge-par-prix.md`) | claude | done | `feature/margin-per-price` | T41 |
| T40 | **Client décompte quantity controls** W-04 (client ≤ site laid), W-05 (market overrun → avenant task) (`53` §5), MK8–MK10, D168, demo market | account2 | done (PR #136) | `feature/t40-client-quantity-controls` | T27 |
| T41 | **Road step 37.** Given against laid, tolerance per family, the fuel against the hours (`docs/modules/stock/donne-et-pose.md`) | claude | done | `feature/given-against-laid` | T179 |
| T143 | **Material, step M1: true delivery**: written, counted, refused; who signed; straight to a subcontractor; one truck divided (`docs/modules/stock/suivi-materiel.md`, screens `suivi-ecrans.md`, D265) | account2 | done, PR 282 | `feature/true-delivery` | T168 |
| T144 | **Material, step M2**: give, lend, return, bon de sortie, on the road, states of the reusable material | account2 | done, PR 282 | `feature/in-his-hands` | T143 |
| T145 | **Material, step M4**: register for the accountant, material not laid on 31/12, count at the closing (step M3 is T41) | claude | done | `feature/route-5` | T41 |
| T172 | **Design plan**: five levels, 56 menu pages become 32, one winner where two design rules disagree, words, settings that show their effect (`docs/core/DESIGN-PLAN.md`, model `docs/core/maquette/plan-design.html`). Step 0 first: the « Sous-traitant » role can read the names and quantities of other subcontractors on the page of an article (read in the code, not tested) | account2 | approved (D266), old documents corrected; step 0 on `fix/subcontractor-sees-only-his`; step 2 is next | `docs/design-plan` | — |
| T173 | **Money plan**: five books, a paper becomes something, one list of what is due, the part of each role (`docs/core/MONEY-PLAN.md`, model `plan-argent.html`). Steps T148 to T152 | account2 | approved (D267); step 1 = T148 is next | `docs/design-plan` | T172 |
| T153 | **Twenty steps to a HYDRA that a company really uses** (`docs/product/ROAD.md`): order, what finished means, two lanes, target 24/02/2027. The order of the first ten is approved (D269); the ten added steps wait for the owner's yes | account2 | done | `docs/design-plan` | T173 |
| T154 | Road step 1: a new role sees its chantiers only, a copy keeps what its source sees, the role page shows and changes it (`docs/modules/user/README.md` §4, D271); all tests on `main`; the full story played in the browser; « today » is the day of the company (D272). No migration | claude | done, PR 271 | `fix/role-scope` | T153 |
| T155 | Road step 2: the subcontractor's invoice joins his attachement, one debt and not two (`docs/modules/subcontract/facture-du-sous-traitant.md`, D273, V148) | claude | done, PR 272 | `feature/subcontractor-invoice` | T154 |
| T149 | Road step 4: « À payer », one list and one total on every page, « On nous doit » (`docs/modules/cash/a-payer.md`, D275, V150) | claude | done, PR 274 | `feature/to-pay` | T155 |
| T156 | Road step 3: « Demander le paiement », « service fait », three ready circuits by amount (`docs/modules/cash/demander-un-paiement.md`, D274, V149) | claude | done, PR 273 | `feature/ask-payment` | T155 |
| T157 | Road step 8: « Mise en route », a company starts in one day (`docs/modules/platform/mise-en-route.md`, D279, V154) | claude | done, PR 278 | `feature/company-start` | T154 |
| T158 | Road step 19: done on site, due to the subcontractors, billed to the client, side by side | account2 | done, PR 282 | `feature/three-quantities` | T155 |
| T159 | Road step 20: « Le dossier », the whole trace on one page and in one PDF | account2 | done, PR 282 | `feature/whole-file` | T156 |
| T160 | Road step 16: close the real month, correct the most frequent first | account2 | tool done, PR 282; the real month waits for the owner (O6, O9) | `feature/real-month` | T12 |
| T161 | **Study: all the money of a subcontractor**, workers, machines, requests that climb, three company sizes, automatic / hybrid / manual, the law of 2025 (`docs/modules/subcontract/argent-du-sous-traitant.md`). Rules proposed, no code | account2 | done | `docs/design-plan` | T153 |
| T162 | Road step 5: chef d'équipe, his role, his team, his screen (`docs/modules/field/equipe.md`, D276, V151) | claude | done, PR 275 | `feature/team-leader` | T149 |
| T163 | Road step 6: a circuit that fits each company, three sizes and « Essayer » (`docs/modules/process/circuit-par-taille.md`, D277, V152) | claude | done, PR 276 | `feature/circuit-by-size` | T162 |
| T164 | Road step 7: « J'ai besoin de… », the request that climbs (`docs/modules/field/besoin.md`, D278, V153) | claude | done, PR 277 | `feature/site-request` | T163 |
| T165 | Road step 9: the contract says who brings what, at which price (`docs/modules/subcontract/qui-apporte-quoi.md`, D280, V155) | claude | done, PR 279 | `feature/contract-supply` | T157 |
| T166 | Road step 10: the papers of the law, asked before paying: questions and warnings only (`docs/modules/subcontract/papiers-du-sous-traitant.md`, D281, V156) | claude | done, PR 280 | `feature/law-papers` | T165; the lawyer's answers complete it |
| T167 | Road step 11: the advance, repaid little by little (`docs/modules/subcontract/avance-reprise.md`, D283, V158) | account2 | done, PR 282 | `feature/advance-repaid` | T165 |
| T168 | Road step 12: our machines and our people lent to the subcontractor (FJ17, QA-8 to QA-11, D284, V159) | account2 | done, PR 282 | `feature/lent-to-him` | T165 |
| T169 | Road step 15: « Relevé », he says yes or contests before each payment | account2 | done, PR 282 | `feature/releve-answer` | T167, T168 |
| T170 | Road step 17: workers by trade, hours and cost per work | account2 | done, PR 282 | `feature/workers-by-trade` | T168 |
| T171 | Road step 18: machines, driver, mechanic, hired machine against its invoice | account2 | done, PR 282 | `feature/machines` | T168 |
| T174 | The ten road steps read again and played in the real app; what was wrong corrected (D282, V157) | account2 | done, PR 282 | `fix/ten-steps-review` | T166 |
| T175 | Study: what the real papers teach on the voice, the material and the contracts (`docs/product/voice-and-contracts-2026-12/README.md`). Documents only | account2 | done | `docs/real-papers-voice-contracts` | — |
| T176 | « À écouter »: « Dire », a WhatsApp file or share, « Noter un appel »; one person listens and makes the request or the problem (`docs/modules/field/a-ecouter.md`, D293) | account2 | done | `feature/voice-inbox` | T175 |
| T177 | **Road step 30.** Facts of a subcontract beside its signed paper: start, days, late, notice, days to pay (page 4 §3) | claude | done | `feature/contract-facts` | T175 |
| T178 | **Road step 31.** Clock of material: message → days of notice → who waits for whom (page 4 §6) | claude | done | `feature/material-clock` | T176, T177 |
| T179 | **Road step 33.** Contract models in French and Arabic, filled from HYDRA, kept word for word (`docs/modules/subcontract/modele-de-contrat.md`) | claude | done | `feature/contract-models` | T191 |
| T180 | **Road step 36.** Personal link of a subcontractor: speak, see the answer. Replaced by T381 to T384 (ROAD-12, part D) | — | todo | — | T176, three who want it |
| T181 | Trial of speech reading outside HYDRA (page 3 §5) | — | blocked: D160, consent | — | T176 |
| T182 | **Road step 21.** One full day played with the voice on `main`, every fault corrected (`docs/product/ROAD-2.md`) | claude | done | `feature/voice-full-day` | T176 |
| T183 | **Road step 22.** « Dire » and the WhatsApp share in the phone app, without network (server and `hydra_v0`) (`docs/product/ROAD-2.md`) | claude | done | `feature/say-offline` | T182, one Android phone |
| T184 | **Road step 23.** « Prévenu tout de suite »: a notice on the phone, without name nor amount (`docs/product/ROAD-2.md`) | claude | done | `feature/push-notice` | T176 |
| T185 | **Road step 24.** Fast listener: next message, « Confier à… », known speakers, likely twin (`docs/product/ROAD-2.md`) | claude | done | `feature/fast-listener` | T176 |
| T186 | **Road step 25.** Sounds in the file storage, delay of keeping, « Message privé » (`docs/product/ROAD-2.md`) | claude | done | `feature/sounds-in-storage` | T176 |
| T187 | **Road step 26.** Speed: first download and lists, with a budget that CI refuses to pass (`docs/product/ROAD-2.md`) | claude | done | `feature/speed-budget` | T176 |
| T188 | **Road step 27.** Every address, view and table tried by the wrong person (with T80) (`docs/product/ROAD-2.md`) | claude | done | `feature/wrong-person` | T176 |
| T189 | **Road step 28.** Trial kit: « L'essai », « Un souci ? », one sheet per role (`docs/product/ROAD-2.md`) | claude | done | `feature/trial-kit` | T176 |
| T190 | **Road step 29.** Kept empty: faults of the first week of the trial (`docs/product/ROAD-2.md`) | — | todo | — | the trial |
| T191 | **Road step 32.** « Relancer »: letters to client, supplier, subcontractor, with the proof (`docs/modules/letter/relancer.md`) | claude | done | `feature/remind-by-letter` | T42 |
| T193 | **Road step 35.** Kept empty: faults of the month of the trial (`docs/product/ROAD-2.md`) | — | todo | — | the trial |
| T194 | **Road step 40.** The second company (`docs/product/ROAD-2.md`) | — | todo | — | the trial |
| T195 | The WhatsApp number of the company brings the voices alone (`docs/product/ROAD-2.md` §7, no longer step 36) | — | todo | — | the count of « L'essai » (TR13), the lawyer, a number |
| T197 | **Voice first.** No voice still needed is deleted, « Dire » is the main door, the doors are counted, tests on Windows (`docs/modules/field/sons-gardes.md` SK9, SK10) | claude | done | `fix/voice-first` | T189 |
| T196 | Review by every expert and the next twenty steps (`docs/product/ROAD-2.md`). Documents only | account2 | done | `docs/road-2` | T176 |
| T198 | **Everything together on `main`.** All tests, the update of a database that has data, every story played again (`docs/core/EVERYTHING-TOGETHER.md`) | claude | done | `chore/everything-together` | T197 |
| T199 | **One invented month**, two chantiers, eight roles, 30 days, 25 real mistakes, beside an invented Excel; totals equal to `analyse.py` | claude | done | `feature/invented-month` | T198 |
| T200 | The faults of that month, one fault = one test | claude | done | `fix/invented-month-faults` | T199 |
| T201 | The company leaves with its data in one download, and the support comes in for some hours (`docs/modules/platform/partir-et-support.md`) | claude | done | `feature/leave-and-support` | T39 |
| T202 | **The proof**: the invented month again with T42 to T201, backup and restore, speed, one page for the owner (`docs/product/TRY-BY-HAND.md`) | claude | done | `chore/the-proof` | T201 |
| T203 | **Faults seen on the screens of 26/12**: « Nouveau signalement » hidden behind the bar of the phone, « Signalements » on the shared list with its Excel, twelve buttons on the site home, last column of « Marchés clients » cut | claude | done | `fix/phone-and-demo` | — |
| T204 | **Ready to try, step 1.** The screen robot refuses a hidden button and a cut table | claude | done | `feature/robot-sees-more` | T203 |
| T205 | **Ready to try, step 2.** The robot plays the real roles | claude | done | `feature/robot-real-roles` | T204 |
| T206 | **Ready to try, step 3.** The demo company is complete (contract, attachement, sheet of the day…) | claude | done | `feature/demo-complete` | T205 |
| T207 | **Ready to try, step 4.** A company shows only the pages it needs | claude | done | `feature/simple-start` | T206 |
| T208 | **Ready to try, step 5.** T22 for « Argent » | claude | done | `feature/argent-pages` | T207 |
| T209 | **Ready to try, step 6.** T22 for « Achats » and « Stock » | claude | done | `feature/stock-pages` | T208 |
| T210 | **Ready to try, step 7.** T22 for « Chantiers » | claude | done | `feature/chantier-pages` | T209 |
| T211 | **Ready to try, step 8.** T22 for « Réglages » | claude | done | `feature/settings-pages` | T210 |
| T212 | **Ready to try, step 9.** T50: the biggest screens split | claude | done | `chore/split-big-screens` | T211 |
| T213 | **Ready to try, step 10.** Everything together again, and the page of the owner | claude | done | `feature/ready-to-try` | T212 |
| T214 | **Road 3, step 1.** « Pointage » of the month: trades × days, days without a sheet (`docs/product/ROAD-3.md`) | claude | done | `feature/pointage-month` | T213 |
| T215 | **Road 3, step 2.** « Nos gens »: names of our own employees, off by default, erased for good (`docs/product/ROAD-3.md`) | claude | done | `feature/crew-names` | T214 |
| T216 | **Road 3, step 3.** Pointage by touch on the sheet: all present, absent, half a day (`docs/product/ROAD-3.md`) | claude | done | `feature/crew-names` | T215 |
| T217 | **Road 3, step 4.** The month of each person, and a paper to sign (`docs/product/ROAD-3.md`) | claude | done | `feature/crew-week` | T216 |
| T218 | **Road 3, step 5.** « Semaine vérifiée », and what changed after (`docs/product/ROAD-3.md`) | claude | done | `feature/crew-week` | T217 |
| T219 | **Road 3, step 6.** « Hier sur vos chantiers » on Accueil (`docs/product/ROAD-3.md`) | claude | done | `feature/yesterday-on-home` | T218 |
| T220 | **Road 3, step 7.** Settings of the company in four groups (`docs/product/ROAD-3.md`) | claude | done | `feature/settings-four-groups` | T219 |
| T221 | **Road 3, step 8.** One window: small windows like the panels (`docs/product/ROAD-3.md`) | claude | done | `feature/one-window` | T220 |
| T222 | **Road 3, step 9.** Every list complete: Excel and pages (`docs/product/ROAD-3.md`) | claude | done | `feature/complete-lists` | T221 |
| T223 | **Road 3, step 10.** One page of balances, last design faults (`docs/product/ROAD-3.md`) | claude | done | `feature/one-money-page` | T222 |
| T224 | **Road 3, step 11.** The touch pointage in the phone app (`docs/product/ROAD-3.md`) | — | todo | — | T223 |
| T225 | **Road 3, step 12.** Advances given to a person beside the days worked, never a pay (`docs/product/ROAD-3.md`) | — | todo | — | T224 |
| T226 | **Road 3, step 13.** Import people and the first month from an Excel (`docs/product/ROAD-3.md`) | claude | done | `feature/people-import` | T225 |
| T227 | **Road 3, step 14.** Machines by touch, picture of the counter (`docs/product/ROAD-3.md`) | claude | done | `feature/machines-touch` | T226 |
| T228 | **Road 3, step 15.** Planned against present: teams of tomorrow (`docs/product/ROAD-3.md`) | claude | done | `feature/site-week` | T227 |
| T229 | **Road 3, step 16.** One page to print per chantier for the weekly meeting (`docs/product/ROAD-3.md`) | claude | done | `feature/site-meeting` | T228 |
| T230 | **Road 3, step 17.** Arabic words on the pages of the site (`docs/product/ROAD-3.md`) | claude | done | `feature/arabic-words` | T229 |
| T231 | **Road 3, step 18.** Three people, five timed tasks (`docs/product/ROAD-3.md`) | — | todo | — | T230 |
| T232 | **Road 3, step 19.** One real month beside the Excel (`docs/product/ROAD-3.md`) | — | todo | — | T231 |
| T233 | **Road 3, step 20.** What it saved, and the price tested with three companies (`docs/product/ROAD-3.md`) | — | todo | — | T232 |
| T234 | **Road 4, step 2.** What can stop the week, read by HYDRA (`docs/product/ROAD-4.md`) | claude | done | `feature/site-week` | T228 |
| T235 | **Road 4, step 3.** Promised and done, causes (`docs/product/ROAD-4.md`) | claude | done | `feature/site-week` | T234 |
| T236 | **Road 4, step 7.** « Fin de chantier »: what is missing to be paid to the end (`docs/product/ROAD-4.md`) | claude | done | `feature/site-closing` | T226 |
| T237 | **Road 4, step 8.** « Agréments » of material by the client (`docs/product/ROAD-4.md`) | claude | done | `feature/material-agreements` | T236 |
| T238 | **Road 4, step 9.** Papers that end, one list (`docs/product/ROAD-4.md`) | claude | done | `feature/papers-that-end` | T237 |
| T239 | **Road 4, step 13.** File of the works given to the client (`docs/product/ROAD-4.md`) | claude | done | `feature/route-5` | T237 |
| T240 | **Road 4, step 16.** What one metre really cost, beside the next offer (`docs/product/ROAD-4.md`) | claude | done | `feature/route-5` | two finished chantiers |
| T241 | **Road 4, step 17.** Backup restored alone each month (`docs/product/ROAD-4.md`) | — | todo | — | the real server |
| T242 | **Road 5, step 1.** Search everything from one box (`docs/product/ROAD-5.md`) | claude | done | `feature/route-5` | — |
| T243 | **Road 5, step 2.** The last pages opened, in the same box (`docs/product/ROAD-5.md`) | claude | done | `feature/route-5` | T242 |
| T244 | **Road 5, step 3.** « À la fin »: what the chantier will leave (`docs/product/ROAD-5.md`) | claude | done | `feature/route-5` | — |
| T245 | **Road 5, step 6.** « Rapport du mois » for the client, without money (`docs/product/ROAD-5.md`) | claude | done | `feature/route-5` | — |
| T246 | **Road 5, step 7.** The paper joined to « Agréments » and « Papiers à renouveler » (`docs/product/ROAD-5.md`) | claude | done | `feature/route-5` | T238 |
| T247 | **Road 5, step 8.** « Nos fournisseurs »: on time, refused, prices (`docs/product/ROAD-5.md`) | claude | done | `feature/route-5` | — |
| T248 | **Road 5, step 9.** Arabic, the rest of the site (`docs/product/ROAD-5.md`) | claude | done | `feature/route-5` | T230 |
| T249 | **Road 6, step 1.** « Ce soir »: the report of the day that nobody writes (`docs/product/ROAD-6.md`) | claude | done | `feature/route-6` | — |
| T250 | **Road 6, step 2.** « Carte »: photos, chantier and lines at their place (`docs/product/ROAD-6.md`) | claude | done | `feature/route-6` | — |
| T251 | **Road 6, step 3.** A message left on a place of the map (`docs/product/ROAD-6.md`) | claude | done | `feature/route-6` | — |
| T252 | **Road 6, step 4.** « Lignes »: the points of the plan, a strip for each step (`docs/product/ROAD-6.md`) | claude | done | `feature/route-6` | — |
| T253 | **Road 6, step 5.** « Jusqu'où ? »: how far a step came, « environ » (`docs/product/ROAD-6.md`) | claude | done | `feature/route-6` | — |
| T254 | **Road 6, step 6.** « Mesurer »: the real measure, to check, never twice (`docs/product/ROAD-6.md`) | claude | done | `feature/route-6` | — |
| T255 | **Road 6, step 7.** A structure in its pieces (`docs/product/ROAD-6.md`) | claude | done | `feature/route-6` | — |
| T256 | **Road 6, step 8.** Steel, form, concrete, with the photo of the steel (`docs/product/ROAD-6.md`) | claude | done | `feature/route-6` | — |
| T257 | **Road 6, step 9.** Days of stock left on the chantier (`docs/product/ROAD-6.md`) | claude | done | `feature/route-6` | — |
| T258 | **Road 6, step 10.** Three alerts at most, and « Qui attend quoi » (`docs/product/ROAD-6.md`) | claude | done | `feature/route-6` | — |
| T259 | **Road 6, step 11.** « Jusqu'où ? » and the pieces in the phone app, without network (`docs/product/ROAD-6.md`) | claude account2 | done | `feature/road-7-site` + `hydra_v0` `feature/site-place` | T253, T256 |
| T260 | **Road 6, step 14.** « Ce soir » sent as a notice at an hour chosen (`docs/product/ROAD-6.md`) | — | todo | — | T232 |
| T261 | **Road 6, step 15.** Trucks counted with one touch (`docs/product/ROAD-6.md`) | — | todo | — | asked by one site |
| T262 | **Road 6, step 16.** Concrete delivered against the plan of the piece (`docs/product/ROAD-6.md`) | — | todo | — | T256 used |
| T263 | **Road 6, step 17.** The attachement with its coloured line (`docs/product/ROAD-6.md`) | — | todo | — | T254 used |
| T264 | The idea of the owner on one page (`docs/product/SITE-TO-MONEY.md`); it was called T242 on the branch `docs/site-to-money-idea`, which is no longer needed | claude | done | `feature/route-6` | — |
| T265 | **Road 7, step 1.** The order of the steps: the work before is deduced, a test never (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T266 | **Road 7, step 2.** Jump from place to place: the hole, its reason, said when it lasts (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T267 | **Road 7, step 3.** A problem at its place, with the kinds of the company (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T268 | **Road 7, step 4.** The life of a problem: when, how long, hours lost, cost, solution (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T269 | **Road 7, step 5.** « Problèmes »: what comes back, with Excel (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T270 | **Road 7, step 6.** « Déjà vu »: what worked last time (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T271 | **Road 7, step 7.** Difficult places: what must be ready, said before the work arrives (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T272 | **Road 7, step 8.** Before covering: the metres without a test or a photo (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T273 | **Road 7, step 9.** Touch a place: all its history (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T274 | **Road 7, step 10.** The map by layers, grouped, filtered (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T275 | **Road 7, step 11.** The control tower: « Ce soir » on a map (`docs/product/ROAD-7.md`) | claude | done | `feature/route-7` | — |
| T276 | **Road 7, step 14.** A voice left on the map (`docs/product/ROAD-7.md`) | claude account2 | done | `feature/road-7-site` + `hydra_v0` `feature/site-place` | T231 |
| T277 | **Road 7, step 16.** A problem on a piece of a reservoir (`docs/product/ROAD-7.md`) | claude account2 | done | `feature/road-7-site` | T231 |
| T278 | **Road 7, step 17.** The strategy of the company on one page (`docs/product/ROAD-7.md`) | — | todo | — | T231 |
| T279 | **Road 7, step 18.** Material needed for the metres to come (`docs/product/ROAD-7.md`) | — | todo | — | T231 |
| T280 | **Road 7, step 20.** The money of a metre (`docs/product/ROAD-7.md`) | — | todo | — | T231 |
| T281 | **Road 7, step 21.** Dates on a line (`docs/product/ROAD-7.md`) | — | todo | — | T231 |
| T282 | **Road 7, step 22.** The papers of a difficult place (`docs/product/ROAD-7.md`) | — | todo | — | T231 |
| T283 | **Road 7, step 23.** Points read from KML, GPX or DXF (`docs/product/ROAD-7.md`) | — | todo | — | T231 |
| T284 | **Road 7, step 24.** The streets without network (`docs/product/ROAD-7.md`) | — | todo | — | T231 |
| T285 | **Traceability.** Each line of an attachement keeps its accepted entries (`docs/modules/proof/README.md` PV1, PV2) | claude account2 | done (PR #319) | `feature/road-8-proof` | |
| T286 | **Traceability.** The same for the client's décompte (PV2, PV3) | claude account2 | done (PR #319) | `feature/road-8-proof` | |
| T287 | **Traceability.** A late correction goes in the next paper, in words (PV4, PV5) | claude account2 | done (PR #319) | `feature/road-8-proof` | |
| T288 | **Traceability.** « Le dossier » from the photo to the client's money (PV7, PV8) | claude account2 | done (PR #319) | `feature/road-8-proof` | |
| T289 | **Traceability.** « Mes actions » is the one inbox (`docs/modules/process/une-seule-boite.md`) | claude account2 | done (PR #319) | `feature/road-8-proof` | |
| T290 | **One truck enters once.** Reception, order cap and stock exits wait for their turn (`docs/product/ROAD-9.md`) | claude account2 | done | `fix/documents-of-the-chantier` |  |
| T291 | **A payment stays a payment.** a. done; b. done: one single door to pay, the site ticket keeps the withholding (`docs/product/ROAD-10.md`, step 7) | claude | done | `fix/road-10-b` |  |
| T292 | « Annuler cette quantité » on an accepted site entry (`docs/product/ROAD-9.md`) | claude account2 | done | `feature/road-11-b` |  |
| T293 | A payment keeps photos and PDF, never a voice; a cancelled receipt frees its entry (`docs/product/ROAD-9.md`) | claude account2 | done | `fix/road-11-a` | T290 |
| T294 | Received order not cancelled; a reception takes only the lines of its order; supplier of the invoice = supplier of the order (`docs/product/ROAD-9.md`) | claude account2 | done | `fix/documents-of-the-chantier` |  |
| T295 | Money given back is counted, client and subcontractor (`docs/product/ROAD-9.md`) | claude account2 | done | `fix/road-11-a` | T291 |
| T296 | Repayment of the advance on the cumulated work (`docs/product/ROAD-9.md`) | — | todo | — | accountant |
| T297 | Unit of the article; no payment dated years ahead (`docs/product/ROAD-9.md`) | claude | done | `fix/road-10-b` | T290 |
| T298 | Dead code of the second opinion (`docs/product/ROAD-9.md`) | — | todo | — | T12 |
| T299 | Duplicates of the second opinion (`docs/product/ROAD-9.md`) | — | todo | — | T12 |
| T300 | **The folder page can be read.** Titles visible at 390 px, no button over another text, same list as the register; the same for the cards of « Ouvrages » (`docs/modules/project/REVUE-2026-12-27.md` §3.1) | claude (session « Screens ») | done | `fix/screens-quantities-words` |  |
| T301 | **« Règles » tells the truth.** The screen and the engine read a missing line the same way (`docs/modules/project/REVUE-2026-12-27.md` §3.2) | claude (session « Chantiers ») | done | `fix/project-rules-ready` |  |
| T302 | **Revisions never block.** Next free name, two people at once, an approved document goes back to draft (`docs/modules/project/REVUE-2026-12-27.md` §3.3) | claude (session « Chantiers ») | done | `fix/project-rules-ready` |  |
| T303 | **Default rights that match the work.** Plans for the chef de chantier, delivery notes for the magasinier, « Peut déposer » on by default. The gérant accepts the change for a company already there (left out: finance adds in « Finance », not asked in ROAD-10; `docs/modules/project/REVUE-2026-12-27.md` §3.4) | claude | done | `fix/road-10-b` |  |
| T304 | **One place for « who does what ».** Job and place in the chantier; the four old roles leave the screen, « Admin » is removed and not repaired. After three people tried it (`docs/modules/project/REVUE-2026-12-27.md` §3.5) | — | todo | — | T231 |
| T305 | **Creating a chantier refuses mistakes.** Double click, same code, dates, typed date, amount, text lost by « Fermer » (`docs/modules/project/REVUE-2026-12-27.md` §3.6) | claude (session « Chantiers ») | done | `fix/project-rules-ready` |  |
| T306 | **Delete an empty chantier, really close a finished one** (`docs/modules/project/REVUE-2026-12-27.md` §3.7) | claude account2 | done | `fix/road-11-e` |  |
| T307 | **Adding a document in one step.** File first, title and type filled, French messages, the file is never lost (`docs/modules/project/REVUE-2026-12-27.md` §3.8) | claude account2 | done | `feature/road-11-f` |  |
| T308 | **A person who left can be removed; phone and « Fonction » are kept** (`docs/modules/project/REVUE-2026-12-27.md` §3.9) | claude account2 | done | `fix/road-11-e` |  |
| T309 | **A document can be renamed, approved and found** (Ctrl K, link to the register, delete that says what it does) (`docs/modules/project/REVUE-2026-12-27.md` §3.10) | claude account2 | done | `feature/road-11-f` | T302 |
| T310 | **The company manages its folders.** Add, rename, hide; no codes on screen. After three people tried it (`docs/modules/project/REVUE-2026-12-27.md` §4) | — | todo | — | T231 |
| T311 | **Remove the services nobody uses.** Check the phone app first (`docs/modules/project/REVUE-2026-12-27.md` §5) | — | todo | — |  |
| T312 | **One decimal box for every quantity** (`docs/product/ROAD-9.md`) | claude (session « Screens ») | done | `fix/screens-quantities-words` |  |
| T313 | Wrong words: cost message, code on « Saisies de terrain » (`docs/product/ROAD-9.md`) | claude (session « Screens ») | done | `fix/screens-quantities-words` |  |
| T314 | Second decision seen; décompte to issue or hand in on the home page (`docs/product/ROAD-9.md`) | claude account2 | done | `fix/road-11-e` |  |
| T315 | One named checker for site work; one count everywhere (`docs/product/ROAD-9.md`) | claude account2 | done | `feature/road-11-b` | T292 |
| T316 | Delivery above the order: recorded, the buyer decides (`docs/product/ROAD-9.md`) | claude account2 | done | `fix/road-11-a` | T290 |
| T317 | A phone form asks before it loses text (`docs/product/ROAD-9.md`) | claude account2 | done | `feature/road-11-c` | T312 |
| T318 | One question before closing a month or confirming an order (`docs/product/ROAD-9.md`) | claude account2 | done | `feature/road-11-c` |  |
| T319 | Page of a cash box: one balance, one list (`docs/product/ROAD-9.md`) | claude account2 | done | `feature/road-11-c` |  |
| T320 | « Cette page n'est pas dans vos droits » (`docs/product/ROAD-9.md`) | claude account2 | done | `feature/road-11-c` |  |
| T321 | Words: English text, numbers, amounts in messages (`docs/product/ROAD-9.md`) | claude account2 | done | `feature/road-11-c` |  |
| T322 | Fewer choices per job (`docs/product/ROAD-9.md`) | — | todo | — | T231 |
| T323 | **Import of a real price list reads its quantities** (`docs/product/ROAD-9.md`) | claude | done | `fix/road-10-a` | T305 |
| T324 | Same bon number on two sites: warn (`docs/product/ROAD-9.md`) | claude account2 | done | `fix/road-11-a` |  |
| T325 | Box below zero: « Une entrée manque ? » (`docs/product/ROAD-9.md`) | claude account2 | done | `fix/road-11-a` |  |
| T326 | Base of the taxes kept by the client (`docs/product/ROAD-9.md`) | — | todo | — | accountant |
| T327 | Account with a main contractor (`docs/product/ROAD-9.md`) | — | todo | — | owner |
| T328 | Invoice to the client (`docs/product/ROAD-9.md`) | — | todo | — | accountant |
| T329 | Invoice shared by two sites or issued for another company (`docs/product/ROAD-9.md`) | — | todo | — | accountant |
| T330 | **A document follows its chantier** (`docs/product/ROAD-9.md`) | claude account2 | done | `fix/documents-of-the-chantier` |  |
| T331 | Small gaps of the real workflow (`docs/product/ROAD-9.md`) | — | todo | — | T12 |
| T332 | Approving a document waits for a file being uploaded on it: `DocumentService.update` takes `DocumentRepository.lock` (`docs/product/ROAD-9.md`) | claude account2 | done | `feature/road-11-f` | T302 |
| T333 | **A number typed with a comma is never ten times too big**: value of the contract, sizes of an ouvrage, pieces of a cash count, days between two counts | claude account2 | done | `fix/contract-amount` |  |
| T334 | **Nobody who left.** A new step never goes to a closed account; a person who is there comes first (`docs/product/ROAD-10.md`, step 1) | claude | done | `fix/road-10-a` |  |
| T335 | **True words on a site request**: « Commande à valider », « Commandé », « Livré »; « Terminée » only when it is (`docs/product/ROAD-10.md`, step 2) | claude | done | `fix/road-10-a` |  |
| T336 | **« Confier à… »** on a ticket, the person on the phone list, the open work of a person who leaves (`docs/product/ROAD-10.md`, step 3) | claude | done | `fix/road-10-a` |  |
| T337 | **Fewer wrong doors**: « Lancer un processus » removed, its empty requests closed, two types leave the choice of a new ticket (`docs/product/ROAD-10.md`, step 4) | claude | done | `fix/road-10-a` |  |
| T338 | **Dinars or millimes?** A question beside the amount, never a change (work of `chore/two-companies`, where it was wrongly called T208) (`docs/product/ROAD-10.md`, step 6) | claude | done | `fix/road-10-b` |  |
| T339 | **Two notices**: « C'est à vous », « Votre demande a une réponse » (`docs/product/ROAD-10.md`, step 10) | claude | done | `fix/road-10-b` |  |
| T340 | Robot that types in the forms (`docs/product/ROAD-10.md`, step 11) | claude account2 | done | `feature/road-11-c` |  |
| T341 | Stock place for a new chantier, « Créer cet article » inside an order (`docs/product/ROAD-10.md`, step 12) | claude account2 | done | `fix/road-11-a` |  |
| T342 | What blocked the three people of T231 (`docs/product/ROAD-10.md`, step 14) | — | todo | — | T231 |
| T343 | « Voir » opens the order (`docs/product/ROAD-10.md`, step 15) | claude account2 | done | `feature/road-11-c` |  |
| T344 | One list of problem kinds, with « Fuite » (`docs/product/ROAD-10.md`, step 16) | claude account2 | done | `feature/road-11-f` |  |
| T345 | The journal shows before and after (`docs/product/ROAD-10.md`, step 17) | claude account2 | done | `feature/road-11-f` |  |
| T346 | Settings tell the truth; morning e-mail proposed in « Mise en route » (`docs/product/ROAD-10.md`, step 20) | claude account2 | done | `fix/road-11-e` |  |
| T347 | **Who names the approver, one circuit per payment, one approval per payment** (D351, V196, `docs/modules/process/README.md` §3) | claude account2 | done (PR #331) | `fix/approval-rules-one-place` |  |
| T348 | **A payment and an order follow their real amount, chantier and box** (D354, V200, `docs/modules/purchase/README.md` §3, `docs/modules/tresorerie.md`, `docs/modules/cash/compte-courant.md` CC7) | claude account2 | done (PR #334) | `fix/payment-order-approval-rules` | T347 |
| T349 | **One date of acceptance, works billed after it, reserves asked in time, age of a sample** (D355, V202, `docs/modules/market/fin-de-chantier.md` FC8, `delai-et-arrets.md` RO1, `essais-chantier.md` EC9) | claude account2 | done (PR #335) | `fix/market-dates-and-proofs` | T348 |  |
| T350 | Small repairs of approvals and of the cash box: a second person looks (`docs/product/ROAD-11.md`, step 1, D361) | claude account2 | done | `fix/road-11-d` |  |
| T351 | The invented month played again with the new rules (`docs/product/ROAD-11.md`, step 8) | claude account2 | done | `fix/road-11-a` | T350, T295, T316 |
| T352 | « Sur le chantier » on the page of a contract: his people and his machines (`docs/product/ROAD-11.md`, step 9) | claude account2 | done | `feature/road-11-b` |  |
| T353 | « Ce soir » and « Hier »: ours and his apart, « prévu, personne vu » (`docs/product/ROAD-11.md`, step 10) | claude account2 | done | `feature/road-11-b` | T352 |
| T354 | Phone: add the people of a subcontractor who was not there yesterday (`docs/product/ROAD-11.md`, step 11) | claude account2 | done | `feature/road-11-b` |  |
| T355 | Phone: machines by touch, ours or his (`docs/product/ROAD-11.md`, step 12) | claude account2 | done | `feature/road-11-b` | T354 |
| T356 | A grey button says why (`docs/product/ROAD-11.md`, step 18) | claude account2 | done | `feature/road-11-c` |  |
| T357 | One way to wait (`docs/product/ROAD-11.md`, step 21) | claude account2 | done | `feature/road-11-c` |  |
| T358 | **Money of a subcontractor from the box of a chantier, when no chantier was said**: one answer in the preview, the contract, what is left to pay and the cost (`docs/product/ROAD-11.md`, C2-1) | claude account2 | done | `fix/road-11-e` | T295 |
| T359 | **No grey button without its word; the robot plays the imports and the forms of a contract, a market and an order** (`docs/product/ROAD-11.md`, C2-10) | claude account2 | done | `feature/road-11-f` | T356, T340 |
| T360 | The same metres count once (`docs/product/ROAD-12.md`, step 1) | claude | done | `fix/site-and-subcontractor` | — |
| T361 | The levels are kept (`docs/product/ROAD-12.md`, step 2) | claude | done | `fix/site-and-subcontractor` | — |
| T362 | Finance joins the PDF of an invoice, the office role imports the bordereau (`docs/product/ROAD-12.md`, step 3) | claude | done | `fix/site-and-subcontractor` | — |
| T363 | The conducteur closes a problem or gives it to somebody (`docs/product/ROAD-12.md`, step 4) | claude | done | `fix/site-and-subcontractor` | — |
| T364 | « Reprendre l'équipe » works also when our own people have names (`docs/product/ROAD-12.md`, step 5) | claude | done | `fix/site-and-subcontractor` | — |
| T365 | A correction keeps its article and « Fait par » (`docs/product/ROAD-12.md`, step 6) | claude | done | `fix/site-and-subcontractor` | — |
| T366 | The attachement in « Mes actions », printed with its metres, seen by who approves the payment (`docs/product/ROAD-12.md`, step 7) | claude | done | `fix/site-and-subcontractor` | — |
| T367 | The chain played by a robot (`docs/product/ROAD-12.md`, step 8) | claude | done | `fix/site-and-subcontractor` | — |
| T368 | A test version on a real phone (`docs/product/ROAD-12.md`, step 9) | claude | done | hydra_v0 `feature/test-version` (PR 12) | T367 |
| T369 | Earth, rock and sand said by stretch, in metres (`docs/modules/line/metre-tranchee.md` step 3) (`docs/product/ROAD-12.md`, step 10) | claude | done | `feature/site-mode` (PR 346) and hydra_v0 `feature/site-mode` (PR 13) | — |
| T370 | « Travail » on one page (`docs/product/ROAD-12.md`, step 11) | claude | done | hydra_v0 `feature/site-mode` (PR 13) | — |
| T371 | « Matériel », one button with three pictures (`docs/product/ROAD-12.md`, step 12) | claude | done | `feature/site-mode` (PR 346) and hydra_v0 `feature/site-mode` (PR 13) | — |
| T372 | « C'est arrivé » (`docs/product/ROAD-12.md`, step 13) | claude | done | `feature/site-mode` (PR 346) and hydra_v0 `feature/site-mode` (PR 13) | — |
| T373 | Several photos in a row, then the voice (`docs/product/ROAD-12.md`, step 14) | claude | done | hydra_v0 `feature/site-mode` (PR 13) | — |
| T374 | « Fin de journée » (`docs/product/ROAD-12.md`, step 15) | claude | done | `feature/site-mode` (PR 346) and hydra_v0 `feature/site-mode` (PR 13) | — |
| T375 | The first minute of each role (`docs/product/ROAD-12.md`, step 16) | claude | done | `feature/site-mode` (PR 346) and hydra_v0 `feature/site-mode` (PR 13) | — |
| T376 | Report of the day (`docs/product/ROAD-12.md`, step 17) | claude | review | `feature/reports-and-quantities` | T375 |
| T377 | The report of the week and of the month (`rapport-du-mois.md`) in the order of columns of the company (`docs/product/ROAD-12.md`, step 18) | claude | review | `feature/reports-and-quantities` | — |
| T378 | Trench quantities (`docs/product/ROAD-12.md`, step 19) | claude | review | `feature/reports-and-quantities` | — |
| T379 | One page to accept or correct a stretch (`docs/product/ROAD-12.md`, step 20) | claude | review | `feature/reports-and-quantities` | — |
| T380 | The drafts of the month (`docs/product/ROAD-12.md`, step 21) | — | todo | — | — |
| T381 | Account of a subcontractor (`docs/product/ROAD-12.md`, step 22) | — | todo | — | T231 |
| T382 | « Gestion » for the conducteur and the gérant (`docs/product/ROAD-12.md`, step 23) | — | todo | — | T231 |
| T383 | « Mon travail, mon argent » for the subcontractor (`docs/product/ROAD-12.md`, step 24) | — | todo | — | T231 |
| T384 | He proposes his people by trade, his machines, his problems (`docs/product/ROAD-12.md`, step 25) | — | todo | — | T231 |
| T385 | Three warnings at most, each with its reason (`docs/product/ROAD-12.md`, step 26) | — | todo | — | T231 |
| T386 | The photo keeps the line of its entry (`docs/product/ROAD-12.md`, step 27) | — | todo | — | T231 |
| T387 | Five filters (`docs/product/ROAD-12.md`, step 28) | — | todo | — | T231 |
| T388 | The profile (`docs/product/ROAD-12.md`, step 29) | — | todo | — | T231 |
| T389 | Video of 30 s, only for « Problème » and an essai, on Wi-Fi (`docs/product/ROAD-12.md`, step 30) | — | todo | — | T231 |
| T390 | No field to type on site, writing is optional (`docs/product/ROAD-13.md`, step 1) | claude | done | feature/photo-and-voice | — |
| T391 | « Il manque », « Abîmé »: a voice, and somebody answers (`docs/product/ROAD-13.md`, step 2) | claude | done | feature/photo-and-voice | — |
| T392 | The proof of a photo (`docs/product/ROAD-13.md`, step 3) | claude | done | feature/photo-and-voice | — |
| T393 | The big work first (`docs/product/ROAD-13.md`, step 4) | claude | done | feature/photo-and-voice | — |
| T394 | Steps by kind of work (`docs/product/ROAD-13.md`, step 5) | claude | done | feature/photo-and-voice | — |
| T395 | A work without a plan (`docs/product/ROAD-13.md`, step 6) | claude | done | feature/photo-and-voice | — |
| T396 | See the photo, take it again (`docs/product/ROAD-13.md`, step 7) | claude | done | feature/photo-and-voice | — |
| T397 | What the real phone found (`docs/product/ROAD-13.md`, step 8) | — | todo | — | — |
| T398 | « Le rocher commence ici », « finit ici » (`docs/product/ROAD-13.md`, step 9) | claude | done | feature/rock | — |
| T399 | Rock on the map and on the profile (`docs/product/ROAD-13.md`, step 10) | claude | done | feature/rock | — |
| T400 | The proof of the rock before the pipe hides it (`docs/product/ROAD-13.md`, step 11) | claude | done | feature/rock | — |
| T401 | The price of the rock (`docs/product/ROAD-13.md`, step 17) | — | todo | — | — |
| T402 | What the rock cost (`docs/product/ROAD-13.md`, step 18) | — | todo | — | — |
| T403 | The ground we met (`docs/product/ROAD-13.md`, step 19) | — | todo | — | — |
| T404 | Help for an estimate (`docs/product/ROAD-13.md`, step 20) | — | todo | — | — |
| T405 | Estimated beside real (`docs/product/ROAD-13.md`, step 21) | — | todo | — | — |
| T406 | A refused entry takes its rock away; tests that pass on any day (`docs/product/ROAD-14.md`, step 1) | claude | done | `fix/solid-base` | — |
| T407 | Faster checks on GitHub, the same tests (`docs/product/ROAD-14.md`, step 2) | claude | review | `fix/solid-base` | — |
| T408 | « État du téléphone » (`docs/product/ROAD-14.md`, step 3) | claude | review | `fix/solid-base` | — |
| T409 | One month played, from the photo to the payment (`docs/product/ROAD-14.md`, step 10) | — | todo | — | — |
| T410 | An ended paper is said when paying (`docs/product/ROAD-14.md`, step 15) | — | todo | — | — |
| T411 | Modules on or off by company (`docs/product/ROAD-14.md`, step 12) | — | todo | — | — |
| T412 | « Égal » or « pas égal » each month (`docs/product/ROAD-14.md`, step 14) | — | todo | — | — |
| T413 | Final cost in four parts (`docs/product/ROAD-14.md`, step 22) | — | todo | — | — |
| T42 | **Road step 34.** What is missing: before the work of a subcontractor (G0), before the month closes (G7) | claude | done | `feature/what-is-missing-before` | T200 |
| T66 | **New « Prévision »**: picture of the 13 weeks, minimum and lowest week, a line tried in another week by drag or buttons, nothing stored (`docs/modules/cash/prevision-13-semaines.md` PV11, D186). No migration | claude | done (PR #176) | `claude/project-thread-b5p9kp` | T31, T45 |
| T67 | **Design study, step 1**: menu that can be narrowed, « Bon de caisse » button on site, right main button for finance, header number (`docs/product/design-study-2026-12/README.md`). Front only. Left: the five pages of the site manager | account2 | done (PR #191) | `feature/design-step-1` | T56, T58, T60 |
| T68 | **« Ma caisse »** for who holds a box, their own box only, read only; the main home button « Photo d'une livraison » opens the form (`docs/modules/field/ma-caisse.md`, D198). No migration, no new right | account2 | done (PR #192) | `feature/my-cash-box` | T67 |
| T69 | **Design study, step 2**: approve or refuse in the line on Accueil and Mes actions, several at once with limits (`docs/modules/process/decider-dans-la-ligne.md`, D199). No migration, no new right | account2 | done (PR #193) | `feature/approve-in-line` | T68 |
| T70 | **Design study, step 3**: one line of filters with « Filtres », cards of four lines on a phone, for every shared list (`docs/core/FRONT-COMPONENTS.md`, D200). Front only | account2 | done (PR #194) | `feature/one-filter-line` | T69 |
| T71 | **Design study, step 4**: the money form in a panel everywhere, « Où c'est allé », the chain on an order, an invoice, an operation (`docs/modules/cash/chaine.md`, D201). One new read, no migration, no new right | account2 | done (PR #195) | `feature/operation-panel` | T70 |
| T72 | **Design study, step 5**: the page of a chantier opens on progress, problems and money; folders are a tab; the 1,072-line file is split (`docs/modules/project/page-du-chantier.md`, D202). No migration, no new right | account2 | done (PR #196) | `feature/site-page` | T71 |
| T73 | **Design study, step 6, Chantiers**: the list with the chantiers that have a problem first, on the shared list with Excel; « Modifier » opens on the page of the chantier (`docs/modules/project/page-du-chantier.md` PC7, D203). One new read, no migration, no new right | account2 | done (PR #197) | `feature/sites-list` | T72 |
| T74 | **Design study, step 6, Achats**: « Réceptions » begins with what should have arrived, then the shared list with Excel. Repairs a page that was always empty (`docs/modules/purchase/receptions.md`, D204). No migration, no new right | account2 | done (PR #198) | `feature/receptions-list` | T73 |
| T75 | **Design study, step 6, Argent**: « Tiers » shows what we owe each one, the most first, with the total of « À payer »; « Nouveau tiers » in a panel (`docs/modules/cash/tiers.md`, D205). One new read, no migration, no new right | account2 | done (PR #199) | `feature/parties-list` | T74 |
| T76 | **Design study: the five pages of the site manager** (Accueil, Mes saisies, Ma caisse, Problèmes, Chantier), chosen by rights; Stock stays under « Ctrl K » (`docs/core/FRONT-V2.md` §3, D206). Front only, no right changed | account2 | done (PR #200) | `feature/site-menu` | T75 |
| T77 | **Taking back a request**: its author takes it back before the visa of the gérant, the document is free again; one lock for approve, refuse and take back; a refusal is never shown as done (`docs/modules/process/reprendre-une-demande.md`). No migration, no new right | account2 | done (PR #203) | `fix/take-back-request` | T76 |
| T78 | **The gérant's list in two groups**: his visas, then « À la place d'un autre » with whose step it is (DL8, `docs/modules/process/decider-dans-la-ligne.md`); a reversed payment says « Annulé » at the top. No migration, no new right | account2 | done (PR #204) | `fix/owner-list-groups` | T77 |
| T43 | **Client debt and margin on the dashboards**: « On nous doit », « Avec le client », Marge HT on the same days (TB10, TB11, D169) | account2 | done (PR #137) | `feature/dashboard-client-margin` | T27, T30 |
| T44 | **Build tools up to date**: fixed versions forced with `overrides` in `frontend/package.json` (development tools only, nothing in the shipped app) | account2 | done (PR #140) | `chore/build-tools-security` | — |
| T45 | **Screens that mislead** (comparison of 22/12): total of « Vue d'ensemble » counted 3 accounts only; lists that open empty while records exist; « Sous-traitants » over a list of all third parties; codes and JSON in the Journal | claude | done (PR #156) | `claude/project-thread-b5p9kp` | — |

**Easy to change** (plan `docs/core/EASY-TO-CHANGE.md`, D184)

| # | Task | Owner | Status | Branch / PR | After |
|---|---|---|---|---|---|
| T46 | **Easy to change, safety net**: tests of what money and workflow do today, before any move (`docs/core/EASY-TO-CHANGE.md` §4) | account2 | done (PR #161) | `chore/money-workflow-safety-tests` | D184 |
| T52 | **Small corrections found by T46**: clear message when a step is given to someone else, and small points of the approval code (the owner has the list) | account2 | done (PR #164) | `fix/approval-small-corrections` | — |
| T47 | **Easy to change, guards**: two-way module links, SQL in controllers, PrimeNG pieces that HYDRA replaces, fixed sizes: nothing new (`tools/guards/`) | account2 | done (PR #174) | `chore/guards-easy-to-change` | T14 |
| T48 | **Easy to change, trial**: one more approval above an amount = 0 file; own request on the approval page = 4 files (`EASY-TO-CHANGE.md` §4.1) | account2 | done (PR #181) | `feature/own-request-page` | T14 |
| T49 | **One theme**: the blue in one line, one small window, one question, `/modeles` complete | account2 | done (PR #182) | `feature/one-theme` | D184 |
| T50 | **Look apart from logic** for screens over 300 lines, with T22 | claude | done | `chore/split-big-screens` | T22, T49 |
| T51 | **Trial of the design**: colour, corners and buttons changed from `styles` and `shared` only | claude | done | `feature/ready-to-try` | T22 |

**Before one real site** (from the planning of 22/12/2026, `docs/product/planning-2026-12-22/`, PR #162; checked against the code)

| # | Task | Owner | Status | Branch / PR | After |
|---|---|---|---|---|---|
| T53 | **Lighter GitHub checks**: each change checked once, in its pull request; documents alone skip the heavy checks; `main` checked after each merge (`docs/core/CHECKS.md`) | account2 | done (PR #166) | `chore/lighter-checks` | before O9 |
| T54 | **Real environment** (`docs/REAL-SERVER.md`, D187 to D189): one command `hydra` to install, update by hand, save database **and** files encrypted, restore, alert. Restore proved with invented data | claude | review; the server itself waits for O11 | `claude/project-thread-zz716a` | O11 |
| T55 | **Starting position** of a subcontractor and of a client market already running (only banks and boxes have one today). Spec first | claude | done | `claude/project-thread-oyqge9` (V100, D190) | T14 |
| T56 | **« Mes tickets, mon avance »** on the home page of the site manager: accepted, refused, still to justify. The box balance stays hidden before a count (`docs/modules/field/mes-tickets.md`, D195) | claude | done (PR #183) | `claude/project-thread-5vkpco` | T14 |
| T57 | **Every payment has a source** or a written reason; one figure per month: share of the money paid with a source. Warns, never blocks. Spec first | claude | done | `claude/project-thread-oyqge9` (V101, D191) | T14 |
| T58 | **Prévision with a picture**: done in T66 (PR #176). **Argent menu in three groups** (Chaque jour, Contrôler, Décider): `docs/core/FRONT-V2.md` §3, D197 | claude | done (PR #188) | `feature/argent-menu` | T49 |
| T59 | **Sheet of the day**: people, machines, hours, reason of a stop, quantity, photos; the whole day of a chantier on one page (`docs/modules/field/feuille-du-jour.md`, V126, D241). Asked by the owner before the trial | claude | done (PR #233) | `claude/project-thread-qxx5pe` | T114 |

**Ideas waiting for the owner's yes** (stage 4; `docs/product/planning-2026-12-22/5-IDEAS-FROM-VIDEOS.md`). Proposed, **not approved**: do not start one before the owner says so

| # | Task | Owner | Status | Branch / PR | After |
|---|---|---|---|---|---|
| T60 | **« Qui bloque quoi »**: each waiting item, the person who must act, since when; and « À classer » on the home page (`docs/modules/process/qui-bloque.md`, D196) | claude | done (PR #187) | `feature/qui-bloque-quoi` | T14 |
| T61 | **Monday report sent by e-mail by itself**, only to the persons the gérant names (`docs/modules/platform/mail-du-matin.md` §4, V104, D209) | claude | done (PR #209) | `feature/monday-report` | T81 |
| T62 | **« Dossier de départ »**: what is still missing on a new site (`docs/modules/project/dossier-de-depart.md`, V108, D214) | claude | done (PR #213) | `feature/site-start-file` | T79 merged first |
| T63 | **Cost against work done, per lot**; material bought and not yet laid shown apart. Spec first | — | blocked | — | owner's yes, the trial |
| T64 | **Register of extra works and client delays**, before the avenant (M13-8) | claude | done as T122 (works); the delays are T94 and T104 | — | — |
| T65 | **Client décomptes in Prévision**, dates to recover retentions and cautions. Spec first | claude | done (PR #217) | `feature/client-bills-forecast` (V110, D217) | T85 merged first |

**Base, money, map** (`docs/product/planning-2026-12-22/9-ROADMAP-BASE-MONEY-MAP.md`; T61, T63, T64 and T65 above belong to it). Proposed, **not approved**: no code before the owner says so

| # | Task | Owner | Status | Branch / PR | After |
|---|---|---|---|---|---|
| T79 | **« Someone else changed this »** on orders, invoices, suppliers, sites and users, as on contracts and décomptes. Before real money | claude | done (PR #212) | `feature/changed-by-other` (D212) | T83 merged first |
| T80 | **Items on access**, before real money. The owner holds the list | — | blocked | — | O9 |
| T81 | **A job at a fixed hour**: one e-mail each morning with what waits for the person, off until the gérant turns it on (`docs/modules/platform/mail-du-matin.md`, V103, D208). The Monday report is T61 | claude | done (PR #208) | `claude/project-thread-3ahuvx` | — |
| T82 | **Suppliers and articles from Excel**: preview, warning on similar names, confirm (`docs/modules/platform/import-excel.md`, D215) | claude | done (PR #215) | `feature/excel-suppliers-articles` | T62 merged first |
| T83 | **« Historique » on every page**: who changed what, one entry per save, with the rights of the page (`docs/modules/platform/historique.md`, V106, D211) | claude | done (PR #211) | `feature/history-everywhere` | T61, T87 merged first (migration order) |
| T84 | **Specification of the line** (sections, points, steps, place + article), documents only; first step of the map. Written: `docs/modules/line/spec.md`; corrections in T89, questions in `52` part U | account1 | done (PR #205) | `claude/project-thread-y2qf50` | — |
| T85 | **Rates with a start date** (TVA, retenue à la source); old papers keep their rate. Spec first; the accountant confirms the rates (`52` H-15) | claude | done (PR #216) | `feature/dated-rates` (V109, D216) | T88 and T62 merged first |
| T86 | **The client bill keeps work already billed** when the bordereau changes: a renamed or deleted article stays counted, a new price counts only for what follows, both are said (MK11, `docs/modules/market/spec.md`). No migration | account2 | done (PR #206) | `fix/client-bill-articles` | T27 |
| T87 | **One identity for the article**, shared by bordereau, market, cost, site entries and subcontract. Before real data; nobody else in these modules meanwhile. Spec first. Unanswered points: `52` U-05 | claude | done (PR #210) | `claude/project-thread-blotnx` (V105, D210) | T86 |
| T88 | **Life of a client bill**: filed, accepted, paid; money received placed on the oldest bill. Needed by T65. Spec first | claude | done (PR #214) | `feature/client-bill-life` (V107, D213) | T79 merged first |
| T89 | **Correct the specification of the line** with the ten points of planning document 11 §4 (supply apart, points inside a section, nodes, versions, partial use, negative shown). Extend `quality_test` and `mkt_signed` of T96, do not make new ones (document 12 §6). Documents only, before any code of `line` | — | blocked | — | owner's yes |
| T90 | **Network without map or phone**, steps N1 to N5 of document 11 §6: register of sections, measure by segment, pipe balance, tests, coloured plan of the attachement. One branch each. Defaults: `52` part U | — | blocked | — | T12, T87, T89 |
| T91 | **Articles by hand**: add, paste, provisional price, remove, stop, avenant alert (`docs/modules/project/articles-a-la-main.md`, V111, D218) | claude | done (PR #218) | `claude/project-thread-2c0cxn` | T87 |
| T92 | **Quick supplier**: from an order or an invoice, several roles, blocked state, terms, Achats right as a setting, ON at the start (`docs/modules/cash/fournisseur-rapide.md`, V112, D219) | claude | done (PR #219) | after T91 | T91 |
| T93 | **Taxes of a purchase**: a list the company changes (TVA, FODEC, stamp, others), each value with its first day, kept by the invoice (`docs/modules/purchase/taxes-achat.md`, V114, D225) | claude | done (PR #220) | `claude/project-thread-2c0cxn` | T85, T92 |
| T94 | **Contract card, délai clock, stops with proof** (`plan-metier/54` R-54-01, R-54-02; `docs/modules/market/delai-et-arrets.md`, V122, D232) | claude | done (PR #226) | `claude/project-thread-2zh6p5` | — |
| T95 | **Letter register**: automatic number, model texts, stamped copy, answers (`54` R-54-03; `docs/modules/letter/spec.md`, V123, D233) | claude | done (PR #228) | `feature/letter-register` | T94 |
| T104 | **Money to claim**: advance, price update, late interest, indemnity (`54` R-54-12; `docs/modules/market/argent-a-reclamer.md`, V124, D234) | claude | done (PR #229) | `feature/money-to-claim` | T95 |
| T96 | **Test-gated billing; signed attachement as master** (`54` R-54-05, R-54-06; `docs/modules/market/preuves-avant-facturation.md`, `docs/modules/platform/controles.md`, V119, D229) | claude | done (PR #227) | `claude/project-thread-dh8c7b` | T98 |
| T103 | **Checks before an order**: look of the number, supplier, price, visa, ordered twice, more than the chantier needs (`54` R-54-11; `docs/modules/purchase/controles-commande.md`, V121, D231) | claude | done (PR #227) | same branch as T96 | T96 |
| T97 | **ST gate and locked ST price** (`54` R-54-07, R-54-08; `docs/modules/subcontract/contrat-signe.md`, V120, D230) | claude | done (PR #227) | same branch | T96 |
| T98 | **Faults found by the real-life scenarios**: closed months, cost of a subcontractor, delivery note twice, what is due before paying, order page, « Signalements » (D220 to D223) | claude | done (PR #221) | `claude/project-thread-zifdiv` (V115) | — |
| T99 | **The holder of a box does his part**: receive, count, sign and explain on « Ma caisse », for his own box only (D224). It gives a right: merging it is the owner's yes | claude | done (PR #223) | `fix/box-holder-own-box` | T98 |
| T100 | **Editable withholding rules**: rate, first day, minimum and maximum amount; the rule of each third party (`docs/modules/cash/retenue-a-la-source.md`, V116, D226) | claude | done (PR #225) | `claude/project-thread-2c0cxn` | T93, T98 |
| T101 | **Withholding on payments**: net to the supplier, gross on the chantier, debt to the State by month (V116, D227) | claude | done (PR #225) | `claude/project-thread-2c0cxn` | T100 |
| T102 | **Withholding certificates** to give to suppliers and to receive from clients (V116, D228) | claude | done (PR #225) | `claude/project-thread-2c0cxn` | T101 |
| T105 | **« Plan » page**: map of the company, article in the centre, live counts. Specification in PR 224, which says T98 (taken): give it this number and put it up to date with `main` | — | todo | `feature/plan-page-spec` | owner's yes, the trial |
| T106 | **Circuits each company sets by itself**, with versions (`docs/modules/process/circuits-configurables.md`). Step 1 (V128, D244), before the trial: a request keeps the circuit it started with. The other steps wait for the owner's yes | claude | step 1 done (PR #235) | `claude/project-thread-y2qf50` | T108 |
| T107 | **Design foundation**: one alert, one detail on hover, warning lights by role (`docs/product/design-study-2026-12/5-FOUNDATION.md`) | claude | part of it: T138 | — | style accepted (D266); four lights, after the trial |
| T138 | **Five small steps that make the site easier** before the trial (D261, `docs/product/design-study-2026-12/5-FOUNDATION.md`), one pull request each: 1 messages; 2 shared pieces; 3 home with pictures; 4 tabs of Chantiers in groups; 5 old green pages. No migration, no rule of money | claude | step 1 done (PR #254), steps 2 to 4 coded | `claude/project-thread-xhuu36` | T131 |
| T108 | **« Total payé » of a third party**: a cancelled payment is not counted, the tax withheld is shown apart (`PartyMoneyQuery.cashSummary`; planning document 12 §4). A test first | claude | done (PR #233) | `claude/project-thread-qxx5pe` | T101 |
| T109 | **No real name in the repository**: names of the old cash Excel in a private file, invented names elsewhere (`docs/controle/NOMS-PRIVES.md`, D235). No migration | claude | done (PR #231) | `claude/project-thread-uz71a5` | — |
| T132 | **The problems of Excel played on HYDRA**: 24 stopped or said, six gaps to decide (`docs/core/EXCEL-PROBLEMS.md`). Tests and document only, no migration, no decision | account2 | done | `feature/excel-problems` | — |
| T133 | **A cheque already written is not written a second time from the bank line** (gap G1 of `docs/core/EXCEL-PROBLEMS.md`; rule 2b of `docs/modules/cash/QUI-FAIT-FOI.md`). Extends D154, no migration, no new decision | account2 | done | `feature/excel-problems` | T132 |
| T125 | **The full story, each step by its role**, and the faults it found: money received waits in the list of who validates it, amount of the market from the contract (`docs/core/FULL-STORY.md`). No migration | account2 | done (PR #246) | `chore/full-story` | T123 |
| T126 | **Small points seen while playing the full story** (`docs/core/FULL-STORY.md`): 1. the page of a client says « Total payé 0 » and « Payer ce tiers »: show what the client paid us, and « Encaisser »; 2. a person who may not validate their own receipt still sees « Valider »: say who must validate instead. No migration, no decision | account2 | done (PR #248) | `fix/client-page-receipts` | T125 |
| T127 | **The pages of the site on a phone** (D254): « Accueil » per role, a problem in one press and never twice, a delivery received in one press with what is left, the same forms, photo and save buttons, French message without network (`docs/modules/purchase/receptions.md` §4). No migration. Not here: work without network (application of the phone) | claude | done (PR #249) | `claude/project-thread-1gu3ff` | T125 |
| T131 | **The page of one « signalement » and of one « réception »** like the other site pages: same buttons, states, photos and questions, the button no longer hidden behind the bar of the phone, a page that cannot be loaded says so. No migration, no decision | claude | done (PR #251) | `claude/project-thread-1gu3ff` | T127 |
| T110 | **Prices of the client follow a right** (`docs/core/ACCESS-MATRIX.md` §3, V125, D236) | claude | done (PR #233) | `claude/project-thread-qxx5pe` | — |
| T111 | **Who sees a problem says it**: chef de chantier, quality, safety (V125, D237) | claude | done (PR #233) | `claude/project-thread-qxx5pe` | — |
| T112 | **Roles Magasinier and Métreur**, finance reads « Contrôle caisse » (V125, D238) | claude | done (PR #233) | `claude/project-thread-qxx5pe` | T110 |
| T134 | **Supplier quotes**: enter, compare on the same material, draft order, keep every price offered (`docs/modules/purchase/devis.md`). Spec written; the owner accepted step 1 (T135) | account2 | done | `feature/quotes-spec` | owner |
| T135 | **Supplier quotes, step 1**: a quote typed with its paper, the supplier's names taught once, comparison on our quantity with the transport, cheapest split (D258, V144) | account2 | done | `feature/supplier-quotes` | T134, PR 252, PR 253 |
| T113 | **Page « Essais de qualité »** for who has no access to the market (V125, D239) | claude | done (PR #233) | `claude/project-thread-qxx5pe` | T96 |
| T114 | **Quantities typed once**: accepted on site, proposed in the décompte and the attachement (`docs/modules/field/feuille-du-jour.md` §3, V126, D240) | claude | done (PR #233) | `claude/project-thread-qxx5pe` | T87 |
| T115 | **Page of an article**: planned, done, billed, spent, hours, material, documents (`docs/modules/project/page-article.md`, D242) | claude | done (PR #233) | `claude/project-thread-qxx5pe` | T59, T114 |
| T116 | **Complete machine list**: ours or hired, litres, whose people, conditions of the day (`docs/modules/field/feuille-du-jour.md` FJ12 to FJ16, V127, D243) | claude | done (PR #234) | `claude/project-thread-y2qf50` | T59 |
| T136 | **Catalogue of materials, step C1**: families and characteristics that the company changes itself, our code, name written by HYDRA, « à compléter », imposed brand (`docs/modules/stock/catalogue.md`, D259, V145) | account2 | done | `feature/item-catalogue` | T135 |
| T137 | **Catalogue, step C2**: HYDRA reads the supplier's words and proposes, « Noms à vérifier », correct a wrong link, price that is far away, brand on a quote line. Words and limits are settings | — | todo | — | T136 |
| T139 | **Catalogue, step C3**: Excel import per family with its review, joining two sheets of one material with undo | — | todo | — | T137 |
| T117 | **Complete stock exit**: its article, who received it, cause and photo of a loss (`docs/modules/stock/sortie.md`, V129, D245) | claude | done (merged) | `claude/project-thread-y2qf50` | T116, T106 step 1 |
| T118 | **« Non vérifié » on the starting balances**, removed one by one by a person (`docs/modules/platform/soldes-de-depart.md`, V130, D246) | claude | done | `claude/project-thread-y2qf50` | T117 |
| T119 | **Who opens which folder, per company**: the folder of the client's prices has its own rights; tab « Dossiers » in Entreprise (`docs/modules/document/acces-dossiers.md`, V131, D247). Owner's words of 24/12/2026. Merge after T118 (order of the migrations) | claude | done | `claude/project-thread-qxx5pe` | T110 |
| T120 | **Real mistakes that HYDRA did not stop or could not repair**: cancel a received delivery, wrong article or unit, cheque used twice, a zero too many, same entry twice, bill issued by mistake (`docs/modules/purchase/annuler-reception.md`, `docs/modules/platform/controles.md` CT7, V132, D248, D249) | claude | done | `fix/real-mistakes` | T118, T119 |
| T121 | **Sign-in in two steps**, asked of whom the company chooses (`docs/modules/user/connexion-deux-etapes.md`, V133, D250) | claude | done (merged) | `claude/project-thread-y2qf50` | T118 |
| T122 | **Work in addition to the contract**, written the same day by the site (was T64; `docs/modules/market/travaux-en-plus.md`, V134, D251) | claude | done (PR #242) | `claude/project-thread-y2qf50-step8` | T121 |
| T123 | **Tests noted on the site** with the phone, their measures and photo, then checked and counted as reports (`docs/modules/market/essais-chantier.md`, V135, D252) | claude | done (merged) | `claude/project-thread-y2qf50-step9` | T122 |
| T124 | **An invoice of a supplier dated in a closed month is said**, as a control of the company (`docs/modules/platform/controles.md`, no migration, D253) | claude | done (merged) | `feature/closed-month-invoice` | T123 |
| T128 | **A phone signs in once, the office stops a lost one**: first part of the server for the phone app (`docs/modules/user/connexion-telephone.md`, V136, D255) | claude | done (PR #250) | `claude/project-thread-au2iw4` | T121 |
| T129 | **The server receives what the phone sends**: entries, photos, voice, papers to file, problems; and says what became of them (`docs/modules/terrain-mobile.md` §0, V137, D256) | claude | done (PR #252) | `claude/project-thread-au2iw4` | T128 |
| T130 | **The site asks for money and says its team on the phone**, the office answers in one press (`docs/modules/cash/demande-argent.md`, `terrain-mobile.md` SV9 and SV11, V138, D257) | claude | done (PR #252) | `claude/project-thread-au2iw4` | T129 |
| T140 | **A picture and a name in three languages for each trade and article on the phone**, chosen by a list of words, changeable by the company (`docs/modules/field/images-telephone.md`, V141, D262) | claude | done (PR #255) | `claude/project-thread-au2iw4` | T130 |
| T148 | **Money plan, step 1: a paper becomes something**: every employee hands in a photo, it becomes an invoice, a receipt or a refusal, the sender sees which (`docs/modules/field/papiers.md`, V147, D268) | account2 | done | `feature/paper-to-invoice` | — |
| T141 | **A refusal with a reason in one press and the voice of the office** (`docs/modules/field/refus.md`, V142, D263) | claude | done (PR #255) | `claude/project-thread-au2iw4` | T140 |
| T142 | **A phone signs in with a code shown by the office**, no e-mail and no password on site (`docs/modules/user/connexion-telephone.md` TP7 to TP10, V143, D264) | claude | done | `claude/project-thread-au2iw4` | T141 |
| T146 | **The office is told when a site phone gives no more news** (2 working days, the company chooses; `docs/modules/user/connexion-telephone.md` TP11, V146) | claude | done | `claude/project-thread-qrug4l` | T142 |
| T147 | **Rights and files before the trial**: one rule to change a document, a ticket opens only for its readers, kinds of file decided by the server, rights of a new chantier written at once, texts on several lines accepted (no migration, no new decision) | claude | done | `claude/project-thread-exdlix` | — |

Not now: drag and drop for bank and payments, reminders by schedule, planning board, offline phone. They wait for the trial month (stage 4).

Mobile (`hydra_v0`): the owner started steps 0 to 4 of `hydra_v0` `docs/PLAN.md` on 24/12/2026 (D255 lifts D123 for them). Steps 5 to 9 wait for the test on site. Its server part is step 1: `docs/modules/terrain-mobile.md` §0 (SV1 to SV10). Task numbers are taken on that day.

## Shared findings

- 21/12 — **Three private studies on real records** (cash and bons of one site, invoices issued, one public tender) ran on the owner's PC,
  outside this repo. Their general lessons, with invented names, are in `docs/core/FIELD-LESSONS.md` (parts A, B, C), each linked to a task
  (new: T35, T36, T37) and new owner questions `52` K-10, K-11, M-12. Real records never come into this repo.
- 20/12 — **D160, owner**: no external AI and no machine-learning model in HYDRA (no LLM, OCR, speech recognition). Money
  logic is deterministic algorithms (AI-RULES 17). All open questions to the owner, by category, without duplicates:
  `docs/plan-metier/52-QUESTIONS-GERANT-PAR-CATEGORIE.md` (read it instead of the « Questions » sections of other docs).
- 16/12 — The repo is **public**: keep every example anonymised (AGENTS.md §3).
- 13/12 — Mobile `hydra_v0`: direct Supabase access, role chosen at build time (`USER_ROLE`), no
  login. Its Supabase project was inactive on 13/12. Never connect it to real data; it moves behind
  the HYDRA API at step M1.
- Docs 40–42 (bordereau → estimation, lot 2 site analysis, reusable stock and probabilistic
  simulation) were added on 15/12 by another session. Level 4 in the ladder: later phase.

## Choices made while the owner was away (24/12/2026)

The owner asked for steps 1 to 10 of `docs/product/ROAD.md` without waiting (D270). Each line: what was chosen, and how to change it.

| Step | Choice | To change it |
|---|---|---|
| 1 | A role created without saying anything sees « Chantiers affectés »; the old roles of a company keep what they had | « Rôles », open the role, « Quels chantiers voit ce rôle ? » |
| 1 | The roles delivered with HYDRA cannot be changed: duplicate one, then change the copy | — |
| 1 | « Today » is the day in Tunisia, also when the server runs on another clock | Setting `HYDRA_TIME_ZONE` of the server |
| 2 | An invoice that differs from its situations by more than 1 % asks a reason | Entreprise, « Contrôles », « Facture différente de la situation » |
| 2 | Paying a subcontractor without his invoice is said, not blocked | Entreprise, « Contrôles », « Payer sans la facture » |
| 2 | An invoice of a subcontractor cannot be validated before somebody says for which situation, or « Autre chose » | Rule FS1, in the code |
| 2 | Invoices already typed are not classed by HYDRA: they are listed on the contract and on « Accueil » | Open the invoice, « Dire pour quelle situation » |
| 2 | One situation has one living invoice; a paid invoice cannot be cancelled before its payment is reversed | Rule in the database (V148) |
| 3 | No company changes circuit by itself: until the gérant chooses, every payment still asks the gérant. « Équilibrée » is proposed | Entreprise, « Paiements » |
| 3 | Limits: Souple 5 000; Équilibrée 1 000 and 10 000 (yours); Stricte 1 000 | Entreprise, « Paiements » |
| 3 | A chef de projet who asks for a payment has said that the work is done; it is written with the name and the hour | `RequestStart.saidByAsking` |
| 3 | The total of 30 days to the same person also counts for the circuits a company built itself | Rule DP-E, in the code |
| 4 | Validated work whose invoice has not come is in « À payer », without a due date. The forecast supposes 30 days and says « échéance supposée » | Rule AP-2, in the code |
| 4 | An old invoice of a subcontractor that nobody has classed yet is counted once: it is taken off the line of their account | Class it: « Accueil », « Facture à rattacher » |
| 4 | « On nous doit » counts décomptes, advances, retentions and blocked cautions | Filter « Nature » |
| 4 | No button « Relancer »: a press opens the market. A letter for a client who has not paid does not exist yet | A new letter model, to ask for |
| 5 | A chantier with several teams has one sheet per team and day, plus one for the whole chantier. Without teams nothing changes | Tab « Équipe » of the chantier: make no team, or archive them |
| 5 | Who checks the entries of the chantier sets its teams | Right « Vérifier les saisies de terrain », page « Rôles » |
| 5 | The chef d'équipe opens no document folder, no stock and no amount | Entreprise, « Dossiers »; or duplicate the role and tick more |
| 5 | The name of the ready role « Chef chantier » is corrected to « Chef de chantier », same rights | — |
| 5 | The four buttons of the chef d'équipe: La journée, Déposer un papier, Problème, Bon de caisse. « J'ai besoin de » arrives with step 7 | `home-acts.ts` |
| 6 | An order is without visa up to 1 000 TND; the chef de projet decides up to 10 000, the direction up to 50 000, the gérant above. Nothing changes before the gérant chooses a size | Entreprise, « Commandes », « Personnaliser » |
| 6 | It stops at the first who may decide; a doubt of the checks sends it above. « Chaque niveau signe » is the other way | Entreprise, « Commandes », « Comment ça marche » |
| 6 | No answer: reminder after 2 days, the replacement after 4, the level above after 6. Never a yes. A payment never leaves its level | « Modèles », the delay of each step |
| 6 | « Automatique » is refused for an order and a payment, also in the database. It will serve the requests of the site (step 7) | Rule CT-6, in the code |
| 6 | Choosing a size changes the orders only; payments keep « Paiements » | Entreprise, « Paiements » |
| 7 | What the store of the chantier holds goes to the storekeeper without a visa; the rest climbs by its value: chef de chantier 1 000 TND, chef de projet 10 000, then the gérant | Entreprise, « Commandes », choose a size, « Personnaliser » |
| 7 | A material without a known price, already ordered or over the need is seen by a second person | Rule BE-4, in the code |
| 7 | Urgent: who holds a level acts at once within their limit and explains within 2 days; late after 4 hours. Not urgent: 1 day to decide, 2 days to serve | Rules BE-6 and BE-11, in the code |
| 7 | « J'ai besoin de… » is the fourth button of the chef d'équipe; « Bon de caisse » is under the four. For the other people of the site it is the first link under the buttons | `home-acts.ts` |
| 7 | Money is asked only by who holds a box, with the request that already existed | « Caisses », the holder of the box |
| 7 | The storekeeper is named first; without one, or when they are away, everybody who may move stock | Give the role « Magasinier » on the chantier |
| 8 | Petite: « Souple », finance checks and pays, the gérant decides above 1 000 TND and orders himself. Moyenne and Structurée: « Équilibrée », 1 000 and 10 000 TND | Entreprise, « Paiements » and « Commandes » |
| 8 | The size makes some controls ask a reason (2 for Moyenne, 9 for Structurée); it never blocks more, and keeps what was set by hand | Entreprise, « Contrôles » |
| 8 | The rates count as ready only when a person says they were read with the accountant | « Mise en route », first line; « Reprendre » takes it back |
| 8 | The balance of a bank before its first statement is taken over by a person, once, and is no income | Cancel the movement « Solde de départ », then take it over again |
| 8 | The home page shows « Mise en route » until six lines are answered or it is put away | « Ne plus la montrer sur l'accueil » |
| 9 | The nearest whole table counts: the contract, else the chantier, else the company. Nothing is written by default, so nothing changes until somebody writes one | Contract of a subcontractor, tab « Contrat », « Qui apporte quoi » |
| 9 | Something he had to bring and we gave: « à décider », not deducted alone. Deciding against the contract asks why | Same table; rule QA-5, in the code |
| 9 | Given and deducted without a price: the last order price for material and fuel | Add the article with its price |
| 9 | A signed contract without a table may be copied once from the paper, by who validates the work | Rule QA-7, in the code |
| 10 | The guarantee and the pay of his workers are asked at the payment, not at the validation of the work, and only for situations not fully paid | « Entreprise », « Contrôles »: « Ne rien dire » silences each one |
| 10 | No setting can make these two block: your order « never blocking » is in the code | `Control.warnOnly`, a change of code |
| 10 | No place to write a note beside the answer, so that no name or wage of his workers enters HYDRA | Rule PL-2, in the code |
| 10 | The old sentence that quoted the decree beside the agreement of the public buyer is now a question | `contract-proofs.component.ts` |

## Handoff notes

**01/01/2027, ROAD-14 group A, steps 1 to 3 (claude).** Branch `fix/solid-base` in both repositories, cut from `main`; merge the server before the phone. T406 (V229): the fault was real, three tests failed first. T407: four parts, `backend` counts them. T408 (V230): « État du téléphone ».
Choices taken: a refused entry hides its stretch and its rock until it is corrected, nothing is deleted; the tests that read the year pass on 31/12, 01/01 and 29/02 (80 tests, the clock moved), nothing was changed; the phone says its state alone when something waits for more than one day or was refused, every 12 hours at most; only its last state is kept.
Found and repaired: two first visits of a chantier at the same moment could block each other (`FolderDefaults`).
Left: a refused « fini » on a piece of a reservoir stays shown as done (only the stretches of a line are taken away). Not tested: a real phone.

**01/01/2027, ROAD-14 (claude account2, documents only).** PR 348, 349 and hydra_v0 PR 14, 15 were read: good to merge. `backend` is red on both for one old reason: `MachineTest.aBreakdown…` takes « 3 days ago » and « the year of today », so it fails from 1 to 3 January, on `main` too. Nothing of these branches is the cause. One doubt read in the code, not played: a refused entry keeps its rock (step 1). The test now adds the days of the two years (owner's yes). Everything is in one branch, as the owner asked: `feature/january-all-in-one` = PR 348, PR 349, ROAD-14, `docs/price-recipe`, `docs/site-planning`, `docs/video-lessons`.

**29/12/2026, ROAD-13 (claude account2, documents only).** Part B was read: no fault that loses data, five things to repair, in ROAD-13 §2. The owner asked for no typing, our camera only, the big work first, and rock with its beginning, end and price. Branch `docs/road-13`, cut from `feature/site-mode`: merge it after PR 346.

**29/12/2026, ROAD-12 part A, T360 to T367 (claude).** Branch `fix/site-and-subcontractor`, cut from `main`, with the documents of `docs/road-12` (PR 344) merged in. One commit per step. V216 (same metres once, D363), V217 (levels of the points), V218 (rain day, team).
Choices taken: metres are compared for the same line, step and article; a quantity without a place asks the place or a reason (`SITE_PLACE`, 60 days, a setting); a correction keeps the article and « Fait par », what it says itself wins; the chantier says the advance of the contract; an attachement waits for who holds « Valider », late after 7 days; it is printed before the validation too, at the price of his contract (R12-2).
The robot `367-the-chain.mjs` found two faults, repaired: a corrected stretch kept the metres it took off, a payment showed an attachement validated after it. It runs in the job `screens`.
Left: nothing of part A on a real phone. **Stop here: the owner plays the chain before part B.** No part B was started.

**29/12/2026, T306 completed (claude account2).** Branch `fix/closed-site-late-photo`, on top of `feature/road-11-f`: merged last. V215: a photo, a voice, a problem or a team noted before the closing of a chantier and sent after is kept; the papers of letters and deliveries too. Order: PR 341, PR 342, then this one. Next: the eight repairs of the subcontractor test (branch `fix/site-and-subcontractor`), then step 23.

**29/12/2026, ROAD-11 step 1 (T350, claude account2).** Branch `fix/road-11-d`, on top of `feature/road-11-c`: merged last. Migration V209. New: `cash/count/SmallGaps`, `dossier/CircuitChanges`, control `SITE_SELF`; the output file `frontend/summary.json` is out of the repository. Order: PR 337, PR 338, `hydra_v0` PR 11, PR 339, then this one. Next: the owner tries the application (step 23).

**28/12/2026, ROAD-11 steps 2 to 22 (claude account2).** Coded, one commit for each step; the status is in `docs/product/ROAD-11.md`. Merge order: PR #337 (`fix/road-11-a`), PR #338 (`feature/road-11-b`), `hydra_v0` PR 11, then `feature/road-11-c`. Step 1 (T350) waits for the private list, on the computer of the owner. Left on purpose: the 82 grey buttons still without a word (guard « grey », the number only goes down); the robot of `docs/core/SCREEN-TESTS.md` is started by hand and does not play the Excel imports nor a form opened from a record. Next: the owner tries it (step 23), then nothing new before the real month.
**28/12/2026, ROAD-11 (`docs/road-11`, claude account2).** Documents only: thirty steps in order, what is missing for the people and machines of a subcontractor (read in the code), what the data could give later (not to build). Next: part A by one session, then B, then C.
**28/12/2026, T349 (`fix/market-dates-and-proofs`).** Done: four repairs found by reading a finished file: one réception provisoire (V202 keeps the date of « Fin de chantier » when the two were different), a reason for works billed after it, « Ordre de service à lire » on the home page, the age of a sample. Played in the application on a base of V195. Choices the owner may change: a reason and not a block; five days before the last day the order comes first. Left: the phone application does not send the day of the laboratory.
**28/12/2026, T348 (`fix/payment-order-approval-rules`).** Done: the rules of D354 on the server, V200, one new limit in « Règles de la trésorerie » (5 000 TND to a partner's account in 30 days). Review: an invoice in another unit than the order was multiplied by the wrong quantity, repaired (V201). Left: nothing of this task. Choices the owner may change: the limit; an order without a price takes the longest circuit; the difference accepted on an invoice asks nobody.
**28/12/2026, ROAD-10 steps 1 to 10.** All merged on 28/12: `fix/approval-rules-one-place` (T347), `fix/road-10-a` (steps 1 to 5), `fix/road-10-b` (steps 6 to 10, V199, D352, D353). Coded, tested and played; not tried on a real phone. Next: step 11 of `docs/product/ROAD-10.md`, only after the yes of the owner. Left: a receipt of money dated years ahead is only warned (T297 refuses payments).
**28/12/2026, T347 (`fix/approval-rules-one-place`, merged).** Done: the rules of D351 on the server, V196, the names to confirm in « Mes actions » and « Règles ». Left: the page « Lancer un processus » disappears with ROAD-10 step 4.
- **Part A of ROAD-12 read again (claude account2, 29/12/2026), asked by the owner.** Branch `fix/road-12-a-review`, on top of `fix/site-and-subcontractor` (PR 345), no migration, no screen. The eight steps are right; the robot was played again on another computer: 26 lines, 0 fault. Two holes closed at the check of a quantity (`WorkStretches.strange`, LI15): the same article on the same metres under another step, and more metres than the place has. Both ask a reason (`SITE_PLACE`), they refuse nothing. Left: nothing. Next: the owner plays the chain, then part B.
- **ROAD-9 and the first repairs (claude account2, 27/12/2026), asked by the owner.** Branch `fix/documents-of-the-chantier`, no migration, no screen. Done: T330, T290, T294, T291a, D348 to D350, each with a test that failed before.
  The four review documents of PR 320 to 323 are in this branch, and the `TASKS.md` conflict of 322 is solved here. Merged (PR 325). Left: T291b.
- **Screens (session « Screens », 27/12/2026).** Branch `fix/screens-quantities-words`, front only: T300, T312, T313, 867 front tests green. `hydra-number-input` is the one box for a quantity. « Nouvelle révision » and « Supprimer » are now on the page of the document. Left: 100 old decimal boxes counted by the guard; a payment to a subcontractor without an invoice may still say « coûts » (`ChainQuery`). Not tried on a real phone.
- **Numbers with a comma (claude account2, 27/12/2026), asked by the owner.** Branch `fix/contract-amount`, T333, no migration. `350000,5` was kept as 3 500 005 on a new or changed chantier, with no message. These boxes are now `hydra-money-input` and `hydra-number-input` (`decimals` 0: a whole number); a page reads `wrong()` before it saves. 8 tests type key by key (`shared/forms/type-keys.testing.ts`).
- **Chantiers (session « Chantiers », 27/12/2026).** Branch `fix/project-rules-ready` (it replaces `fix/project-rules-revisions`, brought onto the new `main`): T301, T302, T305, no migration. « Règles », the roles needed and the start checklist ask `ApprovalRuleService.switches`. `SiteChecks` refuses a double click, wrong dates, a used code, a negative amount. Left: T332; a new file puts back to draft an approved document only, not one « En revue »; the server still accepts an unknown type of chantier (the demo uses one). `SpeedTest` fails on the PC of the owner, on `main` too: read it on GitHub. Not tried in the running app.
- **Tickets: one rule to read, change and link (claude account2, 27/12/2026).** Branch `fix/ticket-one-door`, no migration (V196 not used), no screen.
  Done: `ticket/TicketAccess` answers for the pages, the photos and the linked papers; changing a ticket follows the rule of « Annuler ». 179 related tests green, full suite not run.
  Left: « Confier à… » on the page of a ticket (`docs/modules/platform/REVUE-TRACES-DOCUMENTS-TICKETS.md`, B1, on branch `claude/review-trace-docs-tickets-7bab81`).
- **Review of the base: chantier, folders, people (claude account2, 27/12/2026).** `docs/modules/project/REVUE-2026-12-27.md`, T300 to T311. Not tried: a real phone, a real bordereau, an order with its visa.
- **T285 to T289 (claude account2, 27/12/2026), asked by the owner: traceability and one inbox.** Branch `feature/road-8-proof` (V195, D344 to D347). Start with `docs/modules/proof/README.md`. Done: the entries behind each attachement and décompte,
  corrections in the next paper, « Le dossier » to the client's money, « Mes actions » with the problems. The phone app is not touched. **After this, no new feature before the test with three people (T231).**
  A test that looks for a figure in an answer reads it through `TestCompany.withoutMarks`: a random id can hold the same digits (`MobilePlacesTest`, `SiteProblemTest`, `WeekPlanTest` repaired).

- **T259, T276, T277 (claude account2, 27/12/2026), asked by the owner.** Branch `feature/road-7-site` here (V194, D341 to D343) and `feature/site-place` in `hydra_v0`: **merge the one here first**, the phone works with both servers. Documents `docs/modules/place/voix-carte.md`, `hors-ligne.md`, `pieces.md` PC7 to PC9. Not tried on a real phone.
  Left: small pictures offline, a notice for a new voice, the Arabic words read by a person. Next useful step: three people (T231).
- **Road 7 (claude account2, 27/12/2026): T265 to T275, asked by the owner.** Plan and research `docs/product/ROAD-7.md`, start page `docs/modules/place/README.md`, branch `feature/route-7`, migration V193 only, decisions D335 to D340, questions Y-19 to Y-21. Tried in a browser with the demo company; no real site, phone or person yet.
  Left: steps 12 to 30. The next useful one is not code: three people try it (T231). Offline is written (`hors-ligne.md`) and not built: it belongs to the phone app (T259).
- **Road 6 (claude account2, 27/12/2026): T249 to T258, asked by the owner.** Plan `docs/product/ROAD-6.md`, start page `docs/modules/place/README.md`, branch `feature/route-6`, migrations V190 to V192, decisions D329 to D334. Tried in a browser with the demo company, not on a real phone.
  Left: the phone app (T259); three people and a real month (T231, T232) come before any new page. T89 and T90 stay for the full specification: a light version exists (D331).
- **Road 5 (claude, 27/12/2026): T242, T243, T244, T145, T239, T245, T246, T247, T248, T240, asked by the owner.** Plan `docs/product/ROAD-5.md`. One branch for the ten, `feature/route-5`, one commit per step, one pull request, as the owner wants.
- **T248: branch `feature/route-5`.** Arabic words for the kinds of problem, the week, « Ma caisse », the stops (docs/core/arabe.md, D328)
- **T240: branch `feature/route-5`.** « Ce prix ailleurs » on the page of an article: sold and paid on the other chantiers, same words and same unit (docs/modules/project/prix-ailleurs.md, D327)
- **T247: branch `feature/route-5`.** « Nos fournisseurs »: late, refused at the gate, prices gone up, over a period, with Excel (docs/modules/purchase/fournisseurs.md, D326)
- **T245: branch `feature/route-5`.** « Rapport du mois »: works, hours, stops, tests, material, photos of one month, to print (docs/modules/field/rapport-du-mois.md, D325)
- **T239: branch `feature/route-5`.** « Dossier pour le client » in « Fin de chantier »: good tests, accepted material, plans, PV, in one ZIP with its list (docs/modules/market/dossier-client.md, D324)
- **T246: branch `feature/route-5`.** One paper joined to a line of « Agréments » and « Papiers à renouveler », seen, replaced (D323, V189, `hydra-paper`)
- **T145: branch `feature/route-5`.** « Matériel non posé » at any day, per chantier, with value and Excel (docs/modules/stock/non-pose.md, D322). Left of M4: the numbered register, the count at the closing
- **T244: branch `feature/route-5`.** « À la fin (prévision) » on the chantier dashboard and one sentence for the gérante when a chantier goes to a loss (TB13, D321)
- **T242, T243: branch `feature/route-5`.** « Chercher… »: a number, a name or an exact amount finds the record; the last pages before a word (docs/modules/platform/chercher-partout.md, D320)
- **Road 4 (claude, 26/12/2026): T228, T234, T235, T229, T227, T226, T236, T237, T238, T230, asked by the owner: « twenty new steps, make the first ten ».** Plan `docs/product/ROAD-4.md`. Each branch is cut from the one before, after T223.
- **T230: branch `feature/arabic-words`.** « Mots en arabe »: the Arabic word under the French one on the pages of the site, one press in the menu of the person, off by default (docs/core/arabe.md, D319). The words must be read by a person who reads Arabic
- **T238: branch `feature/papers-that-end`.** « Papiers à renouveler »: papers that end, one list, a line in « À faire » 30 days before (docs/modules/letter/papiers.md, D318, V188)
- **T237: branch `feature/material-agreements`.** « Agréments »: material shown to the client and the answer, said before the order (docs/modules/purchase/agrements.md, D317, V187)
- **T236: branch `feature/site-closing`.** « Fin de chantier » on the market: eight steps, the money each holds, dates said once (docs/modules/market/fin-de-chantier.md, D316, V186)
- **T226: branch `feature/people-import`.** A list of people pasted from Excel in « Nos gens » (PT-18). The first month is not imported: a day worked is written on its sheet only.
- **T227: branch `feature/machines-touch`.** Machines by touch on the sheet of the day (FJ18). Also corrected: « Réparé » was shown to a chef that the server refuses.
- **T229: branch `feature/site-meeting`.** « Réunion de chantier »: page `/reunion`, V185, D315.
- **T228, T234, T235: branch `feature/site-week`.** « La semaine »: page `/semaine`, V184, D314. Also corrected: the button « C'est juste » (T218) was shown to a chef that the server refuses.
- **Road 3 (claude, 26/12/2026): T214 to T233, asked by the owner: « study the design, pointage and all details, twenty new steps, make the first ten ».** Each branch is cut from the one before, after T213.
- **T223: branch `feature/one-money-page`.** One page of balances: « Caisses » took « Vue d'ensemble » and « Espace Finance »; the last design faults seen are corrected (FAULTS-SEEN.md is empty).
- **T222: branch `feature/complete-lists`.** Journal, Emplacements, Registre and Utilisateurs: pages, total and Excel written by the server; `listState` for every list page; « Coûts par lot » as cards on a phone.
- **T221: branch `feature/one-window`.** One style file (`styles/_windows.scss`): the 28 PrimeNG windows look and close like `hydra-panel`, with the word « Fermer », and take the whole screen on a phone.
- **T220: branch `feature/settings-four-groups`.** « Entreprise »: four groups beside the setting, a list on a phone; the addresses « ?onglet= » still open; the paper only with identity, address, bank, logo. Two recorded stories open the setting by its address.
- **T219: branch `feature/yesterday-on-home`.** Accueil: « Hier sur vos chantiers », people, hours and quantities of the last working day, a chantier without a sheet first.
- **T218: branch `feature/crew-week`.** Built with T217: « C'est juste » checks a week in one press; what changed after is said. V183.
- **T217: branch `feature/crew-week`.** « Pointage » → « Par personne »: days, halves, absences, hours; Excel, and a paper to sign. Never wages nor overtime.
- **T216: branch `feature/crew-names`.** Built with T215, one branch, because they share V182: present, half a day or absent by touch on the sheet of the day; the names make the numbers by trade; one day per person.
- **T215: branch `feature/crew-names`.** « Nos gens »: off until the gérant switches names on; a name and a trade only; « Effacer le nom » is for good. V182. The demo has five invented people.
- **T214: branch `feature/pointage-month`.** `/pointage`: trades × days from the sheets of the day, days without a sheet in view, Excel, print; a list of days on a phone. No migration, no new right. The test of the places has one more page.
- **Ready to try (claude, 26/12/2026): T203 to T213, asked by the owner: « fix all problems, then the next ten steps ». No new module, no new right.** Each branch is cut from the one before: merge in the order of the numbers.
- **T213: branch `feature/ready-to-try`.** Everything together again, on a new database: the robot (12 people), and the recorded stories. Design trial (T51): one line of `_tokens.scss` for the colour, three for the corners; twelve pages followed. `docs/product/TRY-BY-HAND.md`: a first look of 15 minutes.
- **T212: branch `chore/split-big-screens`.** The biggest screens are split (T50). « Entreprise » (768 lines) is five parts: `company-preview`, `company-form`, `company-logo`, `groupements` and the page (251). For twelve others the look is in its own `.html` and `.scss` file, unchanged; no screen passes 425 lines of code. `users.component.scss` was used by nothing and is replaced by the real styles. Left: `core/models` of money, stock and processes (650 to 680 lines), `process.service` (535).
- **T211: branch `feature/settings-pages`.** « Réglages » with the shared pieces: Entreprise, Personnes, Rôles, Journal d'activité, Mon compte, passwords. In « Personnes » a role shows its name, never its code; a role page shows no right code. Left: « Personnes » exports CSV, not Excel, and pages in the browser; `p-dialog` windows; « Entreprise » still long (T212).
- **T210: branch `feature/chantier-pages`.** « Chantiers » with the shared pieces: tabs of a chantier, documents, register (rebuilt on the grid, it had no style), costs, entries, « Processus », journal; the colours of `core/models` and `shared/` come from the tokens; no English date and no raw code on a process or in the journal. `my-tasks` (used by no page) removed. Left: `p-dialog` windows; « Registre » and the journal have no Excel; on a phone « Coûts par lot » still scrolls sideways inside its table.
- **T209: branch `feature/stock-pages`.** « Stock » and « Achats » with the shared pieces. « En stock » and « Mouvements » are new inside: filters, pages, total and Excel by the server (`/api/stock/lists/**`), and a panel for the acts of a row. On a phone, the open tab is brought into view. Left: `p-dialog` windows, « Emplacements » still a plain table without Excel, `move-form` still long (T212).
- **T208: branch `feature/argent-pages`.** « Argent » with the shared pieces: Caisses, Banque (two lists), Bons, Comptages, Écarts, Clôtures, one account, one operation, one third party, payment settings, « Contrôle Excel ». Colours and sizes come from the tokens; the buttons are `hydra-button`, the ones that open a page are real links. Left: `p-dialog` windows, « Vue d'ensemble » and « Espace Finance » still repeat balances.
- **T207: branch `feature/simple-start`.** Simple menu by default (D312, V181): five tabs at most in a place, the other pages under « Plus »; « Mise en route » opens the whole menu for the company. Also: several first visits of a chantier made its folders twice and showed an error, corrected in `ProjectService` (`FoldersOnceTest`).  The robot now opens every page of the menu (it missed the closed groups). Three tests no longer take a digit of an id or an hour for an amount.
- **T206: branch `feature/demo-complete`.** « HYDRA Démo » has orders, a delivery, a store, an exit, a quote, a subcontract with two attachements, a team, three sheets of the day, a broken machine, two needs and a work in plus (`DemoStockScenario`, `DemoTerrainScenario`), each act by the person of that role with their own rights.
- **T205: branch `feature/robot-real-roles`.** « HYDRA Démo » has one person for each real role (`DemoRolesScenario`, `docs/DEMO.md`) and the robot signs in as all twelve. Found and corrected: on « Prévision », on a phone, the label of the lowest week took the touch of the weeks beside it.
- **T204: branch `feature/robot-sees-more`.** « Écrans » refuses a button hidden under something else (both sizes) and a table whose last column must be pushed (computer). Tests only.
- **Road 5, steps 1 to 10 (27/12/2026): done, branch `feature/route-5` (cut from `main`), one commit per step, one pull request.** The twenty steps: `docs/product/ROAD-5.md`. Migration `V189` (two optional columns). Rules worth a second look: a forecast needs two décomptes (D321); a supplier is judged on the promised day only (NF3); the report of the month counts a lost day once (RM4). Open: Y-16 (accountant), Y-17 (a reader of Arabic), Y-18 (advances). Next: step 11, or step 15 (« Offres »), whose spec is written.
- **T203 (26/12/2026), faults of the screens: branch `fix/phone-and-demo`, cut from `main`.** « Signalements » uses `hydra-filter-bar` and `hydra-grid`: buttons « À moi, En retard, Sans responsable, À vérifier » with the number of the lines they open (same words of SQL, `TicketFilter`), late first, finished last, `GET /api/tickets/search/export`. Site home on a phone: four big buttons, three small ones, « Plus ». Tables of 7 columns and more are tighter (`hydra-grid`, `.dense`). No migration, no decision. Next free: T214, D313, V182, Y-16.
- **Faster finance pages (account2, 26/12/2026): branch `fix/finance-pages-faster` (cut from `fix/private-voice-in-download`; also in PR 286, whose `SpeedTest` failed on GitHub without it).** « Accueil » of the finance 3.0 s to 1.0 s, « Argent à réclamer » 1.9 s to 0.1 s, dashboard 1.4 s to 0.9 s, with the large company. No amount, no right, no limit changed; no migration, no decision. `ci.yml`: 35 minutes for the server tests, 20 before. New: `cash/ledger/MoneySight`, `MarketBills.mayEach`; `docs/modules/platform/vitesse.md`. Next free: T203, D312, V181, Y-16.
- **Review of the ten steps (account2, 26/12/2026): branch `fix/private-voice-in-download` (cut from `chore/the-proof`: merge it last).** One fault corrected: « Mes données » gave the gérant the voices marked « Message privé », without a trace (PA11, `TakeoutTest`). No migration, no decision. Next free: T203, D312, V181, Y-16.
- **T202 (26/12/2026), the proof: done, branch `chore/the-proof` (cut from `feature/leave-and-support`).** The month of T199 has two parts more (`contracts`, `leaving`) and lines in the others: `docs/product/INVENTED-MONTH.md`; 22 totals equal to `analyse.py`. `deploy/real/test/prove-restore.sh` played with V180: `docs/REAL-SERVER.md` §1. Speed: `docs/modules/platform/vitesse.md`. The older stories played again on the last version: no fault (26, the speed of the old pages, was replaced by `SpeedTest` and `speed.spec.ts`; two lines of 30 and 42 were made to follow T42 and T41). No decision, no migration. **Next: nothing without an order of the owner**; they read `docs/product/TRY-BY-HAND.md`, merge T198 to T202 in order. Next free: T203, D312, V181, Y-16.
- **T201 (26/12/2026), the company leaves with its data, and the support: done, branch `feature/leave-and-support` (cut from `feature/margin-per-price`).** Document `docs/modules/platform/partir-et-support.md`; decision D311, V180, question Y-15. **A new table must be written in `backend/src/main/resources/takeout/lists.txt`** (its sheet, or why it stays), and a new first word of address in `SupportPlaces`; a test says so. Nothing is deleted. Next free: T203, D312, V181, Y-16.
- **T39 (26/12/2026), margin per price: done, branch `feature/margin-per-price` (cut from `feature/given-against-laid`).** Document `docs/modules/market/marge-par-prix.md`; decision D310, no migration, page `/couts/marge`. The price above the client's is now said when a contract is marked signed. Left: the main contractor (T26), our teams per price (T139). Next free: T203, D311, V180, Y-15.
- **T41 (26/12/2026), given against laid, and the fuel: done, branch `feature/given-against-laid` (cut from `feature/contract-models`).** Document `docs/modules/stock/donne-et-pose.md`; decision D309, migration V179, question Y-14, control `FUEL_GAP`, page « Gasoil ». Left: writing a loan between two subcontractors in one act, the material of our own teams (W-07), a count before the payment. Next free: T203, D310, V180, Y-15.
- **T179 (26/12/2026), contract models: done, branch `feature/contract-models` (cut from `feature/remind-by-letter`).** Document `docs/modules/subcontract/modele-de-contrat.md`; decision D308, migration V178, question Y-13, control `SUB_TEXT_HOLES`. `letter/LetterFill` is now `common/TextFill`. Left: the lawyer reads the four texts (T180 waits for them); no model for an avenant, a purchase or a hire. Next free: T203, D309, V179, Y-14.
- **T191 (26/12/2026), « Relancer »: done, branch `feature/remind-by-letter` (cut from `feature/what-is-missing-before`).** Document `docs/modules/letter/relancer.md`; decision D307, migration V177, question Y-12. New: `letter/Remind*`, `market/LateBills`, `subcontract/LateWorks`, front `remind.component.ts`. Left: a person must read the four Arabic texts. Next free: T203, D308, V178, Y-13.
- **T42 (26/12/2026), what is missing, before: done, branch `feature/what-is-missing-before` (cut from `fix/invented-month-faults`).** Document `docs/modules/period/ce-qui-manque.md`; decision D306; no migration. New: `subcontract/ContractReady`, `common/DayWords` and `shared/day-words.ts` (« vendredi 8 janvier, dans 13 jours », use them), five controls. Left: nothing. Next free: T203, D307, V177, Y-12.
- **T200 (26/12/2026), the faults of the invented month: done, branch `fix/invented-month-faults` (cut from `feature/invented-month`).** Table F1 to F8 in `docs/product/INVENTED-MONTH.md`; decision D305; no migration. Three new controls (`BILL_ABOVE_SITE`, `SUB_OVER`, `SUB_ABOVE_SITE`: reason above 20 %). New files `cash/ledger/ReversedPair`, `cash/operation/ClientDue`, `stock/SitePlaces`; test `scenario/MonthFaultsTest` (8 of its 9 tests failed on the old code). The month played again: 58 lines, 0 fault, 19 of 19 totals equal to `analyse.py`. Left: `SpeedTest` read `/api/blockers/export` in 2.3 s once, when three test runs shared the machine; alone it passes: measure it again in T202. Next: T42. Next free: T203, D306, V177, Y-12.
- **T199 (26/12/2026), one invented month: done, branch `feature/invented-month` (cut from `chore/everything-together`).** Document `docs/product/INVENTED-MONTH.md`; program `frontend/e2e/stories/199-invented-month.mjs` with `clock.sh` (server and database live on the day of the story) and `month/` (the Excel and the comparison). 59 lines, 38 mistakes, eight faults found. 17 of 19 totals equal to `analyse.py`; the two others are fault F1. Changed outside the tests: one line of `tools/controle/analyse.py` (it stopped on an empty list). No migration, no decision. Next: T200 corrects F1 to F6 and F8. Next free: T203, D305, V177, Y-12.
- **T198 (26/12/2026), everything together on `main`: done, branch `chore/everything-together` (cut from `main` after PR 285).** Document `docs/core/EVERYTHING-TOGETHER.md`: 1,613 server tests, 699 website tests, all tools, a database of V166 with eight companies updated to V176 without one line changed (`e2e/stories/upgrade.mjs`), every page opened on it, twelve stories played again. No fault of the product. No migration, no decision. **Order of the owner of 26/12/2026: ten steps, T198, T199, T200, T42, T191, T179, T41, T39, T201, T202, each branch cut from the one before; no pull request, no merge.** Next free: T203, D305, V177, Y-12.
- **T197 (26/12/2026), voice first: done, branch `fix/voice-first` (cut from `feature/trial-kit`: merge it after the ten branches) and, in `hydra_v0`, branch `claude/project-thread-3mh7yj` (after the server).** Decision D304, migration V176, question Y-11. (1) The delay no longer deletes the voice of a souci still open, of a refusal still discussed or not corrected, of a request open or contested; it counts from the end of the thing: `hydra_old_answers` in V176 is the only place that says so, and a new use of `answer_voice` is kept for ever until it is written there. The number shown before choosing counts them; a deleted sound says « Son supprimé ». (2) A sound that cannot move: three tries, then one a day, told once to the gérant. (3) « Dire » is the main button of « À écouter » and the largest of the phone app; the WhatsApp share of the phone is off (`HYDRA_SHARE_IN`, one word for the manifest and the code), the web share stays. (4) « L'essai » counts by door (TR13). (5) `ROAD-2.md`: step 36 = T180, T195 waits. (6) `wrong-person/*.txt` stay in LF, and `docs/core/TESTS-ON-A-PC.md` says how to run every class on a PC. The clocks no longer run under a test (`hydra.jobs=false` in the test properties). Played: `docs/product/SCENARIOS-2.md` « Voice first », 23 lines; the role sheets did not change. Server: 1,613 tests in 263 classes, 0 failure, 1 passes over itself (`ControleExcelDumpTest`, a tool that needs a real Excel file, so its class proves nothing); no class ran zero. Front 699, phone app 137, its tools 20. **Not tried**: a real phone, its real « Partager » list, Windows itself, a storage broken for days. **Waits on the owner**: the lawyer (Y-11 and how long a voice is kept). Next free: T198, D305, V177, Y-12.
- **T189 (25/12/2026), the trial kit: done, branch `feature/trial-kit` (cut from `feature/material-clock`).** Document `docs/modules/trial/spec.md`, decision D303, migration V175. « L'essai » (`/essai`): six numbers of one chantier with limits the company changes, never by person. « Un souci sur cette page ? » on every page, a word or a voice; the gérant answers in `/soucis`; the text for the support has no figure and no known name. Seven sheets of one page (`/fiches-de-role`), three also in Arabic (a draft). 34 lines played (`docs/product/SCENARIOS-2.md`, step 28), four faults corrected; one was older: the filter « À servir par moi » failed since `feature/speed-budget`. **The ten steps ordered on 25/12/2026 are finished.** Merge order: T182, T188, T187, T185, T183, T184, T186, T177, T178, T189; then hydra_v0 `claude/project-thread-3mh7yj`. **Next free: V176, D304, T197, question Y-11.** Left for people: a person who never saw HYDRA with the sheet alone, DP-27, reading the Arabic, a real phone; « Un souci ? » is not in the phone app.
- **T178 (25/12/2026), the clock of material: done, branch `feature/material-clock` (cut from `feature/contract-facts`).** Document `docs/modules/subcontract/horloge-du-materiel.md`, decision D302, migration V174, question Y-10. `MaterialClock` is the only calculation of « who waits for whom »: the request, the contract and « À faire » read it. Days late on us are proposed with the sheets, a person adds them. 33 lines played (`docs/product/SCENARIOS-2.md`, step 31). **Next free: V175, D303, T197, Y-11.**
- **T177 (25/12/2026), the facts of the contract: done, branch `feature/contract-facts` (cut from `feature/sounds-in-storage`).** Document `docs/modules/subcontract/contrat-faits.md`, decision D301, migration V173, questions Y-07 to Y-09. What the paper says is typed once, read by a second person when it moves money, frozen by the signature; it gives the days left, the day of payment on every page (`SubDues`) and the late amount, which is only proposed. A contract without answers keeps the same account. 38 lines played (`docs/product/SCENARIOS-2.md`, step 30). Left: the clock of material (T178) reads « Préavis » and « Si nous sommes en retard »; a lawyer for Y-09. **Next free: V174, D302, T197, Y-10.**
- **T186 (25/12/2026), the sounds in files and « Message privé »: done, branch `feature/sounds-in-storage` (cut from `feature/push-notice`).** Document `docs/modules/field/sons-gardes.md`, decision D300, migration V172. The old sounds move alone after the update (20 a minute for a company), only when the storage lasts (`HYDRA_STORAGE_PERSISTENT=true`, already in `deploy/real/compose.yml`). `prove-restore.sh` was run here with Docker: ALL PROVED. The delay is empty = never; the lawyer answers Y-05 first. Next free: V173, D301, T197. Next step: T177.
- **T184 (25/12/2026), « Prévenu tout de suite »: done, branch `feature/push-notice` (cut from `feature/say-offline`) and, in `hydra_v0`, branch `claude/project-thread-3mh7yj`.** Document `docs/modules/platform/prevenu.md`, decision D299, migration V171. A notice in the browser in less than a minute, without name, amount or chantier; the phone app says « Le bureau vous a répondu » itself. Off until each person says yes. A new server makes its key alone; on a server installed before, add the line `HYDRA_PUSH_KEY=` with the answer of `openssl rand -hex 24` to `hydra.env`: without it nothing leaves and the page says so. Merge the server first. Left: the real services (Google, Mozilla, Microsoft, Apple) and real phones; the three open questions of the document. Next free: V172, D300, T197. Next step: T186.
- **T183 (25/12/2026), « Dire » in the phone app without network: done, branch `feature/say-offline` (cut from `feature/fast-listener`) and, in `hydra_v0`, branch `claude/project-thread-3mh7yj` (holds its pull requests 7 and 8).** Document `docs/modules/field/dire-telephone.md`, decision D298, migration V169. V170 is the list of costs, found slow by the run of all the server tests (35 seconds with hundreds of companies in the database, now 0,05). Merge the server first. The real outbox of the app sent 20 voices to the real server (`docs/product/SCENARIOS-2.md`); the Android file builds. Left: a real phone (share of WhatsApp, microphone, sending in the background). Next free: V170, D299, T197. Next step: T184.
- **T185 (25/12/2026), ten voices in ten minutes: done, branch `feature/fast-listener` (cut from `feature/speed-budget`).** Document `docs/modules/field/ecouter-vite.md`, decision D297, migration V168. Ten prepared messages were treated in the real application without going back to the list: 14 seconds for the machine (`docs/product/SCENARIOS-2.md`); the time of a real person is left for the owner. Left: a lawyer's answer about private numbers, the real WhatsApp. Next free: V169, D298, T197. Next step: T183.
- **T187 (25/12/2026), speed with limits that CI refuses to pass: done, branch `feature/speed-budget` (cut from `feature/wrong-person`).** Document `docs/modules/platform/vitesse.md`, decision D296, migration V167. `SpeedTest` reads every page as four roles in a company of 90,000 records (about 2 minutes 30 in CI); `e2e/speed.spec.ts` opens the sign-in and the home page as a cheap phone; `tools/speed/speed.py` refuses a PrimeNG piece without its colours; the first download may weigh 495 kB. The home page of a chef de chantier went from 70 s to under 2 s, the first download from 679 to 484 kB. Played: `frontend/e2e/stories/26-fast.mjs`. Left: a real cheap phone and the real server. Next free: V168, D297, T197. Next: T185.
- **T188 (25/12/2026), every address tried by the wrong person: done, branch `feature/wrong-person` (cut from `feature/voice-full-day`).** Document `docs/modules/platform/mauvaise-personne.md`, decision D295, no migration. `WrongPersonTest` plays every address of the server with a record of another company, another chantier, each ready role and nobody; a new table without a company, or a door that opens to another role, fails the test. Eleven faults corrected, listed there. Played in the real application: `frontend/e2e/stories/27-wrong-person.mjs`, results in `SCENARIOS-2.md`. Left: T80 (the owner's list); an outside security check before the tenth company, which this does not replace. Next free: V167, D296, T197. Next: T187.

- **Road step 21 (claude, 2026-12-25)** — T182, D294, no migration, branch `feature/voice-full-day`, cut from `main` `5ea515ac`. First of ten branches, each cut from the one before (order: T182, T188, T187, T185, T183, T184, T186, T177, T178, T189): merge them in this order. No pull request was asked. One day from a WhatsApp voice to the bank, 35 lines played in the real application (`docs/product/SCENARIOS-2.md`), five faults corrected: the dossier now starts with the voice; « Rouvrir » a finished message; a sign-in that ends no longer empties the page; the payment of a subcontractor says what waits for a decision; numbers without « .000 ». `domutils` 4.1.2 through `beasties` 0.5.7 (0 alert of npm). Left: a real WhatsApp file and the share menu on a real Android phone; `say.svg` and `danger.svg` go with the branch of T183 in `hydra_v0`. Next free: T197, D295, V167.
- **The next twenty steps (account2, 2026-12-25)** — T196, branch `docs/road-2`, cut from `feature/voice-inbox`, documents only. HYDRA lacks one real month, not modules: three steps are kept empty for what the trial finds. Block A (21 to 28) may start as soon as the owner gives the prompt of §8. T192 is not used. Next free: T197, D294, V167.
- **« À écouter » (account2, 2026-12-25)** — T176, D293, V166, branch `feature/voice-inbox`, cut from `docs/real-papers-voice-contracts`: one merge brings both. After the merge everybody signs in again once; then « Qui écoute ? » names one person. Left: try « Partager » of WhatsApp on a real Android phone (https, HYDRA installed); a message cannot be handed to a chosen person; the drawings `say.svg` and `danger.svg` are not in `hydra_v0` yet. Next free: see above.
- **Voice and contracts, a study (account2, 2026-12-25)** — T175, branch `docs/real-papers-voice-contracts`, documents only. Found: a real subcontract counts days from a message about material, and HYDRA keeps no start, days, penalty or notice of a subcontract. Proposed: « À écouter » first, then the facts of the contract, the clock, the models. Waits for the owner: yes or no to the order, five questions, lawyer. `private/` is now ignored by git: real names go there only.
- **Road step 20 (account2, 2026-12-25)** — T159, D292, branch `feature/whole-file`. « Le dossier »: the whole trace of a payment on one page and in one PDF with its papers, from any record; « À regarder ce mois » for the gérant. Left: the client's money received has no dossier; the PDF is not signed or sealed (lawyer first). CI of PR 282 found one fault: V161 wrote `stock_balance_org` again without its protection between companies; V165 puts it back. Next free: T175, D293, V166.
- **Road step 19 (account2, 2026-12-25)** — T158, D291, branch `feature/three-quantities`. Bordereau, done, due to the subcontractors and billed side by side; each gap in words, with the button that opens the draft. Left: nothing of the step; the gap is not repeated on the home page on purpose. Next free: T175, D292, V165.
- **Road step 18 (account2, 2026-12-25)** — T171, D290, V164, branch `feature/machines`. Machines: the year of each one, « En panne » to « Réparé », and the hours of a hired machine against its invoice. Pages `/engins`, card « Engin » on the invoice and the cash payment. Left: the same page in the phone app, maintenance plan, hour meter. Next free: T175, D291, V165.
- **Road step 17 (account2, 2026-12-25)** — T170, D289, branch `feature/workers-by-trade`. Hours of the sheets added up by trade and by article for one month, ours, lent and the subcontractors' apart. Page `/heures`, back `field/WorkforceQuery`, no table. Left: several chantiers on one page. Next free: T175, D290, V164.
- **Road step 16 (account2, 2026-12-25)** — T160, D288, V163, branch `feature/real-month`. The totals of the office Excel beside HYDRA on « Valider le mois »; each difference has a name; the most frequent ones are counted. Left: the real month itself (owner: O6, O9, backup), the five timed tasks. Next free: T175, D289, V164.
- **Road step 15 (account2, 2026-12-25)** — T169, D287, V162, branch `feature/releve-answer`, cut from `feature/in-his-hands`. He signs his statement or contests a line (S, D, P numbers of the PDF); a contested deduction waits for a decision and every page has the same figure. Left: his own access, signature on the screen. Next free: T175, D288, V163.
- **Road step 14 (account2, 2026-12-25)** — T144, D286, V161, branch `feature/in-his-hands`, cut from `feature/true-delivery`. « Chez qui ? »: given, returned, laid, explained; the gap is said on his account and before his payment. To make it work: tick « à compter » on the families, link the lines of the contracts to the articles, write the need of one unit. Left: loans between subcontractors, reusable material, « en route ». Next free: T175, D287, V162.
- **Road step 13 (account2, 2026-12-25)** — T143, D285, V160, branch `feature/true-delivery`, cut from `feature/lent-to-him`. On the paper, counted, refused; straight to a subcontractor; truck divided; signed by him alone = to confirm; gap to claim. The French words of the history for V158 and V159 were missing: also corrected on their own branches. Left: surprise count, drawn signature, our teams as holders. Next free: T175, D286, V161.
- **Road step 12 (account2, 2026-12-25)** — T168, D284, V159, branch `feature/lent-to-him`, cut from `feature/advance-repaid`. On a line of the sheet of the day: « notre engin, prêté à ST-A ». Hours and litres are proposed on his account with the price of his contract; one press links what the contract settles. Left: the phone app does not ask it yet (the sheet it changes keeps the loans). Next free: T175, D285, V160.
- **Road step 11 (account2, 2026-12-25)** — T167, D283, V158, branch `feature/advance-repaid`, cut from `fix/ten-steps-review`. The example gives 7 800 at once and 13 800 with 10 % of each situation, on every page. Default « en une fois »: no figure changes before somebody says another way. After the merge: open the contracts whose paper says otherwise, « Compte », « Changer la reprise ». Next free: T175, D284, V159.
- **The ten steps read again (account2, 2026-12-25)** — T174, D282, V157, branch `fix/ten-steps-review`, cut from `main` `45f7f5cc`. All tests of `main` were green. Corrected: several small payments without a named person passed under the limit of 30 days (DP-E); « À payer » took more than 50 seconds with 200 contracts and 2 000 invoices, now about 3, with the same figures to the millime; six rights had no French words; « Rôles » and the matrix are in the look of HYDRA and readable on a phone. Completed: a validated attachement or a clean delivery says « le travail est fait » by itself (DP-N). Left: « Relancer » (a letter to a client who has not paid), a circuit per contract (VA5), the first download (674 kB for a goal of 500), the lawyer's answers. Next free: T175, D283, V158.
- **After the ten merges (claude, 2026-12-25)** — PR 271 to 280 are merged. `PaperToInvoiceTest` failed once on `main`: it looked for the digits of an amount in the whole answer, and the hour held the same digits. A test that proves the absence of an amount reads the answer through `TestCompany.withoutMarks`. The product did not change. Next: step 11 (T167), after the owner's yes.
- **Road step 10 (claude, 2026-12-25)** — T166, D281, V156, branch `feature/law-papers`, cut from `feature/contract-supply`. Guarantee of a contract, « ses ouvriers sont payés » for each situation with its paper, five questions for the lawyer. Two controls that only warn. Left: the lawyer's answers. **Steps 1 to 10 are in review: pull requests 271 to 280, merged in this order.** Then step 11 (T167), from `main`. Next free: T174, D282, V157.
- **Road step 9 (claude, 2026-12-25)** — T165, D280, V155, branch `feature/contract-supply`, cut from `feature/company-start`. « Qui apporte quoi »: one table per contract, chantier or company, four ready models, frozen at the signature; an exit of stock proposes its decision and its price. Left: machines and drivers lent are counted in T168. Next free: T174, D281, V156.
- **Road step 8 (claude, 2026-12-25)** — T157, D279, V154, branch `feature/company-start`, cut from `feature/site-request`. « Mise en route »: six lines, state read in the records; one press for the size; the starting balance of a bank. Corrected: the page « Personnes » offers every role of the company (« Chef d'équipe » of step 5 could not be given there). Left: a watched try by a new person, the real backup. Next free: T174, D280, V155.
- **Road step 7 (claude, 2026-12-25)** — T164, D278, V153, branch `feature/site-request`, cut from `feature/circuit-by-size`. « J'ai besoin de… »: five kinds, HYDRA answers first, the request climbs by its value, ends as an exit, a transfer, an order, a day, a word or a refusal. Module `need/`, page `/besoins`. Works at once with HYDRA's own circuit; a size (step 6) writes the company's one. Left: sending from the phone app without a network; what each contract supplies (T165). Next free: T174, D279, V154.
- **Road step 6 (claude, 2026-12-25)** — T163, D277, V152, branch `feature/circuit-by-size`, cut from `feature/team-leader`. Who decides of an order: Petite, Moyenne, Structurée, then « Personnaliser » and « Essayer ». One pure class (`process/chain/ApprovalChain`) answers the engine and « Essayer ». After the merge, the gérant opens Entreprise, « Commandes » and chooses a size; before that nothing changes. Left: a circuit per chantier or per contract (VA5). Next free: T174, D278, V153.
- **Road step 5 (claude, 2026-12-25)** — T162, D276, V151, branch `feature/team-leader`, cut from `feature/to-pay`. Ready role « Chef d'équipe », teams on the tab « Équipe » of a chantier, one sheet of the day per team, « Responsables du chantier » with replacement. After the merge: give the role to a person, add them to the chantier with « Peut déposer des documents », then « Nouvelle équipe ». Left: the try by two people of a site (DP-27). Next free: T174, D277, V152.
- **Road step 4 (claude, 2026-12-25)** — T149, D275, V150, branch `feature/to-pay`, cut from `feature/ask-payment`. « À payer », « Tiers », « Prévision » and « Accueil » show one total, read from the view `payable`; `PayableTest` compares the four. New tab « On nous doit ». The total of « À payer » becomes higher than before for a company with subcontractors: their validated work without an invoice was missing. Left: « Relancer ». Next free: T174, D276, V151.
- **Road step 3 (claude, 2026-12-25)** — T156, D274, V149, branch `feature/ask-payment`, cut from `feature/subcontractor-invoice`. After the merge, the gérant opens Réglages, Entreprise, « Paiements » and chooses one of the three circuits; before that nothing changes. Two older tests changed because the rule changed (the total of 30 days now decides): `ApprovalLifeTest` pays the small amount first, `DecisionTest` uses a wider range. Left: a delivery or an attachement could say « le travail est fait » by itself.
- **Road step 2 (claude, 2026-12-24)** — T155, D273, V148, branch `feature/subcontractor-invoice`, cut from `fix/role-scope`. One debt: « À payer », « Tiers », the forecast and the account say the same figure, tested to the millime. After the merge, open « Accueil »: the line « Sous-traitant : facture à rattacher » lists the old invoices to class. Not done: the withholding (H-15, K-22 wait for the accountant).
- **Road step 1 (claude, 2026-12-24)** — T154, D271, D272, no migration, branch `fix/role-scope`. A role says which chantiers it sees; the gérant finds the company's own roles that see everything on « Rôles » (none was changed). « Today » comes from one place, `config/CompanyTimeZone`. The full story was played in the browser by thirteen people, same figures. Left, as ideas only: the matrix page still has its old look; the first download of the site is 673 kB for a goal of 500.
- **A site phone without news (claude, 2026-12-24)** — T146, V146, no decision. New line `PHONE_SILENT` in « À faire » and the morning e-mail, setting and mark in « Entreprise », « Connexion »; `/entreprise?onglet=…` opens a tab. Left: public holidays are not known; the app says nothing of what waits on the phone. Next free: T147, D266 (D265 is the material), V147.
- **Catalogue of materials, step C1 (account2, 2026-12-24)** — T136, D259, V145, branch `feature/item-catalogue-v145`, cut from `feature/supplier-quotes-v144`. Merge order: PR 252, PR 253, supplier quotes, then this one. Back `stock/catalogue/`, front `features/stock/catalogue/` (`items-admin.component.ts` is gone). New right `ITEM_WRITE`: the storekeeper no longer creates articles. Everybody signs in again once. Left: T137, T139; the owner's engineer reads the first families.
- **Supplier quotes, step 1 (account2, 2026-12-24)** — T135, D258, V144, branch `feature/supplier-quotes-v144`, cut from `feature/quotes-spec`. Merge order: PR 252, PR 253, then this one. Back `purchase/quote/`, front `features/stock/quote/`. Left: S2 (choice, reason, draft order, PDF); the buyer creates the missing articles since T136.
- **Twenty steps and the money of the subcontractor (account2, 2026-12-24)** — T153, T161, D269, branch `docs/design-plan`, documents only. Start at `docs/product/ROAD.md`: take the first step not done in your lane (A = money code; B = roles, circuits, site, stock). T148 is finished on `feature/paper-to-invoice` (V147, D268). Step 1 begins with the scope of a duplicated role, step 2 with the test that shows the debt counted twice. Two questions wait for a lawyer (§8 of the study).
- **Money plan written (account2, 2026-12-24)** — T173, `docs/core/MONEY-PLAN.md`, documents only. Found: a photographed invoice is filed and creates nothing; six gaps in §2. Approved the same day (D267). account2 takes T148 (paper to invoice, V146); T149 to T152 stay free in the order of §7. Next free task T153, next decision D268.
- **Design plan approved (account2, 2026-12-24)** — T172, D266, branch `docs/design-plan`, documents only. For the front: `docs/core/DESIGN-PLAN.md` wins over the other design documents, which were corrected. A new page in the menu needs a written reason (DP-02); the words of §6 are used in each page changed from now on. Left: words on the screens, `views` in the manifests, then the merges.
- **Supplier quotes, spec only (account2, 2026-12-24)** — T134, branch `feature/quotes-spec`, cut from `feature/excel-problems` (PR 253): merge that one first. The owner wants an AI reader later; D160 is **not** lifted yet (its point (e) asks where the data goes). Next: his answers, then S1.
- **The problems of Excel (account2, 2026-12-24)** — T132, branch `feature/excel-problems`: `ExcelProblemsTest` (14) and `docs/core/EXCEL-PROBLEMS.md`. No product code changed. Left: the owner chooses which of the gaps G1 to G7 to close; G1 is closed by T133 on the same branch (`cash/bank/BankTwinFinder`, `bank-twins.component.ts`); no file in common with PR 252 except `TASKS.md` and `docs/MAP.md`. Recommended next: G2, G3.
- **A subcontractor sees only his own company (account2, 2026-12-24)** — DP-23, branch `fix/subcontractor-sees-only-his`, no migration, no new decision. The page of an article, the member list and the persons of the circuits no longer name other companies; `OutsiderSeesNobodyElseTest` opens every address the role can read. Left: nothing.
- **Two last site pages (claude, 2026-12-24)** — T131, branch `claude/project-thread-1gu3ff`, front only. `ticket-detail` is cut in three (`ticket-photos`, `ticket-resolve`); `AskService.askWhy` takes `min` (letters the server wants) and `written` (a reason that could not be sent comes back). Left: `/terrain/:id` (one entry) keeps its old look, the office pages still have PrimeNG dialogs.
- **Old green pages in the common look (claude, 2026-12-24)** — T138 step 5, front only, no migration. `/stock`, « Espace Finance » and the approval page use the shared pieces: no gradient, no colour written in the page. `/stock` no longer adds metres to pieces (« qté totale »). 24 buttons that showed only a sign have a name, and `tools/guards` refuses a new one. Left: gradients of the process models, `start-process`, the timeline and the three password pages.
- **Tabs of Chantiers in three groups (claude, 2026-12-24)** — T138 step 4, front only, no migration. « Chaque jour », « Contrôler », « Client »: a `group` in each manifest, no address or right changes. A place with five pages or fewer for a person keeps one line of tabs (`ONE_LINE`, `core/modules/places.ts`), also in « Argent ».
- **Home with pictures (claude, 2026-12-24)** — T138 step 3, front only, no migration. `homeTiles` (`features/home/home-acts.ts`) gives four big buttons by right, the other acts in small under them; five lines, then « Voir tout ». `count` is now only for counting money: tests, prices, starting balances and lots have their own sign. New drawing: `public/pictures/` and its name in `picture.component.ts`.
- **A paper becomes something (account2, 2026-12-24)** — T148, D268, V147, branch `feature/paper-to-invoice`, cut from `main` `163934cf`. Needs no other branch; the plan itself (D266, D267, T173, T149 to T152) is on `docs/design-plan`. New right `PAPER_SEND`; everybody signs in again once. Back `field/PaperBecomes`, front `features/field/paper-choices.component.ts`. Left: the button in `hydra_v0`; T149 « À payer » with both sides. Merge after PR 266 (V146). Next free: see `docs/product/ROAD.md`, V148.
- **Shared pieces of the site (claude, 2026-12-24)** — T138 step 2, no migration. New `hydra-peek`, `hydra-bar`, `hydra-loading`; `quick` on the date, `remember` on the list. Used on the payment form (the server now says paid, in validation and net of the invoice: `OperationQuery.Invoice`), the forecast and the home page. Left: put them in the other pages when a page is changed for another reason.
- **An error stays on the screen (claude, 2026-12-24)** — T138 step 1, D261, branch `claude/project-thread-xhuu36`, front only, no migration. `shared/ui/messages.service.ts` answers every `MessageService.add`: no page changed. An error said while a `hydra-panel` is open is written inside it. New `hydra-alert`. What PrimeNG says to a screen reader is now French (`core/primeng-fr.ts`). Guards: one `<p-toast>`, no paid version of PrimeNG. Left: steps 2 to 5; titles « Erreur » that do not say which act failed. Numbers T138 and D261, because other branches hold those before.
- **The site on a phone (claude, 2026-12-24)** — T127, D254, branch `claude/project-thread-1gu3ff`, no migration. New shared piece `hydra-photos`; `NO_NETWORK` is written once in `api.interceptor`. Merged (PR #249).
- **Plan of the material, to read by the account that works on the front and the design (account2, 2026-12-24)** — branch `docs/material-plan`, documents only, no code. Start with `docs/modules/stock/suivi-ecrans.md`: screens to come, five missing shared pieces (first a quantity, then a line to check), ten rules proposed, files to leave. The quotes are now V144 and the catalogue V145 (§6). The material takes T143 to T145 and D265; next free: T146, D266.
- **Client page and own receipt (account2, 2026-12-24)** — T126, branch `fix/client-page-receipts`, no migration, no decision. The server says which side the page of a third party shows (`PartyMoneyQuery.receives`, `pays`; rule TI5 in `docs/modules/cash/tiers.md`); a cancelled operation and its reversal count on no side. The page of an operation shows the server's own refusal in place of « Valider » (`OperationQuery.Draft.otherMustPost`, `operation/draft-post.component.ts`). Tests: `PartyMoneyTest`, `SelfPostTest`, `party-detail.spec.ts`, `draft-post.spec.ts`. Left: nothing.

- **The full story (account2, 2026-12-24)** — T125, branch `chore/full-story`, no migration, no decision. Thirteen people, one per role, played one chantier on the real application, then `FullStoryTest` keeps it. Totals agree. Corrected: a receipt above the limit waited for nobody (`MONEY_CHECK` in `MyActionsSql`), « montant du marché n'est pas rempli » with a signed contract, the stock message. Board: the merged tasks said « review », corrected. Left: T126.

- **Models to press are in the repository (account2, 2026-12-24)** — branch `docs/interactive-pages`, documents only, no migration, no task number. The map of the modules, the style guide, the circuits and the comparison of screens were private pages: now in `docs/core/maquette/` (its README says which are approved). Left: the owner's seven decisions (T107), and PR 224 (T105) to put up to date with `main`.
- **Real mistakes (claude, 2026-12-24)** — T120, branch `fix/real-mistakes`, migration **V132**, D248, D249. Merge after PR 237 (V130) and PR 238 (V131). Next free: V133, D250, T121. A new check of the company is one line in `guard/Control`; a question with a reason is `AskService.askWhy`.

- **Closed month of an invoice (claude, 2026-12-24)** — T124, D253, branch `feature/closed-month-invoice`, No migration. Next free: V136, D254, T125.
- **Sign-in of a phone (claude, 2026-12-24)** — T128, D255, V136, branch `claude/project-thread-au2iw4`. Next, in the same series: entries and photos sent by the phone (`docs/modules/terrain-mobile.md` §0, SV2 to SV8, SV10). An address of the app is under `/api/mobile/`, opens with the token only, and is tested with `TestCompany.phone(…)`. 
- **The phone sends its entries and photos (claude, 2026-12-24)** — T129, D256, V137, after T128 (PR #250). How an entry comes in is now in `field/SiteEntryIntake`, its files in `field/SiteEntryFiles`; `SiteEntryService` keeps the decision. A changed field of the app: change `contract/mobile/examples` first, then copy it to `hydra_v0`. SV9 and SV11 are T130.
- **Money and team from the phone (claude, 2026-12-24)** — T130, D257, V138, same pull request as T129. The server is ready for steps 0 to 4 of the app; steps 5 to 9 wait for the test on site. Next free: V139, D258, T132.
- **Pictures, names and refusals for people who do not read (claude, 2026-12-24)** — T140, T141, D262, D263, V141, V142, after T130. Numbers T132 to T138, D258 to D261, V139 and V140 are used by other open branches: merge in the order of the migrations. A new picture or a new reason changes both repositories (the two specs say where).
- **Sign-in with a code (claude, 2026-12-24)** — T142, D264, V143, after T141. By default only the gérant has the right to make a code for somebody else (`USER_UPDATE`); a company gives it to another role. Next free: T143, D265, V144.

- **Facts to record before the real data (claude, 2026-12-24)** — T116 (V127, D243), branch `claude/project-thread-y2qf50`, on top of the branch of the seven trial steps: merge that one first. T106 step 1, T117 and T118 follow, one pull request each.

- **Every role before the trial (claude, 2026-12-24)** — T108, T110 to T115, T59, branch `claude/project-thread-qxx5pe`, migrations **V125, V126**, D236 to D242. Everybody signs in again after the merge.
  A price of the client leaves the server only through `ClientPrices`. The accepted quantity of the site is proposed by a button, never written by itself. Hours are a guide, never an expense.
  Left: cost of an hour of each trade (owner, `52` X-03), stock exits with an article, planned cost per article.

- **First conversation of the owner reviewed (account2, 2026-12-24)** — branch `docs/ideas-first-conversation`, on top of `docs/state-2026-12-23` (PR 230 first). Documents only: planning document 13, opinions, no new task. Left: the owner chooses; idea 3 (proven or deduced) goes into T89, idea 1 (the day of a site) is decided with T59.

- **State of all sessions (account2, 2026-12-23, evening)** — branch `docs/state-2026-12-23`, documents only: planning document 12, `FIELD-LESSONS` C11 and part F, tasks T105 to T108, the specifications of T106 and T107 brought from a local branch (`docs/ui-foundation`: its content is all here).
  Merged tasks said « review »: corrected. Left: the owner's yes for T106 step 1 and T89; T108 is free, one account on the money code.

- **No real name in the repository (claude, 2026-12-23)** — T109, D235, no migration. The Excel import reads its names from a private file on the server; without it only the `.xlsx` import stops, with a message. Same lines and ids as before. Never write a real name in a file, a branch, a commit or a pull request.
- **Money to claim (claude, 2026-12-23)** — T104, branch `feature/money-to-claim` on top of T95, migration **V124**, D234. Interest needs the acceptance date of the bills and a rate typed by the company; without them HYDRA says what is missing.
- **Register of letters (claude, 2026-12-23)** — T95, branch `feature/letter-register` on top of T94, migration **V123**, D233. A page that needs a letter opens `/courriers?modele=<code>`; it never writes a letter itself. Every PDF takes its letters from
  `common/PdfFonts`.
- **Contract delay and stops (claude, 2026-12-23)** — T94, branch `claude/project-thread-2zh6p5`, migration **V122**, D232 (V116 to V121 and D226 to D231 belong to two other branches: merge them first). Ask « when does this contract end » with `DelayClocks`, never from a
  stored date. « Must the buyer approve each subcontractor » = `mkt_contract_card.sub_approval` (no card = yes). New server tests can extend `support/ServerTest`. Questions with their defaults: `52` part V.
- **Checks before an action (claude, 2026-12-23)** — T96, T97, T103, branch `claude/project-thread-dh8c7b`, migrations **V119 to V121**, D229 to D231, on top of T98. A new « warn or block » is one line in `guard/Control`, never an `if` in a service:
  give the fact to `ControlGate`. Not done: PV typed by the chef de chantier (`52` W-02), staff of the tender who becomes a subcontractor. SG2 reads the contract card of T94.
- **Holder of a box (claude, 2026-12-23)** — T99, D224, no migration, on top of T98. `MyBoxDesk` checks « this box is mine » and « this thing belongs to this box », then calls the cash services. A line of « Accueil » or « Mes actions »
  opens with `actionTarget(action, can)`, which sends a holder without `CASH_READ` to « Ma caisse ». The demo's site manager has the role CONDUCTEUR: test rights with the real `CHEF_CHANTIER`.
- **Faults of the scenarios (claude, 2026-12-23)** — T98, migration **V115**, D220 to D223. The cost of a subcontractor is read in `cost_part` (kind `SUBCONTRACT`), never from his payments. Ask « is this day closed » with
  `hydra_month_closed`, never by reading `period_close` for one month. Not done: a contract signed does not count in « Engagé » before the work is accepted. `ChainTest.aStepThatMayNotBeOpened` looks for « 400 » in an answer
  that holds random ids: it can fail by chance.
- **Withholding (claude, 2026-12-23)** — T100 to T102, branch `claude/project-thread-2c0cxn` (contains T98, merge after it), migration **V116**, D226 to D228. `cash_movement.amount` stays the money that left the bank; what the third party is settled for is that plus
  `payment_withholding`: read `facture_balance` or `cost_part`, never sum payments. Figures wait for the accountant (`52` K-19 to K-24). Next: scenarios by role once the ten steps are coded.
- **Taxes of a purchase (claude, 2026-12-23)** — T93, branch `claude/project-thread-2c0cxn`, migration **V114**, D225. Read the taxes of a day with `PurchaseTaxes.on`; TVA and TTC of an
  invoice are written by `InvoiceTaxes` when the caller sends `taxes`. Not done: withholding of suppliers and FODEC in the cost, both wait for the accountant (`52` K-05, K-18).
- **Quick supplier (claude, 2026-12-23)** — T92, migration **V112**, D219, on top of T91. Ask « is it a supplier / a subcontractor » with `party.is_supplier` / `is_sub`, never `type`; `type` is the main role and decides « Sans facture ». Choose a supplier with
  `app-supplier-pick`. Buyers may create suppliers (owner's yes of 23/12/2026); the gérant can switch it off. Next: the seven scenario faults, then purchase taxes with the accountant.
- **Articles by hand (claude, 2026-12-23)** — T91, branch `claude/project-thread-2c0cxn`, migration **V111**, D218. A list that offers articles must skip `bordereau_article.stopped`; a sum of the market uses its `amount` (null for a provisional price).
  Purchase taxes and withholding wait for the seven scenario faults and the accountant.
- **T82 lists from Excel (claude, 2026-12-23)** — branch `feature/excel-suppliers-articles`, contains T81, T61, T87, T83, T79, T62, no migration, D215. Package `imports/`: a new kind of list is one class that implements `ListImport`. It only creates. Reading Excel or CSV is now `common/SheetRows`, comparing two names `common/WordMatch`. Not done: stock quantities, prices, filling an existing record.
- **T62 « Dossier de départ » (claude, 2026-12-23)** — branch `feature/site-start-file`, contains T81, T61, T87, T83, T79. Migration V108 (V107 is T88's), D214. `project/start/`: a new thing to ask of a chantier is one `StartItem`, its query and its line in `site-start-words.ts`. Not done: a mark on the list of chantiers.
- **Client money in the forecast (claude, 2026-12-23)** — T65, branch `feature/client-bills-forecast`, contains T85 and before. Migration **V110**, D217. A new kind of money to come is one `ExpectedMoney.Kind` in `MarketComing.all`. Left for the owner: the filing dates of the last bills (`52` U-04), or the forecast says « date inconnue ».
- **Rates with a start date (claude, 2026-12-23)** — T85, branch `feature/dated-rates`, contains T88 and T62. Migration **V109**, D216. A rate of the law is read with `TaxRates.on(changes, kind, day, start)`, never from `mkt_market.vat_rate` alone. Not done: rates of supplier invoices (typed on each invoice).
- **Life of a client bill (claude, 2026-12-23)** — T88, branch `feature/client-bill-life`, contains T79 and before. Migration **V107**, D213. T65 reads `MarketBills` (what is left on each bill, the real delay of the client).
  Left for the owner: type the filing dates of the last five bills already paid (`52` U-04, J-04), so that the delay is known.
- **« Someone else changed this » (claude, 2026-12-23)** — T79, branch `feature/changed-by-other` contains T81, T61, T87, T83, no migration, D212. `history/Editions`; to protect one more record: `docs/core/CHANGED-BY-OTHER.md` §4.
- **T83 « Historique » on every page (claude, 2026-12-23)** — branch `feature/history-everywhere`, contains T81 and T61. Migration V106, D211: merge T87 (V105) first. A new column or table of a record needs its French word in
  `backend/src/main/resources/timeline/words.txt`: `HistoryWordsTest` says which one is missing. Left: the bordereau, which has its own versions.
- **T61 the Monday report by e-mail (claude, 2026-12-23)** — branch `feature/monday-report`, contains T81: merge its pull request first. Migration V104, D209. Left: nothing in the code; the e-mail service, as for T81.
- **T81 the morning e-mail (claude, 2026-12-23)** — branch `claude/project-thread-3ahuvx`, migration V103, D208. New package `notice`; tests `NoticeTest`, `NoticeWordsTest`. No new right.
  Left for the owner: choose an e-mail service and the sending address (`HYDRA_MAIL_*`), then turn it on in « Entreprise », « E-mails ». Nothing was sent to a real person.
- **One identity for the article (claude, 2026-12-23)** — T87, branch `claude/project-thread-blotnx`, migration **V105**, D210, after PR 208 (V103) and PR 209 (V104). `project_article` + `article_id`; panel « Articles à confirmer »; a subcontract line may say its article.
  Read `docs/modules/project/identite-article.md` before joining anything on an article. Owner's go of 23/12/2026 covers T87, T79, T88, T85, T65, in this order (claude), and T81, T61, T83, T62, T82 (another thread).

- **Real site file and plan (account2, 2026-12-23)** — branch `docs/site-dossier-plan`, documents only: planning documents 10 and 11, tasks T89 and T90, 14 owner questions with defaults (`52` part U, O13). It replaces the branch `docs/system-order`.
  **For the other account:** the owner said on 23/12/2026 that the other account does the next work; account2 does not touch the money code meanwhile. The plan may change: read document 11 §10 first (what can start without an answer, and how to use a default). T87 is free, nobody has started it. Left for account2: nothing.
- **How it works together (account2, 2026-12-22)** — branch `docs/system-order`, contains PR #205, documents only: planning document 10, tasks T86 to T88. Left: the owner's yes for T86, then T87.
- **Vision and roadmap (account1, 2026-12-22)** — branch `claude/project-thread-y2qf50`, documents only: planning documents 8 and 9, tasks T79 to T85. T84 is written in `docs/modules/line/spec.md` (how phone, line, article and money work together, tables, rules LN1 to LN12). Left: the owner's yes for T79, T85 and T65 before the trial, and for the specification.
- **T24d, the alert only (account2, 2026-12-22)** — branch `feature/subcontract-advance-alert`, after #201. Migration **V102** (one word more in a check, no table). `AlertQuery.subAdvances` reads `AccountQuery.standings`,
  like the list; test `SubAdvanceAlertTest`. 
- **T86 the client bill (account2, 2026-12-23)** — branch `fix/client-bill-articles`, no migration, no new right. New `market/WorkDone`; `MarketQuery.Line` has `parts` and `gone`; tests `WorkDoneTest`, `MarketVersionTest`.
  Left: two names are never joined by HYDRA (T87); an avenant that also reprices old work cannot be typed; the row number T86 comes from planning document 10 (branch `docs/system-order`).
- **T1 the four old branches (account2, 2026-12-22)** — compared on GitHub with `main`. `feature/approval-rules` (PR #1, #2), `feature/ouvrages`, `chore/cleanup` (PR #3): no commit that `main` does not have, **close**.
  `feature/bordereau`: four commits that were never merged as they are, but its 15 files are all in `main` in a later version (PR #13 to #16), with every method and every test, **close**. O8 can delete the four.
- **T10 and T52 put in order (account2, 2026-12-22)** — branch `chore/review-docs-40-42`, documents only, after #200. Verdict in `docs/plan-metier/40-42-VERDICT.md`. T52 was already merged: only its line was old.
  Not free, checked one by one: **T41** waits for `52` I-02 to I-04 and for a fuel ledger nobody types yet; **T42** needs T26, T39 and T41; **T39** needs T26; **T26** the accountant (K-15, K-16); **T36** the owner (M-13);
  **T24d** the accountant (H-15) and the owner (H-11, H-14), except its alert; **T50**, **T51** the end of T22; **T59** the trial.
- **T78 Two groups (account2, 2026-12-22)** — branch `fix/owner-list-groups`, from `main` after #203. `insteadOf` in `DecisionQuery`, `others` in the page. Left: the lists of operations still say « Comptabilisé » for a reversed payment.
- **T77 Taking back a request (account2, 2026-12-22)** — branch `fix/take-back-request`, contains T68 to T76: merge #192 to #200 first. Rules RD1–RD8 in `docs/modules/process/reprendre-une-demande.md`.
  Two sessions built the design steps 2 to 5 the same evening. The version of #192 to #200 is kept; `feature/money-panel` and `feature/site-first-tab` are the second copy: **do not merge them**.

- **T76 the five pages of the site manager (account2, 2026-12-22)** — branch `feature/site-menu`, contains T68 to T75: merge #192 to #199 first. `core/modules/site-menu.ts` (`worksOnSite`, `navOf`), used by `shell` only.
  The owner had approved changing two tests of `places.spec.ts`; it was not needed: the places are unchanged, only the drawn menu is shorter. Limit: a company role with exactly the rights of a site manager is
  a site manager for HYDRA; give « STOCK_ADMIN » to a storekeeper who also writes field entries, or he finds Stock with « Ctrl K ».
- **T75 the list of the parties (account2, 2026-12-22)** — branch `feature/parties-list`, contains T67 to T74: merge #191 to #198 first. Back `cash/payable/PartyListQuery` (reads `facture_balance`, like « À payer »);
  front `cash/party/`. Left in Argent (T22): « Comptes » as the only page of balances (merge « Vue d'ensemble », Espace Finance, État des comptes; keep the addresses), one account, one operation (704 lines),
  « Comptages » and « Écarts » in panels, « C'est bien ça » in the line of the bank. Réglages is not started.
  **Still open among the « A » of `design-study-2026-12/3-PAGES.md` (before the trial)**: « C'est bien ça » in the line (Banque), several lines sent at once (« À payer »), the photo in the line (Saisies de
  terrain), « On nous doit » with fewer columns (Tableau de bord), the approval page in a panel. Merge the stack #191 to #199 before starting them.
- **T74 the list of the receptions (account2, 2026-12-22)** — branch `feature/receptions-list`, contains T67 to T73: merge #191 to #197 first. Back `purchase/ReceptionQuery`; front `stock/receptions`. The old list read
  a page as an array, so it showed nothing. Left in Achats and Stock (T22): the form and the page of a reception, « Mouvements », « Articles », « Emplacements », the 754 lines of `move-form`.
- **T73 the list of the chantiers (account2, 2026-12-22)** — branch `feature/sites-list`, contains T67 to T72: merge #191 to #196 first. Back `cash/dashboard/SiteListQuery` (same rules as `SiteStateQuery`, compared
  by `SiteListTest`); front `projects/sites` (list) and `projects/site-form` (the old window in steps, unchanged inside). Left in Chantiers (T22): « Bordereau » (split first), « Ouvrages », « Règles », one entry, one contract.
- **T72 the page of a chantier (account2, 2026-12-22)** — branch `feature/site-page`, contains T67 to T71: merge #191 to #195 first. Back `cash/dashboard/SiteStateQuery`; front `projects/site-page` and one file
  per tab, `cash/dashboard/site-state`. `project-detail` is gone. Left: the old look of « Ouvrages », « Bordereau » (split first) and « Règles » (T22).
- **T71 one form, « Où c'est allé », the chain (account2, 2026-12-22)** — branch `feature/operation-panel`, contains T67 to T70: merge #191 to #194 first. Back `cash/chain/`; front `core/services/operation-panel.service.ts`
  (`inPanel`, on the route), `cash/operation/operation-panel`, `operation-went`, `shared/chain/`, `shared/ui/chain`. No page had to change its links. Left: the chain on a reception, a ticket and a contract.
- **T70 one line of filters (account2, 2026-12-22)** — branch `feature/one-filter-line`, contains T67 to T69: merge #191, #192, #193 first. Front only: `shared/list/filter-bar`, `grid` (`cardOf`),
  `hydra-panel kind="sheet"`; on « À payer » the invoice number is under the supplier, so « Reste » is visible at 1280 px. The filters use native fields, no PrimeNG piece any more. A new list needs nothing; `card` on a column corrects its place on a phone. Left: the action bar for several lines
  (« Envoyer » on « À payer »), and the lists that still draw their own table (T22).
- **T69 deciding in the line (account2, 2026-12-22)** — branch `feature/approve-in-line`, contains T67 and T68: merge PR #191, then #192, first. Back `process/DecisionQuery`, `DecisionService`,
  `cash/decision/PaymentLooks`; front `shared/approval/`. The checks of the approval are unchanged; a row lock was added in `StepApproval` and `StepRefusal`: two clicks at the same moment opened
  the next step twice on a circuit of several visas. Also corrected: the approval pages said « approuvé » after a refusal of the server. Owner to confirm: the amount limit of the group
  (DL4). Left: the whole file in a side panel (« Voir » opens the page today).
- **T68 « Ma caisse » (account2, 2026-12-22)** — branch `feature/my-cash-box`, contains T67: merge PR #191 first. Back `field/MyBoxQuery`, `MyBoxController`, `holdsCashBox` in `/api/auth/me`; front
  `features/field/my-box*`, `boxHolderOnly` in `menu.ts`. The home button of T67 (« Photo d'une livraison ») now passes its `params`. Left for the owner: who holds a box without `CASH_READ` cannot say « Reçu » nor
  count it alone (the gérant does it today); opening this to the holder is a new right. The menu of five pages is still not built (T67).
- **T67 design study, step 1 (account2, 2026-12-22)** — branch `feature/design-step-1`, front only: no migration, no right changed. Menu narrowed by « Réduire » / « Ouvrir » (`side-nav`, `shell`);
  « Bon de caisse » above the four tiles (`cashTicketFor` in `home-acts.ts`, `shortcuts`); header number asked again on each page. Finance: the rule was already right for the role
  `FINANCE`, tests added; the demo « Responsable Financier » holds the role `CHEF_PROJET`, so it still sees « Nouvelle commande », as planned for a project manager.
  **Not done: five pages for the site manager.** « Ma caisse » has no page without `CASH_READ`, which this role does not have; no right tells a site manager from a storekeeper, who needs Stock;
  and two tests of `places.spec.ts` fix this menu (« Accueil, Chantiers, Stock », « loses no page »). The owner decides: a page « Ma caisse » for who holds a box, and which pages leave the menu.
  Also to decide: the header counts « Mes actions » only; to count every line of the home page the server must give that total. Seen, not changed: on a computer the button
  « Photo d'une livraison » opens the list without the form (`home.component.ts` does not pass `params`).
- **Payment source (claude, 2026-12-22)** — T57, D191, V101. HYDRA finds the document each payment pays; without one it proposes a reason in one click and never blocks. One share per month on the dashboard and in the Monday PDF.
  Spec: `docs/modules/cash/source-du-paiement.md`. The owner can change `52` F-11 (does a reason count, which target). Next: one month of real payments.
- **T58 Argent menu in three groups (claude, 2026-12-22)** — branch `feature/argent-menu`, front only. `TabInfo.group` in the manifests, `groupsOf` in `places.ts`, `shared/ui/tab-groups.component.ts`. No address, right or page changed. Left: merging the pages that show balances (« Vue d'ensemble », Espace Finance, État des comptes, Caisses), with T22.
- **T60 « Qui bloque quoi » (claude, 2026-12-22)** — branch `feature/qui-bloque-quoi`. Back `process/BlockersQuery`; `MyActionsSql` now compares with one row `me` instead of 40 parameters: add a new kind there once, it reaches the four pages. Front `features/process/blockers*`. No migration, no new right. « Mes actions » gains two delays (bank 2 days, refused request 7 days). Left: a view for project managers, after the trial.
- **T56 « Mes tickets, mon avance » (claude, 2026-12-22)** — branch `claude/project-thread-5vkpco`. Back `field/MyTicketsQuery` (in `/api/home`), two filters of `/api/field-entries`; front `features/home/tickets-card.component.ts`; test `field/MyTicketsTest`. No migration, no new right. Left: an advance of a person without a box (needs a sure link third party ↔ account).
- **Starting position (claude, 2026-12-22)** — T55, D190, V100. A subcontract or a client market already running is entered once, from its last paper; the account, the relevé, « Deux preuves »,
  the site check and the margin all start from it. Spec: `docs/modules/subcontract/situation-de-depart.md`. The owner can change `52` H-16 (costs before HYDRA). Next: T57 (payment source).
- **T54 real server (claude, 2026-12-22)** — branch `claude/project-thread-zz716a`, no migration. `deploy/real/` (command `hydra`, three containers, timers), guide and list of what waits for the server: `docs/REAL-SERVER.md`, D187 to D189. `deploy/real/test/prove-restore.sh` installs, saves, loses the server and gives everything back (also on GitHub, `real-server.yml`, only when `deploy/` or a migration changes). Small app change: `hydra.storage.persistent` removes the owner's red banner where the disk is saved. `JAVA_OPTS` removed from `render.yaml`: read by nobody, and its 512 MB would not fit the small test server. Left: everything that needs the server (§1 of the guide), after O11.
- **Ideas from videos and courses (claude, 2026-12-22)** — branch `claude/project-thread-udnp1t`, docs only: `docs/product/planning-2026-12-22/` documents 5 and 6, its README, T60 to T65. Nothing is approved: the owner still chooses the order and the three points at the end of document 6. Next: read document 6 after T14, then ask the owner. No app code, no migration, no new decision number.
- **T46 safety tests (account2, 2026-12-22)** — branch `chore/money-workflow-safety-tests` (after PR #160), tests only. `cash/PaymentLifeTest` (10), `process/ApprovalLifeTest` (7), shared helper `support/TestCompany` (one invented company + client of the page addresses: use it for new tests). Checked: three rules broken on purpose, three tests failed. Found, not corrected: giving a step to someone else answers « erreur technique » (500) when the caller is not a member of the chantier; a stopped request leaves its number on the payment (the author can still give it up). Next: T14, `CashService` first, one part = one pull request.
- **T14 split of `CashService`, part 4 of 4 (account2, 2026-12-22)** — branch `chore/split-cash-posting`, contains the parts before it: merge in order. 348 lines left (2,206 before). Code moved word for word into `cash/movement/`, same behaviour, no migration, no test modified; 247 money and approval tests pass on the final state. `CashService` is finished. Next: `ProcessService`.
- **Review role by role (account2, 2026-12-22)** — branch `docs/role-review`, documents only: `docs/product/planning-2026-12-22/7-ROLE-REVIEW.md`. Nothing is approved. To know before T56: the phone home page of the site manager has no direct « Bon de caisse » button, and this person has 30 pages. Next: the owner chooses among the ten ideas.
- **T53 lighter checks (account2, 2026-12-22)** — branch `chore/lighter-checks`, no app code. `.github/workflows/ci.yml`, `tools/checks/` (choice + test), `docs/core/CHECKS.md`. A push **without** a pull request runs nothing now: open the pull request first. Next: T14, `CashService` first.
- **New Prévision (T66, claude, 2026-12-22; reviewed and corrected by account2)** — PR #176, branch `claude/project-thread-b5p9kp`. New: `ForecastTrial` (pure), `POST /api/cash/insight/forecast/try` (reads only), `forecast-chart.component`. `ForecastQuery.assemble` is now used by the real forecast and by the trial. Corrected in review: the page says that the Excel is the real forecast during a trial; a reload drops a trial still being calculated; a compiled Python file removed and ignored. No migration.
- **Journal words (account2, 2026-12-22)** — branch `fix/journal-words`: `main` failed `AuditWordsTest` after #154 and #156 were merged together; French words added for `CASH_CURRENT_CREATED` and `USER_LEFT_WITH_MONEY`. Nothing left.
- **Planning of 22/12 organised (account2, 2026-12-22)** — branch `chore/planning-tasks`, `TASKS.md` only. Ideas of PR #162 checked and turned into T52–T59 and O10–O12. The split (T14) stays **before** real data: D184 was accepted by the merge of PR #160. Corrected point: the payment form already refuses a double send (its key, `OperationTest.aDoubleClick_paysOnce`).
- **Easy to change: plan, « where », « also » (account2, 2026-12-22)** — PR #160, no app code. `docs/core/EASY-TO-CHANGE.md`, `WHERE-TO-CHANGE.md`, `tools/where/`, `tools/hydra/` (`now`, `also`, `check`; written links in `links.json`), road above, stale statuses of T35, T37, T38 corrected. Database tests can run on the owner's PC again (Docker works; port 5432 is taken, use another). Next: T46.
- **T37 A6 a corrected bon (account2, 2026-12-22)** — branch `feature/voucher-paid-difference`, V96, D178. `cash/voucher/VoucherReplace`, « Refaire ce paiement ». Database tests on GitHub. Left of T37: A11, A12.
- **T40 client quantity checks (account2, 2026-12-22)** — no migration. `MarketChecks` (pure), `MarketQuery.site` (joins site and market keys), home line `MARKET_CHECK`,
  demo market `DemoMarcheScenario` (with `HYDRA_DEMO_MONEY`). Checked here: front build, 21 front tests, 10 calculation tests, 14 screenshots; the database tests
  run on GitHub (Docker does not start here). Left: tolerance 5 % to confirm (`52` J-05); subcontractor attachements are not compared yet.
- **T37 A11 a person who leaves with a box (account2, 2026-12-22)** — branch `feature/leaving-person`, no migration, D179. `cash/count/HeldMoney`, `user/DepartureService`, `leave-dialog`, home line `BOX_LEFT`. Database test `LeavingPersonTest` runs on GitHub.
- **T37 A9 one price per supplier (account2, 2026-12-22)** — branch `feature/one-price-per-supplier`, no migration, D172. The order form now asks supplier and prices
  (it did not), and says another known price. Editing a draft order: done on `feature/correct-draft-order` (no migration; database test `DraftOrderTest` on GitHub). Left: the « last price » of « À valoriser » (A8) can use `KnownPriceQuery` once both are merged.
- **T37 A12 paid by a partner (account2, 2026-12-22)** — branch `feature/paid-by-partner`, V97 (merge V96 first), D180. `cash/ledger/CurrentAccounts`; type CURRENT left out of every cash total. Database test `CurrentAccountTest` runs on GitHub. Left: profit distribution, accountant K-17.
- **T52 small corrections of the approvals (account2, 2026-12-22)** — branch `fix/approval-small-corrections`, no migration. `ProcessService` (same number of lines), `ApprovalPersonTest`: a clear message instead of « erreur technique » when a step is given by someone outside the chantier; only the author, the gérant or the chantier admin stops a request; two companies may use the same model key. 221 tests of money and approvals pass on a local database. Its check was red because of `main` (journal words, corrected by #165), not because of this change. Next: T53.
- **T49 one theme (account2, 2026-12-22)** — branch `feature/one-theme`, contains T14 and T48 before it. `_tokens.scss` (`$brand`), `core/theme.ts` without any number, `hydra-panel kind="window"`, `AskService`; the old sky blue of 32 files is now the brand. Replaced: bank account, current account, leaving person (windows); give up an operation, Contrôle import, company page (questions). Left: 35 files with `p-dialog` (T22, place by place); the drawing of the logo and two colours written in code keep their own blue. Owner to decide: `tools/guards/test_guards.py` says `primeng/dialog` has no replacement, no longer true; change this test to let the guard count it.
- **T48 trial (account2, 2026-12-22)** — branch `feature/own-request-page`, contains the parts of T14 before it. No migration. `process/ApprovalTrialTest` (2 tests, one seen failing without the change). Next: V0 with one real site needs the owner's answers (O5, O6, O12).
- **T14 split of `ProcessService`, part 5 of 5: approving and refusing a step (account2, 2026-12-22)** — branch `chore/split-process-decide`, contains the parts before it: merge in order. 557 lines left (3,334 before). Code moved word for word into `process/run/`, no migration, no test modified; 818 backend tests pass on the final state. T14 is finished. Next: T48.
- **T27 client market (account2, 2026-12-22)** — branch `feature/c5-client-decompte`, V91. Back `tn.hydra.market` (calculation `Decompte`, pure),
  front `features/market` (`/marches`, `/marches/:id`), spec and README in `docs/modules/market/`, D167 in `39`. Checked here: front build, 8 front tests,
  4 calculation tests (spec example to the millime); `MarketTest` (database) runs on GitHub Actions because Docker hung on this PC. Left: T40 quantity checks,
  rates of the tax withholdings to confirm (`52` K-02). Also fixed: T24, T24b, T24c, T25, T30, T31 marked done (merged 21/12).
- **T44 build tools (account2, 2026-12-22)** — nine `overrides`. Remove each one when Angular asks for a fixed version itself (`npm ls <name>`), not before.
- **Planning of 22/12 (claude, 2026-12-22)** — branch `claude/project-thread-uyqs7d`, docs only: `docs/product/planning-2026-12-22/README.md` (founder review, steps to one real site,
  hosting in Tunisia D185, market comparison). O7 (Frankfurt) then concerns the test server only. Left: the owner sends the message to the providers; the steps are proposals until they are tasks here.
  To settle: split of the two large classes after the trial (this study) or before (D184, PR #160).
- **T43 client debt and margin (account2, 2026-12-22)** — no migration. `market/MarketPosition`, `cash/dashboard/ClientMargin`; both dashboards, Excel, Monday PDF.
  Checked here: front build, 10 front tests, screenshots; `DashboardTest` runs on GitHub. Left: salaries and own machines are not costs yet, so the margin is too good.
- **T37 A8 second part: line on the home page, one price query (account2, 2026-12-22)** — branch `feature/to-price-home`, no migration, D183. `HomeQuery` (`TO_PRICE`), `ToPriceQuery.waiting`, `KnownPriceQuery.PRICES` read by both screens. Database tests run on GitHub only.
- **T37 A8 « À valoriser » (account2, 2026-12-22)** — V93 (merge V92, T35 S1, first), D171. Back `purchase/price/`, front `features/stock/price/`, tab of « Achats ».
  Checked here: build, front tests, screenshots; `ToPriceTest` (database) runs on GitHub. Left: A2, A6, A11, A12 of T37; a line on the home page.
- **Field lessons (account2, 2026-12-21)** — branch `chore/field-lessons-studies`, docs only. `docs/core/FIELD-LESSONS.md` rewritten in three parts
  (A cash and subcontractors, B invoices issued, C tenders), each lesson with its rule and the task that carries it; tasks T35, T36, T37 added;
  `52` K-10, K-11, M-12 added; `docs/MAP.md` line updated. Left: nothing; T35–T37 need a spec before code.
- **T35 S1 (account2, 2026-12-22)** — V92, next V93. Client address, « Pour facturer, il manque… », `AmountInWords` moved to `common/` (one import added in `VoucherPdfTest`).
  Merging two third parties keeps one whole address. Left: S2, after the accountant.
- **T35 spec (account2, 2026-12-22)** — branch `feature/invoices-issued-spec`, docs only: `docs/modules/sales/spec.md`, D170, `52` K-12 to K-14.
  Left: the accountant's answers, then S2. S1 (words function to `common/`, client address, missing mentions) needs no answer.

- **T37 A2 open advance before a payment (account2, 2026-12-22)** — branch `feature/advance-before-payment`, no migration, D175. Back `cash/batch/OpenAdvance`. Checked here: build,
  front tests, `OpenAdvanceTest`, screenshots; database tests on GitHub. Left of T37: A6, A11, A12.
- **T37 A4 second part: delivery number on tickets and bank payments (account2, 2026-12-22)** — branch `feature/delivery-number-everywhere`, V99 (merge after V96, V97, V98), D182. `cash/batch/TicketDeliveries`, `bank-create.component.ts`; rules BL7–BL9. Database tests run on GitHub only. Left: the number typed on the site phone.
- **T37 A4 delivery notes on a payment (account2, 2026-12-22)** — branch `feature/delivery-number-on-payment`, V94 (merge after V92 and V93), D173. `cash/operation/DeliveryRefs`,
  card « Bon pour paiement ». Left: tickets of a relevé de caisse and payments from a bank line carry no number yet.
- **T24c (claude, 2026-12-21)** — same branch and PR as T24b, V90, next V91, D166. « Pour qui ? »: `OperationService.Request.forPartyId` → `cash_movement.for_party_id`
  (checked: a payment, another party than the one paid, of the company; written on the draft); the money guard lets the party merge move it. The form gets the
  subcontractors from `GET /api/subcontracts/on-site` (now also `CASH_DRAFT`/`CASH_SUBMIT`). Subcontract side: `ChargeService.payments` / `handed`,
  `AccountQuery.handed` and `SubcontractHome` count posted payments made for him and not linked. Release: `PUT /api/subcontracts/{id}/reception` takes
  `basis` + `reference`; panel `features/subcontract/release-form.component.ts`. Tests `SubcontractPayForTest` (2), front +4 (177). Screenshots project files
  `sous-traitant-T24c/`. Left (T24d): RS on the bon, alert « Avance ST au-dessus du plafond », ST portal.

- **T38 S3 month close (account2, 2026-12-22)** — branch `feature/checks-month`, V98 (merge after V96 and V97), D181. `check/CheckMonth`, warning in `MonthChecks`, picture in `PeriodCloseService.close`. Checked here: build, front tests, screenshots; `CheckMonthTest` on GitHub. Left: the subcontractor's own paper (W-10, first half).
- **T38 S1 « Deux preuves » (account2, 2026-12-22)** — branch `feature/checks-base`, no migration. Page, two controls, Excel. `AccountQuery.standings` is the one source of the
  subcontractor list and of `ST_PAID`. S2 on `feature/checks-decisions` (V95): accept a gap with a reason, settings,
  two more controls, home line. Left: S3 (month close); owner to confirm 5 000 TND (two persons) and 1 000 TND (advances per person).
- **T38 spec of the controls engine (account2, 2026-12-22)** — branch `feature/controls-engine`, docs only: `docs/modules/check/spec.md`, D174. Next: S1 `feature/checks-base` (no migration), after V94 (T37 A4) is merged.
- **T24b (claude, 2026-12-21)** — branch `claude/project-thread-9tuxvw`, V89 (**V88 = T25, PR 130: merge it first**, else Flyway refuses V88 after V89), next V90, D165.
  Avenant: `AmendmentService` (`POST /api/subcontracts/{id}/amendments`, `SUBCONTRACT_VALIDATE`), tables `sub_amendment`, `sub_amendment_line`, column
  `sub_contract_line.amendment_id`; `AccountQuery.lines` adds the deltas; « Modifier le contrat » sends `lines: null` once validated. « Remis à »: field on
  `features/stock/move-form.component.ts` (endpoint `GET /api/subcontracts/on-site`, `STOCK_MOVE` or `SUBCONTRACT_READ`), found: `StockService.postMove` does not check that `partyId` is a party
  of the company (old, file at its size limit, to fix when it is split); exits not linked = `Account.handed`. Home: `SubcontractHome` → lines `SUB_ATTACHMENT`, `SUB_DECIDE` in `HomeQuery` and `home-lines.ts`.
  Shared editor `features/subcontract/lines-editor.component.ts`. Tests `SubcontractAmendmentTest` (2), `subcontract.spec.ts` (+3). Screenshots project files
  `sous-traitant-T24b/`. Left (T24c): « pour qui ? » on the payment form, alert « Avance ST au-dessus du plafond », retention release (réception définitive,
  bank guarantee), RS on the bon, ST portal.

- **T25 (claude, 2026-12-21)** — relevés de caisse and open advances, branch `claude/project-thread-0y9bl5`. V88 (T24 has V87, merged first),
  next V89. Spec `docs/modules/cash/caisse-chantier.md` (CB1–CB12), D164, question `52` F-10 (ticket cap 500 TND). Back `cash/batch/` (`BatchQuery`,
  `BatchService`, `BatchValidation`, `AdvanceQuery`, `BatchWords`, `BatchController`); tables `cash_batch`, `cash_batch_line`, `cash_batch_document`,
  `company_profile.cash_ticket_cap`; `money_flow` re-created (a ticket of a relevé is not a « to do »). Payment form: type of money « Avance à justifier »
  (`PaymentFacade` `moneyKind`). Field: a ticket in a relevé being prepared is decided by the relevé only (`SiteEntryService.decideInBatch`). Front
  `features/cash/batch/` (`/tresorerie/releves`, `/tresorerie/releves/:id`, `/tresorerie/avances`, under « Plus » of « Argent »). Tests `CashBatchTest` (5),
  `batch.spec.ts` (6). Screenshots in project files `caisse-T25/`. Left: setting screen for the cap (default used), « Mes actions » still lists each bon de caisse,
  phone app view of refused tickets (M0).
- **T24 (claude, 2026-12-21)** — subcontractor account, branch `claude/project-thread-9tuxvw`. V87, **next V89** (V88 is taken by T25, cash batch).
  Spec `docs/modules/subcontract/spec.md` (ST1–ST12), D163. Back `tn.hydra.subcontract` (`Account` pure calculation, `AccountQuery`, `ContractService`,
  `AttachmentService`, `ChargeService`, `ContractDetail`, `StatementPdf`, `SubcontractController`, `/api/subcontracts`); tables `sub_contract`, `sub_contract_line`,
  `sub_attachment`, `sub_attachment_line`, `sub_charge`; rights `SUBCONTRACT_READ/WRITE/VALIDATE`. Payments are read from `cash_movement` (party + chantier, same
  PAID / in circuit rule as V70), never written: « Faire le bon » opens the money form filled. Front `features/subcontract/` (`/sous-traitants`, tab 5 of « Achats »).
  Tests `SubcontractTest` (4), `subcontract.spec.ts` (7), front 170/170. Screenshots in project files `sous-traitant-T24/`. Left (T24b): « pour qui ? » on the money
  form itself, guarantee release after réception définitive, RS on the bon; questions `52` H-02 to H-07, H-11.

- **T31 (claude, 2026-12-21)** — 13-week forecast, branch `claude/project-thread-ipcqs4-forecast`, **stacked on PR #127 (T30): merge #127 first**.
  V86, next V87. Spec `docs/modules/cash/prevision-13-semaines.md` (PV1–PV10), D162. Back `cash/forecast/` (`ForecastQuery`, `ForecastItems`, `TaxCalendar`,
  `ForecastWords`, `ForecastController`); tables `cash_forecast_item`, `tax_calendar_item`; alerts `FORECAST_LOW` (A1) and `TAX_DUE` (A13) in `cash/alert/`;
  dashboard figure « Point bas sur 13 semaines » and a 13-week band in the Monday PDF; demo lines in `DemoArgentScenario.forecast()`. Front `features/cash/forecast/`
  (`/tresorerie/prevision`, tab « Prévision » of « Argent », `BANK_READ`). Tests `ForecastTest` (5), `forecast.spec.ts` (6). Screenshots in project files
  `prevision-T31/`. Left: client décomptes and their real delays (T27), forecast per account or chantier, public holidays; questions `52` K-09, N-06.

- **T30 (claude, 2026-12-20)** — dashboards, branch `claude/project-thread-ipcqs4`. V85, next V86. Spec `docs/modules/cash/tableaux-de-bord.md` (TB1–TB9), D161.
  Back `cash/dashboard/` (`CompanyDashboardQuery`, `SiteDashboardQuery`, `DashboardWords`, `MondayPdf`, `DashboardController`), `cash/insight/SiteMoney` (encaissé, payé,
  avancé from `money_flow`), new alert `SITE_CASH` (A12) in `cash/alert/`, `MyActionsService.biggest`. Front `features/cash/dashboard/`: `/tableau-de-bord` (2nd tab of
  « Accueil », `BANK_READ`), `/projects/:id/tableau` (button « Tableau de bord » on the chantier page). Tests `DashboardTest` (5), `dashboard.spec.ts` (7), front 157/157.
  Screenshots with the demo money in the PR and in project files `tableaux-de-bord-T30/`. Left: « On nous doit » and margin (T27), PDF by e-mail (`52` N-05). Next: T31.

- **T33 (claude, 2026-12-20)** — demo money, branch `claude/project-thread-wttndr`. New `config/demo/DemoArgentScenario.java`, on with
  `HYDRA_DEMO_MONEY=true` (set in the `screens` job of `ci.yml`): 2 bank accounts, 2 cash boxes, 5 third parties, receipts, transfers,
  payments with their visas (approved, waiting, refused), 3 invoices, a bank statement with 2 lines to explain, a cash count with a gap.
  All invented, all through the services, one transaction. Content: `docs/DEMO.md` « Money scenario ». No migration. Test
  `DemoArgentScenarioTest` (4). Off by default: posted money cannot be deleted, and `DemoScenarioRunnerTest` deletes the demo company.
  Left: stock and bordereau of the demo.

- **T47 guards (account2, 2026-12-22)** — branch `chore/guards-easy-to-change`. `tools/guards/` (guard + test), one step in the job `frontend`. Today: 7 two-way links, 4 controllers with SQL; the numbers only go down. When T49 wraps a PrimeNG piece, add it to `OWN` in `guards.py`. Next: `ProcessService` parts 2 to 5, then T48.
- **T34 (account2, 2026-12-20)** — review, branch `fix/screen-findings`. Done: new read-only address `GET /api/processes/templates/active` (`ProcessTemplateReader`, active models of my company and the shared ones, with steps) used by « Processus » and « Lancer un processus » for people without `PROCESS_ADMIN`; « Processus » rebuilt with `hydra-page`, list rows, cards (old `.scss` removed); h1 on Chantiers, Signalements, Contrôle Excel, Événements; Entreprise and Journal wrap on a phone; home « Argent » card hidden when it has nothing to show. `KNOWN` in `screens.spec.ts` is now empty: any problem fails the pull request. Tests: `ProcessTemplateReaderTest` (4), process tests 75/75, front 150/150, robot 3 people on the PC. Left: nothing for T34.

- 20/12/2026 — account2 — **Screen tests (T32)** on `chore/screen-tests-v2`: Playwright in `frontend/e2e/`, job `screens` in `ci.yml`, guide
  `docs/core/SCREEN-TESTS.md`. Pages are read from the menu. Pictures: run → « Artifacts » → `ecrans`. Next: T33 (money data for the demo).

Older notes: `docs/archive/handoff-notes-2026-12.md` (history, do not read it to know what to do).

- 20/12/2026 — claude — **UX review fixes (T31b)** on `claude/project-thread-vk1ja2`. V84, next V85. Screens: home « À surveiller » count for the gérant,
  Argent tabs (À payer, Où va l'argent, État des comptes first), `hydra-date-input` everywhere a date is typed, `hydra-grid` `totals` and `selectable`,
  filters folded on a phone, photo first in a field entry, BC form on a phone. Screenshots outside the repo (project files `revue-ux-2026-12-20/apres-corrections/`).
  Left: Arabic/RTL, labels of Entreprise and mouvements forms, server totals on « Où va l'argent » lines. Next: T30.

- 20/12/2026 — account2 — **Accounts and alerts (T29)** on `feature/m2-accounts-alerts`, on top of T28: merge T28 first. V83, next V84. Spec `docs/modules/cash/etat-comptes-alertes.md`.
  Back `cash/alert/`, front `features/cash/state/`, home card « À surveiller », cash limit in the payment form (`OperationPreview`). D159. Seen by hand at 1280 and 375 px with invented data.
  Left: public holidays, e-mail, alerts per chantier (T30), forecast (T31). The default limits wait for the answers to `52`. Next: T30.
- 20/12/2026 — account2 — **Money tree (T28)** on `feature/m1-money-tree`. V82, next V83. Spec `docs/modules/cash/ou-va-argent.md`.
  Done: package `tn.hydra.cash.insight`, screen `frontend/src/app/features/cash/flow/`, `shared/list/tree-grid.component.ts`, tests `MoneyTreeTest`, `FlowTreeTest`, `flow.spec.ts`.
  The page is under « Plus » of Argent, with a card on « Vue d'ensemble »: the old test `shell.spec.ts` fixes the direct tabs; a direct tab needs the owner's word.
  D158. Seen by hand at 1280 and 375 px with invented data. Left: weeks. Then T29.
- 20/12/2026 — account2 — **Invoice against delivery (T23)** on `feature/c1-invoice-match`, on top of the T21 branch: merge T21 first. V81, next V82. Package `tn.hydra.purchase.match`,
  `features/stock/invoice/`. « Rapprochement », the invoice form and the invoice page are rebuilt; `hydra-grid` has a second value per column and cards on a phone (all lists). D157.
  Left: credit notes, conversion of units, editing a draft. Next: T28.
- 20/12/2026 — account2 — **One money form (T21)** on `feature/front-v2-money-form`, from `main`. V80, package `tn.hydra.cash.operation`, `features/cash/operation/`,
  `shared/forms/`. Deleted: `movement-form`, `pay-invoice-dialog`, `money-kind-select`. Rules T31–T33, D156. Left: no button to create a third party inside the form
  (the message sends to « Tiers »); `POST /api/payables/{id}/pay` has no screen any more, kept for its tests. Next: T23.
- 20/12/2026 — account2 — **Home page (T19)** on `feature/front-v2-home`, from `main`. `GET /api/home` (package `tn.hydra.home`), new `features/home/`, default
  views in the menu links, kinds `CASH_TO_FIX` and `ORDER_TO_FIX` in « Mes actions », filter « Livraison attendue » on Commandes. Rules: D155 (`39`), `docs/core/FRONT-V2.md` §4.
  No migration. Left for later: cancel a refused payment (T21: today its line leaves after a new payment or 30 days), a refused field entry has no line, the other default
  views of `FRONT-COMPONENTS.md` §4 (T22). Next: T21.
- 20/12/2026 — account2 — **New front, base (T18)** on `feature/front-v2-shell`, on top of T11: merge #111, #112, #113 first, in this order. Menu in six
  places (`core/modules/places.ts`, one `tab` per page in the manifests), tokens, font, `shared/ui`, « Ctrl K », login, phone bar, colour check
  (`tools/colors/`). Addresses unchanged. What differs from the plan and why: `docs/core/FRONT-V2.md` §3 « Built in T18 ». Left for later: the old pages
  keep their look, also « mot de passe oublié » and « première connexion »; `buildMenu` is kept only because its tests are. Next: T19.
- 20/12/2026 — account2 — **Angular and PrimeNG 21 (T11)** on `chore/angular-upgrade`, on top of T17: merge T17 first. One commit per major version.
  Theme and icon packages went **back** to their last free versions (`docs/core/FRONT-V2.md` §6). CI uses Node 22 and now runs the front unit
  tests. No change of look or behaviour meant. After a `git pull`: `npm ci` in `frontend`. Known: 11 icon names in the code exist in no version of the icon
  package and show nothing (older; repaired in T18). Next: T18.
- 20/12/2026 — account2 — **Money V1.10, gaps before the trial month (T17)** on `feature/v1-10-before-trial`, on top of PR #111: merge #111 first.
  Migration V79, next V80. Rules T27–T30 of `docs/modules/tresorerie.md`, choices D154. New: `BankGroupFinder`, `BankUnseenQuery`, `BalanceVisibility`,
  page `/tresorerie/non-vues`. Two old test classes changed as approved (they closed the current month): `MonthReviewTest`, `MoneyGuardsTest`. Next: T11.
- 20/12/2026 — account2 — **Study « see the money »** on `docs/money-visibility`, on top of `docs/one-chain-approved` (one PR for both). Documents
  only. New: docs `50` and `51` in `docs/plan-metier/`, mock-up `docs/core/maquette/argent.html`, D153 approved by the owner, tasks T28 to T31.
  Left: the answers to `51`, before the spec of T28. Next code step is still T17.
- 20/12/2026 — account2 — **Study « one chain »**, D152 approved by the owner, on `docs/one-chain-approved`. Documents only. PR #110 was merged
  into `fix/access-matrix` after that branch had reached `main`, so this branch brings the study to `main`.
  New: doc `49` in `docs/plan-metier/`, D152, tasks T23 to T27. Checked in the code: invoice validation does not compare with the
  delivery (T23). Real figures stay outside the repository, with the owner. Next code step is still T17.
- 18/12/2026 — account2 — **One right per job (T16, S0)** on `fix/access-matrix`, on top of PR #108: merge #107, #108, then this one.
  Table and tests: `docs/core/ACCESS-MATRIX.md` §2 and §3. Migration V78, next V79. New: `PurchaseOrderAccess`, `SessionRules`, `AccessMatrixTest`,
  `app.routes.spec.ts`. Every money list uses `hydra_sees_money`. After the update everyone signs in again. Left: own box of the chef de
  chantier (T21), password asked again and second factor (SE-03, SE-04). Next: T17.
- 18/12/2026 — account2 — **Plan of the new front and of the access rights** on `docs/design-v2-plan`, on top of PR #107: merge #107 first.
  Documents only. New: `docs/core/FRONT-V2.md`, `ACCESS-MATRIX.md`, `FRONT-COMPONENTS.md`, `maquette/v2.html`, `docs/modules/cash/QUI-FAIT-FOI.md`.
  Rights tried as each role; the exact list is private until T16 is done (the repository is public). Nothing is fixed yet (T16). Money review of the owner checked in the code (T17).
- 18/12/2026 — account2 — **V1.9 step 1 « Bon pour paiement » coded** on `feature/v1-9-bon-paiement`. Rules T23–T26 of
  `docs/modules/tresorerie.md`, choices D150. Migration V77, next V78. New: `cash/voucher/`, front `features/cash/voucher/`, library
  OpenPDF. Tried by hand with invented data (steps 16 to 18). Step 2 (short form, last values proposed, two warnings on the
  month) starts after the merge. Known, older: the 3 `AppComponent` unit tests fail (no `MessageService` in the test).
- 18/12/2026 — account2 — **File-size check (T13)** on `chore/size-guard`, on top of PR #98: merge #98 first. New: `tools/size/size.py`
  (+ its tests), run inside the `frontend` check because only `backend` and `frontend` are required to merge. The reference is the
  base branch, so there is no list of exceptions. Not covered: module boundaries (MOD-02, MOD-05), method length.
- 18/12/2026 — account2 — **Documents put in order** on `chore/docs-one-path` (documents only, no code). One start (`AGENTS.md`), one
  folder per module (`docs/modules/`), one page of rules (`docs/rules/README.md`), old reports in `docs/archive/`. Conflicts solved:
  `39` §9.3, D149. Not touched: `docs/AI-RULES.md`. Left for the owner: O9.
- 18/12/2026 — account2 — **V1.8 « Saisies de terrain » coded** on `feature/v1-8-field-entries`, on top of PR #96: merge #95, #96, then
  this one. Fiche `docs/modules/saisies-terrain.md`, choices D148 (`39` §9.3). Migration V76, next V77. New: `field/`, front
  `features/field/`, route `/terrain`. Tried by hand with invented data. After the update, people must sign in again.
  Next in T12: one real project run beside Excel for a month (needs the owner, task O6 first).
- 18/12/2026 — account2 — **V1.7 « Coûts par lot » coded** on `feature/v1-7-couts-par-lot`, on top of PR #95: merge #95 first. Fiche
  `docs/modules/couts.md`, choices D147 (`39` §9.3). Migration V75, next V76. New: `cost/`, front `features/costs/`. Tried by hand
  (steps 1 to 7 of the fiche) with invented data. After the update, people must sign in again to get the new permissions.
- 18/12/2026 — account2 — **Hand test of the money screens** (steps 1 to 15 of `docs/modules/tresorerie.md` §12, invented data,
  empty local database) on `fix/money-screens-hand-test`. All 15 steps pass after the fixes. Main fixes: first login from `/login`,
  « Reçu » button missing, finance steps not sent to the treasurer (V74 `hydra_holds_role`), treasurer could not propose a RIB, sign of
  a transfer seen from the box that receives it, approval steps in French (V73), amounts with 3 decimals, menu as a drawer on a phone. Next migration V75.
  Left for the owner: a site manager with `CASH_READ` sees the bank account and its balance; a month can be closed before it ends.
- 27/12/2026 — account2 — **People and roles** on `fix/people-and-roles` (PR 329): each one gives and changes only inside their own rights,
  a role whose rights change asks for a new sign-in. New class `security/RightsCeiling`, rules in `docs/modules/user/README.md` §3. No migration.
  Left: the reasons of the incompatible roles in French (T321).
