# Spec — « Demander de l'argent » (T130)

> Decision **D257**, `docs/plan-metier/39-ARGENT-LECONS.md` §9.3. Owner's go of 24/12/2026 (« always the best option »). Every figure below is invented.

## 1. Purpose
The box of the chantier is nearly empty. Today the person on site calls, nobody writes it down, and the money comes late or twice. With this page the person asks **on the phone**, the office
answers in one press, and both see where the money is.
Click budget (DS-03): on site 4 touches (« Mon argent », « Demander », the amount, « Envoyer »), once or twice a week. The office 1 press from the page.

## 2. Rules
- **DA1 — The holder asks for his own box.** Not for the box of somebody else, not for a bank account. Asking needs `FIELD_CREATE`, like every entry of the site.
- **DA2 — Asking moves nothing**: no payment, no line in the box, nothing in the forecast. Sent ten times by a weak network = one request.
- **DA3 — « Envoyer » makes an ordinary transfer** towards the box: balance of the source, box to count first, amount a person may validate alone, history. If the transfer cannot leave now, it stays prepared and waits for the other person; the request says « Accordé, envoi à valider ». The office may send less or more than asked: the person sees the amount really sent.
- **DA4 — Another person answers.** Who has `CASH_READ` and `CASH_POST` and sees the box; never the person who asked, except the gérant. The second answer is refused.
- **DA5 — « Refuser » needs a reason**, and the person reads it on the phone.
- **DA6 — One waiting request per box.** A second one says « attendez la réponse du bureau ». After an answer the person may ask again.
- **DA7 — The money counts in the box when the holder says « Reçu »** (`docs/modules/field/ma-caisse.md`), as for any transfer.

## 3. Where
| What | Where |
|---|---|
| Back | `cash/request/` (`MoneyRequestService` writes, `MoneyRequestQuery` reads, `MoneyRequestController`) |
| From the phone | kind `MONEY` of `POST /api/mobile/entries` (`mobile/MobileIntake`), the answer in `GET /api/mobile/entries` (`mobile/MobileMine`), the boxes in `GET /api/mobile/money` (`mobile/MobileMoney`) |
| Office | `GET /api/cash/money-requests`, `POST …/{id}/send`, `POST …/{id}/refuse`; page `/tresorerie/demandes` (`features/cash/request/`), opened from « Caisses », « À faire » and the home page |
| « À faire » | `MONEY_REQUEST`, late after 2 days |
| Table (V138) | `money_request` |
| Tests | `mobile/MobileTeamAndMoneyTest`, `request/requests.spec.ts` |

## 4. Not done
Asking from the page « Ma caisse » in a browser; a circuit of several visas before the answer (the transfer already has its own rules); a message on the phone when the answer comes (the app reads it at the next synchronisation).
