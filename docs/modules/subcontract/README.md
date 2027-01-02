# Sous-traitants — start page

**What it does.** One account per sous-traitant and chantier: the contract (priced lines), the attachements (quantities of each
period, cumul calculated), what we gave him (stock, payments to others) and what he was paid. It says the reste à payer and opens
the money form filled (« Demander le paiement »). Relevé PDF with the same numbers. Decisions D163 (T24), D165 (T24b: avenant, « Remis à », home lines) and D166 (T24c: « Pour qui ? » on a payment, retention released by réception
définitive or bank guarantee).

A contract already running starts with its « situation de départ » (T55, D190).

**Pages.** « Remis à » on the stock exit form (`features/stock/move-form.component.ts`, ST14). `/sous-traitants` (tab « Sous-traitants » of « Achats »; « Chantiers » for a person without Achats),
`/sous-traitants/:id` (tabs Compte, Travaux, Sur le chantier, Attachements, Déductions, Paiements; `?onglet=`).

**Code.**
- Back `backend/src/main/java/tn/hydra/subcontract/`: `Account` (the calculation, pure), `AccountQuery` (list, Excel, account),
  `ContractService`, `AttachmentService` (preview, validate), `ChargeService` (deductions), `ContractDetail` (page + sentence),
  `StatementPdf`, `SubcontractController` (`/api/subcontracts`).
- Tables (V87): `sub_contract`, `sub_contract_line`, `sub_attachment`, `sub_attachment_line`, `sub_charge`; (V89) `sub_amendment`,
  `sub_amendment_line` (avenants, ST13). `AmendmentService` (avenant), `SubcontractHome` (home lines, ST15).
  Trigger `hydra_sub_attachment_guard`: a validated attachement is frozen; a line used by one keeps its price and quantity.
- (T55, V100) `OpeningService`, `OpeningQuery`: the starting position is `sub_attachment.opening`, already validated, with the money before HYDRA. `hydra_sub_covered(contract, day, known)`
  says which payments and stock exits are inside it: use it (`AccountQuery.COVERED_SQL`) in every new sum of payments of a contract.
- (T97, V120, D230) `ContractProofs` (what the contract lacks), `ContractProofService` (sign, approval, clauses, payee), tables `sub_contract_check`, `sub_contract_clause`. Signed = lines frozen (`hydra_sub_signed_guard`). Spec `contrat-signe.md` (SG1–SG5).
- (T412) « Égal ou pas ? »: `ContractWeigh` weighs the chantier, the attachements and the payments. Spec `docs/modules/market/egal.md`.
- (T380) « Papiers du mois »: `ContractDraft`, one draft for each contract. Spec `docs/modules/market/papiers-du-mois.md`.
- (T401, V234) The rock of his contract: `place/RockDue`, read by `SiteWorkQuery`, kept at the validation of the attachement. Spec `docs/modules/line/prix-du-rocher.md`.
- Front `frontend/src/app/features/subcontract/`; « Situation de départ »: `opening-form.component.ts`.
- Rights `SUBCONTRACT_READ`, `SUBCONTRACT_WRITE`, `SUBCONTRACT_VALIDATE`; paying needs the money right (`CASH_DRAFT`).

**Rules not to break.**
- Payments are **read** from `cash_movement` (party + chantier; paid = posted, not reversed; in circuit = draft in a running
  approval). This module never writes money and never touches `cash_pot` or the money form.
- Nothing we gave him is deducted without a person's decision (ST7). An advance within the cap is orange, above it red (ST9, ST10).
- Once an attachement is validated, lines change only by an avenant (ST13); an avenant never changes a price and is final.
- The TVA of an attachement is the rate of its last day (T85, `TaxRates.vatLater`, spec `docs/modules/platform/taux-dates.md`), not `vat_rate` alone.
- Same words in the screens (`subcontract-words.ts`) and in Excel/PDF (`SubcontractWords.java`).

**The invoice (T155, D273, V148).** `SubInvoices`, `SubInvoiceController`: an invoice joined to an attachement adds no debt, what is left on it comes from the account. Every new reader of a debt uses `facture_balance`, never `amount_ttc`. Rules FS1 to FS7: `facture-du-sous-traitant.md`.

**Who brings what (T165, D280, V155).** `SupplyTerms`, table `sub_supply_term` (company, chantier, contract; frozen at the signature): what an exit of stock proposes. Every new source of a deduction asks `SupplyTerms`, never `supply_rule` alone. Rules QA-1 to QA-7: `qui-apporte-quoi.md`.

**His answer to the statement (T169, D287, V162).** `releve.md`: signed page = yes, a contested deduction waits for a decision.

**Papers asked before paying (T166, D281, V156).** Guarantee and « ses ouvriers sont payés » per situation: `LawPaperService`; said at the payment by `cash/operation/SubcontractorPapers`; never blocking. Rules PL-1 to PL-5: `papiers-du-sous-traitant.md`.

