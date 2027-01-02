# What the visit of a subcontractor found (ROAD-15, group B, 01/01/2027)

One invented subcontractor, ST-1, one contract, one month. Each amount was written by hand in `frontend/e2e/stories/finance-world.mjs` **before** a page was opened. Played by stories 426 to 430, on a server started as a real one.
**Every calculated amount was right**: 42 amounts of his account, the office and his phone equal to the millime, and the pipe (130 received = 108 laid + 12 given back + 3 explained + 7 left). What is wrong is what the pages do not say, and what they let pass.

## Repairs (group C)
| # | Found | Story | Repair | Task |
|---|---|---|---|---|
| FF1 | Work accepted on site and on no attachement: the first sentence says « Trop payé… Pas de nouveau bon » | 426 | The sentence says how much work is accepted and waits for an attachement, before anything else | T431 |
| FF2 | A payment that only waits for a visa: « est payé de tout son dû » | 426 | « … attend la validation d'un paiement de … » | T431 |
| FF3 | « Achat payé pour vous, 185,000 »: paid for what? | 426 | The nature of the payment, never the name of the supplier (CS9). When « Pour qui ? » is chosen, the form asks « Pour quoi ? » | T431, T434 |
| FF4 | The way a payment was made is not on his account at the office | 426 | The mode and its reference beside the payment | T431 |
| FF5 | The bank gave him less than the payment says: the part kept for the State is not on his phone | 426 | « Retenue pour l'État » and the net under the payment | T431, phone |
| FF6 | What he contested disappears from his phone, and he cannot contest from it | 426 | « Vous contestez… », and « Je ne suis pas d'accord » beside each line taken | T431, phone |
| FF7 | The same payment twice is only a warning | 429 | It stays a warning until the gérant chooses; the ready sets of T433 ask a reason, and HYDRA advises it first | T433 |
| FF8 | More than what is left to him: a warning that no company can change, written nowhere | 429 | A control, `PAY_OVER_DUE` | T431 |
| FF9 | 27 116,410 in place of 2 711,641: nothing said, because HYDRA needs five older payments | 429 | For a subcontractor, compared with what is left to him, or with a payment already made to him | T431 |
| FF10 | No document at all: the page says it, nothing is kept | 429 | A control, `PAY_NO_PAPER` | T431 |
| FF11 | Paid to ST-2 « for ST-1 »: nothing warns that another person receives his money | 429 | A control, `PAY_OTHER_PERSON` | T431 |
| FF12 | One person asks, approves and pays alone | 429 | A control, `PAY_ALONE`: warned on the first day, because a small company has one person | T431, T433 |
| FF13 | 15 % more metres than the site: nothing said, because the limit is 20 % | 429 | A warning from the first metre, the reason above the limit | T431 |
| FF14 | The retention is given back in one click, without the PV | earlier test | The day and the PV, or a reason: `SUB_RETENTION_FREE` | T431 |
| FF15 | The bon does not say how 10 052,773 became 2 711,641 | 427, 428 | « Comment ce montant est calculé » on the bon and in « Le dossier » | T431 |
| FF16 | The number of the paper written by hand is in the list of the bons and not in the search (Ctrl K) | 428 | Found by both | T432 |
| FF17 | A bon by hand has two numbers, his and ours | 428 | The company chooses: HYDRA's paper, or its own | T432 |
| FF18 | The photo of a bon by hand may be missing without a word | 428 | Said, and a control | T432 |
| FF19 | No line of his account opens its paper: 13 lines, 13 dead ends | 427 | « Voir la preuve » on each line, or « Pas de papier » | T434 |
| FF20 | From the delivery note, no road to who received the pipe | 427 | « Le dossier » of a delivery goes on to the exits of the same article and site | T434 |
| FF21 | « Tiers » and « Papiers du mois » do not say what is left to him | 430 | The same amount as his account | T431 |

Every new control **warns on the first day**: nothing that passed yesterday is stopped tomorrow without a choice of the gérant.

Already right, and kept so by the stories: the cheque used twice (reason), the invoice of another subcontractor (refused), the invoice that is not the attachement (reason), the delivery signed by him alone (reason), a cancelled payment (reason, his account goes back), too much cash, a payment cut into small ones (the total decides who approves), an ended insurance, no signed contract, no invoice, a contested line, pipe not explained, fuel on no sheet (all warned).
He never sees the price of the client, our margin, the price of a supplier, another subcontractor or the name of a person of the office.
