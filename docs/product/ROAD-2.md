# The next twenty steps: from « built » to « used »

> 25/12/2026, account2. Task **T196** (documents only). It follows [`ROAD.md`](ROAD.md): steps 1 to 20 are merged, « À écouter » (T176) is built.
> **A proposal.** The owner's go is the prompt of §8 given to an account. Goal: a real company works in HYDRA by **24/02/2027**.
> Invented figures only.

## 1. The verdict, before the steps
**HYDRA no longer lacks modules. It lacks one real month.** The chain contract → material → work → invoice → payment → bank is built and tested with invented data. Nobody has worked in it. Twenty more modules would make a bigger thing that nobody uses.

So the twenty steps follow one sentence of the owner: *the data comes to the office without extra work for the site*. Three consequences:
1. **The site speaks, the office types.** This is not « no work »: the work moves to one person. If 40 voices arrive a day at 90 seconds each, that is one hour a day. (40 and 90 are examples, not measures.) The first enemy is therefore a slow listener, not a missing screen: step 24.
2. **Three steps are kept empty on purpose** (29, 35, and the end of 21). The trial will find problems nobody can list today. A plan without room for them would be broken in its first week.
3. **Code is not what is late.** Ten steps were written in a day. What is late: the lawyer, the agreement, the private repository, the Tunisian server (O6, O9 to O12). **No AI can do them. Each week without them moves the real month by a week.**

## 2. What each expert says
| Who looks | Good today | What fails first in real life | Step |
|---|---|---|---|
| **Owner of a company** | Sees who has each payment, and the paper behind it | Nobody tells him whether his people use it, so he learns too late | 28 |
| **Business** | A clear reason to buy: proof of each payment, and no more « I told you by phone » | No price tested, no second company. Do not choose a price by reading: ask three companies after the trial month | 40 |
| **Gérant** | « À regarder ce mois », dossier in one PDF | Wants the answer on the phone, in two presses, not on a page of 40 lines | 23 |
| **Chef de projet** | Contract, attachement, three quantities | The contract does not say the days nor the notice, so « who made whom wait » stays an argument | 30, 31 |
| **Chef de chantier, chef d'équipe** | « Dire », four pictures | No network. The phone app has no « Dire » yet | 22 |
| **Subcontractor** | A « Relevé » he can sign or contest | He speaks on WhatsApp and gets no answer there: the office must press and send it | 24, 36 |
| **Buyer, storekeeper** | Requests with an owner, true delivery | Two voices for one need. « Déjà connu » exists; the list must show the likely twin | 24 |
| **Finance, accountant** | One debt, one amount, on every page | Issued invoice and withholding wait for the accountant (K-08 to K-12, H-15) | 39 |
| **Mechanic, workers** | Breakdown in three answers, hours by trade | Learns of a breakdown when he opens the page | 23 |
| **Architect, system design** | One server, one database, modules with one owner per table: right for this size. **No micro-services, no message broker** | Sounds live in the database: 40 a day of 150 kB is about 2 GB a year for each company, in every backup | 25 |
| **Spring Boot** | One transaction per act, a clock that never sends twice | The clock holds e-mail only; pushing to a phone must leave **after** the commit, or a slow outside service blocks a payment | 23 |
| **Angular** | Signals, one grid, one panel, lazy pages | First download 678 kB (171 kB compressed) against a goal of 500 kB | 26 |
| **Database** | Row security forced on every table, history on every change | `V161` lost the rights of a view once. Only a test that reads **all** views stops the next one | 27 |
| **Security** | Second step at sign-in, limits, strict headers, revocable phones | A list of refused rights written by hand forgets the newest address | 27 |
| **Design, UX** | One blue button per page, French words, 390 px | Tested by us, never by a person who does not read | 21, 28 |
| **Flutter** | Offline, outbox, pictures, three languages (steps 0 to 4 of its own plan) | Never installed on a real phone in the field | 22 |
| **Performance** | « À payer » from 50 s to 3 s with 200 contracts | Measured once by hand; nothing stops it from coming back | 26 |

