# Sous-traitants — start page

**What it does.** One account per sous-traitant and chantier: the contract (priced lines), the attachements (quantities of each
period, cumul calculated), what we gave him (stock, payments to others) and what he was paid. It says the reste à payer and opens
the money form filled (« Faire le bon »). Relevé PDF with the same numbers. Decision D163, task T24.

**Pages.** `/sous-traitants` (tab « Sous-traitants » of « Achats »; « Chantiers » for a person without Achats),
`/sous-traitants/:id` (tabs Compte, Travaux, Attachements, Déductions, Paiements; `?onglet=`).

**Code.**
- Back `backend/src/main/java/tn/hydra/subcontract/`: `Account` (the calculation, pure), `AccountQuery` (list, Excel, account),
  `ContractService`, `AttachmentService` (preview, validate), `ChargeService` (deductions), `ContractDetail` (page + sentence),
  `StatementPdf`, `SubcontractController` (`/api/subcontracts`).
- Tables (V87): `sub_contract`, `sub_contract_line`, `sub_attachment`, `sub_attachment_line`, `sub_charge`.
  Trigger `hydra_sub_attachment_guard`: a validated attachement is frozen; a line used by one keeps its price and quantity.
- Front `frontend/src/app/features/subcontract/`.
- Rights `SUBCONTRACT_READ`, `SUBCONTRACT_WRITE`, `SUBCONTRACT_VALIDATE`; paying needs the money right (`CASH_DRAFT`).

**Rules not to break.**
- Payments are **read** from `cash_movement` (party + chantier; paid = posted, not reversed; in circuit = draft in a running
  approval). This module never writes money and never touches `cash_pot` or the money form.
- Nothing we gave him is deducted without a person's decision (ST7). An advance within the cap is orange, above it red (ST9, ST10).
- Same words in the screens (`subcontract-words.ts`) and in Excel/PDF (`SubcontractWords.java`).

**Read.** `spec.md` (ST1–ST12, choices taken, acceptance), `docs/plan-metier/39-ARGENT-LECONS.md` §9.3 D163.
Open questions: `docs/plan-metier/52` H-02 to H-07, H-11.

**Next.** T24b: « pour qui ? » on the money form itself, release of the retenue after réception définitive, RS on the bon.
T26 (account with the main contractor) and T27 (client décompte) reuse `Account`.
