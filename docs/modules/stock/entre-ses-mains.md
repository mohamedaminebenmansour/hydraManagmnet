# What a subcontractor has in his hands (T144, D286, V161)

Page « Chez qui ? » (`/stock/chez-qui`), one account per subcontractor and chantier. Code: `backend/.../stock/holder/`, `frontend/.../stock/holder/`, view `sub_hands`.

**Example.** 600 m of pipe given, 540 laid, 40 returned: **20 to explain**, shown on his account and before his payment.

| Rule | |
|---|---|
| **EM1** Giving | Material whose family is « à compter » (`item_family.to_count`), given on a « Sortie », moves into his hands (a TRANSFER to the place « Chez … »). It is still ours. Any other material leaves the stock as before. A delivery made straight to him enters his hands too (RC10) |
| **EM2** Our stores | What he has is not counted in the total of our stores: it may be laid already |
| **EM3** « Reprendre » | A quantity comes back to a store of the chantier or the central one. Never more than he has. Right `STOCK_MOVE` |
| **EM4** « Expliquer » | Offcuts; lost or broken, for us; « à sa charge ». A reason is needed, never more than what is to explain. Rights `STOCK_MOVE` and `STOCK_CONFIRM`: the storekeeper does not close his own gap |
| **EM5** The sum | received − returned − explained − laid = to explain. Laid = validated quantities × the need written for one unit of the article (`item_need`). It needs the article on the line of his contract. If one is missing HYDRA says « on ne peut pas encore comparer »: it never invents a gap. The starting position is left out |
| **EM6** Mistakes | One act = one move, cancelled with a reason, still readable. The same act sent twice is written once |
| **EM7** Before paying | The line « Entre ses mains » is on his account. The payment form says it (`SUB_MATERIAL_LEFT`: warn, 2 % accepted; the company changes both) |
| **EM8** Money | Nothing is deducted alone (ST7). A return is proposed on his account at the price it was counted with, as a negative line. « À sa charge » is proposed as « à décider » |
| **EM10** « Donné à un autre » (T445) | Who may move the stock writes it once: to whom, how much, which day, a paper if there is one. It leaves the one and enters the other **together**, or nothing is written. In the ledger: back to a store and out of it at once, so the store does not change and the account of money of each one follows its own contract. Taken back together only, from either account |
| **EM9** Words | Orange, never red: a gap is a question |

**Since T41** (`donne-et-pose.md`): « Posé » opens the lines that make it, a tolerance per family, what is left to lay, « un prêt entre eux ? ».

**Who sees**: `STOCK_VIEW` on the chantier; the line on the account: `SUBCONTRACT_READ`. No price on these pages.

**Left**: reusable material and its state, « en route » with a printed bon de sortie, a count before each payment (M3). Exits given before V161 are not in his account of quantities; they stay on his account of money.
