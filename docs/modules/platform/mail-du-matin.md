# Spec — « E-mail du matin » (T81) and « Récap du lundi » (T61)

> Decision **D208** (`docs/plan-metier/39-ARGENT-LECONS.md`). Released by the owner on 23/12/2026 (« make 10 steps automatically, always the best recommendation »). First job of HYDRA that starts
> at a fixed hour. Migration V103.
> The Monday report (T61, **D209**, V104) uses the same clock: §4.

## 1. Purpose
A person who does not open HYDRA in the morning does not know that a payment waits. One e-mail says it: what waits for this person, how many, how many late. Nobody types anything more.

## 2. Rules
- **MM1 — Off until the gérant turns it on**, proposed in « Mise en route » (T346, ME-10), and in « Entreprise », « E-mails et notifications ». Without an e-mail service on the server (`HYDRA_MAIL_HOST`, `HYDRA_MAIL_FROM`), nothing leaves, and the page says so.
- **MM2 — Never twice.** One line per person and day in `notice_sent`, written **before** the e-mail leaves. Two servers, a restart or a crash cannot send a second one.
- **MM3 — Nothing waits, no e-mail.** Read once, at the hour: what arrives later waits for the next morning.
- **MM4 — The same lines and numbers as « À faire »**, read by `HomeQuery` with the rights of this person. The words are those of the home page (`NoticeWordsTest` compares the two files).
- **MM5 — No amount, no name** of a person, a supplier or a chantier: an e-mail can be read on a lost phone. One link, to HYDRA.
- **MM6 — Who receives nothing:** a closed account, an account never opened (temporary password), a person absent that day. Nobody on Sunday. Public holidays are not known yet.
- **MM7 — Each person can stop it** in « Mon compte ». The gérant does not decide for them.
- **MM8 — The hour is Tunis time**, between 05:00 and 12:00, 07:00 by default. If the server was off, it leaves when the server is back, up to four hours later; after that, not at all.
- **MM9 — « M'envoyer cet exemple »** goes to the gérant only: the way to check the service before turning it on for everybody.
- **MM10 — A refused e-mail** is tried three times, five minutes apart. Then « Entreprise » says how many did not leave.

## 3. Pages and API
| Where | What | Right |
|---|---|---|
| `/entreprise`, « E-mails et notifications » | On or off, hour, last sending, own example | `ORG_SETTINGS` |
| `/mon-compte`, « E-mail du matin » | Yes or no, for me | signed in |
| `GET`, `PUT /api/notices/settings` · `POST /api/notices/example` | The company; the example sent to me | `ORG_SETTINGS` |
| `GET`, `PUT /api/notices/mine` · `GET /api/notices/example` | Me | signed in |

## 4. The Monday report (T61)
The PDF « Récap du lundi » of the dashboard (TB9, `docs/modules/cash/tableaux-de-bord.md`) leaves by itself.
- **MR1 — Monday, at the same hour** as the morning e-mail, with the same limits (MM2, MM6, MM8, MM10). It has its own switch, off by default.
- **MR2 — Only the persons the gérant names**, among those who may open the company dashboard (`BANK_READ` and `CASH_READ`). The right is checked again at each sending: who loses it receives nothing more.
- **MR3 — The amounts are in the PDF only**, never in the subject or the text, which a locked phone shows.
- **MR4 — Made with the rights of each reader**: two readers can receive two different reports, exactly as on the page. A cash balance hidden before a count stays hidden.
- **MR5 — Nobody named, not turned on**: the page asks for at least one person.
- **MR6 — « M'envoyer le récap du lundi »** goes to me only, and only if I may see the company money.

Right: `ORG_SETTINGS`, same addresses as §3 (`mondayOn`, `readers`; `POST /api/notices/example?monday=true`).

## 5. How it works
`NoticeClock` looks every five minutes → `NoticeJob` lists the companies that turned it on (owner connection, `docs/core/DB-ROLES.md`), then works **as each person** (`TenantContext.callAs`, own rights)
→ `NoticeLetter` writes → `MailService.deliver` says if the service took it. `HYDRA_JOBS=false` stops the clock on one server.

**A new job**: a new `NoticeKind`, its code in the `check` of `notice_sent`, its hour in `NoticeRules.due`, its text in `NoticeLetter.ready`. Never a second clock.

## 6. Limits
- A server that sleeps (free plan of the test address) has no clock while it sleeps. The real server does not sleep.
- « Sent » means that the e-mail service took it, not that the person read it.

## 7. Test by hand
1. « Entreprise », « E-mails et notifications »: read « Le vôtre, maintenant »; it is the list of your home page.
2. « M'envoyer cet exemple »: it arrives in your box (look in the junk folder too).
3. Turn it on at the next half hour, before noon. Ten minutes after the hour, each person with something to do has one e-mail.
4. « Mon compte »: untick. The next morning, nothing.
5. « Récap du lundi »: turn it on, name yourself, « M'envoyer le récap du lundi ». The PDF is the one of « Tableau de bord ».
