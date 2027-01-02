# Giving the retention back (T443)

The retention of a subcontractor is the last money we hold. Before T443 one person gave it back with one sentence and no paper. Now: a paper, a question, the gérant's yes.

## Rules
- **RR1 — The paper.** « Libérer la retenue » needs the PV of reception, its number **and** its file (photo or PDF), or the number of a bank guarantee (its file is optional).
  The control « Retenue rendue sans papier » (`SUB_RETENTION_FREE`) says it: blocked on the first day and in the three ready sets. A company may choose « Demande un motif ».
- **RR2 — One asks, the gérant confirms.** Who has `SUBCONTRACT_VALIDATE` (the chef de projet) asks. The control « Retenue rendue sans le gérant » (`SUB_RETENTION_GERANT`) is the setting:
  « Deuxième personne » on the first day = the gérant confirms. Another choice = this person gives it back alone, and it is written. The gérant acts alone, and it is written.
- **RR3 — The answer.** The question is in « À faire » of the gérant: name, contract, amount, part done. On the contract: the paper, the day, who asks. Yes, or no with a reason that the other person reads.
  Who asked may take the question back. One open question for each contract. `sub_contract.received_on` is written only at the yes: before it, nothing is owed on any page.
- **RR4 — The part done.** Work validated ÷ contract with its avenants, in money, cut after one decimal (99,96 % is not 100 %). Under 100 %: « Le contrat n'est pas fini : 15,2 % est fait… ».
  It is said, it does not stop: a partial reception exists.
- **RR5 — Taken back while nothing of it is paid.** *What the retention would be* compared with *what is left to pay him*. Less is left and a payment exists (made or waiting): a part of the retention has gone, refused, with the amount.
- **RR6 — « À rendre le ».** The contract may say a number of days after the réception (`retention_back_days`, on the form of the contract). Then: day of the PV + these days. HYDRA does not wait for it alone: the gérant reads the day and decides.
- **RR7 — History.** `sub_retention_ask` keeps who asked, with which paper, the amount and the part done that day, and who answered.

## Where
Back: `RetentionService`, `RetentionController`, V250. Front: `release-form.component.ts` (ask), `retention-ask.component.ts` (answer). Test: `RetentionGivenBackTest`.

## Addresses (`SUBCONTRACT_VALIDATE`)
`PUT /api/subcontracts/{id}/reception` (204 given or taken back, 202 waits for the gérant) · `POST /api/subcontracts/{id}/reception/paper` (with the file) ·
`POST /api/subcontracts/reception/{ask}/confirm`, `/refuse`, `/withdraw`.

## Chosen
- The guarantee passes with its number: the owner's words are « the PV number AND its file, **or** the bank guarantee ». Without its file, the page says « Aucun fichier joint ».
- A company that already chose a mode for `SUB_RETENTION_FREE` keeps it.
- ST17 of `spec.md` is replaced by this page where the two differ.
