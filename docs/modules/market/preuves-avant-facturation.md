# Spec — proofs before a bill: tests and signed attachement (T96)

> Decision **D229**. Rules R-54-05 and R-54-06 of `docs/plan-metier/54-ETUDE-E-DOSSIER-COMPLET-PAR-ROLE.md`; default of `52` U-13: a missing test warns. What happens is a setting: `docs/modules/platform/controles.md`.

## 1. Purpose
The client sends a décompte back when a PV is missing or when a quantity is not the one he signed. HYDRA says it before the décompte leaves.

## 2. Rules
- **PF1 — Which test for which article.** HYDRA proposes when a word of the test is in the name of the article. A proposal counts nothing. A person says « Oui, demandé » or « Pas nécessaire »; the answer is kept.
- **PF2 — The PV.** Article, test, day, conforme or not, quantity covered (empty = everything done so far), number, note, scan. A PV is never changed: it is cancelled with a reason, or gets its scan once.
- **PF3 — The signed attachement.** One per décompte: day, who signed for the client, company written on the paper, reference, **cumul** of each article, scan. The quantities are typed from the paper, never filled from the draft. Frozen like a PV.
- **PF4 — What the tests cover.** Only for the articles of this décompte: cumul after it, minus the work billed before HYDRA, against the sum of the conforming PV. A PV « non conforme » covers nothing.
- **PF5 — The paper is the reference.** Every article whose cumul is not the signed one is listed, before and after the issue. An article the paper does not name keeps its previous cumul. On a draft, « Prendre les quantités du papier signé »
  fills the period. An issued décompte never changes (MK5): the next one takes the difference. The company written on the paper must be ours or one of our groupements.

## 3. Example (`BillingProofTest`)
Pose de conduite, 400 ml in the draft, test « Pression » asked. One PV for 250 → « PV conforme pour 250 sur 400 ». The paper says 380 → « 400 au lieu de 380 ». Setting « Demander un motif »: the décompte goes only with a reason.

## 4. Data and API
V119: `article_test_need`, `quality_test`, `mkt_signed`, `mkt_signed_line`. `GET|PUT /api/quality/…` (read `MARKET_READ`; write `MARKET_WRITE` or `FIELD_CHECK`), `GET /api/markets/{id}/signed`, `POST /api/markets/decomptes/{did}/signed`,
`POST /api/markets/signed/{sid}/file|cancel` (`MARKET_WRITE`). Screens: market page, tabs « Essais » and « Décomptes », form of the décompte.

## 5. Not done
A PV typed by the chef de chantier (he has no right on the market, `52` W-02); tests that expire; the number of tests per length (`52` W-01).
