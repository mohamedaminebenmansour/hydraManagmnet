# The attachement: seen, signed, paid with its metres (T366)

**The sentence**: the paper that the subcontractor signs carries the metres, the days and the places behind each quantity. Nobody prepares another file.

| Rule | |
|---|---|
| **AP1** A draft waits for a person | « Attachement à valider » in « Mes actions » of who holds `SUBCONTRACT_VALIDATE` on that chantier, and of the gérant. One press opens the draft. Late after 7 days. On « Accueil » it is said once: the line of the subcontractors already existed |
| **AP2** The metres are seen before the validation | A draft shows the entries it would hold today, with their photos. The list is fixed by the validation (PV1) |
| **AP3** One paper to sign | « Imprimer l'attachement et ses métrés »: before, period and cumul of each line, then by line the day, the place, the quantity, who measured, who checked, how many photos; two places to sign. A draft is printed too, with « En attente de validation »: people measure and sign before the office validates |
| **AP4** His price, never the one of the client | The amounts are at the price of his contract. The price of the bordereau and the words of the client's article are never on this paper |
| **AP5** Who approves the payment sees the metres | On the line to decide (« Attachement n°2 : 140 ml Pose ») and on the page of the approval, with the photos one press away. HYDRA takes the attachements of the invoice that is paid; without an invoice, the last one validated when it was paid: a correction validated later is not the work of this payment. An advance pays no work: nothing is shown |

Rights: the paper and the list ask `SUBCONTRACT_READ` on the chantier; the metres of a payment ask the right to see that payment, and give no price.

Back: `subcontract/AttachmentPaper` (read), `AttachmentPdf` (page), `PaidWork` (what a payment pays), `cash/decision/PaidWorkController`, kind `SUB_ATTACHMENT` of `process/MyActionsSql`.
API: `GET /api/subcontracts/attachments/{aid}/paper.pdf`, `GET /api/cash/movements/{id}/work`, `work` in `GET /api/my-actions/decisions`.
Front: `shared/proof/proof-sheet.component.ts`, `shared/proof/paid-work.component.ts`. Tests: `subcontract/AttachmentPaperTest`, `proof.spec.ts`.

The owner may change: the seven days, and that the amount is printed before the validation (R12-2).
