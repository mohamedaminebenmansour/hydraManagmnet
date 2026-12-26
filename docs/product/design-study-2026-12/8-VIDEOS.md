# 8. Four videos the owner likes: what to take, what to leave

26/12/2026. **Proposals**, documents only, invented data only. The owner: « I love this, but it doesn't mean copy ».
Watched frame by frame, without sound. **They are agency advertisements**: a drawing filmed by a moving camera, not a product that people use all day.
Two boards to press, last row of the canvas (<https://claude.ai/artifact/F4su5Vd6Pvr58DKtTLWCsH>, private to the owner): « À payer » with these ideas, and the movement.

| | Video | Subject | Worth for HYDRA |
|---|---|---|---|
| A | [Tallygrove](https://www.instagram.com/share/BpywEGQ-SP) | Money dashboard, dark menu | Low: beautiful, little to do |
| B | [MediCore, imaging](https://www.instagram.com/share/FOOGqOJOd) | A record, its steps, its document | **High**: a chantier, an order, an invoice |
| C | [Kestrel](https://www.instagram.com/share/RvtWY8iM6) | Notices and corner messages | **High**: « À faire », À écouter |
| D | [MediCore, payments](https://www.instagram.com/share/EFS3gHoHG) | Payments compared with the contract | **Highest**: À payer, bank |

## 1. Why they feel professional
1. **Few colours.** Black, white, grey and one green. Orange and red only where somebody must look.
2. **One size of card, one corner, one space.** Nothing is out of line.
3. **Two lines for each thing**: the name in dark, the detail small and grey. The eye reads the first line only.
4. **The state is always at the same place**, with a word.
5. **The screen answers each press** at the place of the press.

HYDRA can have the five without a new library or a new colour.

## 2. Piece by piece

| Piece | What they do | HYDRA |
|---|---|---|
| **Page** | Title and one sentence, 3 to 5 figures, then the work (B, D) | **Take.** Three figures at most, and each one is a filter of the list below |
| **Card** | White, thin line, much air inside | **Take** the calm. Corners stay at 10 and 14, theirs are near 24 and lose room |
| **Menu on the side** (A) | Two groups with a title, second level under its place, search at the top | HYDRA has it, except the titles of groups. With seven places, no need |
| **Menu on top** (B, D) | Black pill with 7 places | **No.** French words are longer, no room for a second level, and it does not fit a small screen |
| **Three columns** (D) | List of files, lines, proof | **Two for HYDRA**: the lines and the proof. Three make text too small on a computer of 1366 px |
| **Panel of proof** (D) | Expected, paid, short; why; **what to do**; the button | **Take, the best idea of the four** (§3) |
| **Steps** (B) | One line with dots: done, today, not yet, with dates | Exists: `hydra-chain`. Take only « date under each step » and « not yet » in grey |
| **Document beside its facts** (B) | The paper in the middle, who opened it at the right | **Take** for an invoice: paper and typed amounts on one screen, no going back and forth |
| **Notices** (C) | « Needs you » first, then « Alerts ». Time waited, reason | **Take** (§4) |
| **Corner message** (C) | Black, title, one sentence, an act inside | **Take the act inside**, not the black (§4) |
| **Figures** | Decimals in light grey: `$142,380`.00 | **Take.** `3 213`,000 is read faster, and the millimes stay visible. Never in a field, an Excel file or a PDF |
| **Icons** | One family, thin line, in a soft round | Take one family. The soft round only on the figures, not on each line |

## 3. À payer: compare, explain, propose, act
Video D answers the four questions of finance **in one look, from top to bottom**:

1. Commandé 8 800, facturé 9 800, **en trop 1 000**.
2. Why, in one sentence, and « même écart sur 1 autre facture ce mois ».
3. What HYDRA proposes, with the amount on the button.
4. After the press: the line, the figures and the next invoice.

And one more: **« Demander les 3 sans doute »**. The sure ones leave together, the person looks only at the doubtful ones. This is where the minutes are.

Conditions: the proposal comes from a **written rule that is named** (D160: no AI; the videos say « agent »). A paper asked is not a payment asked: it stays in « À regarder ».
The right to pay, the limits and the second person do not change, for one line or for ten.

**To decide with the test**: 6-DIRECTION puts « À payer » at 36 px, dense. With the panel beside it, fewer columns are needed and the line can stay at 64 px.
Show both to the finance person: « Payez ce qui est en retard. Laquelle a un problème ? » Keep the faster one.

## 4. Notices and messages
- **Order « À faire » by what blocks somebody**: « Vous seul pouvez » first, then « À savoir ». Inside, the oldest first.
- **Say the time waited**: « attend depuis 4 h » says more than « 04:10 ».
- **Say why it comes to me**: « plus de 5 000 TND ». The person does not ask « why me? ».
- **A corner message can carry one act**: « Fichier prêt, Télécharger ». Today HYDRA's cannot: `hydra-corner` only shows text and a cross.
- When it works again, **the same message changes** (« ne répond pas » → « reconnecté »). Not a second one.

**Their mistakes, not to copy**
- « Mark all read » on things that wait for a decision: read is not done. In HYDRA a line leaves when the work is done.
- Three black messages hide the amounts and states of the table. One at a time, and never over the main button.
- « Declined » and « High » have the same red: a refusal finished yesterday does not need me today.

## 5. Movement
Measured on the frames of videos C and D, about 0,1 s precision:

| Moment | Video | HYDRA |
|---|---|---|
| Button pressed | A little smaller | 0,97, 100 ms |
| It works | Circle in the button, at about 0,1 s | The same; the button cannot be pressed twice |
| Result | About 0,45 s after the press, at the same place | **When the server says yes.** Never a success drawn before |
| Message arrives | 0,2 to 0,3 s, fast then soft | 200 ms |
| Line and total change | After the result | Colour, 150 ms. The number changes at once |

**« Not linear » = fast at the start, soft at the end**: `cubic-bezier(.2, 0, 0, 1)`. One curve for all of HYDRA, in a token beside the colours.
Today the web writes `ease` about 40 times by hand, with lengths from 0,1 to 0,4 s, and most buttons do not answer the press. DP-19 already says 150 to 220 ms; the 100 ms of the press is the only new value.
Flutter: `Curves.easeOutCubic`, and the short vibration it already has.

**Refused**: the camera that turns, figures that count up, bars that grow, lines that arrive one by one, a step line that draws itself. Seen once, beautiful; seen forty times a day, one more second each time.
Nothing moves when the computer or phone asks for less.

## 6. What the videos hide
- **Grey text too pale** (A: the sentences under the figures can hardly be read). In the sun it is gone. HYDRA keeps `--hy-ink-2`.
- **A figure in the wrong colour** (A): expenses go down 9,6 % and it is red. Going down is good here. In HYDRA colour says good or bad, never up or down.
- **Room for show** (A): a large black bank card and an « Upgrade » block where the work should be.
- **Never shown**: an empty list, an error in a field, a long French name, a phone, a slow network, 200 lines. These are HYDRA's normal days.

## 7. Order
After the test with three people, with the steps of [7-DESIGN-DETAILS.md](7-DESIGN-DETAILS.md) §10:

1. Shared files, one small task: the curve and the press in `hydra-button`, soft arrival of `hydra-panel`, millimes in grey.
2. À payer: panel of proof, then « Demander les … sans doute ».
3. « À faire »: two groups, time waited, reason.
4. One act in the corner message.
5. Invoice: paper beside its facts.
