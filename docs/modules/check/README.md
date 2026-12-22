# Module « Deux preuves » (`check`)

> Start page of the module. Not built yet: only its spec exists.

## 1. What it does
Puts two independent records of the same fact side by side (paid against due, delivery against payments), says the gap, and keeps the decision of the person who settles it.

## 2. Read
`docs/modules/check/spec.md` — rules DC1–DC9, first controls, steps S1–S3. Study: `docs/plan-metier/53` §5 and §7. Decision D174.

## 3. Rules not to break
- Calculated at each reading, never stored; only decisions and the picture of a closed month are stored (DC5, DC7).
- « Pas de preuve » is neither zero nor agreement (DC2).
- A side reads the query of the module that owns the figure (DC4). What is already an alert (T29) is not a control (DC6).
- Not the module `controle` (Excel archive): different code, tables and address.

## 4. Next step
S1, branch `feature/checks-base`.
