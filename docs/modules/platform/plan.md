# Page « Plan » (`platform`, tab of « Accueil »)

_T105. Spec, 23/12/2026, compared with `main` on 24/12/2026. Not accepted yet, and not before the real month (T12). No code before the owner says yes (`docs/product/MODULE-SPEC-TEMPLATE.md`).
Picture of the idea, with invented content: `docs/core/maquette/carte-modules.html`._

> **To decide first (24/12/2026):** « Qui bloque quoi » (T60, `docs/modules/process/qui-bloque.md`) and « Tableau de bord » already show what waits
> in the company and what is late. The Plan must not become a third list of the same things: it adds only the links between modules and the
> place where a flow stops. After the real month, ask the gérant if they missed this. If not, do not build it.

## 1. Purpose
The gérant and the direction see the whole company from a distance, on one screen:
- the article of the bordereau at the centre;
- every module around it, with what waits in each;
- how the modules are tied, directly by the article or indirectly through a document or money;
- where a document stops on its way (BC → BL → facture → paiement, attachement → décompte → encaissement).

Today they open six places and add the counts in their head. The « Plan » answers « where is it stuck, and why does that matter to the rest? ».
Lifecycle phase: execution and closing (`docs/product/VISION.md` §3). It reads; it never writes a business record.

## 2. Today (before HYDRA)
- « À faire » on Accueil lists what waits for **me**. « Qui bloque quoi » shows what waits in the **company**, person by person. Nothing shows how one waiting item blocks another (a BL not received blocks the invoice, which blocks the payment).
- Field lessons: the gaps are between records, not inside them (`core/FIELD-LESSONS.md` D1). Studies D and E (`plan-metier/53`, `54`) show documents stopping between two modules, with nobody seeing the chain.
- No sample file: the page has no data of its own.

## 3. Roles and routines
| Role | Daily | Weekly | Monthly |
|---|---|---|---|
| Gérant (`OWNER`) | Opens the Plan, follows the reddest module | Plays « Vente » and « Achat » to see where money waits | Before « Valider le mois »: no module with a late count |
| Direction | Same, for the chantiers in its scope | — | — |
| Chef de projet | Plan of **his** chantiers (filter) | Before the client meeting | — |

Add the lines to `docs/core/ROLES-ROUTINES.md` when the spec is accepted.

## 4. Permissions
| Permission | Libellé FR | Default roles |
|---|---|---|
| `PLAN_READ` | Voir le plan de l'entreprise | `OWNER`, `DIRECTION`, `CHEF_PROJET` |

The permission opens the page. **Every count still obeys the right of its module and the scope of the person** (F5): a module the person cannot open shows its name in grey, with no number and no link.

## 5. Records (data)
**No new table.** Two pieces:

1. **The map, written in code** (`frontend/src/app/features/plan/plan.map.ts`), versioned with the code:
   - `axes`: article, lieu, temps, contrat, tiers;
   - `nodes`: one per module manifest (`code` of `*.manifest.ts`), with its ring (1 = uses the article, 2 = supports the others) and its place on the circle;
   - `links`: `{from, to, kind: 'DIRECT' | 'INDIRECT', label}`. The label is a verb, for example « facture la livraison » or « paie »;
   - `flows`: ordered steps, each `{node, words, countCode}`, where `countCode` is an existing line code of `HomeQuery`.
2. **The live counts**, read at each opening by `GET /api/plan`. Nothing is stored.

```
{ nodes: [ { code: "purchase", allowed: true, waiting: 7, late: 2, oldest: "2026-12-02", target: "/stock/commandes?f=..." } ],
  flows: [ { code: "buy", steps: [ { countCode: "PURCHASE_ORDER", waiting: 3, late: 1 } ] } ],
  gaps:  [ { code: "check", open: 4 } ],
  scope: { projects: ["..."] } }
```

## 6. Business rules
- **PL1 — Same number as elsewhere.** A count on the Plan comes from the query that already gives it: `HomeQuery` lines read **for the company**, not for me; `CheckQuery` for open gaps; `AlertQuery` for alerts. The Plan never computes a count of its own. Test: each count equals the count on its own page.
  - Example: Achats shows 7 waiting, 2 late. The list « Commandes » with the same filter also shows 7.
