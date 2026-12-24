# Design plan — one book, five levels, 32 pages

24/12/2026, asked by the owner. **Approved by the owner on 24/12/2026: the four decisions of §9 (D266).** Task **T172**. Nothing of it is coded yet.
Model to press: [`maquette/plan-design.html`](maquette/plan-design.html) (invented data). Decisions: §9.

## 1. The problem, in numbers
Read in the code of `main` at `163934cf` (`*.manifest.ts`, `core/modules/places.spec.ts`, `features/`).

| Subject | Found |
|---|---|
| Menu | Six places, as decided (D151). **Behind them, 56 pages** |
| Pages one person can open from the menu | Gérant 56, chef de projet 35, direction 34, conducteur 33, finance 28 |
| Page frame | 57 of 118 routed screens use `hydra-page`; 13 of the 61 others are the old Contrôle module |
| Buttons | 537 `hydra-button`, 305 old ones (`p-button`, `pButton`) |
| Windows | 82 `hydra-panel`, 49 old `p-dialog` |
| Icons | 246 `hydra-icon`, 715 raw `pi pi-` |
| Rules | Eight documents about design, which disagree in eight places (§3) |

The colours, the shared pieces and the home page are good. **The difficulty left is finding the right page, not the look.**
Studies of ERP users say the same: the first problem is to find the right function [1][2]. Most of them looked at large packages, not at a small site company.

## 2. The idea: complexity has five levels
Construction is complex; HYDRA cannot remove that. It decides **who meets it, and when**.

| Level | Question | Where | Who |
|---|---|---|---|
| 1 **Do** | What must I do now? | Home, one line with its button | Everybody |
| 2 **Find** | Where is it? | List, search | Office |
| 3 **Understand** | What happened to this one? | Record: three figures, chain, tabs | Office, project manager |
| 4 **Prove** | Why this number, who decided? | « Pourquoi ? », history, papers | On request |
| 5 **Set** | How does our company work? | Réglages | Gérant, or who holds the right |

- Each piece of information has **one** level. A level 4 fact on a level 1 page is a mistake, even if it is true.
- One press goes down one level. Nobody has to know that a deeper level exists.
- The server calculates; the screen shows the result and the reason (FV-04).

## 3. One rule wins: the eight disagreements

| Subject | Said today | **Rule kept** |
|---|---|---|
| State colours | `DESIGN-RULES` §4 gives other numbers than the tokens | Tokens of `styles/_tokens.scss` only |
| « Commandé » in orange | `DESIGN-RULES` §4; no token | Blue `info`, truck, word. Four state colours, no fifth |
| Text size on site | 17 px (`DESIGN-RULES` §6), 15 px (tokens) | Office 15, site 17 (`--hy-text-l`), never under 13 |
| Touch size | 48 and 56 (`DESIGN-RULES`), 44 and 64 (`FRONT-V2`) | Office 44, site 64 for main buttons |
| Main button | Top right (`UX-RULES` §2), bottom (`DESIGN-RULES` §2) | Page on a computer: top right. Form and phone: bottom, always visible |
| Views of a list | Up to seven (`VIEWS-RULES` §1) | Table on a computer, cards on a phone. Another view needs a written reason |
| Opening a line | Panel (`UX-RULES` §4), page in most lists | Panel to look and to act; page only from a link or « Ouvrir » |
| Phone | Web first (`DESIGN-RULES` §8), native app (D255) | D255: the phone app for the site; the web stays usable on a phone |

These eight lines were corrected **in the old documents** the same day.

## 4. Structure: 56 pages become 32
A merged page keeps every act, right and address (the old one redirects). The old pages become **views** of it, chosen by state buttons; each person
lands on the view of their work. Nobody receives a new right: a view without the right is not shown.

| Place | Pages after | What they take in |
|---|---|---|
| **Accueil** (4) | Accueil | Aujourd'hui, À faire |
| | Demandes | Demandes, Qui bloque quoi (the settings of circuits go to Réglages) |
| | Tableau de bord · Ma caisse | unchanged |
| **Chantiers** (7) | Liste · Coûts · Courriers | unchanged |
| | Terrain | Fiches du jour, Saisies |
| | Problèmes | Signalements, Arrêts |
| | Essais | Essais du chantier, PV d'essais |
| | Marchés | Marchés clients, Travaux en plus, À réclamer |
| **Achats** (5) | Commandes · Sous-traitants | unchanged |
| | Devis | Devis, À comparer |
| | Réceptions | Réceptions, À valoriser |
| | Factures | Factures, Rapprochement |
| **Stock** (3) | En stock | Vue d'ensemble, En stock, Emplacements |
| | Mouvements | Mouvements, Sorties |
| | Articles | unchanged |
| **Argent** (9) | À payer | À payer, Bons pour paiement |
| | Comptes | Caisses, Vue d'ensemble, Espace Finance, État des comptes, Comptages, Écarts |
| | Tickets et avances | Relevés de caisse, Avances ouvertes |
| | Banque · Prévision · Où va l'argent · Tiers · Retenues | unchanged |
| | Fin de mois | Fin de mois, Deux preuves, link to Contrôle Excel until it ends |
| **Réglages** (4) | Entreprise | unchanged |
| | Personnes | Personnes, Rôles et accès |
| | Règles | Paiements, circuits |
| | Journal | Journal, Journal des événements |

