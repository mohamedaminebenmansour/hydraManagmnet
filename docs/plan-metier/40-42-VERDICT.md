# Docs 40, 41, 42 against the plan (`35`) — verdict of T10

22/12/2026. A review of documents, no code. Read this before the three documents: it says when each part may be built.

## In short
The three documents agree with `35` on the main idea (the article of the bordereau is the thread). **None of them is work for V1**: `35` §4 puts « sous-détail de prix, simulation,
stock complet » outside V1. One part does not agree with a later decision, D160 (no learned model in the product): the owner must decide before anyone builds it.

| Part | Phase | Why |
|---|---|---|
| `40` §2 and step 1: bordereau read from a text PDF, checks IMP-C1 to C12 | With the tenders (T36) | It serves an offer, not a running chantier. V1 imports Excel (`BORDEREAU-ANALYSIS.md`). Reading the text of a PDF is not OCR, so D160 allows it; a scanned PDF stays refused |
| `40` §3.3, §6, steps 2 and 3: library, sous-détail, needs of material | V3 | `35` §4, V3 « Estimation » |
| `40` §7: simulation by article | V3 | Needs the sous-détail first |
| `41`: the lot seen by a site expert | V3, as an example | No rule to build. Its numbers are orders of magnitude « (H) »: never put them in HYDRA as defaults that look like facts |
| `42` §1: material that comes back, cost of use | V2, after the count of the stock (T41) | `35` §4, V2 « Stock ». Needs the answers I-02 to I-04 of `52` |
| `42` §2: the same article seen by each role | Already followed | `core/ROLES-ROUTINES.md`, page of a chantier (T72) |
| `42` §4.1, §4.2: low, likely, high; a range instead of one figure | V3 | A draw at random with a written rule is not a learned model. It must give the same result twice (fixed seed) and name its rule |
| `42` §4.3: ranges **learned** from past projects | **Owner decides** | Against D160 as written. An alternative that respects it: show the real figures of similar past projects, and let a person choose the range |

## What `42` §6 asks to record from the first chantier
| To record | Today |
|---|---|
| Stock moves with place of departure and arrival | Yes (`stock_move`). The state at the return: no |
| Hours and fuel per machine | No: T41 (W-17) and T59, both waiting |
| Register of events | Partly: « Signalements », with dates and photos |
| Prices paid, dated, per article | Yes (T37, known price) |
| Dates of each décompte: issued, received | Yes (« Marchés clients »). Date of the client's visa: no |
| Class of each project | Partly: the type of chantier |

Nothing here is urgent: what is missing cannot be typed without the trial telling us who would type it.
