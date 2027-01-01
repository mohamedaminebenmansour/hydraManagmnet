# « Ce que nous utilisons » : parts of HYDRA on or off (T411)

**For whom:** the gérant (right `ORG_SETTINGS`). **Page:** `/entreprise/modules`, opened from « Entreprise » and « Mise en route ». No new line in the menu.
**Why:** a small company that only follows its chantiers should not see forty pages. MOD-04 of `docs/core/MODULE-RULES.md`.

## The twelve parts
Terrain · Signalements · Engins · Essais · Courriers et papiers · Marchés clients · Sous-traitants · Achats et factures · Stock · Argent · Coûts · Ancien Excel de caisse.
Always there: chantiers, people and rights, documents, suppliers and subcontractors as names, circuits, history.
`HydraModule` holds the words and the addresses; the table `module_part` (V235) holds the rights, the kinds of « À faire » and the checks of each part. One list, read by SQL and by Java.

## Rules
| | Rule |
|---|---|
| MO1 | No row in `org_module` = on. A company that says nothing keeps everything |
| MO2 | Off: its rights leave **everybody**, the gérant too. So its pages leave the menu, and the server refuses each of its addresses with 403 `MODULE_OFF` and its name in French |. Two addresses are shared with other parts and stay open, by the rights that are left: the names of the articles (an order without « Stock ») and the page of a chantier (without its money when « Argent » is off). The browser reads the parts put aside in `offModules`: `partGuard` closes a page that a right of another part also opens
| MO3 | Off deletes nothing, stops no circuit, changes no amount. On again: all is where it was, nobody signs in again |
| MO4 | Off: its lines leave « À faire », the morning e-mail and « Qui bloque quoi » |
| MO5 | A check (« Contrôles ») that asks for something of a part that is off says nothing, or nobody could answer it. The choice of the company stays and comes back with the part |
| MO6 | The phone follows the rights. An entry written before and sent after is answered `retry` / `MODULE_OFF`: it stays on the phone and leaves when the part is back. The photo of an entry that already arrived is always taken |
| MO7 | Before « off », the page says what is lost and how many lines wait. Each change is in the history with its person |
| MO8 | A new right belongs to a part or to the base: `ModuleTest` refuses a right that nobody placed |

## Good to know
- The answer is asked at each call, never kept in memory: a change is true at once on every server.
- `organization.off_rights` is written by a trigger from `org_module`. `hydra_has_permission` and `hydra_sees_project` are asked for each line of long lists: they find the answer on one row, and stay `plpgsql … cost 1000`: written again in plain SQL they made every list ten times slower (`SpeedTest` found it).
- A money check is never lost by mistake: only the checks named in `module_part` are silent, `ModuleTest` names one.
- Turning « Argent » off while payments wait is allowed: the page says how many wait.

## Proof
`ModuleTest` (each part alone), `modules.spec.ts`, and the story `frontend/e2e/stories/411-only-what-we-use.mjs`: every page is opened with each part off in its turn, and none asks a closed door.
