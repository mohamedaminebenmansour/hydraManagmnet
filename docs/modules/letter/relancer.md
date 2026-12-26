# « Relancer » (T191, ROAD-2 step 32, decision D307)

> Why: money and material are late because nobody writes. HYDRA already knows which paper, since when and how many days. It writes the letter; a person reads it, sends it, and says that it was sent.

## The one question of each screen
| Screen | Question | Answer in one press |
|---|---|---|
| A late décompte, order or contract | « Voulez-vous le relancer ? » | « Relancer » |
| The panel | « Est-ce que cette lettre dit vrai ? » | « Faire la lettre » : number and PDF |
| After it | « L'avez-vous envoyée ? » | « Oui, envoyée » : today, by e-mail, WhatsApp, hand or post |

## Rules
| Rule | What HYDRA does |
|---|---|
| RL1 | The letter states facts: the paper, the day that was awaited, the days since. No article of law, no penalty, no interest, unless the company writes it in its own model. |
| RL2 | HYDRA sends nothing by itself. |
| RL3 | « Envoyée le… par… » is said by a person. The letter is then kept as a PDF in the folder « Courrier » of the chantier, on the record it is about, in « Courriers » and in « Le dossier » of the order or the contract. |
| RL4 | It is proposed only when HYDRA knows the fact. **Client**: a décompte with money left whose day went by (the date a person gave; else the delay of the contract or the real delay of this client). When he only had to answer (deposited, not accepted), the letter waits for « votre réponse », never for « ce paiement ». **Supplier**: a confirmed order, its day went by, something is not delivered. **Subcontractor who does not start**: the start of the contract went by, no work seen, no attachement. **Who stopped**: the site recorded his work before, and nothing for more than 7 days (a setting); never while the chantier is stopped. |
| RL5 | What HYDRA does not know stays between [ ] and the letter takes no number. |
| RL6 | Before writing, the panel says what could turn against us: we are late to bring material to this subcontractor, site entries of his work wait for a check, an invoice of this supplier is late with us. It is never in the letter. |
| RL7 | One letter at a time: while one is written and not said sent, no second one. Two people at the same second make one letter. |
| RL8 | After « envoyée », the next reminder is proposed after the delay of the company (7 days, a setting). On that day, if it is still late, « Accueil » says it. When the money, the goods or the work arrive, everything disappears by itself. |
| RL9 | French or Arabic, chosen for each letter; the first language is a setting. Each model has both texts, the company changes them. The second letter names the first one. |
| RL10 | Rights: who follows the thing. Client: `MARKET_READ` + `LETTER_WRITE`. Supplier: `PURCHASE_WRITE`, or `PURCHASE_READ` + `LETTER_WRITE`. Subcontractor: `SUBCONTRACT_WRITE`, or `SUBCONTRACT_READ` + `LETTER_WRITE`. Always on their chantiers. The buyer does not see the other letters. |
| RL11 | A wrong letter is cancelled with a reason; its number stays (LR1). |

The site is asked nothing. The work is counted from what the site already sends.

## Data (V177) and API
`let_letter`: `about_kind` (CLIENT_BILL, SUPPLIER_ORDER, SUB_CONTRACT), `about_id`, `lang`, `sent_on`, `sent_by`. `let_model`: `subject_ar`, `body_ar`. `let_setting`: `remind_days`, `silent_days`, `remind_lang`. Channel `WHATSAPP`, file kind `SENT`.
`GET /api/reminders?kind=&id=` · `POST /api/reminders` · `POST /api/reminders/{id}/sent` · `POST /api/reminders/{id}/cancel` · `GET /api/reminders/{id}/pdf`. Code: `letter/Remind*`, `market/LateBills`; screen `features/letter/remind.component.ts`.

## Tests
`RemindTest` (the three cases, closed by themselves, refused right, other company, other chantier, sent twice, two people), `RemindRulesTest` (days in French and Arabic), `remind.spec.ts`, story `e2e/stories/191-remind.mjs`.

## Choices taken (recommended option)
- Four models, not three: « does not start » and « stopped » are two different facts.
- « Retenue de garantie » and « caution » late: not proposed, because their day is often a guess.
- The PDF is made again from the frozen text until it is sent; the one kept is the one sent.

## Open question
Y-12: is a reminder by e-mail or WhatsApp a proof for a client or a judge? HYDRA says only who said it was sent, and when. For the lawyer.

## Not in this step
Sending by HYDRA. A list of all reminders on its own page (« Courriers » has it). A letter to several clients at once.