**The attachement on paper (T366).** In « Mes actions » until somebody validates it, printed with its metres to sign, shown to who approves the payment. Never the price of the client. Rules AP1 to AP5: `attachement-papier.md`.

**The advance (T167, D283, V158).** Repaid at once, by a share of each situation or by a fixed amount: `AdvanceService`, one calculation `hydra_sub_advance`, read by `hydra_sub_left`. Every new sum of « left to pay » uses `hydra_sub_left`. Rules AV1 to AV7: `avance-reprise.md`.

**Money he gives back (T295, D357, V203).** `docs/modules/cash/argent-rendu.md`: `hydra_sub_left` counts it; « Avance » closes the open advance. Never sum `cash_movement` alone.

**The text of the contract (T179, D308, V178).** `modele-de-contrat.md`: models of the company in French and Arabic (`ContractModels`), filled by `ContractPlaces` (pure), kept word for word (`ContractTextService`), printed by `ContractPdf`. « Projet » until the signed scan.

**What the contract says (T177, D301, V173).** `contrat-faits.md`: facts typed beside the signed paper, read by a second person when they move money. `SubDues` is the only calculation of the day he is paid: every new reader of « when » uses it. Days that do not count: `sub_day_added`.

**Who waits for whom (T178, D302, V174).** `horloge-du-materiel.md`: the day he spoke + the notice of his contract = the last day to bring it. `MaterialClock` is the only calculation: the request, the contract and « À faire » read it. Days are proposed with the sheets, a person adds them.

**What is missing before he works (T42, D306).** `docs/modules/period/ce-qui-manque.md`: `ContractReady` reads the contract, the answers, the papers and who brings what; the panel above the tabs, « Accueil » and the first attachement use it.

**His own account (T381, V238).** `compte-du-sous-traitant.md`: `subaccess/`, closed by default, opened by the company. He is not an `app_user`; his token opens `/api/sub/**` and nothing else. `SubAccountTest` tries every address of the server. « Mon travail, mon argent » (T383): `HisAccount`, read from `AccountQuery`; a new row of the account must be added there, `HisAccountTest` says it.
**What he proposes (T384, V239).** His people, machines and problems wait in `sub_proposal`; nothing counts before our foreman says yes, on the phone or on « Fiches du jour ». CS14 to CS20.

**On the chantier (T352, T353).** `sur-le-chantier.md`: tab « Sur le chantier », read in the sheets of the day; `field/OtherTeams` says ours and his apart. Never an amount, never « absent ».

**Read.** `situation-de-depart.md` (SD1–SD12, also for the client market), `spec.md` (ST1–ST12, choices taken, acceptance), `docs/plan-metier/39-ARGENT-LECONS.md` §9.3 D163.
Open questions: `docs/plan-metier/52` H-02 to H-07, H-11.

**Next: `argent-du-sous-traitant.md`** (T161, study): what is missing in the account (our machines and people, « Relevé »), and the law of 2025; order in `docs/product/ROAD.md`. Also T24d: RS on the bon (a debt to the State in the money core first; rate `52` H-15), ST portal. The alert « Avance au-dessus du plafond » is built (`SUB_ADVANCE`).
T26 (account with the main contractor) and T27 (client décompte) reuse `Account`.

**Quantities of the site (T114, D240).** `SiteWorkQuery`: what was accepted on site for this contract, proposed in the attachement (`PreviewLine.onSite`); `unnamed` = accepted without saying who did it, shown, never proposed. Rules QT2, QT3: `docs/modules/field/feuille-du-jour.md`.

**The entries behind an attachement (T285, T287, V195, D344).** `docs/modules/proof/README.md`: fixed at « Valider », a correction goes in the next one. `AttachmentService.validate` calls `PaperProofs.fix` while the paper is still a draft.

**« Voir la preuve » (T434).** `preuve-de-ligne.md`: PL1 to PL5. A new kind of line on his account needs its evidence in `LineEvidence`, or the words that say there is none.

**A wrong quantity already validated (T459).** `corriger-un-attachement.md`: CA1 to CA4. The right total is typed, the next attachement carries the difference; the signed paper never changes.

**Above the contract (T442, V249).** `au-dessus-du-contrat.md`: AC1 to AC7. Far above, the attachement stays a draft until a second person confirms; never make it count in another way.

**The retention given back (T443, V250).** `retenue-rendue.md`: RR1 to RR7. Who follows the site asks with the number and the paper; the gérant confirms in « À faire ». Only `RetentionService` writes a reception.

**Far above the contract or the site (T200, D305).** `SUB_OVER`, `SUB_ABOVE_SITE`: more than 20 % above asks a reason (`AttachmentService.tooMuch`). What a control asks is not said a second time as a warning (`ControlGate.withoutSaid`).
