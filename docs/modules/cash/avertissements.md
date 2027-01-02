# Spec — the warnings of the money form (T453)

Why: `docs/product/CASH-FAULTS.md` CF13. Four equal orange warnings are read by nobody, and one of them was « the same payment was made yesterday ».

| Rule | What it says |
|---|---|
| AV1 | The server says what each warning may lose (`Loss`): 3 money that does not come back (paid twice, another account, another person), 2 more than what is owed, 1 a paper or a rule |
| AV2 | « Ce qui va se passer » shows everything that is refused, then the one warning that loses the most, in red when it is money. The others are behind « Voir 3 autres points à vérifier » |
| AV3 | What the company wants a reason for stays above, because nothing leaves without it (`hydra-control-points`) |
| AV4 | A warning says the fact, then what to do. Two short sentences at most |
| AV5 | On a phone the warning that loses money is also under the amount, so it is seen before the rest of the form. Never a paper there |

A new warning: give its `Loss` in `OperationPreview`, or its control in `Loss.of`. Nothing said = a paper (1), or money (2) when its icon is `money`. Test: `PaymentWarningsTest`, `next.spec`, story 449.
