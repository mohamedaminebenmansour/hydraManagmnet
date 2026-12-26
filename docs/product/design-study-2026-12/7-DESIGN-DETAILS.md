# 7. Every design detail: what professionals do, and what HYDRA does

26/12/2026, at the owner's request. **Proposals**, documents only, invented data only. `DESIGN-PLAN.md` (D266) wins.
Drawn on the canvas « HYDRA, three design directions », last row, « The guide » (<https://claude.ai/artifact/F4su5Vd6Pvr58DKtTLWCsH>, private to the owner).
Exact sizes: [6-DIRECTION.md](6-DIRECTION.md) §2. Each web component in detail: [1-COMPONENTS.md](1-COMPONENTS.md). This page says **when to use what, and how it works together**.

## 1. The one idea
A professional screen is not one with beautiful pieces. It is one where **the same thing always looks the same and is always at the same place**:
the eye stops searching. Judge each detail by three questions, in this order:

1. **Seen?** In five seconds, does the person know where they are and what waits?
2. **Faster?** Fewer looks, fewer presses, less to remember than before?
3. **Beautiful?** Only after the two others. Most of it comes from space, alignment and few colours.

**HYDRA has almost all the good pieces. Its problem is that old and new pieces live together** (§9). Finishing the move gives more than any new design.

## 2. Page, margins, layout
**The rule of space: close = same thing, far = another thing.** A label nearer to the next field than to its own is the classic mistake [1].

| Between | Space |
|---|---|
| A label and its field, a title and its detail | 4 |
| Two buttons, an icon and its word | 8 |
| The tools and the list | 12 |
| Two fields; inside a card; the title and the tools; side of a phone page | 16 |
| Two parts of a page; side of a computer page | 24 |
| Two subjects that have nothing in common | 40 |

Six values, no others. Many systems count in steps of 4 or 8 px [2][3]: with few values, things line up without effort.

**Five layouts, one question each**: work (« que dois-je faire ? »), list (« où est-ce ? »), record (« que s'est-il passé ici ? »), form (« est-ce juste ? »), summary (« est-ce que ça va ? »).
A page that answers two questions is two pages.

- Fixed order: title and one sentence of figures, main button at the right, tools, content. Never something between the title and the work.
- A form stops at 560 px. A table takes the whole width. A text stops near 90 characters.
- Width: HYDRA changes its layout at 14 widths or more (640, 600, 860, 720, 400, 760, 480, 900…). On a tablet, half of a page can be « phone » and the other half « computer ». **Keep three**: 640 (phone), 860 (the menu closes), 1024 (dense tables start).

## 3. Menus

| Menu | Use | Rule |
|---|---|---|
| Side menu | The places | At most 7, icon **and** word, second level under its place. Stays where it is |
| Bar at the bottom (phone) | The 3 to 5 daily places | Always visible; the rest under « Plus » |
| Tabs | Faces of one same thing | 7 at most, on one line. Never steps, never filters |
| « Plus » on a line or a page | Rare acts | Written words. The dangerous act last, after a line |
| Search (Ctrl K) | Who knows the name | Does not replace the menu |

**Mistake to avoid**: hiding an act used every day in « Plus » to make the page look clean. Clean and slow is not professional.

## 4. Card, line or table
Cards take more room and hide the order; a list is faster to search and to compare [4].

| Need | Piece |
|---|---|
| Compare the same facts of many things | **Table** |
| Find one thing, open it | **Line**, 64 px |
| Things of different kinds, or a decision with its proofs | **Card** |

- A card: 1 px line, 16 inside, corners 10, no shadow. No card inside a card. Two buttons at most.
- The whole card opens, **or** it has buttons. Not both: the person does not know what a touch does.
- Order inside: who and how much, for what, the one doubt, the act.

## 5. Dashboard and charts
A dashboard is not a wall of figures. Each figure = **number + comparison + act**. « 24 310 » alone says nothing; « 6 200 de plus que la semaine dernière, voir les 4 factures » does.

- 3 to 5 figures, then one or two charts, then the list to act on. The person who does the work sees the list first, not the figures.
- Bars to compare, a line for time, one divided bar for a total. No pie, gauge or 3D: lengths are compared better than angles.
- One colour; red only for the bar where somebody must act, with the words beside it.
- **Test of a figure**: « who changes what, when it moves? » No answer: remove it.
- Unknown is « — » with the reason, never 0.

## 6. Messages: eight levels
**Take the quietest one that works.** People complain first about too many messages [5]; an app that shouts is switched off, and then the urgent one is lost too.

| | Piece | When | Leaves |
|---|---|---|---|
| 1 | Under the field | One value is wrong. Say the right value | When corrected |
| 2 | Alert in the page (`hydra-alert`) | The act failed, or something is missing. **Beside the act** | When solved |
| 3 | Corner message | A small act worked **and the page does not show it** | 5 s |
| 4 | Side panel (`hydra-panel`) | Look at one line, fill a form | By the person; asks if text would be lost |
| 5 | Question (`hydra-ask`) | We **cannot go back**: money sent, thing deleted | An answer |
| 6 | « À faire » (bell) | Something waits for me | When it is done, not when it is seen |
| 7 | Banner | All of HYDRA is concerned | By the person. One at a time |
| 8 | Notice on the phone | The five cases of `prevenu.md` | — |

Carbon uses the same ladder: beside the thing, corner, banner, window; and no timer on a critical message [6].

- **Error = three parts**: what happened, why, what to do. « Erreur 400 » and « Une erreur est survenue » are forbidden.
- **A question must be rare.** Asked every day, people press without reading; keep it for serious acts and write the act on the button, not « Oui » [7]. If we can undo, no question: do it and offer « Annuler ».
- **A pop-up never opens by itself**: no welcome, no news, no advice on top of the work.
- **The bell counts work, not news.** 47 unread news = a number nobody looks at.
- Colours: red = act now or refused; orange = waits or look; blue = to know; green = finished. At most one alert open per page part.

**Notices on the phone are already well decided** (D299): nothing before a yes, five cases, hours of the company, several = one, no name and no amount. **Add nothing to that list** without removing one.

## 7. Buttons, icons, forms, states

- **One blue button per page.** The others are white; « Annuler » is only a word; red appears only inside a question.
- The button says the result: « Payer 1 250,000 TND ». It stays pressable and explains what is missing: a grey button is a wall without a door.
- After the press: the button shows it works in less than 0,1 s and cannot be pressed twice.
- **Icon always with its word**, visible, not on hover: very few icons are understood by everybody [8]. One family, line style, 18 to 24 px. One meaning = one icon (`icons.ts` is the only list).
- Exceptions without a word: close, search, previous and next; they carry a name for screen readers.
- Form: one column, label **above**, 5 fields visible, the rest under « Plus de détails ». What HYDRA knows is filled and says where it comes from. Never the label inside the field as grey text: it disappears when typing.
- State: icon + colour + word. Never colour alone. One per line, the worst.

## 8. Office and site: same HYDRA, two faces
**Read on the newest branch of `hydra_v0` (26/12/2026), not on the old copy of the owner's PC.** The app was rebuilt: its `DESIGN.md` and `tokens.dart` are good and take the web colours. Do not redesign it.

| | Office (web) | Site (Flutter) |
|---|---|---|
| Touch | 44 | 64, main button 72, 12 between two |
| Text | 13, 15, 17, 26, 32 | 16, 18, 24, 32 |
| Choose | Words, menus, tables | Pictures with a word, five at most |
| Main button | Top right, or bottom of the panel | Bottom, whole width |
| It worked | The list changes | « Envoyé », « Annuler » for 5 s |
| Window | Side panel | Sheet from the bottom. No question « êtes-vous sûr ? » (0 dialog in the code) |
| No network | Text kept, « Réessayer » | Normal case: « 3 en attente, envoi dès le réseau » |
| Direction | Left to right | Also Arabic: `start` and `end`, never left and right |

**Same everywhere**: the words, the four state colours, the meaning of each icon, the blue.

**Flutter, for who codes it**: one `ThemeData` made from `tokens.dart`; never `Colors.x` or a size in a page; Material widgets keep their keyboard, screen reader and large text behaviour.
Two differences to know, none is an error for the user today:

1. Two values are not those of the web: `brandDark` `#024871` (web `#03588a`) and `brandSoft` `#E6F1F8` (web `#e6f0f6`). Take the web ones at the next change.
2. The home buttons have five colours: green for « Livraison » and red for « Problème » also mean « finished » and « act now » elsewhere. Accepted: the picture and the place make the difference, and changing now would lose the habit. **Never use these colours outside the home buttons.**

## 9. What is wrong today on the web, measured
Counts in `frontend/src/app/features` and `shared`, tests left out, on `33e81147`.

| Old | New | What the person feels |
|---|---|---|
| 313 PrimeNG buttons | 755 `hydra-button` | Same blue already (`core/theme.ts`), but another height, other words, another place |
| 49 `p-dialog` | 101 `hydra-panel` | Sometimes centre, sometimes side; only the new one asks before losing the text |
| 702 icons by raw name | 371 `hydra-icon` | One meaning, several drawings |
| 269 errors in the corner | 11 `hydra-alert` | The error is far from what must be corrected |
| Sizes of 10, 11, 12, 14, 16, 18, 20 px | Five text sizes | « Not finished », without knowing why |
| 154 `title="…"` | 3 `hydra-peek` | Text that a finger or the keyboard never sees |

One fault found: `--hy-text-m` is used in 4 files and **does not exist** in `_tokens.scss` (`push-choice`, `purchase-taxes`, `month-compare`, `process-hub`): these titles take the size around them. Correct with `--hy-text-l`.

A count says how much is left, not how much it hurts: a page opened once a year can wait.

## 10. Order: the most time saved first
Not before the test with three people (6-DIRECTION §7). Not « all buttons », then « all icons »: **one page at a time, whole**, else HYDRA is uneven for months.

1. **Shared files only**: chantier name on one line (83 → 56 px), first line at 190 px, `--hy-text-m`. One small task, seen on every list.
2. **Money errors beside the act**: payment, cash, invoice. Highest cost when missed.
3. The pages of 6-DIRECTION, in its order, each one made whole: buttons, icons, sizes, windows, errors.
4. **A lock**: a check that refuses a raw size, `p-dialog` or `pi pi-` in a *changed* file. Without it, the old look comes back.
5. The rare pages: when somebody touches them for another reason.

**Before saying a page is finished**: its question is clear in 5 seconds · one blue button · first line high enough · tokens only · every error says what to do · keyboard, phone 390 px, text at 200 % · nothing, loading, error and « no right » are drawn · presses counted, not more than before.

## 11. Refused, and why

| Idea | Why not |
|---|---|
| Dark mode, colours per company | Double work to check for no minute saved |
| Icons alone to look modern | Slower for who is new, and site people change |
| Dashboard each person arranges | On the phone two people no longer see the same thing |
| Pop-up tour at the first visit | Closed without reading. An empty page that explains is better |
| Badges, points, animated success | Attention without work |
| Copy the look of a famous app | They sell or entertain; HYDRA must be read fast and right |

## 12. Sources
**Read in full**: [1 form space](https://www.nngroup.com/articles/form-design-white-space/) · [4 cards](https://www.nngroup.com/articles/cards-component/) · [5 too many notices](https://smashingmagazine.com/2025/07/design-guidelines-better-notifications-ux/) · [6 Carbon, notifications](https://carbondesignsystem.com/patterns/notification-pattern) · [7 questions](https://www.nngroup.com/articles/confirmation-dialog/) · [8 icons](https://www.nngroup.com/articles/icon-usability/).
**Search summary only**: [2 Atlassian](https://atlassian.design/foundations/spacing) · [3 Azure DevOps](https://developer.microsoft.com/en-us/azure-devops/design-basics/spacing) · [Android screen sizes](https://developer.android.com/design/ui/large-screens) · [Salesforce, levels of notice](https://lightningdesignsystem.com/guidelines/notifications/overview).

The rest is professional judgement or a rule already in HYDRA, not a measurement. **No source is about small Tunisian building companies**: the test with three people is the only proof.
