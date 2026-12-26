# The next twenty steps: from « used by one » to « bought by several »

> 26/12/2026, account2. It follows [`ROAD-2.md`](ROAD-2.md): its steps 21 to 28, 30 to 34, 37 and 38 are built. The owner's go for steps 41 to 50 was given the same day (« go code automatically 10 steps »).
> Invented figures only. Goal unchanged: a real company works in HYDRA by **24/02/2027**.

## 1. The verdict
**HYDRA is now a complete program for one company. It is not yet a product for several.** Read in the code, not guessed:

| Found on 26/12/2026 | Why it stops a sale |
|---|---|
| **HYDRA cannot open a second company.** The server makes one, the first time it starts (`BootstrapRunner`). Nothing else creates one | The second customer waits for a developer |
| No trial, no end of subscription, no read-only state | Either everybody works free for ever, or somebody is cut by hand and loses trust |
| Nobody sees that a company stopped using HYDRA | The first sign would be the phone call « we stop » |
| The accountant gets the ZIP of the whole company, or nothing | He is the person the gérant listens to. If HYDRA gives him work, he says no |
| The dashboard was measured with 1,000 payments | A company of three years has 10,000. The first customer would be the first slow one |

**More modules would not help.** Offers, network map, catalogue C3, accountant's register: all wait until somebody asks for them (`ROAD-2.md` §7).

## 2. What each expert says
| Who looks | What decides success now | Step |
|---|---|---|
| **Business** | Three companies must say a price before we write one. Until then: trial of 30 days, and the end is polite | 43, 58 |
| **Owner of a company** | « If I stop paying, is my data gone? » The answer is a rule of the program: read everything, take everything, always | 43 |
| **Gérant** | His accountant must like it | 45, 51 |
| **Finance** | A missing cost must never look like a good margin | 47 |
| **Chef de chantier, worker** | An answer with a name, and « your photo was used » | 48 |
| **System design, security** | **No page of super-administrator on the internet.** Opening, stopping and counting companies are commands typed on the server by who holds it. One address less to attack | 42 to 44 |
| **Database** | Two companies in one database: every number that must be unique is unique **by company**. A test reads all the indexes | 50 |
| **Performance** | Three years of payments, same limits | 49 |
| **Architect** | One server and one database stay right up to some tens of companies. No micro-service, no database for each customer | – |
| **Angular, design** | No restyling before the test with three people. Only what prevents a wrong amount comes before | 46, 55 |
| **Flutter** | The question « did you mean 20 TND? » must also be on the phone, where the amount is typed | 53 |
| **Tests** | GitHub needed more than 20 minutes on a slow computer. A check that people wait for is a check people go around | 41 |

## 3. The twenty steps
One step = one branch. Same recipe and same « finished » as `ROAD.md` §5.

| # | Step | Task | Waits for a person |
|---|---|---|---|
| | **Block A. Ready to be sold (built now, without anybody)** | | |
| 41 | The server tests on GitHub in two halves, at the same time | T203 | — |
| 42 | A new company in one command: `hydra company new` | T204 | — |
| 43 | Trial, subscription, end: read-only, never locked out of its data | T205 | the price comes later (58) |
| 44 | `hydra companies`: who works, who stopped, without reading their data | T206 | — |
| 45 | The month of the accountant, in one file | T207 | the accountant reads one (56) |
| 46 | « Vouliez-vous dire 20 TND ? »: dinars or millimes | T208 | — |
| 47 | « Aucun coût écrit »: no false margin of 100 % | T209 | — |
| 48 | The site is answered: a name, and « votre photo a servi » | T210 | — |
| 49 | Three years of work, as fast as the first month | T211 | — |
| 50 | Two companies on one server: the proof | T212 | — |
| | **Block B. The real month (from 1 February)** | | |
| 51 | One accountant, several companies: he chooses the company after the sign-in | T213 | one accountant with two customers |
| 52 | *Kept empty*: faults of the first week | T190 | the trial |
| 53 | Phone app: the question of 46, the name of 48, one real phone | T214 | an Android phone |
| 54 | Catalogue: HYDRA proposes the name of a material | T137 | the trial shows many names for one thing |
| 55 | The pages of the office on a phone: the amount always seen, « À décider » in sentences | T215 | the test with three people |
| 56 | What the accountant corrected in the file of 45; the issued invoice (T35 S2) | T216 | accountant: K-08, K-10 to K-12, K-19 to K-24 |
| 57 | *Kept empty*: faults of the month, most frequent first | T193 | the trial |
| | **Block C. The second customer (from March)** | | |
| 58 | The price: three companies, one page each, after they saw their own month | T217 | the owner |
| 59 | The account with the main contractor, or the personal link of the subcontractor: the one that customers ask for first | T26 or T180 | customers; lawyer for the link |
| 60 | The second company works one week, and calls fewer than five times | T194 | a company that says yes |

