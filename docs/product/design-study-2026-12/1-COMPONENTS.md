# 1. The components, one by one

22/12/2026. **Proposals, not approved.** « Today » was checked in the code of `main` at `68fec68`. Letters like [N1] are the sources of the [README](README.md).
Existing rules stay: `docs/core/FRONT-V2.md` §5 (colours, icons, sizes) and `docs/core/FRONT-COMPONENTS.md` (catalogue).

## 1. Side menu

| | |
|---|---|
| Used by | Everybody, all day |
| Today | Six places at most, icon and word, 228 px. On a computer it cannot be closed. On a phone: bar at the bottom, then « Menu » |
| Problem | On a 1280 px laptop the menu takes 18 % of the width, and wide tables lose their last column |
| Research | Keep the menu visible at the left; do not hide it behind icons only; do not depend on the mouse passing over it [N2, N3]. A closed state chosen by the person is common in office software [S1] |

**Choice**
- Two states: **open** (228 px, word beside the icon) and **narrow** (84 px, small word **under** the icon).
- One button at the bottom of the menu: « Réduire », then « Ouvrir ». HYDRA remembers it on this computer.
- Never a thin line without words, never completely hidden on a computer, never opened by the mouse passing over it.
- The number « à faire » stays visible in both states.
- Phone: no change. The bar is under the thumb.

Where: `features/shell/side-nav.component.ts`, `shell.component.scss`. One signal, saved in the browser. `aria-expanded` on the button; no movement
when the computer asks for less motion.

## 2. Tabs of a place

| | |
|---|---|
| Today | One line of tabs. Argent had 17 pages behind 8 tabs and « Plus »; PR #188 puts them in three groups |
| Research | The same menu must not appear twice, in line and in column [N2] |

**Choice**: at most **seven tabs** in a line. Beyond that, groups named after the moment (« Chaque jour », « Contrôler », « Décider »). A tab shows a number only when
there is work in it. Never tabs inside tabs.

## 3. List

| | |
|---|---|
| Used by | Finance, buyer, storekeeper, project manager |
| Today | `hydra-grid` in 26 files. 34 files still write their own table (some are small and may stay) and 2 use the PrimeNG one |
| Problem | Three behaviours for the same click: some rows open a panel, most open a page, some open an old window |
| Research | A table serves four tasks: find, compare, look at one line, act on lines. Fixed titles and first column; at most one or two actions in the row; checkboxes with an action bar for several lines; details in a side panel that does not hide the neighbours [N1] |

**Choice**
- First column = the name a person says aloud (supplier, box, person), never a code.
- **Five to seven columns.** Two facts read together share one cell (`sub` exists for that).
- Amounts to the right, three decimals. Total of the filtered lines always visible at the bottom.
- Titles stay visible when scrolling, and the first column too when the table is wider than the screen.
- A click on the row opens the **side panel** (§8). The full page opens from the panel.
- One action in the row, the one of the moment: « Payer », « Valider », « Recevoir ».
- Several lines: a checkbox already exists, but it only adds amounts. Add the action bar: « 4 lignes, 3 250,000 TND · Valider · Exporter ».
- Phone: each row is a card of **four lines at most**: name and amount, state, date, site. Today « À payer » uses ten lines.
- No endless scroll: pages of 50, with the total. A person who controls money must know where the list ends.

## 4. Filters

| | |
|---|---|
| Today | Up to three rows of filters before the first line of data |
| Research | People must see which filters are active and remove each one without opening the filters again [B1]. Filters must be easy to find and quick [N1] |

**Choice**
- One line: **search · state buttons with numbers · « Filtres »**. The state buttons are the most used filter.
- « Filtres » opens the rest in a panel; on a phone it opens from the bottom, with « Voir 12 lignes » as its button.
- Active filters stay as small labels with a cross, and « Tout effacer ». This exists.
- The list opens on the person's work, never empty when lines exist. The message and « Tout afficher » exist (T45).
- The result changes at each choice; no « Appliquer » on a computer.
- The return button of the browser gives the same filters back. This exists: filters are in the address.

## 5. Form

| | |
|---|---|
| Used by | Everybody |
| Today | The money form is good: 5 pieces with search, values proposed with their origin. The stock movement form (754 lines of code) and the signalement form (473) are old |
| Research | One column makes fewer mistakes and fewer forgotten fields; two or three short fields that belong together may share a line [B2]. Forms of 10 to 15 fields frighten people [B2]. What was already given in the same process must not be asked again [W2]. A value already filled is strongly kept: a review of 58 studies found a large effect [D1] |

**Choice**
- **Five visible fields at most.** The rest is under « Plus d'options », with a word saying what is filled there.
- Order of the questions = the order in which people speak: who, how much, from where, for what.
- **Three levels of proposed value**: *sure* (comes from a document: written), *habit* (last account: written, with its origin), *guess* (a button to touch, never written).
  The large effect of filled values is the reason: a wrong value written by HYDRA would be kept.
- The error appears under the field when the person leaves it, and disappears as soon as it is corrected.
- The button says the result with the amount: « Payer 1 250,000 TND ».
- The main button stays visible at the bottom, also on a phone.
- On a phone the number keyboard opens for amounts and quantities.

## 6. Approval

| | |
|---|---|
| Used by | Gérant, project manager, finance |
| Today | Home line, list, page, « Approuver »: three clicks, and the person returns to the list each time |
| Research | Ramp puts all approvals in one inbox and lets several be approved with checkboxes [R1]; a refusal asks for a reason, an approval does not [R2]. A list of work to process is a different page from a list to search [S2] |