### Where the experts disagree with an idea, and what we do instead
| Idea | Answer |
|---|---|
| The voice becomes words, then data, by itself | Not now. The published error rates for Tunisian speech are about one word in three, and quantities were never measured. A wrong « 110 » is a wrong order. D160 stands. Keep the sound beside each corrected request: this is the test material for later (T181), if the owner lifts D160 and people consent |
| HYDRA reads the WhatsApp **group** | Impossible the clean way: Meta does not give groups to the connected number. Tools that read the phone's WhatsApp break its rules and can lose the number. Never |
| Record the calls | Never. « Noter un appel » is one line |
| Subcontractor's own account | Still later. A link without a password (T180, step 36) after three of them ask |
| A web page that works without network | No. The phone app does it already. Two offline systems = two ways to lose data |

## 3. The twenty steps
Same recipe and same « finished » as `ROAD.md` §5. One step = one branch. Dates are targets.

| # | Step | Task | Lane | Target | Waits for a person |
|---|---|---|---|---|---|
| | **Block A. Real people can start** | | | | |
| 21 | One full day played with the voice, all faults corrected | T182 | both | 30 Dec | the owner merges T176 |
| 22 | « Dire » and WhatsApp share in the phone app, without network | T183 | B | 8 Jan | one Android phone |
| 23 | « Prévenu tout de suite » on the phone | T184 | B | 12 Jan | — |
| 24 | Ten voices in ten minutes: a fast listener | T185 | B | 14 Jan | — |
| 25 | Sounds and photos: where they live, how long, who may hide one | T186 | B | 18 Jan | lawyer for the delays |
| 26 | Fast on a cheap phone, and kept fast | T187 | A | 12 Jan | — |
| 27 | Every address tried by the wrong person | T188, T80 | A | 16 Jan | — |
| 28 | The trial kit: numbers of use, « Un souci ? », one sheet per role | T189 | A | 20 Jan | — |
| | **The real month starts: one chantier, beside the Excel** | T12 | owner | **1 Feb at the latest** | O6, O9, O10, O11, O12 |
| | **Block B. The contract works, during the real month** | | | | |
| 29 | *Kept empty*: faults of the first week | T190 | both | 8 Feb | the trial |
| 30 | The facts of the contract beside the signed paper | T177 | A | 5 Feb | — |
| 31 | The clock of material: who waits for whom | T178 | B | 12 Feb | — |
| 32 | « Relancer »: the letter that asks, with its proof | T191 | A | 12 Feb | — |
| 33 | Contract models, French and Arabic | T179 | A | 20 Feb | lawyer before a real signature |
| 34 | Before the work, before the month closes: what is missing | T42 | B | 22 Feb | — |
| 35 | *Kept empty*: faults of the month, most frequent first | T193 | both | 28 Feb | the trial |
| | **Block C. Less typing, more truth, after the month** | | | | |
| 36 | The personal link of a subcontractor: he speaks, he sees the answer, without a password | T180 | B | March | three subcontractors who want it, the lawyer |
| 37 | Material and fuel: given against laid | T41 | B | March | — |
| 38 | Margin per price: sold, bought, left | T39 | A | March | T26 if the client is a main contractor |
| 39 | The issued invoice, to the end | T35 S2 | A | March | accountant K-08, K-10 to K-12 |
| 40 | The second company | T194 | both | April | a company that says yes |

**Usable on 24/02** means steps 21 to 31 and the real month running. 32 to 35 may slip. **Never shorten 21, 25, 27.**
If the trial site is paid by a main contractor (question U-01), **T26 goes before step 30**.

**Lanes.** A: `cash/`, `purchase/`, `subcontract/`, `market/`, `letter/`, security. B: `voice/`, `need/`, `field/`, `stock/`, `notice/`, `hydra_v0`. Never two writers in one folder; one account at a time on the money code.
Migrations: take the next free number when the branch is **ready**, after `git fetch`; two open branches with the same number = the second renames before its first merge.

---
## 4. Block A

### Step 21 — One full day played with the voice (T182)
**Why**: twenty steps were tested one by one. A company uses them on the same morning.
**Do**: after the merge of T176, play `docs/core/FULL-STORY.md` on `main` with a new chapter: voice from WhatsApp → request → order → true delivery → given to the subcontractor → attachement → invoice → payment → bank → dossier. One person per role, at 390 and 1280 px. Write each fault, correct it, one commit each.
**Also**: `say.svg` and `danger.svg` in `hydra_v0`; `domutils` to 4.1.0 (one high and two medium alerts; development tool only, it is not in what users download).
**Done**: the story runs by script without a stop, twice; the dossier of the payment reaches the voice that started it (new link in `DossierLinks`; without the right to hear, the step is absent: CH5).
**Not**: no new page.

