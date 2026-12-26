# Spec: the facts of the contract, beside the signed paper (T177, step 30)

> Decision **D301**, V173. Study: `docs/product/voice-and-contracts-2026-12/4-CONTRACTS.md` §2, §3, §5. Next step: the clock of material (T178).

## 1. Purpose
The paper says when he starts, how many days he has, when he is paid, what a late day costs. Today these answers stay in a drawer. A person types them once, beside the paper,
and HYDRA counts the days, puts the day of payment in « À payer » and says what is not written **before** the signature.
Three layers, never mixed: the **paper** wins over everything; the **facts** drive HYDRA; the clauses in words are read by people only.

## 2. The facts (tab « Contrat »)
| Fact | Answer | What it does |
|---|---|---|
| Prix | written | Not written = said before signing (a truck hired without a price) |
| Début | a day, or « à l'ordre de commencer » | Start of the count. The day of the order is typed when it comes |
| Délai | days | End day, days left |
| Jours qui ne comptent pas | weather, our delay | Says if « Jours à ajouter » is in the contract |
| Retard | TND per day, ‰ of the contract per day, or levels in % of the guarantee | Amount **proposed**, with its calculation |
| Plafond du retard | % of the contract | Limits the proposal |
| Préavis pour le matériel | days | T178 |
| Si c'est nous qui sommes en retard | days added, idle workers paid | T178 |
| Paiement | days, from the attachement or after the client pays, and for which part | Day in « À payer », « Tiers » and the 13 weeks |
| Qui accepte l'attachement | us, control office, client | Said when an attachement is validated |
| Papiers avec chaque paiement | CNSS, workers paid, insurance | Said before a payment |
| Pertes acceptées | % | Read by people |
| Qui mesure | us, him, both | Read by people |

Already elsewhere, not typed twice: prices, guarantee kept, advance, « Qui apporte quoi ».

## 3. Rules
- **CF1 — Three answers.** A value, « rien n'est écrit », or not answered. An empty fact does nothing: a contract without facts has the same account as before, to the millime.
- **CF2 — The page.** Each answer may say the page of the paper. It is asked, never required.
- **CF3 — Draft.** Nothing counts before the contract is marked signed. The tab says « Projet » until then, and says when the scan is still missing.
- **CF4 — A second person.** Late, its cap and the payment move money: they count only when a person who validates the work has read them beside the scan. The person who typed them may also
  read them when the company allows it (« Contrôles », `SUB_FACT_SELF_READ`, warns by default): it is written that one person did both.
- **CF5 — Frozen.** Signed = the answers do not change, in the database too. A fact not answered may still be copied from the paper. After: « Corriger d'après le papier » (a reason; the old answer stays
  visible) when the typing was wrong, or an **avenant** (its day, its object, its paper) when the contract itself changed.
- **CF6 — An avenant does not go back.** Work of a period that ended before its day keeps the old answer.
- **CF7 — Before signing** HYDRA lists what is not answered and what is not written. It warns; the company may ask a reason or block (`SUB_FACTS_OPEN`).
- **CF8 — Work before the signature** is said on the tab: first attachement, first payment, before the day of the signature. Blocking is the control `SUB_NOT_SIGNED`, which exists.
- **CF9 — Days.** End = start + days − 1, calendar days, plus the days added and accepted. Two reasons for the same day count once. Until the reception, « Jours restants »; after it, late or not.
- **CF10 — Nothing is taken alone.** « Proposer cette déduction » puts the late amount in « Déductions », « À décider ». He sees it in the relevé only as a line; it is deducted when a person presses « Déduire ».
  One proposal at a time. Below the first level: nothing, and it is said.
- **CF11 — Day of payment.** The money left belongs to his last attachements (the oldest is paid first). From the attachement: day of validation + days. After the client: the first décompte of the
  chantier that covers this period, day it was paid + days; not paid = no day, « attend le paiement du client », with the décompte and the day expected (« Argent attendu »). No amount of the client is shown.
  When a part is due and a part waits, « À payer » shows the first day and says the part that waits; the 13 weeks count each part in its week.
- **CF12 — One calculation.** `SubDues` gives the days of « À payer », « Tiers », the 13 weeks and the contract. No page calculates another one.

## 4. Choices made without the owner (D301)
Calendar days, not working days (Y-07). Levels are a part of the guarantee, as in the contract of the study (Y-08). A fact not read by a second person does not count, rather than counting with a warning.
The second reader needs the scan: reading without the paper proves nothing. « Pertes » and « Qui mesure » do nothing yet and say so.

## 5. Screens
Tab « Contrat », under « Contrat signé »: « Ce que dit le contrat », one line per fact: question, answer, page, who typed, who read. « Corriger », « Avenant » when signed.
Above the tabs, one line: « Fin prévue le 13/04/2026, reste 12 jours ». « À payer »: under the reference, « 40 % attend le paiement du client (décompte n° 4) ».
Who: the person who writes the contracts (achat, conducteur, métreur, chef de projet) types; the site types nothing. Touches: gérant reads 0; achat types a whole contract on one page, one « Enregistrer »; second reader one touch per fact, or « Tout relu ».

## 6. Data and API
V173: `sub_contract_fact`, `sub_day_added`, `sub_contract_check.start_order_on`, `sub_amendment.document_id`, source `LATE` of `sub_charge`. Guard `hydra_sub_fact_guard`.
`GET|PUT /api/subcontracts/{id}/facts`, `POST …/facts/read`, `POST …/facts/{fact}/correct`, `POST …/facts/amendment`, `PUT …/facts/order`, `POST …/facts/days`, `POST …/facts/days/{day}/decide`, `POST …/facts/late`.
Rights: `SUBCONTRACT_WRITE` to type, `SUBCONTRACT_VALIDATE` to read, correct, amend, accept days and propose the late amount.

## 7. Tests
`ContractClockTest` (days and late, exact), `ContractFactsTest` (three shapes of the study, frozen in the database, second reader, avenant, day of payment on every page, company next door), front `contract-facts.spec.ts`,
story `frontend/e2e/stories/30-contract-facts.mjs`.

## 8. Open
Y-07 to Y-09 in `docs/plan-metier/52`. Whether a late amount, idle workers or « paid after the client pays » is allowed: a question for a lawyer (Y-09); HYDRA states no law.
