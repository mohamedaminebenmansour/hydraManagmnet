# Material: the scenarios, their problems, and the approach chosen

> Study of 24/12/2026, asked by the owner: « see the different scenario and problem for each scenarios and take the best approach ». The rules are in `suivi-materiel.md` (MV1 to MV30); this page says **why**.

## 1. Result
**Chosen: approach F — follow by holder, only what is worth it, with a surprise count and the forgotten loan detected.** It is approach E of the first specification, corrected by this study.

| Approach | Good at | Fails when | Verdict |
|---|---|---|---|
| **A** Everything enters the depot on paper, then the site | Simple for the accountant | The truck goes to the site: false place, false date, the count is made by a man who saw nothing | **Refused** |
| **B** One store per chantier, an exit is the end | Fast; finds short deliveries best | Nobody answers for anything after the exit | What HYDRA does today. Kept for cheap material |
| **C** By task | Cost per task | Shared task, pipe used elsewhere, one ST with six tasks: the answer is invented | **Refused** as an obligation, optional as a help |
| **D** By holder, every material | The best result when people are careful | Twice the typing; tired people stop counting | Possible: the company marks all its families |
| **E** By holder, costly material only | Half the typing of D | Cheap material never looked at; a forgotten loan accuses the wrong man | Good, incomplete |
| **F** = E + surprise count + forgotten loan | Same, and fair to people | Needs a count of what is left before a payment | **Chosen** |

## 2. The trial with numbers
A throwaway script ran 400 invented chantiers of 60 deliveries, 3 subcontractors, 70 % of direct deliveries. **The behaviours are my assumptions, not measures**: the more lines there are to type, the less people really count. The order of the approaches is what matters, not the percentages.

| Usual team | Entries per delivery | Short deliveries seen (money) | Loss seen and put on the right person | Wrongly put on somebody |
|---|---|---|---|---|
| A | 29 | 14 % | 0 % | 0, but 42 false papers of 60 |
| B | 14 | **70 %** | 0 % | 0 |
| C | 29 | 43 % | 28 % | 1.2 k |
| D | 29 | 43 % | 45 % | 0.9 k |
| E | **15** | 59 % | **58 %** | 0.8 k |
| **F** | 16 | 58 % | 56 % | **0.3 k** |

What it teaches:
- **Tired team**: F still sees 27 % of the losses, D 18 %. **Careful team: D wins** (85 % against 74 %). So D stays possible by a setting.
- **B sees more short deliveries than F**, because it asks to count everything once and nothing else. F accepts to lose a little on cheap material.
- **The surprise count finds almost no money.** Its use is to make cheating uncertain, which the script does not measure. One line per delivery, and the company can switch it off.
- **The loan detection is the real gain**: errors against people divided by about three, if HYDRA recognises six forgotten loans of ten (assumption).

## 3. The scenarios
**Delivery**
| # | Scenario | The problem | Answer | What remains |
|---|---|---|---|---|
| 1 | Truck to the site, our man is there | He signs without counting | MV5, MV9: he types the number of the costly lines | He can invent it: the count before payment shows it |
| 2 | Truck to the ST, he signs alone | Buyer pays a quantity nobody of ours saw | MV8 « À confirmer par nous » | If we never go: written reason to approve the invoice |
| 3 | ST and driver agree on a false quantity | 600 signed, 500 delivered | He must justify 600 (MV11): **the agreement costs him**, the gap appears at the count | Works only if he is counted before the last payment |
| 4 | One truck, two ST | Who took what? | MV7, parts add up | |
| 5 | More than ordered | The server refuses today, the site stops writing | Recorded « en trop, à décider » | |
| 6 | Broken, seen three days later | The supplier refuses the claim | Refusal at the delivery with a photo; later: a loss, with its cause | A clause in the order gives a delay |
| 7 | Paper arrives after a week | Stock false for a week | Date of the delivery is not the date of typing; both kept | |
| 8 | No network | Typed twice | One id from the phone | |
| 9 | Really to the depot, then the site | Two moves | Delivery, then bon de sortie | |

