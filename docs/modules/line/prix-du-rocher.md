# Prix du rocher : what each contract says (T401)

Where: « Avancement → Rocher » (all the contracts of the chantier), the market page and the page of the subcontractor (tab « Travaux »). Read with `MARKET_READ` or `SUBCONTRACT_READ`, written with `MARKET_WRITE` or `SUBCONTRACT_WRITE`, each person for the contracts they may change.
It answers: this trench was rock; who pays what? Three presses for each contract, once.

| Rule | |
|---|---|
| RP1 | Two prices that never meet: the client pays us, we pay the subcontractor. Each is an article of its own contract. No amount is stored here: the price is the one of the article. |
| RP2 | The office says **prix entier** (it replaces the ordinary trench on these metres, which are taken off it) or **supplément** (added, the ordinary trench does not move). Metre or m³: the unit of the article. Nothing said: HYDRA calculates nothing and says « Pas de prix du rocher ». |
| RP3 | Only the rock **accepted by the client** is proposed. With a whole price, a rock that waits for the answer is in no article, and it is said. m³ need a depth and a diameter of the plan; missing, no figure is given, neither for the rock nor for the ordinary trench. |
| RP4 | Who measured does not write the answer of the client: control `ROCK_SELF`, blocked by default; a small company chooses « avec une raison », kept in the history. The gérant may always. |
| RP5 | On an issued décompte or a validated attachement, the answer, the measure and the price stay (`lin_rock_paper`). A draft freezes nothing. A paper taken back frees them. A difference goes into the next paper. |
| RP6 | Refused by the client: counted as an ordinary trench for him, and the page of the subcontractor says « Vous les devez peut-être à ce sous-traitant ». A person decides. |

## How the quantity is made
- Client: every accepted rock of the chantier. Subcontractor: the rock inside the trenches accepted for **his** contract (`lin_check.contract_id`, or the team of the entry); rock in no checked trench is said, not counted.
- The m³ use the sizes written when the trench was checked; without, those of the contract (`quantites.md`).
- The entries of the site keep the whole trench: « Ce que le chantier a dit » never changes. Only the quantity proposed on the two papers is cut. So the line can say « accepté 76,7 » beside « 1 saisie : 96 m³ ».
- It is the cumul of the chantier at the end of the period, minus what earlier papers hold: nothing is paid twice.

Worked example (`RockPriceTest`): 100 m, 96,00 m³, of which 20 m and 19,30 m³ of rock. Client, whole price: 76,70 × 10,000 + 19,30 × 45,500 = 1 645,150. Subcontractor, supplement: 96,00 × 6,000 + 19,30 × 20,250 = 966,825.

Code: `place/RockDue` (the quantity, the freeze), `place/RockPrices` (what is said), `place/RockPriceController` (`/api/rock-prices`), tables `lin_rock_price`, `lin_rock_paper` (V234). `market` and `subcontract` read `RockDue`; `place` never reads them. Screen: `shared/rock-price/`.
Tests: `RockPriceTest`, `rock-price.spec.ts`, robot `frontend/e2e/stories/401-price-of-the-rock.mjs`.
Not done: two rock articles in one contract (hard and soft rock); a price by depth.
