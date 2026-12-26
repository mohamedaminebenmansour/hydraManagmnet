# Money products, site apps, and what people love

> 26/12/2026. Study only: no code changed. Boards: last row of the [canvas](https://claude.ai/artifact/F4su5Vd6Pvr58DKtTLWCsH). Two phones there can be pressed.
> The site app was read on its newest branch (`claude/project-thread-3mh7yj`). What was read about its rivals is in its own `docs/RESEARCH.md`: not repeated here.

## 1. The answer
1. **HYDRA has the right ideas already.** The gap with professional money products is in details: the amount, the phone table, the task sentence.
2. **One real danger found:** dinars or millimes on the keypad (§3). It comes before any beauty.
3. **People love a work app for what it does for them**: it keeps, it answers, it shows their money, it forgives. Effects come last (§5).

## 2. How a professional money product is built (Mercury, web)
Looked at in its [open demo](https://demo.mercury.com), at 1440 px and at phone width.

| Part | What it does | Why it is easy | HYDRA |
|---|---|---|---|
| Menu | About 220 px, icon and word, three groups, a number beside « Tasks » | You read words, you do not guess icons | Keep the short menu; put the number of things to do beside « Accueil » |
| Page | Reading pages in one centred column of about 960 px. The transactions table takes the full width | The eye does not travel | The same: calm pages narrow, money tables wide |
| Actions | One blue button on a page, the others grey | No doubt about the next act | Already our rule |
| Tasks | Full sentences: who asks, what, how much. Date at the right | Understood without opening | **Take** for « À décider » |
| Bills | Three cards: count, name, sum. Late in orange, zero in grey | The problem is seen first | **Take**, and a press on a card filters the list |
| Status | Tabs with counts: received, to approve, planned, paid | The path of a bill is the menu of the page | **Take** for « À payer » |
| One bill | The panel opens at the right, the list stays. Amount first, then two buttons, then the facts | You do not lose your place | Drawn already in `8-VIDEOS.md` |
| Approval | Facts at the left, the paper at the right, « Decline » and « Approve » always at the bottom | You compare without changing page | **Take** for every accord |
| Amount | Very large, decimals small and raised. Money in is green with no sign, money out has a minus | Whole money is read first | Take small decimals, **not raised**: a raised « 000 » is hard to read. Keep a sign, never colour alone |
| Failed payment | Amount crossed out and a word « Failed » | It cannot be counted by mistake | **Take** for cancelled lines |

**Where Mercury is weak.** On a phone its web table keeps the desktop columns: date and name are seen, **the amount is hidden at the right**. Its dark help bubble also covers the table. Do not copy these.

## 3. On the phone
Wise, Wave and Flouci were seen only in their **store pictures**, not used. Store pictures are advertising: they show the best screen.

| App | Seen | Lesson |
|---|---|---|
| Wise | Two large amounts: « you send », « they get exactly ». Below, when it arrives and the cost. One button | Say **what happens next** before the press |
| Wave (Senegal) | The balance, one large code to scan, three round buttons, then the list | One act rules the screen, like our « Dire » |
| Flouci (Tunisia) | Balance with small millimes, large keypad, **« 000 » key and no comma** | See the danger below |

**The danger.** Flouci seems to be typed in millimes: 2, 0, 000 gives 20 dinars. Our app is typed in dinars with a comma. A person with that habit sends **20 000 TND instead of 20**. In Tunisia people also often say prices in millimes. This is our reading of a picture, to check with real people.
Three facts in our app: the typed number has no space between thousands (`number_pad.dart`), nothing compares it with the money in the box, nothing warns.

**What to do, in this order:**
1. Show the space while typing: `20 000`.
2. If the amount is more than the box holds, and divided by 1000 it fits: « Plus que votre caisse (640 TND). Vouliez-vous dire : **20 TND** ». One press corrects. It never blocks « Envoyer ». Simple rule, no AI. The limit is a company setting.
3. Do **not** add a « 000 » key: it would teach the wrong habit.

**Office pages on a phone.** Two lines per row: name and **amount** on the first, paper and state on the second. A press opens a sheet from the bottom, the button repeats the amount: « Demander 8 800,000 TND ». Try it on the canvas.

**One more difference.** The site app writes « 1 250,5 TND », the web « 1 250,500 ». Both are correct, but in a list the numbers do not line up. Choose: always three decimals, small and grey, in lists; short form in a sentence.

## 4. How designers of site apps do it
| App | Position of things | Take | Leave |
|---|---|---|---|
| Raken | A grid of 13 tools with small icons; the day as a list with counts (work 4, notes 1); a green « Completed » | **The day as one page with counts** | 13 doors: nobody on site needs them |
| Fieldwire | The plan is the home, points on it; photos by date, round camera button at the bottom right; talk inside each task | Photos **by day**, talk beside the thing | Folders of files on a phone |
| CompanyCam | A camera first, sorted by site and time. Its store page also promises talk in any language | One act, done very well | Position as proof: people complain of wrong addresses |
| HYDRA | « Dire », then four pictures with words, one daily line | Already simpler than the three | |

The screens of these three come from store pictures too. Advice of sellers ([example](https://altersquare.io/blog/field-first-ux-designing-cloud-aec-interfaces-that-actually-work-on-construction-sites)) says 44 px for gloves and gives no test. We keep 64.

## 5. What makes people love it
[Nielsen Norman Group](https://www.nngroup.com/articles/theory-user-delight/): first it works, then it is reliable, then easy, and only then pleasant. Small effects please for a moment; what lasts is an app that lets the person work without thinking of it. People remember a bad moment longer than a good one. The article gives opinion and examples, no figures.
[Google](https://design.google/library/expressive-material-design-google-research) (46 studies, 18 000 people, about its own style): a large, well placed main button was seen up to 4 times faster, and people over 45 became as fast as the young. It also warns: removing words, or breaking known habits in a bank app, makes it worse.

| People love | HYDRA today | Next |
|---|---|---|
| It never loses my work | Kept on the phone first | Nothing: protect it |
| It answers me | States, voice of the office, question | A **name** on an accepted ticket, if the company agrees |
| My photo was useful | « Fait » shows on what came from a message | One true sentence: « Votre photo a servi : le regard est remplacé. » |
| It knows my day | Proposes the last used and says it: « Comme la dernière fois » | Nothing: protect it |
| I can make a mistake | « Annuler », 5 seconds | Longer when a screen reader is on |
| It speaks like me | Voice, pictures, three languages | Test the pictures with real people |
| It shows me my money | « Mon argent » | None of the site apps read offers it: our strongest reason to open HYDRA |
| It feels solid | Vibration on send and keys | The button gives way: `.97` in 100 ms |

**Refused:** points, medals, days in a row, ranking of workers, confetti on money, a sad mascot, « Bravo » without a reason. They bring people back; they do not make the work easier, and on a site they feel like being watched.

## 6. For Flutter
| Need | Piece | Care |
|---|---|---|
| Amounts in a line | `FontFeature.tabularFigures()` | Not used in the app today |
| Small decimals | `Text.rich` with two sizes, one `semanticsLabel` | The screen reader must say one number |
| Press | `AnimatedScale` + `HapticFeedback` | Nothing when `MediaQuery.disableAnimationsOf` is true |
| Sheet | `showModalBottomSheet`, `showDragHandle: true` | Always a visible « Fermer » too |
| Large text | Test at 200 % on a small phone ([guide](https://docs.flutter.dev/ui/accessibility/ui-design-and-styling)) | Keypad and tiles first |
| Tablet, folded phone | Decide by width of the window, not by type of device ([guide](https://docs.flutter.dev/ui/adaptive-responsive/best-practices)) | Do not lose a half-typed ticket on rotation |
| Colours and sizes | Keep `Hy` | A new package brings a second style |

## 7. Order
| | Work | Size | Why |
|---|---|---|---|
| 1 | Site app: space in the thousands, question on 1000 times too much | small | Prevents a false amount |
| 2 | Office on phone: amount always visible, two lines | medium, page by page | Most useful for a manager outside |
| 3 | « À décider » in sentences | small | Faster reading |
| 4 | The name and « votre photo a servi » | small, needs the server | The reason to love it |
| 5 | Small decimals, aligned digits | small | Beauty that also helps |

Items 2, 3 and 5 wait for the test with three people. Item 1 should not wait.

## 8. Limits
- Mercury was used in its demo; nothing was sent. Wise, Wave, Flouci, Raken, Fieldwire, CompanyCam: store pictures only. Stripe, Qonto, Pennylane and Ramp were not opened.
- The two Flutter pages and the Google and Nielsen pages were read through a summary made from the full page. The page of CompanyCam reviews refused to open.
- The Tunisian habit of millimes is not measured.