**In the hands of people**
| # | Scenario | The problem | Answer | What remains |
|---|---|---|---|---|
| 10 | One ST, six tasks | Six accounts nobody keeps | One account per ST and chantier (MV3), laid summed over his tasks (MV14) | |
| 11 | Two ST, one task | Whose metres? | Metres accepted per ST; both may sign a share, the site manager enters it (MV15) | Without it: one result for both, no deduction |
| 12 | ST-A lends to ST-B and nobody writes | A looks like a thief | **MV26**: A above, B under, same material, same chantier → « Un prêt oublié ? » | Both must agree |
| 13 | ST has his own workers or his own ST | « It was not me » | The contract holder answers for his people | |
| 14 | ST on two chantiers moves our pipe | Right total, wrong chantier | Two accounts; bon de sortie between them | |
| 15 | Cut pieces | 3 m of each 6 m bar thrown | « Chutes » typed apart at the count (MV14), photo above a limit | Ratio must include normal cuts |
| 16 | Theft at the ST | « Force majeure » | Loss with photo and declaration. The law puts the proof on him (§4) | A person decides |
| 17 | We pay late, he keeps the material | The law lets him keep it until he is paid | **MV25** no more than he needs; MV22 shows what he holds before a payment | The real cure is to pay on time |
| 18 | He receives 500 m, needs 300 | The surplus leaves the chantier | **MV25** warning when what he holds exceeds what is left to lay | Needs the ratio |
| 19 | He supplies the material himself | Counting it as ours | Not in our stock; nothing to follow | |
| 20 | The quantity laid was accepted too high | Hides the waste | The gap becomes negative: also shown, never silent | |

**Return, reuse, end**
| # | Scenario | The problem | Answer | What remains |
|---|---|---|---|---|
| 21 | Panels come back broken | Next chantier gets them | State on return (MV20) | |
| 22 | Left the depot, never arrived | Nobody lost it | « En route », two hands (MV19) | |
| 23 | Surplus forgotten at the end | Bought again elsewhere | MV21, MV22 | |
| 24 | **The client supplies the pipes** | They are not ours, and **we** must account for them | **MV27**: marked « fourni par le client », no value, our own account towards him | |
| 25 | 31 December | Material not laid counted as progress | MV23 | Accountant |
| 26 | Wrong article typed | Two false balances | Opposite move with a reason, once | |

## 4. What the Tunisian law adds
Code des obligations et des contrats, read on [jurisitetunisie.com](https://www.jurisitetunisie.com/tunisie/codes/coc/Coc1132.htm) on 24/12/2026. A lawyer must confirm that it applies to each contract.
- **Art. 873: who works with material supplied by the other must use it with care, account for its use and give back what is left.** This is exactly the account MV11. **The holder's account is not an invention of HYDRA.**
- Art. 846 and 847: he keeps the things entrusted to him and answers for a loss by his fault; force majeure is for him to prove.
- Art. 848: a theft is not force majeure, unless he proves he took every care.
- Art. 872: he must warn at once of a defect in the material. So a refusal or a remark belongs on the delivery.
- Art. 845: he answers for the people he employs or puts in his place.
- Art. 886: he may **keep** the material until he is paid, unless the contract gives a term.

It works in both directions: when the client supplies the pipes, **our company** is the one who must account (scenario 24).

## 5. What studies and contracts say
- A [survey of 80 building professionals in Nigeria](https://otmcj.grad.hr/clanci/vol5_is1/OTMC_5(1)_11_WEB.pdf) sees labour-only subcontracting as a strong source of waste. It is an opinion survey, not a measure. It supports following exactly these subcontractors.
- The [South African model contract for labour only](https://www.cidb.org.za/download/100/procurement-documents-templates-and-guidelines/6168/subcontract-for-labour-only-engineering-and-construction-works.pdf): from the delivery, the subcontractor is responsible for handling, storage and use, and pays the waste above the limit written in the contract. Same principle as MV17.
- Not found: a study of Tunisia, a measured rate of loss for pipes, a published rule for two subcontractors on one task. Figures seen on sites that sell software are not used.
