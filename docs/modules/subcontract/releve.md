# « Relevé »: he says yes, or contests a line (T169, D287, V162)

On the page of the contract, tab « Compte ». Code: `StatementAnswers`, `StatementAnswerController`, `StatementPdf`; front `statement-answer.component.ts`.

| Rule | |
|---|---|
| **RL1** The paper | « Relevé PDF » follows AS6. Each line has a number: **S** the work of a situation, **D** a deduction, **P** a payment. It also says our material still to explain (EM5), the lines he contested with our answer, and has two boxes to sign: « d'accord » and « je conteste les lignes » |
| **RL2** Yes | One of ours types it with the **photo of the signed page**. His yes keeps the amount due and the work of that moment |
| **RL3** The account changes | New work or a new deduction: his yes is about an older statement. HYDRA says so and asks for a new one. A payment does not change what is due, so it does not cancel his yes |
| **RL4** No | One line, with what he says. A contested **deduction is not deducted until a person decides** (AS4): « Reste à payer », the payment form and « Coûts » use the same figure. Contested work or payment changes no amount |
| **RL5** Our decision | « On garde la ligne » or « Il a raison », always with an answer that he reads on the next statement. Deciding the deduction on its own page closes his question too. Work is corrected in the next attachement, a payment in « Argent » |
| **RL6** Before paying | `SUB_CONTESTED` and `SUB_NOT_ANSWERED`: warn by default, or a reason; the company chooses |
| **RL7** To do | `SUB_CONTESTED` on the home page of who has `SUBCONTRACT_VALIDATE` |
| **RL8** From his phone (T431) | The same « no », said by him (`sub_dispute.said_by`, V245). The office reads « (lui-même, sur son téléphone) » |

**Rights**: read `SUBCONTRACT_READ`, type his answer `SUBCONTRACT_WRITE`, decide `SUBCONTRACT_VALIDATE`.

**What to know**: a deduction contested raises « Reste à payer » until it is decided. This is on purpose (he must not lose money without an answer), so decide before paying everything.

**Left**: his yes from his phone; his signature on our screen.