### Step 22 — « Dire » in the phone app (T183)
**Why**: a chantier often has no network, and the web page keeps nothing once closed.
**First**: the owner merges the open branch of `hydra_v0`; install the app on one real Android phone; its plan says steps 3 and 4 were never on one.
**Server**: kind `MESSAGE` in `POST /api/mobile/entries` → `VoiceIntake`, sound by `PUT /api/mobile/media/{id}`; `GET /api/mobile/entries` answers `heard`, `asked`, `became`, `closed`. Shared examples in `contract/mobile/examples/`, in both repositories.
**App**: fifth button « Dire »: press, speak, send, 3 touches; also « Partager » from WhatsApp into the app (Android intent `audio/*`; the plugin does not document sound, so try it on the device first; else a small native receiver). « On vous demande une précision » plays the question and answers by voice.
**Rules**: the id is made on the phone; the hour said is the hour of the phone with its gap; a message without a chantier is not possible.
**Done**: in airplane mode 20 messages, then the network: 20 in « À écouter », once; app killed in the middle: nothing lost; a file of WhatsApp shared arrives with its sender asked.
**Not**: no list of the office in the app.

### Step 23 — « Prévenu tout de suite » (T184)
**Why**: urgent is late after 4 hours, but only for who opens HYDRA. The morning e-mail is once a day.
**Do**: web push for the office and the gérant, local notification of the app at each synchronisation for the site.
**Rules**: PT1 off until each person says yes on their device. PT2 no name, no amount, no chantier: « Un message urgent attend » (same reason as MM5). PT3 only five things: urgent message, question to me, answer to me, payment to decide, my request refused. PT4 the company chooses the hours; nothing at night except « danger ». PT5 several in 10 minutes = one. PT6 it leaves **after** the commit, from the clock, never inside the act; if the service is down, the act is still kept.
**Data**: `push_device` (org, user, endpoint, keys), deleted at sign-out and when the service answers « gone »; `notice_sent` is reused so nothing leaves twice.
**Security**: the address comes from the browser: accept only the known push services by a list, https only, no redirect, so nobody makes our server call an inner address. The two signing keys are server settings, never in git.
**Done**: urgent message → notice in less than a minute; signed out → none; other company → none; tests with a false push server.
**Limit to say**: on iPhone only when HYDRA is installed on the home screen.

### Step 24 — Ten voices in ten minutes (T185)
**Why**: one hour a day of listening is where people give up.
**Do**: finishing a message opens the next one by itself; « Suivant » and « Précédent »; space = play, 1 to 4 = the four big buttons; « Confier à… » (owner of the message changed, with a word); **known speakers**: a WhatsApp sender met once is proposed with their subcontractor and last chantier; on « Créer une demande » the last things this person asked on this chantier; « Peut-être déjà demandé » shows open requests of the same person or thing of the last 7 days; « Répondre sur WhatsApp » opens WhatsApp with a text written by the listener. **The person presses send, not HYDRA.**
**Rules**: a proposal is never chosen alone. A phone number is optional, seen only by who listens, and never in the history words nor in an export.
**Done**: ten prepared messages (six simple, two double, one unclear, one private) treated in ten minutes by a person who saw the page once; the time is written in the handoff note.

### Step 25 — Sounds and photos: where, how long, who (T186)
**Why**: the sounds grow the database and each backup; and a WhatsApp voice can hold private words.
**Do**: new sounds go to the file storage that already keeps papers (`FileStorage`), the database keeps size, type and fingerprint; the old ones move by a job that can stop and start again and **checks the fingerprint before it removes anything**. The backup must hold the files too: extend `prove-restore.sh`.
**Rules**: SK1 « Message privé »: who listens hides the sound at once with a reason; the gérant alone may delete it; the line stays, without the sound. SK2 the delay for deletion is a setting, **empty by default = never**; the proposed value waits for the lawyer. SK3 a sound tied to a request, a problem or a dispute that is still open is never deleted by a delay. SK4 who played a sound is written once a day per person.
**Done**: backup, loss and return with the sounds; a hidden sound refused on every address, also from the request « Dit par… »; the same sound twice is still found after the move.

