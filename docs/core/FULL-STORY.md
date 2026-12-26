# The full story: one chantier, every job

T125, 24/12/2026. Each module has its own tests. This story says that they agree with each other, from the bordereau to the money of the client.
It runs on GitHub with the other server tests: `backend/src/test/java/tn/hydra/scenario/FullStoryTest.java`. Invented data only.

**When a change breaks this test, two modules no longer say the same thing.** Do not change the figures of the test before you know which one is right.

## The story, and who does each step

| Step | Who does it | Who is refused |
|---|---|---|
| Bordereau typed by hand, made active | Bureau | |
| Order of 500 ml at 40, sent for approval | Achats, then Chef de projet and Gérant approve | Magasinier cannot confirm, and sees no price |
| 300 then 150 ml received | Magasinier | |
| 250 ml leave the store for article 101 | Chef de chantier | 900 ml: only 200 left |
| Invoice of 450 ml; a second one, 100 ml not received at 45 | Achats | Magasinier; the second invoice asks for a reason |
| Sheet of the day: 240 ml and 200 m3 | Chef de chantier, then Métreur accepts | The author cannot accept |
| Pressure test | Chef de chantier, then Qualité accepts | |
| Subcontractor: contract, 200 m3 at 12 | Métreur, then Chef de projet validates | Métreur cannot validate |
| Bill to the client: 28 000 HT | Métreur, then Chef de projet issues | Métreur cannot issue |
| Money of the client: 28 158,200 | Finance writes, another person validates | Finance alone |
| Supplier 21 420, subcontractor 2 570,400 | Finance asks, Gérant approves, Finance confirms | |

## What must be equal at the end

| Figure | Value | Read on |
|---|---|---|
| Bank | 54 167,800 = 50 000 + 28 158,200 − 21 420 − 2 570,400 | the account |
| Left to collect, left to pay the subcontractor, invoices to pay | 0 | market, contract, « À payer » |
| Received and paid | 28 158,200 and 23 990,400 | page of the chantier |
| Cost, without VAT | 20 400 = 18 000 + 2 400 | page of the chantier, « Coûts » |
| Margin | 7 600 = 28 000 − 20 400 | page of the chantier |

## Played by hand on the real application (24/12/2026)

Thirteen new people, one per role, on a new chantier. Beside the steps above: extra work, tax certificate of the client, cash box (800 sent and received,
ticket of 120, count with 5 missing, decision), bank statement (the four operations found by themselves), close of the month (refused while something is open).

Corrected with T125:
1. **Money received above the limit waited for nobody.** The second person was not told; it was seen only at the close of the month. Now a line
   « Argent reçu ou envoyé, à valider » on the home page, in « Mes actions » and in « Qui bloque quoi ».
2. **« Le montant du marché n'est pas rempli »** on a chantier that has a signed client contract. Now the total of the contract is used, also by the card « Dossier de départ ».
3. The message of a stock too low wrote « 200.000 »: now « il reste 200 ».

Corrected with T126:
4. **The page of a client said « Total payé 0,000 » and « Payer ce tiers ».** Now « Total encaissé » and « Encaisser » (`docs/modules/cash/tiers.md` TI5).
5. **The author of a receipt above the limit still saw « Valider »**, which the server refused. Now the page says that another person must validate it.

**Played a second time in the browser with T154 (24/12/2026)**, thirteen people, a new chantier, after pull requests 266 to 270: the same figures, the same refusals, nothing to correct in the story. The automatic tests had one failure, only between midnight and one o'clock in Tunisia: a payment typed then was dated the day before (D272).

## The day of the voice (T182, 25/12/2026)
From a WhatsApp voice to the bank. Automatic: `scenario/VoiceDayTest`. In the real application, with the mistakes: `frontend/e2e/stories/21-voice-day.mjs`; every line played is in `docs/product/SCENARIOS-2.md`.

| Step | Who | Figure |
|---|---|---|
| ST-1 sends a voice; the office adds it, makes one request and one problem | Bureau | 40 ml |
| Agreed, then ordered | Chef de chantier, Chef de projet; Achat | 40 ml at 50 = 2 000 HT |
| Delivered straight to ST-1: 36 then 4, confirmed by us | Chef de chantier, Conducteur | 4 to claim, then 0 |
| Invoice and payment | Achat; Finance, Gérant | 2 380 TTC, bank 47 620 |
| Laid by ST-1, the pipes deducted, ST-1 paid | Métreur, Chef de projet; Finance, Gérant | 5 140,800 − 2 000 = 3 140,800; bank 44 479,200 |
| « Le dossier » of the payment starts with the voice | Gérant | |

## Not covered by the automatic test
The bank statement, the cash box and the close of the month: `BankReconcileTest`, `MyBoxTest`, `ScenarioFaultsTest`. Clicks in the browser: by hand (`SCREEN-TESTS.md`).