| Person | Pages today | After |
|---|---|---|
| Gérant | 56 | 32 |
| Chef de projet | 35 | 21 |
| Conducteur | 33 | 21 |
| Direction | 34 | 20 |
| Finance | 28 | 17 |
| Achats | 18 | 11 |
| Chef de chantier (short menu of the site: five words) | 15 | 11 |
| Magasinier | 13 | 9 |

Counted with the example rights of `places.spec.ts`; the « Ma caisse » page is not counted for the roles. Count again with the real rights before building.
**The risk**: a merged page can become a bigger mess than two pages. So « Comptes » (six pages) is drawn first and tried before it is built;
if the finance person needs more presses than today, it is cut in two.

## 5. The rules
« Check »: **G** refused by a tool on GitHub (exists), **G+** tool to add, **R** read in the review, **P** tried with a person.

### Structure
| Rule | Content | Check |
|---|---|---|
| DP-01 | A new page has one type: work, list, record, form, summary. No type: the idea is not clear yet | R |
| DP-02 | A new feature **first tries to be** a line on the home page, a view, or a tab. A new page in the menu needs a written reason | G+ (count of pages in the manifests) |
| DP-03 | Seven tabs at most in one line; never tabs inside tabs | G+ |
| DP-04 | A daily task: one press from the home page. A weekly task: two | P |
| DP-05 | Everything is found by « Ctrl K »: new name, old name, number, exact amount | R |

### Screen
| Rule | Content | Check |
|---|---|---|
| DP-06 | One main button. Its words say the result: « Payer 1 250,000 TND », never « OK » | R |
| DP-07 | Three figures at most on top. Each has its comparison and its next act; a figure nobody acts on leaves | R |
| DP-08 | List: 5 to 7 columns, first the name said aloud, total of the filtered lines, one act per line | R |
| DP-09 | Form: one column, 5 visible fields, the rest under « Plus d'options ». More fields: another person or a later moment | R |
| DP-10 | A value is written only if a document proves it; a habit shows its origin; a guess is a button to press | R |
| DP-11 | HYDRA never asks for what it knows (date, site, supplier of the order) | R |
| DP-12 | After an act: where it went, and who is next | R |
| DP-13 | A « no » says what, why, what to do, beside the act, and stays | G+ |
| DP-14 | Empty, loading, error, no right: four different screens. Unknown is « — » with the reason, never 0 | R |

### Look
| Rule | Content | Check |
|---|---|---|
| DP-15 | Colours, sizes and spaces come from tokens | G |
| DP-16 | Green, orange, red, blue say a state, with icon and word. Water blue says « you can press » | R |
| DP-17 | A screen uses `hydra-…` pieces only. A missing piece is added to `shared/`, shown on `/modeles`, then used | G |
| DP-18 | One icon, one meaning, always with its word | G (nameless buttons), R |
| DP-19 | Movement 150 to 220 ms, only to show where something went; none if the computer asks for less | R |

### Words
| Rule | Content | Check |
|---|---|---|
| DP-20 | One thing, one word, in the menu, the title, the button, the PDF and the phone (§6) | G+ |
| DP-21 | The words of the trade, never of accounting or computers, for who works on site | P |

### Trust
| Rule | Content | Check |
|---|---|---|
| DP-22 | Hidden is not protected: the server leaves out what the person may not read | G |
| DP-23 | A person from outside (subcontractor, client) never uses the office screens. Separate space, own contracts only, no other company, no client price, no margin | G+ |
| DP-24 | What HYDRA did, what it proposes and what waits for a person look different | R |

### Site
| Rule | Content | Check |
|---|---|---|
| DP-25 | Photo first, one question per screen, four big buttons, no table, no typing required | P |
| DP-26 | Without network the act is kept, and the number waiting is shown | R |
| DP-27 | Tried with the words hidden, by two people of a site, before the merge | P |

## 6. Words to settle

| Today | Problem | Word proposed |
|---|---|---|
| Signalement, ticket, problème | Three words, one thing | **Problème** |
| Ticket | Also the shop's paper of a cash expense | **Ticket** = that paper only |
| Relevé de caisse, relevé bancaire | One word, two papers | **Tickets à vérifier** · **Relevé bancaire** |
| Opération, mouvement | Money and material are mixed | **Opération** = money · **Mouvement** = material |
| Vue d'ensemble | Twice: Argent and Stock | Disappears (§4) |
| Bon de caisse, bon pour paiement | Two papers with close names | **Bon de caisse** · **Ordre de paiement** (ask the accountant) |
| Projet, chantier | « Projet » in 27 screen files, « chantier » in 130 | **Chantier** |
| Pièce, justificatif | Two words, one thing | **Justificatif** |
| À valoriser | Accounting | **Prix manquant** |

