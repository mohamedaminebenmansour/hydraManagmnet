# Roadmap: base, money, map

Written on 22/12/2026. **The order is the owner's** (22/12/2026, evening): first complete what makes the system a system, then get the
money right, then begin the map; the money code does not stop. How to cut each step is Claude's proposal.
Merging this page does not start any code: `TASKS.md` says what may start. Why: [8-VISION-REVIEWED.md](8-VISION-REVIEWED.md).

## 1. The order is right, with one correction

The base first is right: money on a weak base gives figures nobody trusts. The map last is right too: a map without article and money is only a picture.

**The correction: do not wait for the whole base.** A comparison with large ERPs gives a long list: departments, Arabic, board with columns,
drawing on a PDF, links with other software. None of these makes a payment wrong. Finishing them first would take the time of the trial,
and the trial is the only proof that HYDRA works. So the base is cut in three:

- **before real money**: without it, a figure can be lost or changed without anybody knowing;
- **beside the money**: it saves time each day, and another account can do it without touching the money code;
- **later**: only when a real user asks for it.

## 2. The three tracks

| | Track 1: base | Track 2: money | Track 3: map |
|---|---|---|---|
| Question | Can we trust what is saved? | Do we see the danger in time? | Does the site give the figures by itself? |
| Now | T79, T80, then T81 to T83 | T85, T65, then T63, T64 | Specification only (T84), and a test on paper |
| Modules touched | platform, purchase, user, organization | cash, market, cost | field, then a new one |
| Moves on when | Gate A | Gate B | Gate C |

### Track 1: base

| Step | What | When | Task |
|---|---|---|---|
| B1 | « Someone else changed this » on orders, invoices, suppliers, sites, users. It exists on contracts, markets, décomptes and « Prévision » | Before real money | T79 |
| B2 | The items on access. The owner holds the list; it is written here once the repository is private | Before real money | T80 |
| B3 | Real server, copy in a second building, one restore done | Before real money | T54, O11 |
| B4 | HYDRA can start a job at a fixed hour. First two uses: one e-mail each morning with what waits for you, and the Monday report | Beside | T81, T61 |
| B5 | Suppliers and articles from an Excel file, with a preview and a warning on similar names | Beside. Before the trial if more than about 50 suppliers | T82 |
| B6 | The tab « Historique » on every page. The changes are already recorded | Beside | T83 |

**Later, only on request**: departments, rights with an end date, steps in parallel, board with columns, one search box for everything, phone alerts,
WhatsApp and SMS, comments on a PDF, public holidays, Arabic, links with other software.

### Track 2: money

| Step | What | Why here | Task |
|---|---|---|---|
| A1 | Rates (TVA, retenue à la source) with a start date | A rate that changes must not change old papers. The accountant confirms the rates (`52` H-15) | T85 |
| A2 | Client décomptes in « Prévision »: filing date + **the real delay of this client**; a person can change the date. Dates to recover retentions and cautions | Late payment is the largest danger, and the forecast does not know it | T65 |
| A3 | One closed month, then one live month beside the Excel | The only proof | T12 |
| A4 | Cost against work done, per lot; material not yet laid shown apart | Danger 6 | T63 |
| A5 | Register of extra works and client delays | Work done and never asked for | T64 |
| A6 | « Dangers »: at most three, each with an amount, a date and an action | It only reads A1 to A5. Built earlier, it would show wrong alarms | not a task yet |

A2 before A3 is **a change**: T65 was planned after the trial. It is the one new money feature worth adding first, because without it the trial shows the past and not the
danger. A4 to A6 stay after the closed month: they need real figures to be tested.

### Track 3: map

| Step | What | Code? |
|---|---|---|
| M0 | Two weeks, one site, one team leader: each photo sent with the step and the metres, typed by a person in « Saisies de terrain » | No |
| M1 | Specification of the **line**: sections, points, steps, place + article (T84) | No |
| M2 | In the office: one pipe drawn as a straight strip, coloured by step, from the accepted entries. No satellite background yet | Yes |
| M3 | The accepted metres prepare the attachement. A person approves | Yes |
| M4 | The strip on a real map, and « Fiche du lieu »: everything about one place (`docs/product/PROJECT-MAP.md` §4) | Yes |
| M5 | The phone sends to HYDRA: steps S0 to S8 of `docs/modules/terrain-mobile.md` | Yes, both repositories |
| M6 | Time slider, weekly plan, dangers by place | Yes |

The strip comes before the real map because it already gives the attachement, and it needs no paid map background. The phone comes after M3 because its data must have somewhere to go.
The freeze of the phone app (D123) stays.

## 3. The gates

| Gate | It is open when |
|---|---|
| **A**, before real money | T79 and T80 merged · one restore done on the real server · repository private · agreement signed · the lawyer has answered. The full list is in [2-TO-ONE-REAL-SITE.md](2-TO-ONE-REAL-SITE.md) |
| **B**, the money is right | One closed month gives **the same totals as the Excel**, to the millime · every payment has a source or a written reason · the forecast shows the client money at its probable date · one month is used by two people without help |
| **C**, code of the map | Gate B · M0 done: at least 8 entries of 10 have step and metres without a reminder · T84 accepted by the owner |

If M0 fails, change the way of asking before writing any code. A phone app would not repair it.

## 4. Who does what

One account at a time works on the money code (`TASKS.md`). Two accounts never take the same module.

| Who | First | Then | Not now |
|---|---|---|---|
| **Account 2** | Bring PR #201, then #202, up to date with `main` (both conflict on `TASKS.md` only) | T79, T85, then the specification of T65, and its code | A4 to A6, map, phone |
| **Account 1** | T84, the specification of the line (documents only) | T81, T82, T83, one branch each | cash and market code |
| **Owner** | Start now what takes weeks: O11 server, O6 agreement, O12 lawyer. Then O10 before O9 | Choose the site, the closed month and the team leader of M0. Find the dates of the last five client payments | New ideas: write them in `TASKS.md`, stage 4 |

T79 goes to account 2 because it touches orders and invoices, which the money code reads. T80 waits for the private repository, then goes to the free account.

## 5. The same order, seen from six jobs

| Job | What they would say |
|---|---|
| Finance manager | « A forecast without my client's payments is not a forecast. » → T65 before the trial |
| Accountant | « The rate of last year must stay on the papers of last year. » → T85 |
| Site manager | « I give data if it takes one minute and I get something back. » → M0 before any app |
| Hydraulic engineer | « Metres without a place cannot be checked. » → article + place in T84 |
| Software architect | « Two accounts in the same files lose a day to conflicts. » → one module, one account |
| Product manager | « No user yet. The next feature is a user. » → gate A is worth more than any new screen |

## 6. Questions for the owner

1. T65 before the trial, as written here? *(recommended: yes)*
2. Which site and which team leader for M0?
3. What was the real delay of the last five client payments?
