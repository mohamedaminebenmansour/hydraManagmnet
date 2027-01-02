# Vérifier un morceau : one page for a stretch and all its articles (T379)

« Avancement », tab « À vérifier » (`/avancement?vue=verifier`), then `/morceau/:id`. For the conducteur, the métreur, the chef de projet, the gérant (`FIELD_CHECK` on the chantier).
It answers: the site says 30 m of trench; what do I count, in which articles, and is it right? Before: one page for each article, with its place, its quantity and its team. Now: two presses (« Vérifier », « Accepter »).

| Rule | |
|---|---|
| VF1 | One stretch = one entry of the site with a place on a line. Entries without a place, and the marks of the rock (`rocher.md`), keep their own pages. |
| VF2 | The page shows the photos, the metres, the rock inside, and for each article three figures: **chantier, plan, accepté**. What is not known is « pas dit » or « pas connu », never 0. |
| VF3 | The articles are those of the last time on the same step of this line; else of another line of the chantier, without the pipe (another diameter is another article). The first time a person chooses them. |
| VF4 | « Cet article paie »: the trench (rock included), pipe, sand, backfill. The quantity comes from this choice and the unit of the article (m or m³), with the sizes of the company or of the subcontract (`quantites.md`). The formula is shown. |
| VF5 | Proposed: the figure of the site when it gave one in the unit of the article; else the plan. Metres already counted for the same article are taken away, with who counted them. All counted: nothing can be accepted. |
| VF6 | The office may correct the place, a quantity, the articles, the team. More than 5 % of difference with the site, in metres or quantity: control `SITE_STRETCH`, a reason by default, chosen by the company. The three figures and the reason stay. |
| VF7 | Who sent it does not accept it (`SITE_SELF`, chosen by the company; the gérant may). Checked by the server. |
| VF8 | Who did the work is asked once when the chantier has a subcontractor, then proposed again and said so. An article that is not in the contract of this team counts for our team, and the page says it. |
| VF9 | All the articles are accepted together, or none. « Annuler tout ce morceau » takes them all back, with a reason. A signed paper does not change. Nothing is erased. |
| VF10 | An entry with a place on a line opens here at once, from « Saisies », « Mes actions » or a link (T436). « Voir la saisie » goes back to the entry itself: its kind, its history. |
| VF11 | Two or more **simple** stretches go together in one press. Simple: a photo; the articles and the team are already known on this step of this line; the site and the plan say the same; nothing is already counted there; no control speaks; no remark written by the site; not a correction; not sent by who reads. The others stay apart, each with the word that says why. 12 at most in one press. |
| VF12 | The press waits until each photo was on the screen. A photo that does not open leaves its stretch apart. A person may leave one out. |
| VF13 | The server reads each one again with its line held. A figure that is no longer the one shown: this stretch is not accepted, the others are. Each keeps its own decision, with its name and its figures (`lin_check`), and goes back alone. |

- `SITE_TWICE` (the same quantity the same day) no longer speaks between two stretches that are not at the same place: 6 m here and 6 m further on are a normal day.
- Each article becomes an ordinary accepted entry: the attachement, the décompte, the cost and the reports read it as before. The entries added by the office point to the one of the site (`site_entry.beside_id`) and keep its author; the phone shows only what was sent from the phone.
- A correction sent by the site replaces the articles of the first one.
- **The rock has one door only**: measured, then answered by the client (`../place/rocher.md`), then paid as each contract says (T401). Here it is shown with its metres, and the trench is counted whole. Its metres and m³ stay in `lin_check.measures`.

Code: `place/StretchMath` (pure), `place/StretchChecks` (reads), `place/StretchDecision` (writes), `place/StretchGroup` (several, `/group`), `place/StretchController` (`/api/places/stretches`), tables `lin_check`, `lin_check_article` (V233). Screen: `features/place/stretch-list.component.ts`, `stretch-group.component.ts`, `stretch-check.component.ts`, `stretch.api.ts`.
Tests: `StretchCheckTest`, `stretch-check.spec.ts`, `stretch-group.spec.ts`, robots `frontend/e2e/stories/379-check-a-stretch.mjs` and `436-stretches-together.mjs`.
Not done: steps deduced from another step (a pipe laid means a trench dug) are not proposed.
