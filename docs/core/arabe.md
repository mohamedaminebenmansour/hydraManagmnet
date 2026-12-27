# Words in Arabic on the pages of the site (T230)

Who gains: the team leader, the chief of site and the storekeeper who read Arabic faster than French.

| Rule | What it says |
|---|---|
| AR1 | The Arabic word is written **under** the French one. The French word never goes away: the office and the site speak about the same button. |
| AR2 | Off by default. One press: the round with the initials, top right, then « Mots en arabe العربية ». The same press takes it away. |
| AR3 | The choice belongs to the device (`hydra.arabe` in the browser), not to the account: a phone lent to another person is changed in one press. |
| AR4 | A word that is not in the list stays in French only. HYDRA never translates alone (D160). |
| AR5 | The page keeps its direction, from left to right: numbers, amounts and tables do not move. |
| AR6 | A screen reader keeps the French name: the Arabic word is hidden from it. |
| AR7 | What people write (names, articles, notes) and long sentences are not translated. |

**To correct or add a word**: one line in `frontend/src/app/core/arabic-words.ts`, the French word written exactly as on the button. Nothing else.
**Before it is announced to the teams, the list must be read by a person who reads Arabic and works on a site**: nobody has done it yet.

Code: `core/arabic.service.ts` (the choice; the list is loaded only when asked), `shared/ui/arabic.component.ts` (`<hydra-ar [of]="label" />`), used by the title of a page and of
a panel, buttons, tabs, the menus, states, labels of fields, photos, the home tiles, « Nos gens », people and machines of « Fiche du jour », « J'ai besoin de… ».
Tests: `core/arabic.spec.ts` (every word a site role presses is in the list).

Open: question P-03 of `docs/plan-metier/52` proposed Arabic *first* for the site. Here French stays first; the owner may still choose. The phone app is not changed. T248: the kinds of problem, the week, « Ma caisse » and the stops
are in the list too. A word written by the company (its own causes, its own trades) stays in French, and so do the choices inside a drop-down list.
