# « Papiers à renouveler » (T238, D318)

**Who and why.** The office. An insurance or a certificate that ended is found on the day of a tender or of an accident. One page `/papiers` (« Chantiers », « Contrôler »), and one line in « À faire » before the end.

| Rule | What |
|---|---|
| DP1 | A paper = which one (assurance, attestation fiscale, attestation CNSS, agrément, visite d'un engin, autorisation, autre), of whom, until when; the chantier, the number and a note if wanted |
| DP2 | « Finit bientôt » from 30 days before; the number of days is changed on each paper (1 to 180). « Fini » the day after its last day |
| DP3 | Renewed = its new day is written. The history keeps the old one |
| DP4 | The cautions not released that have an expected day, and the guarantees of the subcontractors, are read from their own page, with the rights of that page (`MARKET_READ`, `SUBCONTRACT_READ`). They are changed there only |
| DP5 | « À faire » says only the papers written here that this person can renew |
| DP6 | A paper is never deleted: « Ne plus suivre » |
| DP7 | Rights of « Courriers »: `LETTER_READ` reads, `LETTER_WRITE` writes. A paper of a chantier is seen by who sees this chantier; a paper without a chantier by everybody with the right |
| DP8 | T246: the paper itself is joined to its line (photo or PDF, 10 Mo) and read with the right of the line. The last one only; the old one stays in the documents. A paper of the whole company is kept with the head office |
| DP9 | T410: « De qui » proposes the suppliers and the subcontractors. With the exact name of one of them, the paper is tied to them and stays tied when they change their name. Two with the same name: HYDRA does not choose, the name alone is compared |
| DP10 | T410: before a payment to them, each of their papers that ended before the day of the payment is said: which one and since when. A paper of another chantier says nothing. A setting of the company, `PAY_ENDED_PAPER` (« Entreprise », « Contrôles »): nothing, a warning (the default) or a reason. **Never a block**: the money is owed all the same. The person who pays reads the kind and the day, not the number nor the note |

Not here: the photo of the paper (it goes in the documents of the chantier), and the end of a contract of a person.

API: `/api/dated-papers` (GET, `/export`, POST, PUT `/{id}`, POST `/{id}/close`). Table `dated_paper` (V188, V236). Tests: `DatedPaperTest`, `EndedPaperTest`, `papers.spec.ts`.