### Step 26 — Fast on a cheap phone, and kept fast (T187)
**Do**: find what fills the first download (`npm run build -- --stats-json`), move away from the start what the sign-in and the home do not need; server: play the ten most used addresses with the three company sizes of T157 and read `explain analyze` of the slow ones; page the lists that are not.
**Budget in CI, that fails**: first download ≤ 500 kB; home ≤ 3 s on « slow 4G, processor 4 times slower »; each list ≤ 1 s and `À payer` ≤ 3 s with the large company. First measure, then write the limit just under what is reached, so that it can only go down.
**Rule**: same figures to the millime before and after (test against the old query, then remove it).
**Not**: no cache of an amount. A wrong fast amount is worse than a slow right one.

### Step 27 — Every address tried by the wrong person (T188, with T80)
**Do**: a test that **lists by itself** every address of the server (`RequestMappingHandlerMapping`) and tries each one: without sign-in, with each ready role, with a person of another company, with a person of another chantier. The expected answers are one file; a new address missing from it breaks the test. The same for every view (`security_invoker`) and every table (row security forced).
**Also**: files (guess the id of a paper, a sound, a PDF), sizes (a zip that swells, an Excel of 200 000 lines), formulas in exported cells (`=`, `+`, `-`, `@`), two people deciding the same payment at the same second. Then the list of T80, held by the owner.
**Done**: green, and each fault found has its own test before its correction. Tried on a local server with invented data only.
**Say it to the owner**: this does not replace an outside security check before the tenth company.

### Step 28 — The trial kit (T189)
**Why**: without numbers, the end of the trial is an opinion.
**Page « L'essai »** (gérant, one chantier, two dates): days with at least one entry, messages heard in time, requests answered in time, entries refused, **lines typed twice** (HYDRA and the Excel, from « Valider le mois »), faults open. Limits: those of `hydra_v0` `docs/PLAN.md` §5. **By chantier, never a ranking of people.**
**« Un souci ? »** on every page: a word or a voice, with the page, the version and the hour added alone; never the amounts on the screen. The list is for the gérant, and « Copier pour le support » has no name nor amount.
**One sheet per role**, one page, with pictures: chef d'équipe, chef de chantier, office, storekeeper, chef de projet, finance, gérant. Printed from HYDRA, in French; the site sheets also in Arabic, **read by a person who reads Arabic before use**.
**Done**: a person who never saw HYDRA does the main act of their role with the sheet alone. DP-27 is played the same day: two people of a site, words hidden.

---
## 5. Block B, beside the real month

### Step 29 — Faults of the first week (T190)
Nothing is planned here. Every evening: read « L'essai » and « Un souci ? », sort by *stops the work*, *wrong amount*, *slow*, *ugly*. A wrong amount stops everything else. One fault = one test = one correction. If the week is quiet, take step 30.

### Step 30 — The facts of the contract (T177)
Read `voice-and-contracts-2026-12/4-CONTRACTS.md` §2, §3, §5. Upload first, generate later.
**Do**: about twelve known facts, **three answers each**: a value, « rien n'est écrit », not answered. Each says the page of the paper. A second person reads the facts that move money. Signed = frozen, also in the database; after, only an avenant with its day.
**Uses**: end day and days left on the contract; day of payment in « À payer » and the 13 weeks; « attend le paiement du client » with the décompte.
**Rules**: CK-1 to CK-3, CK-7, CK-10, CK-11. The paper wins over a fact.
**Done**: a contract without facts gives the same account as before, to the millime; the three contract shapes of the study, with invented figures, give no « HYDRA ne sait pas le dire ».

### Step 31 — The clock of material (T178)
Read the same page, §6. **The clock starts when the message arrived, not when somebody listened** (`site_message.said_at`, with `created_at`, the hour it reached HYDRA, shown beside it when they differ).
**Do**: on a request for a thing **we** bring: « À apporter avant le… » from the notice of the contract; days late on us, days asked too late on him; « jours à ajouter » proposed to the chef de projet with the sheets of the day beside it; accepted = the end day moves.
**Rules**: two waits on one day count once; a wait during a weather stop counts once; no amount, no penalty, no idle day is taken by HYDRA alone (CK-11).
**Done**: the example of §6 is a test: 4 days on us, end from 9 to 13 April, 5 days late and not 9.