**If one thing slips, let it be 54, 55 or 59. Never 50, 52 or 57.**

## 4. Block A in detail
### 41 — Tests in two halves (T203)
Two computers at once, each half of the classes chosen by the first letters of a print of the name, so a new class falls by itself in one half. The check called `backend` stays (GitHub requires it) and is green only when both halves are. **Done**: both lists together = every test class, once; a test of the tool proves it.

### 42 — `hydra company new` (T204)
**Do**: a command on the server: name, name and e-mail of the gérant. It makes the company, its head office, its gérant; prints a password of one use. The first start uses the same code.
**Rules**: CO1 only on the server, never by an address. CO2 an e-mail already known is refused with a sentence. CO3 half a company never exists: all or nothing. CO4 the same command typed twice does not make two. CO5 the password is shown once, asked again to be changed, and never written in a log.
**Done**: from the command to « Mise en route » of the new gérant; the first company sees nothing of it.

### 43 — Trial and subscription (T205)
**Rules**: AB1 three kinds: trial (30 days, a setting), subscription (with an end or without), stopped. AB2 the gérant alone sees the end, from 14 days before; nobody of the site ever sees it. AB3 after the end, 7 days more as before. AB4 then **read-only**: every page opens, « Mes données » and the Excel work, nothing is written; the sentence says who to call. AB5 the phones of the site keep what was said and send it when the company comes back: nothing is lost. AB6 nothing is ever deleted by a date. AB7 no price and no card in HYDRA. A company of before the step has no end.
**Done**: each kind played by the clock; every writing address refused in read-only by one door, not by a list.

### 44 — `hydra companies` (T206)
One line a company: people, people who came this week, entries of the week and of the week before, last day of work, open « Un souci », size of files, end of the trial. **Rules**: SU1 counts only: no name of chantier, supplier, person, no amount. SU2 « à appeler » when a company that worked does half less, or nobody came for 5 working days. SU3 typed on the server, nothing on the internet.

### 45 — The month of the accountant (T207)
One ZIP for one month: purchases, sales, bank, cash boxes, withholdings, what is owed at the end, and the papers, each file named like its line. **Rules**: CP1 same figures as the pages, to the millime. CP2 a line without paper is in the list « À demander ». CP3 HYDRA writes no account number that the company did not give. CP4 a month not closed is marked « Provisoire » in the name of the file. CP5 what was sent before is said: lines changed since the last file. **Not**: no format of an accounting program before an accountant names his.

### 46 — Dinars or millimes (T208)
In Tunisia people say prices in millimes, and a well-known payment app is typed in millimes. « 20 000 » for 20 dinars is a real danger. **Rules**: MI1 an amount far above what is usual here, that becomes usual divided by 1,000, asks: « Vouliez-vous dire 20 TND ? ». MI2 one press corrects; it never blocks. MI3 usual = the money in the box, else the amounts of the last 90 days of this kind. MI4 the company can turn it off (« Contrôles »). MI5 the office sees the same question on a request sent by a phone.

### 47 — « Aucun coût écrit » (T209)
A price sold with no cost linked is shown today as « Gagne 100 % ». It becomes « Aucun coût écrit », in its own group, out of the best prices.

### 48 — The site is answered (T210)
Accepted says by whom, if the company agrees (a setting). A photo that helped (a souci closed, a request served, a line of an attachement) says one true sentence. **Refused**: points, medals, ranking of people.

### 49 — Three years of work (T211)
`big-company.sql` with ten times more payments. The same limits as `vitesse.md`. No amount kept aside (VI-5).

### 50 — The proof (T212)
Two companies made by the command live the same day on one server: same numbers of orders, same names of suppliers, one becomes read-only, takes its data and comes back. A test reads **every** unique index and says which ones cross two companies. Backup and return with both.

## 5. What only the owner can do
| # | Do | Because |
|---|---|---|
| 1 | Merge 286, then the branches of block A in order | Everything after stands on it |
| 2 | Lawyer (O12, Y-07 to Y-15), private repository (O9, O10), Tunisian server (O11), the trial company (O6) | **This is what is late, not the code.** Same list as `ROAD-2.md` §9 |
| 3 | Give one file of step 45, with invented data, to an accountant | He will correct it in ten minutes. No AI can |
| 4 | Three people try « Dire », « À payer », « À décider » without help | Unlocks 55 |

## 6. Not known
- What a company would pay, and by month or by year. Asked in 58, not guessed.
- Whether accountants want Excel, or the file of their program. Asked in 56.
- 30 days of trial, 7 days more, 14 days of warning: starting values, all settings of the server.
