# Spec — « Voir la preuve » on every line of money (T452)

Why: `docs/product/CASH-FAULTS.md` CF11, CF12. The account of a subcontractor opened its papers in one click (T434). The other lines of money needed three clicks, or had no road to their paper at all.

| Rule | What it says |
|---|---|
| VP1 | Each line says « Voir la preuve »: « À payer », the invoices of a supplier, the operations of a box or a bank account, the décomptes and the « Encaissements » of a client. One click shows the picture, a second one opens the file |
| VP2 | A line without a paper never promises one: « Pas de papier : … », with the reason or what to do. While HYDRA does not know, nothing is written |
| VP3 | Money sent from one box to another has no paper: its proof is the person who received it, and the day. A décompte is proved by the attachement that the client signed |
| VP4 | Who reads the line opens its paper, without the right to the folder of documents. A file opens only when it is behind a line that this person reads; another company gets an empty answer |
| VP5 | The work of a subcontractor whose invoice has not come opens his account, where each line has its own proof |

`GET /api/evidence/invoices?ids=`, `/operations?ids=`, `/bills?ids=` (200 lines at most, each with its own right), then `/{line}/{document}` for one file. Back: `evidence/MoneyEvidence` (the papers of a payment come from `subcontract/LineEvidence.papersOf`, never a
second list). Front: `cash/proof/money-proofs.ts` and the panel `subcontract/line-proof.component`. A new list of money uses the two, and nothing else. Test: `MoneyEvidenceTest`, `money-proofs.spec`, story 450.

Found on the way: « Ouvrir » of a document always downloaded the file and said « Fenêtre bloquée », also when nothing was blocked (`DocumentService.openRevision`). It opens now.
