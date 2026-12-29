# Preuves du chantier — start page

Each quantity that asks for money keeps the entries of the site behind it. Built on 27/12/2026 (T285 to T288, D344 to D346, V195). No page of its own:
it is under each attachement and each décompte, in « Le dossier », and on the page of an entry.

**The sentence**: this payment → this paper → these metres → this day, this place, these photos, and the problems met there.

## Rules
| Rule | |
|---|---|
| **PV1** The list is fixed when the paper is validated | HYDRA never calculates the quantity: a person types it, the list proves it. A draft shows what it would hold, with places and photos (T366, `docs/modules/subcontract/attachement-papier.md`) |
| **PV2** One metre, one paper | An accepted entry is in one attachement of a subcontractor and in one décompte of the client. The database refuses a second one (`uq_paper_proof_sub`, `uq_paper_proof_client`) |
| **PV3** A décompte taken back into draft frees its entries | The rows stay, with `released_at` |
| **PV4** A late correction is said, never silent | The signed paper does not change. The next one takes back the old quantity, adds the new one, and says it: « corrigée : 90 au lieu de 120 ml », or « annulée : ses 120 ml ne comptent plus » (T292). Before « Accepter », the page of the correction names the paper that will not change |
| **PV5** Older papers have no list | Validated before V195, or a starting position: the page says so. Their work does not come back in the next paper |
| **PV6** What no entry proves is said | « 10 ml sans preuve au total », counted since the first paper that has a list. It blocks nothing by itself: the checks `SUB_ABOVE_SITE` and `BILL_ABOVE_SITE` already ask a reason |
| **PV7** Each proof has | its day, its place (« Conduite A : de R1 à R2 »), who said it, who accepted it, four photos, the problems of that place |
| **PV8** « Le dossier » from one end to the other | From a payment, an entry, a paper, a décompte or the money of the client. Each step asks its own right (`docs/modules/cash/dossier.md` DO3, DO11) |

## What it does not know
- An entry accepted without « fait par » is never a proof of a subcontractor. The form says how many metres are in that case.
- Two lines of one contract on the same article and the same unit cannot be told apart: neither gets a proof (QT3).
- The client's money finds its bills by the placement of `docs/modules/market/vie-du-decompte.md`; the bills find the subcontractors by the shared entries, not by the amounts.

## Who
Photos ask `SITE_DAY_READ`, problems `TICKET_READ`, opening an entry `FIELD_CHECK`, the paper its own right. Without it, that part is absent.

## Where
| | |
|---|---|
| Table | `paper_proof` (guard `hydra_paper_proof_guard`: written while the paper is a draft, never changed after), `sub_attachment.proofs_at`, `mkt_decompte.proofs_at` |
| Back | `proof/PaperProofs` (which entries, fix, release, what changed), `proof/ProofSheet` (the page), `place/EntryPlaces` (the place in words) |
| API | `GET /api/dossiers/{ATTACHMENT\|BILL}/{id}/proofs`, `GET /api/field-entries/{id}/papers`; `proofs`, `proved`, `changes` in the two previews |
| Front | `shared/proof/`: `<app-proof-sheet>`, `<app-held-by>`, `proofText` |
| Tests | `proof/PaperProofTest`, `shared/proof/proof.spec.ts` |

## Not now
The list on paper for the client (his own form decides) · a proof for deductions · choosing by hand the entries of a paper.