- **PL2 — One count = one click.** Every number opens the module's list, already filtered (`target`), as « À faire » does.
- **PL3 — Rights first.** A module without the right: grey, no number, no link. A chantier out of scope is not counted (F5).
- **PL4 — Colour by urgency, not by size.**
  - Red only when `late > 0`, meaning past its due date.
  - Brown when items are waiting but none is late.
  - Calm ink when nothing waits.
  - A big count that is not late is never red.
- **PL5 — Every module is on the map.** A test reads every `*.manifest.ts` and fails if a module has no node, or a node has no manifest. The map can never lie by omission.
- **PL6 — Workflow step counts.** In a played flow, each step shows its `countCode` count. The step with the most late items is marked « bloque ici ». Ties go to the step that comes first.
- **PL7 — Motion is decoration.** The moving dot and the drawing of the route are off under `prefers-reduced-motion`. All information is there without motion.
- **PL9 — The map of a module is read from the code, not drawn by hand.**
  - States come from the status enums of the records, and gates from the rules that exist: `ApprovalRuleService` templates, `Check` classes, `MatchRule`, freeze triggers, `DocumentNumbering`. Each comes with its mode for this company.
  - A test fails when a status has no place on the module map, or the map names a status that does not exist.
  - The words (« Brouillon », « Validé »…) come from the same French words file as the history (T83).
- **PL10 — A gate tells its real mode.** The same control can block in one company and only warn in another (purchase match rule, Deux preuves at month close). The map shows this company's mode, and its date of last change.
- **PL11 — Proposed, not built.** A gate that the field studies propose and that is not built (for example « ST gate » R-54-07) is not drawn for the company. It exists only in the documents (open question 2).
- **PL12 — Depth stops at the list.** Two levels only: the company, then a module. The next click opens the real list or record page, never a third map.
- **PL8 — Filter by chantier.** One filter (all, or one or several chantiers) changes every count. It is remembered per person, like the other lists.

## 7. Controls (soft)
| Control | What it checks | Mode | Message FR |
|---|---|---|---|
| Map complete | PL5, at build | BLOCK (test) | — |
| Old count | data older than 5 minutes (tab left open) | INFO | « Chiffres d'il y a X min — Actualiser » |

## 8. Screens
**Entry:** Accueil, last tab « Plan » (`Aujourd'hui · À faire · Tableau de bord · Qui bloque quoi · Demandes et circuits · Plan`), for those who have `PLAN_READ`. Also `Ctrl K` « plan ».

**Computer (≥ 900 px):** the map takes about 60 % of the width, and a side panel takes the rest.
- **Map:** the article at the centre, then the axes, then ring 1, then ring 2. Each module is a pill with its name and, if something waits, a badge with the count (red if late).
- **Panel**, when a module is clicked:
  - what it does, in one line;
  - waiting and late counts, each a link (PL2);
  - its direct and indirect links, as chips that move the focus;
  - the flows that pass through it.
- **Flow bar** above the map: « Vente », « Achat », « Sous-traitant », « Caisse » and others. Playing one draws its route, dims the rest, and the panel lists the steps with their counts, with « bloque ici » on one (PL6).

**Phone (< 900 px):** no map, because a circle of pills cannot be read at 375 px. It becomes a list in three groups (uses the article / supports / flows). Each line shows the module, its counts and its links, and has the same panel as a bottom sheet. The flows become a vertical step list with counts. The same data drives both views.

**Keyboard and screen reader:** every pill is a button in a logical order (by ring, clockwise). The panel is an `aria-live` region. The map has a text equivalent: the list view, reachable by a « Vue liste » switch on the computer too.

**Second level, the map of a module (« Entrer »):** a button « Entrer dans Achats » in the panel, a double click on the pill, or Enter on it zooms into the module.
The circle gives way to the module's own map, with a path « Plan › Achats » to go back (Escape too). It shows:
- **its records as lanes**, one row each: BC, BL, Facture for Achats; Contrat, Attachement, Déductions, Paiement for Sous-traitants;
- **the states of each record** from left to right, each with its live count (PL1, PL2);
- **the validations between states**, drawn as gates. Each gate says:
  - its kind: visa (circuit), control (two proofs, W-xx), lock (frozen record), legal number;
  - its mode: `BLOCK`, `WARN` or `INFO`, read from the company settings, not from the map;
  - who acts.
  - Example: « Visa à partir de 5 000 TND, cumul 30 jours, par fournisseur et chantier — BLOCK — gérant ».