The old words stay in the search. Only what people read changes: no table, address or code is renamed.

## 7. Configurable, and how it stays simple
« Always configurable » without care gives a second ERP to learn. So:

| The company changes | Fixed for everybody |
|---|---|
| Lists: categories, reasons, families, trades, pictures | Place of the main button, colours of the states |
| Limits: second visa, late after N days, price doubt | Five types of page, panel, tabs |
| Words on its papers, logo, numbers of documents | Separation between companies, history |
| Rights and roles, who approves what | A posted payment is corrected by another one, never erased |
| Its own views of a list, shared with a role | The figures and how they are calculated |
| What a subcontractor sees **of their own** contract | A subcontractor never sees another one |

| Rule | Content |
|---|---|
| DP-28 | HYDRA works on the first day without opening Réglages. Every setting has a default |
| DP-29 | Before saving, the setting says **what it changes**: « 6 paiements de ce mois auraient demandé un second visa » |
| DP-30 | Each change keeps who, when, old value, and can be put back. It never rewrites the past |
| DP-31 | The setting is also reached from the place where it is felt: « Pourquoi ? » then « Changer cette règle », for who has the right |
| DP-32 | A setting nobody changed after the trial is proposed for removal |

**Refused**: moving blocks on the home page, adding free fields to forms, colours per company. Two persons would no longer see the same thing, and nobody could help by phone.

## 8. In Angular
Nothing new to install. The structure of `FRONT-V2` §6 stays; four additions.

| Addition | Why |
|---|---|
| `shared/ui/record.component.ts`: title, state, three figures, chain, tabs | Records are built by hand today: the page of one operation alone has 715 lines |
| `shared/list/work-list.component.ts`: line, proof, two buttons | The same piece on the home page, « Demandes » and « À payer » |
| Views in the manifest: `views: [{ label, perm, path }]` inside one tab | Merges pages by data; each view stays its own file, loaded when opened |
| `core/words.ts` and `tools/words`: forbidden words, list of §6 | A word changes in one place; the tool refuses the old one in a new line |

`tools/guards` gains two counts that may only go down: pages in the menu, and old pieces (`p-dialog`, `p-button`, raw `pi pi-`).
A view costs no loading before it is opened. The limit of the first load (500 kB) does not change.

## 9. Order, and decisions
One step, one branch, one pull request. **Nothing here blocks the trial on a real site.** Never design and money rules in the same pull request.

| Step | Content | Before the trial? |
|---|---|---|
| 0 | Close what the « Sous-traitant » role can read of others on the page of an article (DP-23), with its test | **Yes, first** |
| 1 | The eight disagreements corrected in the old documents (**done**); words of §6 on the screens | **Yes** |
| 2 | `views` in the manifest; the two easy merges: Essais, Devis | Yes, if there is time |
| 3 | The five tasks of `plan-metier/51` F, timed with three people, on the model then on HYDRA | **Yes** |
| 4 | `hydra-record`, `hydra-work-list`; Comptes drawn, tried, then built | After |
| 5 | The other merges, one place at a time: Argent, Achats, Chantiers, Stock, Réglages | After |
| 6 | Space of the subcontractor (`product/SUBCONTRACT-MODEL.md`) | After three real answers |

| # | Decision | Answer of the owner, 24/12/2026 |
|---|---|---|
| 1 | The five levels (§2) and the rules DP-01 to DP-32 | Yes |
| 2 | 32 pages instead of 56 (§4), « Comptes » tried first | Yes |
| 3 | The words of §6 | Yes; « Ordre de paiement » only after the accountant |
| 4 | The seven decisions of the style guide (T107) | Yes to six; the eight lights become **four**, after the trial |

## 10. How we know it is easier
Not by opinion. The same five tasks, before and after, one person per role: time, wrong turns, questions asked.
- A page is accepted when the person finishes **without help**.
- Our own target: less than 8 people of 10 find the right page at the first press: the name or the place is wrong, not the person.
- Slower than the old screen: it is not merged.

**What is not known**: no real user has been watched yet. The merges of §4 come from reading the code. Three people for one hour will teach more than this page.

## Sources
[1] [Usability of an ERP, Helsinki](https://helda.helsinki.fi/server/api/core/bitstreams/f01d304e-7498-45f9-9c3e-29f9a33ab447/content) ·
[2] [ERP usability, SciTePress 2005](https://www.scitepress.org/Papers/2005/25223/25223.pdf) (both read as search summaries, not in full) ·
[progressive disclosure, NN/g](https://www.nngroup.com/articles/progressive-disclosure/) ·
[types of page, SAP Fiori](https://www.sap.com/design-system/fiori-design-web/v1-154/page-types/floorplans/when-to-use-which-floorplan) ·
other sources: [`design-study-2026-12`](../product/design-study-2026-12/README.md).
