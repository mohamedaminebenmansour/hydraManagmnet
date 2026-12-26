# The month of the accountant (T207, ROAD-3 step 45)

**The gérant listens to his accountant. If HYDRA gives the accountant an easy month, he recommends it.** One press on « Clôtures > the month », « Prendre le mois du comptable »: one ZIP with one Excel and the papers.

| Sheet | What is in it |
|---|---|
| Achats | Validated invoices dated in the month: tax number, HT, TVA, other taxes, TTC, name of the paper |
| TVA des achats | By name and rate, as typed on the invoices. An invoice without its taxes is on a line apart |
| Ventes (situations) | Situations **sent** to the client in the month. No sales invoice number yet (T35 S2) |
| Banques, Caisses | Balance of the start, every line, balance of the end |
| Retenues à la source | The same list as « Retenues » |
| Reste à payer | What was left on each invoice on the last evening of the month |
| À demander | What the accountant would ask for: invoice without its paper, not validated, expense without a paper, paper lost; with the person who can answer |
| Changé depuis | Only from the second file: what is no longer the same since the last one |

## Rules
| Rule | What HYDRA does |
|---|---|
| CP1 | The same figures as the pages, to the millime |
| CP2 | What is missing is said, never filled |
| CP3 | No account number, no declaration: HYDRA affirms no rule of accounting |
| CP4 | A month not validated gives a file named « PROVISOIRE » |
| CP5 | Each file is written in the history (who, when). The next one says what changed, read in the history that nobody can edit. A note changed is not a change |
| CP6 | Only who closes months, reads the money and sees **every** chantier |
| CP7 | Each paper leaves once, named day_number_supplier; a paper lost by the storage is said and never stops the file |

**As built**: V182 `accountant_pack`; `period/AccountantMonth` (the file), `AccountantLists` (the lists), `WithholdingExport.table`; `/api/periods/accountant` and `/accountant/file`; front `periods/accountant-month.component.ts`. **Tests**: `AccountantMonthTest`, `accountant-month.spec.ts`.

## Wait for an accountant (step 56)
He gets one file with invented data and corrects it. Asked then: the columns, one line by rate or by invoice, the month of a sale (day sent or end of the work), the format of his program. K-08, K-10 to K-12, K-19 to K-24 in `docs/plan-metier/52-QUESTIONS-GERANT-PAR-CATEGORIE.md`.