**Choice**: one line holds what is needed to decide.

| Line | Content |
|---|---|
| 1 | **Who receives** and the amount, in large |
| 2 | For what, which site, who asked, since when |
| 3 | The proof: small picture of the paper, or « Sans justificatif » in orange |
| 4 | The rule: « Facture, commande et livraison d'accord », or the warning |
| Buttons | « Valider » and « Refuser » in the line |

- **Bulk approval has limits.** It is offered only for lines with a proof and without a warning. A line with a warning, a new RIB or an amount above the second-visa limit is opened one by one.
  Reason: a button « Tout valider » on everything would remove the control that HYDRA sells.
- After « Valider », the line leaves and the next one takes its place. **No « Annuler » for a payment**: a visa is a decision, and it stays in the history.
- Refusing asks for the reason, with three ready answers and free text.
- The server keeps every rule it has today: this changes the screen only.

## 7. Figures and charts

| | |
|---|---|
| Used by | Gérant first |
| Today | Company dashboard: six figures, decisions, site table. « Prévision » has a bar chart. « Espace Finance » has its own green design |
| Research | Length and position are read fastest: bars and lines. No pie, ring, gauge or 3D. Colour never carries the size alone [N5] |

**Choice**
- **Three figures per role** on the home page (list in [2-ROLES.md](2-ROLES.md)).
- A figure always has **three parts**: the number, what it is compared with, and what to do. « 48 200,000 TND · 6 000 de moins que la semaine dernière · voir ».
- A figure that nobody acts on is removed.
- Four drawings only: bars (weeks), line (progress), one bar divided (paid and left), two bars together (money spent, work done).
- Unknown is « — » with the reason, never 0.
- The figure and its list come from the same request on the server, so they never disagree.

## 8. Side panel

| | |
|---|---|
| Today | `hydra-panel` in 26 files, and 61 old windows (`p-dialog`) in 35 files. The panel blocks the list behind it |
| Research | Blocking windows are for warnings and decisions that cannot be undone. To look at a line while keeping the list, use a panel that does not block [N1, N4] |

**Choice**: three containers, no others.

| Need | Container |
|---|---|
| Look at a line, do a short act | Panel **that does not block** (560 px): the list stays usable, and arrows go to the next line. **New**: today's panel blocks |
| Fill a form | Today's panel, which blocks and asks before losing the typing |
| Confirm something that cannot be undone | Small window: the consequence in one sentence, two buttons |

Never a window above a window. On a phone the panel takes the whole screen, with « Fermer » written.

## 9. Messages

| | |
|---|---|
| Today | Shared pieces for empty and error; grey shape of the list while it loads |
| Research | Nothing under one second; grey shape for a page; a bar with the time beyond ten seconds [N7]. An empty list says why and gives a way out; never « rien » while it is still loading [N6] |

| Situation | What the person sees |
|---|---|
| Loading under 1 second | Nothing |
| Loading a page | Grey shape of the content |
| Import or photo | Bar with a number: « 34 lignes sur 120 » |
| Empty, first time | What will appear here, and one button |
| Empty because of filters | « 3 lignes existent sans ces filtres », « Tout afficher » |
| Empty because all is done | « Rien à faire. Tout est à jour. » |
| Error | What happened, what to do, one button. Never a technical word |
| Saved | **Where it went** (§11), not only « Enregistré » |
| No network on site | « Gardé sur ce téléphone, envoyé dès que possible » (does not exist yet) |

## 10. Buttons, icons, colour, size

- **One main button per page.** The finance person sees « Nouvelle commande » today; it should be « Nouvelle opération ».
- **Every icon has a word.** Few drawings are understood by all: home, print, search. A clock alone for the history was never pressed in a test [N3].
- **Test of an icon**: ask what it means. No good answer in five seconds: change it [N3]. To test first: « Chantiers » (an office building today), « Deux preuves », « Relevé ».
- **Colour is for what can be pressed and for states.** No colour per module or per role.
- **Sizes**: on a computer 44 px, as today. On site, **64 px** for the main buttons: a target of 1 cm is advised [N9], which is about 63 px on a phone, and a practitioner asks for 60 px with gloves [G1].
- **Slide a line to approve it: no.** It is hidden, and practitioners find it unreliable on site [G2].
- **Movement**: 150 to 220 ms, only to show where something went.

## 11. The chain (new): `hydra-chain`

The answer to « the line goes directly to its place ». The same small strip on every record:

**Commande** BC-014 → **Livraison** 12/12 → **Facture** F-112 → **Visa** gérant → **Paiement** 15/12 → **Banque** vue le 17/12

- Each step is a link. A missing step is grey, with a word: « Pas de livraison ».
- The step that waits is orange and names the person.
- After saving, the same strip says **where the money went**: « Caisse PRJ-B −85,000 · Coût du chantier +85,000 · À vérifier par le bureau ».
- HYDRA has the links in the database; today each page shows a part of them. The missing piece is one request that gives the whole chain, with the rights of the person.

## Two ideas often called modern, refused

| Idea | Why not |
|---|---|
| Home page that each person builds with blocks | Two people no longer see the same thing; help on the phone becomes impossible |
| Dark mode | Useful at night on a screen, not in the sun; every colour must be checked twice. After the trial, if asked |
