# The papers of the subcontractor, asked before paying (T166, D281)

**Two questions are asked before he is paid: is there a guarantee, and are his workers paid?** HYDRA reminds and keeps the answer with its paper. It never stops a payment, and it never says what the law asks: no lawyer has answered yet (`argent-du-sous-traitant.md` §8).

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| PL-1 | Guarantee of a contract: *received* (amount, last day, paper) · *not received yet* · *not needed*. No answer is a state of its own: « nobody said » | `sub_guarantee` |
| PL-2 | « Ses ouvriers sont payés », for each validated situation: *paid* · *not yet*, with his signed paper. The starting position is not asked. No free text and no list: never a name or a wage of his workers | `sub_wage_word` |
| PL-3 | Said at the payment, for the situations that are not fully paid yet (the oldest is paid first, as in FS6). An advance pays no work: nothing is asked. An invoice that is not of a contract: nothing | `cash/operation/SubcontractorPapers`, `hydra_sub_open_situations` |
| PL-4 | Two controls, `SUB_GUARANTEE` and `SUB_WORKERS_PAID`. Only « Ne rien dire » and « Prévenir » exist for them: the server refuses « Demander un motif » and « Bloquer » | `Control.warnOnly` |
| PL-5 | The sentences say what is written in HYDRA, never a law, a rate or a duty. The five questions for the lawyer are shown on the page, without an answer. The sentence of SG2 about the public buyer is now a question too | `law-papers.component` |

Who went on after a warning is kept, as for every control (CT4), and the person who approves reads it (CT7).

## Short plan (as built)
- Data: V156 (`sub_guarantee`, `sub_wage_word`, function `hydra_sub_open_situations`).
- API: `GET /api/subcontracts/{id}/papers`, `PUT …/papers/guarantee`, `PUT /api/subcontracts/attachments/{id}/workers-paid`, each with `/file`. Read `SUBCONTRACT_READ`, write `SUBCONTRACT_WRITE`.
- Front: tab « Contrat » of a subcontractor, after the papers of the signature.
- Touches: 1 for a situation, 2 for the guarantee.
- Tests: `LawPaperTest`, `law-papers.spec.ts`.

## Not done
- What the law asks, the amount of a guarantee, the delay: the lawyer's answers come first. When they are known: a sentence here, and perhaps an amount proposed.
- A payment made directly by the public buyer; lending our driver with our machine (T168): questions for the same visit.
- No reminder before the last day of a guarantee: it is said at the next payment after it.
