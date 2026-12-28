# Design study, December 2026 — start here

22/12/2026, at the owner's request: how to make each page easy, modern and useful at first look, for each role.
**Proposals, not approved. Documents only, no application code.** Invented names and amounts.

| # | Document | Answers |
|---|---|---|
| 1 | [1-COMPONENTS.md](1-COMPONENTS.md) | Menu, tabs, list, filters, form, approval, figures, panel, messages, buttons, chain: today, research, choice |
| 2 | [2-ROLES.md](2-ROLES.md) | What each role sees first, touches, and in how many taps |
| 3 | [3-PAGES.md](3-PAGES.md) | Every page: its type, its first value, what changes, when |
| 4 | [4-ONE-TRUTH.md](4-ONE-TRUTH.md) | Where each fact is typed once, and where it is read; money from one place |
| 5 | [5-FOUNDATION.md](5-FOUNDATION.md) | Alerts, mistakes, details on hover, warning lights by role, order of work |
| 6 | [Model to try](../../core/maquette/etude-2026-12.html) | Three roles, to press, in French |
| 7 | [Style guide to press](../../core/maquette/guide-de-style.html), [our screens beside others](../../core/maquette/face-a-face/index.html) | The look to approve (seven decisions, T107), and why it feels uneven today |
| 8 | [6-DIRECTION.md](6-DIRECTION.md) | **The look chosen by the owner on 26/12/2026**: calm, dense for money tables; exact values, phone, test with three people, order of the pages |
| 9 | [7-DESIGN-DETAILS.md](7-DESIGN-DETAILS.md) | Every detail and when to use it: margins, layouts, menus, cards, dashboards, alerts, pop-ups, notices, icons; office and site app; what is wrong today, counted |
| 10 | [8-VIDEOS.md](8-VIDEOS.md) | Four videos the owner likes: cards, menus, notices, movement; what to take, what to leave |
| 11 | [9-MONEY-AND-SITE-APPS.md](9-MONEY-AND-SITE-APPS.md) | Professional money products, site apps, Flutter pieces, and what makes people love a work app |
| 12 | [10-WORKERS-TWO-MODES.md](10-WORKERS-TWO-MODES.md) | Site and management modes: where the idea can fail, touches and time for a subcontractor, questions for the lawyer |
| 13 | [11-ONE-PLAN.md](11-ONE-PLAN.md) | **Read first.** One plan for web and phone from eleven designs: same behaviour on three screens, why people use it or not, first month, order of work |
| 14 | [12-FIVE-REPORTS.md](12-FIVE-REPORTS.md) | Five reports received by the owner: almost empty; one real gap found in HYDRA (a grey button does not say why); real facts on four construction apps |

## In short

1. **The base is good.** One money form, one place for colours, shared lists. The problem is that old and new pages live together.
2. **Five types of page and eleven components are enough** for all of HYDRA. A page that needs something else is not clear yet.
3. **Modern means**: calm page, large numbers, one main button, the decision in the line, and an answer after each act.
4. **The largest win is the approval in the line**, then the button « Bon de caisse », then « Où c'est allé ».
5. **Two new pieces only**: the chain (`hydra-chain`) and a panel that does not block the list.

## Order proposed

One step = one task = one pull request. Nothing starts before PR #185, #183, #188 and #187 are merged.

| Step | Content | Risk |
|---|---|---|
| 1 | Menu that can be narrowed; site manager's « Bon de caisse » button and five pages; right main button for finance; the header number | Low, screen only |
| 2 | Approval in the line on Accueil and Mes actions, bulk with limits | Medium: the server checks stay as they are, and tests must prove it |
| 3 | One line of filters with « Filtres »; cards of four lines on a phone | Low, two shared files change all the lists |
| 4 | « + Opération » in a panel everywhere, « Où c'est allé », then the chain | Medium: one new read on the server |
| 5 | Page of a site opens on progress, money, problems | Medium: file to split first |
| 6 | The other pages, one place at a time (T22) | Low, long |

Step 1 is built (T67, branch `feature/design-step-1`); the five pages of the site manager came later (T76, branch `feature/site-menu`).
« Ma caisse » is built (T68, branch `feature/my-cash-box`), as a tab of « Accueil » for who holds a box.
Step 2 is built (T69, branch `feature/approve-in-line`).
Step 3 is built (T70, branch `feature/one-filter-line`).
Step 4 is built (T71, branch `feature/operation-panel`).
Step 5 is built (T72, branch `feature/site-page`).
Step 6 has started: Chantiers, the list (T73, branch `feature/sites-list`); Achats, the receptions (T74, branch `feature/receptions-list`);
Argent, the parties (T75, branch `feature/parties-list`). Left: see `TASKS.md`, handoff note of T75.

