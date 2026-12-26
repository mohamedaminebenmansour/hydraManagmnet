# 6. The direction: calm, with dense money tables

26/12/2026. **Chosen by the owner on 26/12/2026.** Study only: no application code changed, invented data only.
Drawings to press: canvas « HYDRA, three design directions » (<https://claude.ai/artifact/F4su5Vd6Pvr58DKtTLWCsH>, private to the owner).
`DESIGN-PLAN.md` (D266) still wins. This page gives the values it left open. The decision number is given when the work starts.

## 1. The choice

| Direction | Answer | Why |
|---|---|---|
| Calm everywhere | No | About 11 invoices on a screen, and « Net » and « Payé » leave the table: finance would open more lines |
| Dense everywhere | No | 36 px is under the 44 px of a finger. Site staff read small text badly in the sun |
| **Calm, dense for money tables** | **Yes** | The gérant decides on 5 to 9 things; finance compares many lines, with a mouse (`2-ROLES.md`) |

**The cost**: two line heights. Without a strict list (§3) every page asks for its exception and HYDRA looks uneven again.
No video was given. The ideas refused before stay refused: false progress, fear messages, price tricks, moving effects, new UI libraries.

## 2. Exact values
Tokens of `frontend/src/styles/_tokens.scss`. **No new colour, size or corner.**

| Subject | Value |
|---|---|
| Text | 13 details and column titles · 15 everything else · 17 section title, name on a card · 26 page title and main amount · 32 only a figure alone. Weights 400, 600, 700 |
| Spaces | 4 inside a group · 8 between buttons · 12 between cards on a phone · 16 inside a card, side of a phone · 24 between sections, side of a page |
| Corners | 8 labels and notes · 10 buttons, fields, lists, cards · 14 panels only |
| Shadow | Panels and open menus only. A card has a line of 1 px |
| Buttons | 44 high everywhere, 64 for a main act on site. **One** blue button per screen |
| State | Coloured word with its icon, no filled label. **One** per line: the worst, then « 2 autres points » |
| First line of a list | At 190 px from the top or less, on a screen of 1280 × 860 (today 465) |

**The first drawings are wrong on details**: they use 14, 16, 18 and 19 px, corners of 4 and some other greys; « À payer, dense » has 8 columns,
so « Échéance » and « Délai » become one: « 25/12, en retard 1 jour ». The table above wins. The phone drawings follow it.

### Height of a line

| | Calm | Dense | Phone |
|---|---|---|---|
| Height | 56 | 36 | about 78, three short lines |
| Text | 15, second line 13 | 13; the name and « Reste » 15 | 15, then 13 |
| Columns | 4 or 5 | 7, never more (DP-08) | none: a list |
| Long name | One line, cut with « … », whole on hover | the same | two lines allowed |

Today a line is 83 px because the name of the chantier takes three lines. **That one correction gives most of the gain, in one shared file.**
Usual heights in other systems: 40, 48 and 56 [1]; Carbon goes from 24 to 48 [2]. So 36 is small but known; under it, no.

## 3. Which page is dense
Dense **only** if the three are true: money compared line by line, often more than 10 lines, used by the office on a computer.

- **Dense**: À payer, On nous doit, Factures, lines of the bank, operations of one account, Tiers, Où va l'argent.
- **Calm**: everything else, Commandes included (one looks for one order, one does not add up orders).
- Under 1024 px wide, or with a finger (`pointer: coarse`), a dense table becomes calm by itself.
- The page decides, not the person: two people on the phone must see the same thing. Some systems advise a setting [3]; ask again after the test.

## 4. The question of each screen
A screen asks one question. If the answer needs reading, adding or remembering, the question is hard. **Judged by reading the screens, not measured.**

| Screen | Its question | Easy? | What makes it easy |
|---|---|---|---|
| Accueil | « Dois-je dire oui à celui-ci ? » | **No.** Four tiles, five buttons and five labels come before it | First decision at the top. One doubt per line |
| À payer | « Lesquelles je paie maintenant ? » | **Half.** The order is right, the first line is too low | Late first, total of the chosen lines on the button |
| Demander un paiement | « Est-ce la bonne somme, pour la bonne personne ? » | **Yes**, the form comes filled. Hard after: « et maintenant ? » | Say who is next (§6) |
| À écouter | « Que devient ce message ? » | **Yes** once open: four big choices. **No** in the list: 6 columns, « Voix » written twice | Open on the oldest one, then the next by itself |
| Commandes | « Qu'est-ce qui devait arriver et n'est pas là ? » | **No.** « Livraison prévue » is the last of 8 columns; nothing says « en retard » in the line. The page also keeps old colours and sizes, outside the tokens | Late first, with the number of days; « Lignes » leaves the table |
| Factures | « Puis-je faire confiance à cette facture ? » | **No.** The status says « Validée », not whether it agrees with the delivery | One state: « D'accord », « Écart de … », « Pas encore reçu » |
| Page of a chantier | « Ce chantier va-t-il bien ? » | **Half.** Progress, problems and money are there, never mixed: right. The user must conclude | The worst problem in one sentence on top. **Never one mark**: PC1 forbids it, rightly |
| Mise en route | « Quelle est la prochaine chose à faire ? » | **Yes.** Six lines, « 2 sur 6 », the first one open | Say the time only after measuring it |

The hard ones are Accueil, Commandes and Factures. Colours will not repair them: the **question** must change.

## 5. The phone
Three screens at 390 px, last row of the canvas. Web on a phone, mostly for the gérant and the office; the site uses the native app (D255).

- One list, no table. The bottom menu of today stays. The main button is above it, under the thumb.
- **Accueil**: two figures, then the decisions. Tiles and shortcuts leave the first screen for who has decisions; a site role keeps its big buttons.
- **À payer**: the button says how many and how much. One request for each invoice, the same rules.
- **À écouter**: one message at a time, the sound at 64 px, four choices.

**Two changes to accept knowingly**

| Change | Gain | Loss |
|---|---|---|
| « Valider » is in the line only when nothing is doubtful; with a doubt, « Voir avant de valider » | Nobody accepts by habit a payment without paper | One more press on a doubtful payment (changes DL2, D199) |
| « Refuser » goes behind « Voir » | One less button per line | A refusal takes 3 presses, not 2 |

Drawn, not accepted yet: ask after the test.

## 6. After a payment request
Asked: Demandé, Service fait, Visa, Payé. **Four fixed steps would be false**: HYDRA has two, three or five, by amount (circuit « Équilibrée », `demander-un-paiement.md`).

| Total to the same person, 30 days | Steps shown |
|---|---|
| Up to 1 000 TND | Demandé → Contrôler et payer |
| Up to 10 000 | Demandé → Travail fait → Contrôler et payer |
| Above | Demandé → Travail fait → Contrôle du dossier → Accord du gérant → Payé |

- **Words**: « Travail fait » (HYDRA's word) and « Accord du gérant ». « Service fait » and « visa » are office words (DP-21).
- **Who**: always a name; the role if nobody is named.
- **Which day**: done = day and hour · waiting = day of the next reminder (2 days) · later = « pas encore de date », or the due date of the invoice. **Never a promised day of payment**: HYDRA does not know it.
- If the total of 30 days brings the gérant in, say it in one sentence. If not, 8 800 TND asking for the gérant looks like a mistake.
- Build with `shared/ui/chain.component.ts`: no new piece.

## 7. The test, with three people
**Who**: one gérant, one person of finance, one from a site or purchases. 20 minutes each, alone, on a computer. No name is written: P1, P2, P3.
**With what**: the pictures « today » and the chosen drawings, full window. Both are pictures, so the comparison is fair. **Not** the real HYDRA against a drawing.
**Say only**: « On teste le dessin, pas vous. Dites à voix haute ce que vous cherchez. » Then read the task. Explain nothing, do not help, do not say « oui ».
**Time**: from the end of your sentence to the answer said aloud. After 60 seconds, stop: « pas trouvé ».

| # | Screen | Today: read this | Right answer | Drawing: read this | Right answer |
|---|---|---|---|---|---|
| 1 | Accueil, calm | « Tuyaux et Raccords demande 5 950 dinars. Qu'est-ce qui manque ? » | Le justificatif | « Quel est le problème de la caisse ? » | Il manque 20 dinars |
| 2 | Accueil, calm | « Quel est l'écart de la banque ? » | 4 000 | « Quel chantier a payé plus qu'il n'a reçu ? » | Périmètre irrigué |
| 3 | À payer, dense | « Combien reste-t-il à payer à Quincaillerie Exemple ? » | 4 165 | « Combien reste-t-il à payer à FRN-B ? » | 2 390 |
| 4 | À payer, dense | « Combien a-t-on déjà payé à Tuyaux et Raccords ? » | 15 000 | « Combien a-t-on déjà payé à ST-B Pose ? » | 2 000 |
| 5 | À écouter, calm | « À qui a-t-on posé une question ? » | Conducteur de la pelle, ou Chef Chantier A | « À qui a-t-on posé une question ? » | Magasinier |

**Order**, because the second time is always faster: P1 today then drawing · P2 drawing then today · P3 today first for tasks 1, 3, 5, drawing first for 2, 4.

| Person | Task | Version | Seconds | Right? | Where the person looked or pressed first | Words said |
|---|---|---|---|---|---|---|
| P1 | 1 | today | | | | |

At the end, two questions: « Qu'est-ce qui était difficile ? » and, showing the drawing of §6, « Qui doit agir maintenant ? »

**How to decide**
- Somebody fails on the drawing a task done on today's screen: **that screen is drawn again**, whatever the average.
- The drawing is faster for two people of three, in three tasks of five or more: build it.
- Between the two: keep today's screen, and correct only the height of the lines.

**Limits.** Three people find big mistakes; they do not prove a speed. The usual advice is 5 people to find problems and 20 or more to measure [4].
The drawings hold 10 invoices and today's picture 4: that helps today's screen. A picture does not test typing. The five tasks of `plan-metier/51` part F, on real work, stay necessary.

## 8. Order of the work
One step, one branch, one pull request. **The test comes first. Nothing here blocks the trial on a real site.**

| # | Step | Touches | Risk |
|---|---|---|---|
| 0 | The test of §7 | nothing | none |
| 1 | Height of the lines, long names on one line, `dense` on the shared list | `shared/list/grid` | Low; every list changes at once, so look at ten of them |
| 2 | Second level inside the side menu; the rows of tabs above the title go | `shell/side-nav`, manifests | **The highest**: people lose their marks. Do it alone |
| 3 | À payer | `cash/payable` | Low |
| 4 | Accueil | `home`, `shared/approval` | Medium: decisions of money. Server unchanged |
| 5 | « Où en est ma demande » | `cash/operation`, `shared/ui/chain` | Low |
| 6 | À écouter | `voice` | Low |
| 7 | Factures, then Commandes | `stock` | Medium: the new states must come from the server |
| 8 | Page of a chantier | `projects` | Low |
| 9 | Mise en route | `start` | None: only §2 |

Step 1 alone is worth doing even if the rest never is.

## 9. What stays as it is
- Water blue, the four state colours, Hanken Grotesk, amounts on the right with three decimals.
- The six places, « Ctrl K », the bottom menu of the phone, the money form in a panel, the words of `DESIGN-PLAN` §6.
- Every right, every limit and every calculation. The server decides; the screen shows.
- « Total des lignes filtrées » and « Exporter Excel » on each list.
- The native app of the site: another face, another study.

## Sources
Read as search summaries, not in full: [1] [data table patterns](https://medium.com/@ludaboss/data-table-design-patterns-4e38188a0981) (opinion) ·
[2] [Carbon, data table](https://carbondesignsystem.com/components/data-table/style) · [3] [SAP, table](https://www.sap.com/design-system/btp/dna-design/floorplans/table/usage) ·
[4] [NN/g, 5 users](https://www.nngroup.com/articles/5-test-users-qual-quant/).
Everything else comes from the code of `main` at `33e81147` and from the pictures of 26/12/2026.
