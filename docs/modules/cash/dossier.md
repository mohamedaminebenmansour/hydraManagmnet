# Spec — « Le dossier »: the whole trace of a payment on one page (T159)

> Decision **D292** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3), road step 20. It extends the chain of `chaine.md` (D201). Invented figures only.

## 1. Purpose
An accountant, a tax control or the gérant asks: « this money, who asked for it, who said yes, and where is the paper? ». Today the answer is on six pages.
One page tells the whole story, from the photo of the site to the bank, and one PDF carries it with its papers.
Who: whoever may open the record: finance, gérant, buyer, conducteur, the outside accountant. The monthly list: who reads the audit (`AUDIT_VIEW`).

## 2. Rules
- **DO1 — From any record**: payment, invoice, order, delivery, subcontract, attachement, paper or ticket of the site. The button « Le dossier » is on each of these pages.
- **DO2 — Each step** says what it is, who did what and when, the paper itself, and how long it waited. A step still open says since when.
- **DO3 — Rights, step by step** (CH5): a step this person may not open is absent, with its papers, and the page says that some steps may be missing for their role. The first record must be one they may open, else 404.
- **DO4 — A paper is opened through the dossier**: the file is sent only when it belongs to a step this person sees.
- **DO5 — Reads only** (CH6): no table. What is missing is said: « Pas de papier ».
- **DO6 — Three presses** from an amount of the bank to the photo: the payment, « Le dossier », the photo.
- **DO7 — PDF « Dossier de paiement »**: the story, then every paper once, in the order of the story. A file that cannot be printed (WebP, damaged) is named, never forgotten in silence. 80 papers at most.
- **DO8 — « À regarder ce mois »**, four questions, for a person who does not follow the accounts: **one person did both acts** (typed and validated: a payment, an invoice, an attachement) · **a payment without paper** (with its reason when there is one) · **a limit or a rule was changed**, every change of a circuit included, one line per save (`dossier/CircuitChanges`, T350) · **an entry was corrected or cancelled**. It accuses nobody and blocks nothing: each line opens its dossier or its history.
- **DO9 — Nothing is erased**: a correction is a new entry, and both stay in the list.

- **DO10 — The voice that started it** (T182, D294): the story begins with « Message du chantier », its sound to listen to, then « Demande du chantier ». Found from the payment, and from the message itself. Only for who may hear it
  (VO-11) or see the request; for the others the step is absent and the page says so (DO3). In the PDF: « Message vocal : à écouter dans HYDRA ».
- **DO11 — From one end to the other** (T288, D346): the story also holds « Décompte du client » and the client's money, found by the entries of the site that both papers hold. Under each attachement and décompte, « Preuves du chantier »
  (`docs/modules/proof/README.md`). A whole contract does not list the bills: its own page says it.
- **DO13 — From the delivery to who took the pipe** (T434): the step « Livraison » says « Même article donné depuis » with the subcontractor and the quantity, and his contract is in the story. The same article, not the same pipe: a store mixes the deliveries.
- **DO12 — Where the amount comes from** (T431): under a payment to a subcontractor, « Comment ce montant est calculé »: work, TVA, retention, deductions, already paid, what was left, what he receives. It is the same list as on his bon, and it is the picture of the day of the request (`payment_voucher.reckoning`, V245): written once, never calculated again.

## 3. Where
Back `dossier/`: `DossierLinks` (what belongs together), `DossierQuery` (steps), `DossierPdf`, `MonthToSee`, `DossierController`:
`GET /api/dossiers/{KIND}/{id}`, `/files/{documentId}`, `/pdf`, `GET /api/dossiers/month?month=`, `/month/export`.
Front `features/dossier/`: `/dossier/:kind/:id`, `/a-regarder`. No table, no new right, no setting. Tests: `dossier/DossierTest`, `dossier.spec.ts`.

## 4. Not now
A signed or sealed file (legal value: the lawyer's answer first) · sending the dossier by e-mail.