- **the links that leave the module**, drawn at the edge of the lane: Facture validée → « À payer » in Argent, BL → entrée de stock. A click on one enters the other module at that lane;
- **« Ce qui se passe »**, in the panel when a state or a gate is clicked:
  - the event written (`domain_event`);
  - the line in the history;
  - the number given;
  - what becomes frozen;
  - what other module now sees it.
- **the features of the module**, as a short list under the lanes. Each is a link to its page.

**Empty state:** a new company with nothing waiting shows « Tout est à jour » in the panel, with the map in calm ink.

Built with `shared/ui/` and the tokens (`FRONT-V2.md`). The SVG is drawn by the component, with no chart library.

## 9. Excel in / out
None. The counts already have their Excel on each module's list.

## 10. Events, alerts, links
- Publishes nothing. It reads `HomeQuery`, `CheckQuery`, `AlertQuery` and the manifests, and is read by no module.
- Later (not in this spec): the Monday report (T61) can add a small static picture of the Plan.

## 11. Steps
| # | Branch | Content | Migration | Tests |
|---|---|---|---|---|
| P1 | `feature/plan-map` | `plan.map.ts`, page with the map and panel **without counts**, list view, Accueil tab, `PLAN_READ` | V(next): permission + grants | PL5 manifest test; screen test computer + phone |
| P2 | `feature/plan-counts` | `GET /api/plan` (company counts from `HomeQuery` lines, `CheckQuery`, `AlertQuery`), badges, links, chantier filter | — | PL1 equality per count; PL3 rights (chef de chantier sees grey); PL8 |
| P3 | `feature/plan-flows` | Flows with step counts, « bloque ici », animation with reduced-motion off | — | PL6 example; PL7 |
| P4 | `feature/plan-module-maps` | Second level for the modules that have records with states: Achats, Marché client, Sous-traitants, Argent, Stock, Terrain, Clôtures, Deux preuves, Visas. `GET /api/plan/{module}` gives states, counts, gates with their mode | — | PL9 status ↔ map test per module; PL10 mode read from settings; PL12 |

## 12. Acceptance (French script for the owner)
1. Connectez-vous en gérant. Accueil → onglet « Plan ». L'article est au centre, tous les modules du menu sont sur le cercle.
2. Cliquez « Achats ». Le chiffre « en attente » est le même que dans Achats → Commandes avec le même filtre. Cliquez le chiffre : la liste s'ouvre filtrée.
3. Jouez « Achat ». Le trajet BC → BL → facture → paiement s'allume ; l'étape qui a le plus de retards dit « bloque ici ».
4. Filtrez un seul chantier : tous les chiffres changent.
5. Connectez-vous en chef de chantier : l'onglet « Plan » n'apparaît pas (ou, si on lui donne le droit, les modules qu'il ne voit pas sont gris sans chiffre).
6. Sur le téléphone : une liste en trois groupes, mêmes chiffres.
7. Avec « réduire les animations » du système : rien ne bouge, tout se lit.
8. Double-cliquez « Achats » : la carte d'Achats s'ouvre (BC, BL, Facture). Le portillon « Visa » dit le seuil et le mode de votre entreprise ; changez le seuil dans les réglages, la carte suit.
9. Cliquez « Facture validée » : « Ce qui se passe » dit le numéro donné, l'événement, ce qui est figé et que la facture apparaît dans Argent → À payer. Le lien vous y emmène.

## 13. Open questions
1. Qui doit voir le Plan : le gérant seul, ou aussi la direction et les chefs de projet (pour leurs chantiers) ?
2. Le Plan doit-il montrer ce qui n'est **pas encore construit** dans HYDRA (modules en projet), ou seulement ce qui existe ? Proposition : seulement ce qui existe ; le reste reste dans les documents.
3. Les retards : la date limite de chaque ligne vient-elle de la règle de visa (jours de l'étape) ? Pour les lignes sans date limite, faut-il un délai par défaut (par exemple 7 jours) ?
4. La carte d'un module doit-elle montrer aussi les champs obligatoires de chaque étape (ce qu'il faut remplir pour passer), ou seulement les états et les portillons ?
5. Faut-il le Plan dans le rapport du lundi (une image), ou seulement à l'écran ?
