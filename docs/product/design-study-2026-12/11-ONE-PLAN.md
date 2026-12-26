# One plan for HYDRA, web and phone

26/12/2026. **Read this one first**; documents 6 to 10 hold the details. A proposal: no code changed. Invented names and amounts.
To press: boards « One plan » on the [canvas](https://claude.ai/artifact/F4su5Vd6Pvr58DKtTLWCsH).
It does not replace [ROAD-2](../ROAD-2.md) (what to build, when). It says how each screen must work, and how people start to use it.

## 1. The verdict
**HYDRA does not need a new look. It needs the same behaviour on every page, and one reason for each person to open it.**

The eleven designs are adverts: few lines, short English names, perfect network. None shows an error, an empty list, 200 lines or a phone in the sun. So we take their **ideas of behaviour**, not their look.

The five best ideas:
1. A problem and the button that solves it are in the same place (9).
2. The result of a choice is shown **before** choosing (5).
3. What can be pressed looks pressable; a state never looks like a button (7).
4. A loading picture must have the shape of what comes, or not exist (1).
5. A mistake that can be repaired is repaired with « Annuler », not prevented with a question (3, 9).

## 2. The eleven designs
| # | Design | Take | Leave, and why |
|---|---|---|---|
| 1 | [Skeleton or spinner](https://www.instagram.com/share/GC4Vqc8g8) | Grey shape only when the layout is known | — |
| 2 | [42 small movements](https://www.instagram.com/share/QJzWq9GBx) | Button while sending, tick, message, folding part, steps, copy | Stars, « like », card that turns, carousel: attention without work |
| 3 | [30 small touches](https://www.instagram.com/share/FoLrgqptm) | Undo, voice note, « done », pull down to refresh | Slide to unlock, hold to confirm: hidden, hard with gloves, absent on a keyboard |
| 4 | [7 kinds of navigation](https://www.instagram.com/share/G3iV2KP1R) | Bottom bar, big doors, sheet from the bottom | Hidden menu, gestures alone |
| 5 | [Payment page](https://www.instagram.com/share/Fc5vbnaCS) | Space instead of boxes in boxes; one large title; the price beside each option | — |
| 6 | [Row actions](https://www.instagram.com/share/FH7zisB8d) | The problem is right: eight buttons in a line is too many | Its answer: icons alone with a hint on hover. A finger has no hover. « Delete » one press from « Edit » |
| 7 | [Chips and badges](https://www.instagram.com/share/GJqyryW1Z) | Pressable and state look different; a circle that fills with the steps | Four shadows on one piece |
| 8 | [Clinic day](https://www.instagram.com/share/F_am5eGFk) | Today first, who waits and since when, detail at the right | 3D card, « AI confidence » (D160), blank page while it moves |
| 9 | [Field sales](https://www.instagram.com/share/G0P3qqmxd) | Each problem has its act; undo; the office sees which phones have not sent | Live map of people; dragging a card to change a state |
| 10 | [Workflow builder](https://www.instagram.com/share/FTJfQ7V8K) | The words « when… then… », and « what if nobody answers? » | Free drawing. A manager must read a circuit as one sentence |
| 11 | [Projects dashboard](https://www.instagram.com/share/LSB-03emA) | A figure with its verdict: « 7 en retard » | Six figures nobody acts on, decorative curves |

**Why no dragging.** « Livré » must come from a delivery note, not from a card moved by a finger. Dragging also slips, and does not work with a keyboard.

**Why no live map.** One review of 70 groups of workers found that electronic monitoring gave **no better performance** (r = −0.01) and slightly more stress (r = 0.11) [1]. It costs trust and gives nothing. The law is a second reason.

## 3. Work psychology: seven laws
| Law | What research says | In HYDRA |
|---|---|---|
| **1. Useful before easy** | Across 88 studies, « it helps my work » weighs strongly in the wish to use a tool, and easiness acts largely through it [2] | An easy page that gives nothing back is not opened |
| **2. The one who types gains something** | Known failure since 1988: some do the work, others get the benefit (Grudin) | Magasinier: « demandé, en route, livré ». Subcontractor: their paper and their money. No gain found: remove the question |
| **3. Always an answer** | Silence teaches that the tool is useless | Each message ends with a name and a state: « Reçu par… », « Refusé, parce que… » |
| **4. One question at a time** | Less to keep in mind, fewer mistakes | Phone: one question a screen. Office: the list stays, the detail opens at the right |
| **5. The result before the act** | People choose well when the cost is visible | « Moins cher, mais la pose s'arrête 6 jours » |
| **6. Mistakes are cheap** | Questions asked too often are pressed without reading [3] | Undo for the usual; a written question only for money, sending outside, deleting |
| **7. The person stays in charge** | Being able to act and choose is tied to better motivation at work (192 studies, work in general, not software) [4] | HYDRA proposes and says why; the person can always answer otherwise |

**Law 2 is the one that decides.** If HYDRA fails, it will not be for a colour. It will be because the site gives data and gets nothing back.

## 4. One behaviour, three screens
| Subject | Office, computer | Office, phone (web) | Site app (Flutter) |
|---|---|---|---|
| **Menu** | Always visible at the left, with words | Bottom bar, 4 doors and « Plus » | Big doors on the home, bottom bar of 2 or 3 (`NavigationBar`) |
| **Home** | « À décider », oldest that blocks somebody first | The same, as cards | What I do now, what I sent, my money |
| **Line** | 56 px; 36 px for money tables only | Card: name, amount, state, since when | 72 px or more, one press on the whole line |
| **Acts of a line** | Press = open. One act with its word at most. The rest in « … » | Press = open. Acts in the sheet | No act in a line |
| **Detail** | Panel at the right, the list stays | Sheet from the bottom (short) or a page (long) | Full page; a sheet only to choose |
| **State** | Icon and coloured word, no background | Same | Same words |
| **Choice** | Result beside each option | Same, 72 px lines | Pictures or large lines, never a drop-down |
| **Main button** | One blue, words say the result | At the bottom, full width | 72 px at the bottom, near the thumb |
| **Loading** | See §5 | Same | The phone's own copy at once; no waiting |
| **Success** | Message 5 s: what happened **and who is next** | Above the bottom bar | Same, with vibration |
| **Undo** | 8 s, usual acts only | Same | 5 s today (`SnackBar`) |
| **Money yes** | The panel is the question. No undo: a correction is written | Same; **never without network** | Not in the site app |
| **Error** | Beside the act, stays, says what to do | Same | Kept in the phone, « à renvoyer » |
| **No network** | The page says so and keeps what was typed | Read an old copy with its hour; no decision | Everything works, number waiting visible |
| **Movement** | 100 ms press, 200 ms panel, one curve | Same | Same; none if the phone asks for less |
| **Circuit** | One sentence and its steps. « Si personne ne répond en 2 jours : prévenir… » | Read only | « C'est chez … » |

**Undo is honest only if nothing has left yet.** During the 8 seconds the notice is not sent. So: never undo after an order to a supplier, a payment, an e-mail.

## 5. Loading: four cases
| Wait | Show |
|---|---|
| Less than 1 second | Nothing. The old content stays |
| 1 to 10 seconds, layout known (list, page) | Grey shape **of that page** |
| 1 to 10 seconds, small part or unknown result | Small turning circle and a word: « Recherche des doublons » |
| More than 10 seconds, or a file | A real bar, and the right to leave the page |

This follows Nielsen Norman [5]. Never a bar that moves without measuring something.

## 6. What the code has today
Counted on this branch, 26/12/2026.

| Subject | Today | Missing |
|---|---|---|
| Result before the act | `hydra-next` says « Ce qui va se passer » before the button | The same beside each **option** |
| Loading | `hydra-loading` in 12 pages; hand-made turning circles in 25 files (33 times) | One behaviour. `hydra-loading` always draws a list, even before a form; it starts at 0.3 s |
| Message | `hydra-corner`, text only | One act inside (« Annuler », « Voir ») |
| Acts of a line | No shared piece; each page does its own | `hydra-row-menu`: « … » with words |
| Movement | About ten different durations written by hand | Three values in the tokens |
| Undo in the site app | Right: the message leaves by itself. Flutter 3.38 changed this; the code already sets `persist: false` [6] | — |
| Phones that did not send | Not checked in this study | A line for the office: « 2 téléphones n'ont rien envoyé depuis hier », a fault to repair, never a mark for the person |

## 7. How each person starts
The real month starts on 1 February at the latest (ROAD-2). **One habit per person, not one training on everything.** The habit hangs on a moment that already exists.

| Person | Moment | Only gesture of week 1 | What they get back |
|---|---|---|---|
| Chef de chantier | Arrival on site | One photo or one voice | An answer with a name the same day |
| Magasinier | The truck arrives | Photo of the note | « Ce que j'ai demandé, où c'est » |
| Finance | Morning coffee | Open « À payer » | No more search for the paper |
| Gérant | End of the day | « À décider » on the phone | Nobody phones to ask « tu as validé ? » |
| Subcontractor | Day of the statement | Read, then sign or contest | Knows what is owed and why |

| When | What | Stop sign |
|---|---|---|
| Before | 20 minutes with three people, silent watching (6-DIRECTION §7) | Two of three stop at the same place: correct first |
| Week 1 | One gesture each. A helper on site, 2 days | A message without an answer after a day |
| Week 2 | Add the second gesture only for who does the first alone | Somebody asks « à quoi ça sert ? »: law 2 is broken |
| Weeks 3 and 4 | The old paper stops for **one** subject, decided by the gérant | Both are still filled: people will drop HYDRA first |
| After | Correct the most frequent fault, then the second site | — |

**The gérant's part cannot be designed.** If they still accept a payment request on WhatsApp, everybody continues on WhatsApp. Sentence of the first day: « Je réponds dans HYDRA. »

**What is measured**: messages answered within a day (goal 9 of 10), gestures done without help (9 of 10), days used (8 of 10). By site, never a ranking of people. These goals are ours, not from research.

## 8. Order of work
Small pieces, one branch each. Sizes are for the work of building, not for approval.

| # | Work | Size | Waits for |
|---|---|---|---|
| 1 | Test with three people, with the two pressable boards | 3 × 20 min | the owner |
| 2 | `hydra-loading`: three shapes (list, form, figures), after 1 s; replace the 33 circles page by page | small | — |
| 3 | `hydra-corner`: one act; undo for **three** usual acts first (sort a message, give to somebody, remind) | small, server must hold the notice | — |
| 4 | `hydra-row-menu`, shown on `/modeles`, then « À payer » | small | 1 |
| 5 | Three durations in the tokens | small | — |
| 6 | Result beside each option: bank account, supplier, circuit | medium, page by page | 1 |
| 7 | Pages of 6-DIRECTION §8, each made whole | long | 1 |
| 8 | « Si personne ne répond » in the circuits | medium | after the real month |
| 9 | Phones that did not send | medium | step 22 of ROAD-2 on a real phone |

**If only three things are done before February: 1, 2 and 3.** The rest can wait; the real month cannot.

## 9. A page is right when
1. Its question is clear in 5 seconds, without help.
2. One blue button, its words say the result.
3. What waits says **since when** and **for whom**.
4. Each problem has its act beside it.
5. The result is written before the button.
6. After the act: what happened, who is next.
7. Empty, loading, error, no right: all drawn.
8. Works at 390 px, with the keyboard, with a name of 40 letters and 200 lines.
9. No more presses than before.

## 10. Refused
Icons alone · hidden menu on the computer · dragging to change a state · live position · points, stars, ranking · dark theme for the site · 3D · AI words · free drawing of circuits · figures nobody acts on · slide or hold to confirm · a new UI library.

## 11. Limits
- The designs were watched as pictures, without sound.
- Research is mostly about offices and other countries. **Nothing found on small Tunisian building companies.** The test with three people is the only proof.
- r values are averages of very different jobs. No proof was found that undo is faster than a question in an app like ours; it is a common professional rule.
- Seconds and sizes not marked with a number are professional judgement or existing HYDRA rules.

## 12. Sources
**Read through a page reader**: [3 Confirmation questions](https://www.nngroup.com/articles/confirmation-dialog/) · [5 Loading](https://www.nngroup.com/articles/skeleton-screens/) · [6 Flutter SnackBar](https://docs.flutter.dev/release/breaking-changes/snackbar-with-action-behavior-update) · [Hidden menus](https://www.nngroup.com/articles/hamburger-menus/): 179 people; on a computer the hidden menu was used in 27 % of cases, the visible one in 48 % · [Icons need words](https://www.nngroup.com/articles/icon-usability/) · [Tables, panel at the side](https://www.nngroup.com/articles/data-tables/).
**Search summary only**: [1 Siegel, König, Lazar 2022](https://doaj.org/article/a9f8274a727d4d06ac046c146cd7a394) · 2 King and He 2006, [described here](https://link.springer.com/article/10.1007/s10796-020-10007-6) · [4 Hagger, McAnally Star 2026](https://selfdeterminationtheory.org/wp-content/uploads/2026/02/2026_HaggerStarr_MetaWork.pdf).
Grudin 1988 and the site cases: see [10-WORKERS-TWO-MODES.md](10-WORKERS-TWO-MODES.md) and `hydra_v0/docs/RESEARCH.md`.