Steps 1 to 3 are worth doing before the trial. Steps 4 and 5 if there is time. Step 6 after.

## How to know it is good

- **Before step 2**, show the model to three people: the gérant, the finance person, a site manager. Ask them to do, not to give an opinion: « Validez ce paiement. »
- Measure time and errors, not taste. The five timed tasks of `docs/plan-metier/51`, part F, are ready.
- Keep a change only if the person does the task without help.

## Angular: what to use

HYDRA has Angular 21.2 and PrimeNG 21.1.

| Tool | Use in HYDRA |
|---|---|
| Signals and `OnPush` | Already the rule. Keep |
| `@defer` [A1] | Not used today. For charts, and for the content of a panel that opens on request. Not for what is visible first |
| `httpResource` [A2] | Good for new read-only pages: loading, error and value in one place. Not for money sending |
| Signal Forms [A3] | New in Angular 21. Try it on one small form; do not rewrite the money form |
| Angular Aria [A4] | Ready keyboard behaviour without a look: candidate to replace the 94 PrimeNG select fields, one at a time |
| CSS classes on entry and exit [A5] | Replace the old animation package |
| Animated change of page [A6] | No: it adds nothing to the work, and each person who refuses motion must be handled by hand |
| Endless lists | No: the server gives pages, and a total must be visible |

**PrimeNG warning**: the current installation page is for version 22 and asks for a **licence key** [A7]. Stay on 21 and do not upgrade without the owner's decision.
Each PrimeNG piece replaced by one of ours lowers this risk.

## Sources, and how far each was read

Read in full: NN/g [N1 tables](https://www.nngroup.com/articles/data-tables/), [N2 vertical menu](https://www.nngroup.com/articles/vertical-nav/),
[N3 icons](https://www.nngroup.com/articles/icon-usability/), [N4 windows](https://www.nngroup.com/articles/modal-nonmodal-dialog/),
[N5 dashboards](https://www.nngroup.com/articles/dashboards-preattentive/), [N6 empty states](https://www.nngroup.com/articles/empty-state-interface-design/),
[N7 loading](https://www.nngroup.com/articles/skeleton-screens/), [N9 touch size](https://www.nngroup.com/articles/touch-target-size/).
W3C [W2 no double entry](https://www.w3.org/WAI/WCAG22/Understanding/redundant-entry.html). Angular
[A1](https://angular.dev/guide/templates/defer), [A2](https://angular.dev/guide/signals/resource), [A3](https://angular.dev/guide/forms/signals/overview),
[A4](https://angular.dev/guide/aria/overview), [A5](https://angular.dev/guide/animations), [A6](https://angular.dev/guide/routing/route-transition-animations).
[A7 PrimeNG](https://primeng.dev/installation). These Angular pages do not say « stable » or « experimental » for A3 and A4: check before use.

Search summary only: Baymard [B1 active filters](https://baymard.com/blog/how-to-design-applied-filters), [B2 one column](https://baymard.com/blog/avoid-multi-column-forms) (online shops, not company software).
Ramp [R1](https://support.ramp.com/hc/en-us/articles/4417421399699-Transaction-reviews), [R2](https://agents.ramp.com/skills/ramp-approval-dashboard).
SAP [S1 menu](https://www.sap.com/design-system/dna-design/components/side-navigation), [S2 page types](https://www.sap.com/design-system/fiori-design-web/v1-154/page-types/floorplans/when-to-use-which-floorplan).
[D1 filled values, 58 studies](https://business.columbia.edu/faculty/research/when-and-why-defaults-influence-decisions-meta-analysis-default-effects) (decisions in general, not forms).
[L1 people who read little](https://www.microsoft.com/en-us/research/wp-content/uploads/2016/02/ToCHI2711_Medhi.pdf).
Agencies, opinion and not measurement: [G1 gloves](https://thisisglance.com/learning-centre/how-should-i-design-apps-for-construction-workers), [G2 field work](https://app-fabric.pages.dev/blog/2024-03-field-workforce-ux).

**Not found**: a study of small Tunisian construction companies, or of gloves, sun and one hand together. The trial is the only real answer.