### Step 32 — « Relancer » (T191)
**Why**: money and material are late because nobody writes. « À payer » says it today and opens a page; it does not write.
**Do**: three models with the module `letter/`: client who has not paid a décompte, supplier who has not delivered, subcontractor who does not start or stops. Filled from HYDRA: which paper, since when, how many days. The PDF, then « Envoyé le… par… » said by the person. The next reminder is proposed after the delay of the company.
**Rules**: RL1 the letter states facts, no article of law and no penalty unless the company wrote it in its model. RL2 HYDRA sends nothing itself. RL3 what was sent is on the record and in the dossier.
**Done**: from « En retard » to the PDF in three presses, in French and Arabic.

### Step 33 — Contract models (T179)
Read `4-CONTRACTS.md` §4, §5, §8. Choose a model, the facts fill it, PDF in French, Arabic or both, « Projet » on each page until the signed scan is there.
**Rules**: CK-4 to CK-9. A number in the text comes from the fact, never typed twice; amount and words from one number (`AmountInWords`); a model used is stopped, never deleted; the text a contract was made with is kept.
**Done**: change a model → old contracts do not change; the Arabic page read by a person; the four starting texts marked « à faire lire par votre avocat ».
**Not**: no electronic signature, no legal claim by HYDRA.

### Step 34 — What is missing, before (T42)
Two short lists, computed, not ticked by hand. **Before the work of a subcontractor**: signed scan, facts answered, who brings what, his papers. **Before the month closes**: deliveries without invoice, attachements not validated, cash boxes not counted, messages of the month not closed, differences with the Excel.
Each line opens the page that corrects it. Say, ask a reason or block: the company chooses; **default: say**.
**Done**: a month with everything → empty list, one press; closing anyway keeps the reason and the list.

### Step 35 — Faults of the month (T193)
Close the month of the trial with « Valider le mois », beside the Excel. Read the numbers of « L'essai » **with the owner** and decide: continue, correct, or stop a part. A part nobody opened in the month is hidden by default, or removed. This is the most important meeting of the plan.

---
## 6. Block C, after the month

### Step 36 — The personal link of a subcontractor (T180)
**Start only when** three subcontractors want it, and the lawyer has answered (information of the person, delay of keeping, what a link without a password may show).
**Do**: he opens his link on his phone, presses « Dire », speaks, and sees the answer: « Envoyé », « Écouté par … », what it became. No password, no application. The message goes through `VoiceIntake` like the others.
**Not decided yet**, to write in its own document before any code: how long a link lives, how it is taken back, what is shown when it is sent to somebody else. Never an amount, never the message of another person.

### Step 37 — Given against laid (T41, W-06, W-07, W-17)
Per subcontractor and article: given (T144) − returned − laid (attachement × need of one unit) = to explain. Fuel: litres against machine hours. A tolerance per family, a setting. It says « à expliquer », never « volé ». **Done**: same figure as « Chez qui ? » to the unit.

### Step 38 — Margin per price (T39)
For each article: sold to the client, bought from the subcontractor, what we bring, what is left. In HT. Seen only by who reads the costs (`COST_READ`); a price of the subcontractor above the market price is said before the signature (W-03). **Done**: the sum of the articles = the margin of the chantier already shown.

### Step 39 — The issued invoice, to the end (T35 S2)
Read `docs/modules/sales/spec.md`. Only with the accountant's **written** answers on K-08, K-10, K-11 and K-12. Number without a hole, two people issuing at once, locked, « avoir » to correct. Then ask about the electronic invoice (K-07) before any code.

### Step 40 — The second company (T194)
**Do**: start in one day (T157) by a person who is not us; one server for several companies, tried with two real ones; support that does not see the data (« Copier pour le support », and an access opened by the gérant, for some hours, written in the history); stop and take away: all the data of the company in Excel and files; price and contract with the lawyer.
**Done**: the second gérant works one week, and we were called fewer than five times.

---
## 7. What waits, on purpose
Speech into words (T181: D160, consent, measure on our sounds first) · catalogue C2 and C3 (T137, T139: when the trial shows many names for one thing) · tenders (T36) · network map (T89, T90) · workers by name and pay (step 5 of the app) · accountant's register of material (T145) · hire contract facts · loans between subcontractors · iPhone app.
A new idea goes here, not in the step in progress.

