# Spec — subcontract signed, approved, at the right price (T97)

> Decision **D230**. Rules R-54-07 and R-54-08 of `docs/plan-metier/54-ETUDE-E-DOSSIER-COMPLET-PAR-ROLE.md`. What happens is a setting: `docs/modules/platform/controles.md`.

## 1. Purpose
Work validated on a contract that nobody signed, at a price that can still change, by the person it pays: these are the three ways a company pays too much.

## 2. Rules
- **SG1 — Signed.** « Marquer signé », with the day. From then on lines, quantities and prices change only by an avenant (ST13), even before the first attachement; the database refuses the rest. A mistake is taken back with a reason while
  no attachement is validated.
- **SG2 — Approval of the public buyer.** Needed or not: a person says it, after asking their adviser (the screen asks, it does not state the law: T166, PL-5). When needed: day, reference, scan. Nobody answered = the contract card of the market answers for all its subcontractors (T94, « sous-traitants soumis à accord »); no card = it is said.
- **SG3 — Clauses.** The person ticks the clauses seen in the signed paper. The list belongs to the company (CT5).
- **SG4 — Who is paid does not certify.** When the subcontractor is a user of HYDRA, or is paid through one, his name is on the contract. He may not validate an attachement, nor one that he typed. Blocked on the first day. He cannot take his own
  name off.
- **SG5 — Price.** Optional rule « marché moins x % ». A line linked to an article, in the same unit, must not be above client price × (1 − x %); without a rule, not above the client price. Compared without VAT. A line without a link is not compared.
- The checks are made when an attachement is validated. Rights: `SUBCONTRACT_WRITE` for the papers, `SUBCONTRACT_VALIDATE` to sign and unsign.

## 3. Example (`SignedContractTest`)
Client 20 TND HT, rule « marché moins 20 % » → 16 at most. The contract says 22 → said on the tab and on the attachement. The conducteur types the work, the chef de projet is the one paid: he is refused, the gérant validates.

## 4. Data and API
V120: `sub_contract_check`, `sub_contract_clause`, trigger `hydra_sub_signed_guard`. `GET|PUT /api/subcontracts/{id}/proofs`, `POST …/proofs/sign|unsign|file`. Screen: page of the contract, last tab.

## 5. Not done
A person declared in the staff of the tender who becomes a subcontractor (no list of that staff in HYDRA); the 20 % guarantee of the arrêté of 23/09/2025 (`52` H-11).