### The automatic WhatsApp number (T195), taken out of step 36 on 26/12/2026 (D304)
« Dire » is the main door. This one waits until the count « Par où le chantier parle » of « L'essai » shows that it is needed.
**Start only when** the count shows that people add WhatsApp voices by hand every day, the lawyer has answered (information of the senders, delay of keeping), and the owner has a number and a Meta business account.
**Do**: a fifth door into `VoiceIntake`, nothing else changes. Meta calls our address → signature checked on the **raw** body → id of the message kept (sent twice = one) → answered at once → the sound fetched by the clock (its address lives 5 minutes, the sound 7 days), so an outage under 7 days loses nothing.
**Rules**: WN1 an unknown number arrives in « Qui parle ? », tied once by a person. WN2 the chantier is proposed, never guessed alone when the person has two. WN3 one automatic answer at most: « Bien reçu »; the text is the company's, and it can be off. WN4 groups do not work: say it on the page. WN5 the token is stored encrypted, in Réglages, one per company, never shown again. WN6 cost shown before turning on: receiving is free, answers are paid beyond the free ones; **read Meta's price page again that day**.
**Done**: tests with Meta's example calls, a false signature refused, the same call ten times = one message, a sound over the size said to the office.
**Do not write**: any tool that drives WhatsApp Web.


## 8. The prompt for the other account
Give it as it is, after both branches are merged.

```text
You are working on HYDRA. Read first, in this order: CLAUDE.md, AGENTS.md, TASKS.md, then docs/product/ROAD-2.md.
My go is given for steps 21 to 28 (block A), in the order of the table. Do them one after the other without asking me,
and always take the recommended option; write the choice in the document of the step.

For each step:
1. git switch main, git pull, git switch -c <type>/<topic>. Write your name on the task in TASKS.md, status doing.
   If the step before is not merged yet, start from its branch and say it in the handoff note.
2. Use the hydra-code skill. Write the short document of the step first (docs/product/MODULE-SPEC-TEMPLATE.md):
   why, rules with a number, screens, tests, open questions.
3. First a test that fails and shows the problem. Then rules, server, screens.
4. Try it in the real application, with invented data, at 390 and 1280 px, with one person per role.
   Look at the pictures yourself and correct what is ugly or not clear before you go on.
5. Refused rights, other company, other chantier, sent twice, two people at once: each has its test.
6. Finished = the ten points of docs/product/ROAD.md section 5, and the « Done » line of the step is true.
7. Commit, push the branch, show the two hashes, update TASKS.md: done, left, files, next free numbers.

Never: merge, push to main, force-push, git reset --hard, git clean, git stash drop. No pull request without my yes.
The repository is public: no real name, amount, phone, file or contract. Invented data only.
No AI, speech reading or OCR inside HYDRA (D160). Never change an applied migration. Never edit docs/AI-RULES.md.
Do not call an outside service with real data. Do not affirm anything about the law or tax: write a question.
Everything a company could want different is a setting with a default: a limit, a word, a list, a right, a delay.
The site must not get more work. If your screen asks one more thing from the site, find another way.

Stop and tell me only if: a figure of money differs between two pages, data could be lost, the step needs a person
(a real phone, the lawyer, the accountant), or a rule of the project forbids what the step asks.
In that case write what is blocked, and go to the next step that does not depend on it.
Do not start block B: after step 28, give me the list of branches in the order to merge, what I must try with my
own hands, and what you could not check.
```

## 9. What only the owner can do, this week
| # | Do | Because |
|---|---|---|
| 1 | Call the lawyer: personal data (INPDP), keeping voices, agreement with the first company (O12, O6) | Can take weeks; blocks 1 February |
| 2 | GitHub Pro, then the repository private (O10, then O9) | Before any real data |
| 3 | Write to the two Tunisian hosts (O11) | Nothing real on a test server |
| 4 | Choose the trial site and one listener (U-01) | A voice nobody listens to kills the idea in a week |
| 5 | Try « Partager » from WhatsApp on a real Android phone | Nobody has tried it yet |
| 6 | The accountant: K-08, K-10 to K-12, H-15 | Step 39, and the withholding of each payment |

## 10. What is not known
- How many voices a chantier sends a day, and how long one takes to treat. Step 24 measures it, the trial confirms it.
- Whether a chef de chantier shares a voice at all, or keeps calling. If they keep calling, « Noter un appel » must become the fastest door.
- What a company would pay. No figure is written here on purpose.
- The target dates suppose that merges happen within a day or two and that the lawyer answers in January.
