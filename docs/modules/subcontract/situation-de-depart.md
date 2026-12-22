# Spec — « Situation de départ »: a contract or a market already running before HYDRA (T55)

> Decision: **D190** (`39` §9.3). Written on the owner's words of 22/12/2026 (« make the 6 steps automatically and always choose the best recommendation as expert »): each
> choice is the recommended option, written here so the owner can change it. Used by `subcontract` (T24) and `market` (T27). Every figure below is invented.

## 1. Purpose
The first real site is already running. Works were measured, décomptes sent, money paid and received **before** HYDRA. Today only banks and boxes have a starting balance: a subcontractor who did
60 % of his work and received most of it would look unpaid, and a client who paid three décomptes would look as if he paid too much. One form per contract says where it stood on one day. Not the past
bon by bon: that would take days and prove nothing more than the last signed paper.

## 2. Roles and permissions
| Role | When | What |
|---|---|---|
| Chef de projet, gérant | Once per running contract, the first week | Copies the last signed attachement / décompte and the amounts already paid or received |
| Finance | After | Reads the same balance as the paper file |

No new permission: `SUBCONTRACT_VALIDATE` and `MARKET_ISSUE` (it counts like a validated document). Time (DS-04): about 5 minutes per contract with the last paper in hand.

## 3. What is typed
| Subcontractor | Client market |
|---|---|
| « Situation au » (the day), number of the last attachement | « Situation au » (the day), number of the last décompte |
| Per line: the **cumul** already validated | Per article: the **cumul** already billed |
| Already paid (all bons and advances), supplies already deducted, paid for him already deducted | Guarantee kept, advance repaid, RS, TVA kept: **proposed** by the rates, corrected from the last décompte. Money already received, **advance included** |

## 4. Rules
- **SD1 — One per contract, first of all.** Only while the contract has no attachement (décompte) in HYDRA, draft included. The day is not in the future and not before the signature.
- **SD2 — It is a document like the others.** Stored as the attachement (décompte) n°k, already validated: the cumul, the guarantee, the avenants, « % done », the lock of the prices and the lines A–J of the next
  one work without a second calculation. The next document is n°k+1, as on paper.
- **SD3 — One day cuts the money in two.** A payment, a receipt, a stock exit or a payment made for him that is dated up to the day **and already in HYDRA when the starting position is saved** is inside it, and is not counted again.
  Everything else counts. So a payment still waiting for its visa that day counts when it is paid.
- **SD4 — HYDRA shows what it already knows.** Before saving: « HYDRA connaît déjà 2 paiements jusqu'au 30/11/2026 : 30 000,000 TND. Votre total doit les comprendre. » A total below that is refused: it would be false.
- **SD5 — What comes later with an older date is said** (orange), and counted: « 1 paiement daté avant le 30/11/2026 a été saisi après ». Counting it can only make us pay later, never twice. If it was already in the total,
  « Corriger » (saving again moves it inside, SD3). A payment inside the position that is cancelled later is said too.
- **SD6 — Correct it.** While no other attachement (décompte) exists, draft included: everything, or « Retirer ». After: only the money amounts, with a written reason. The database refuses the rest; the history keeps every version.
- **SD7 — A deduction already linked and dated up to the day** must be unlinked first: it would be deducted twice.
- **SD8 — The amounts follow the contract.** Subcontractor: paid and deducted amounts in TTC. Market: works = cumul × prices of the bordereau, TVA = rate; net = E − F − G − H − I. The advance repaid is never above the advance.
- **SD9 — The margin of the chantier starts after the day** (TB11). HYDRA does not know the costs before it: works billed since − costs dated since, « Marge du 01/12/2026 au … ». No margin before the first décompte issued in HYDRA.
- **SD10 — The site check** (MK9) compares the cumul with the starting quantity + what was accepted on site after the day.
- **SD11 — Said everywhere it counts**: account, attachements / décomptes, payments, relevé PDF, « Deux preuves ». The Excel of a décompte is refused for it: the client already has the paper.
- **SD12 — No money is created.** No box, no bank, no movement changes. « Encaissé / payé » of the dashboards stays the money that went through HYDRA.

## 5. Examples (tests)
**Subcontractor** (contract of ST2: 5 000 m³ × 8 and 5 000 ml × 12 TTC, guarantee 5 %). At 30/11: n°4, cumul 2 000 and 1 500 → works 34 000; paid 20 000; supplies deducted 3 000; paid for him 1 000.
Due = 34 000 − 1 700 − 3 000 − 1 000 = 28 300; **left 8 300**. December: attachement n°5 of 1 000 m³ (8 000) and a payment of 5 000 → 42 000 − 2 100 − 4 000 = 35 900 due, 25 000 paid, **left 10 900**.

**Market** (rates of MK2, advance 2 500 repaid at 10 %). At 30/11: n°3, cumul 400 ml and 2 u → C 9 000, D 1 710, F 1 071, G 900, H 160,650, I 427,500, net 8 150,850. Received 9 000, advance included →
due 10 650,850, **left 1 650,850**. Then décompte n°4 (600 and 8): net **14 490,400**, exactly the one of MK2.

## 6. Screens
- Contract page and market page, tab « Compte »: « … a commencé avant HYDRA ? » + « Saisir la situation de départ » while SD1 allows it. Saved: one line with the day, the number, who, and « Corriger »; « Retirer la situation » is inside the panel.
- The form is a side panel: day and number, cumul per line, amounts, and the balance **calculated before saving** (DS-06).
- An amount kept by the client left empty = by the rates of the market (SD8), shown in grey in the field.
- Click budget: 1 click from the contract page.

## 7. Data (V100)
`sub_attachment` + `opening`, `opening_paid`, `opening_supplied`, `opening_paid_for`, `opening_reason`; `mkt_decompte` + `opening`, `opening_received`, `opening_reason`. Functions `hydra_sub_covered`, `hydra_mkt_covered` (SD3).
API: `POST …/{id}/opening/preview`, `PUT …/{id}/opening`, `DELETE …/{id}/opening?version=` on `/api/subcontracts` and `/api/markets`.

## 8. Acceptance (by hand, in French)
1. Achats → Sous-traitants → un contrat sans attachement → « Saisir la situation de départ » : l'exemple du §5. Le compte dit **8 300 reste à payer**.
2. « Nouvel attachement » s'appelle n°5. Le relevé PDF montre la situation de départ.
3. Chantiers → Marchés clients → un marché sans décompte : l'exemple du §5. **1 650,850 reste à encaisser**. Le décompte suivant est le n°4.
4. « Corriger » après le n°5 : les quantités sont fermées, un motif est demandé.

## 9. Not done, open questions
- Costs of the chantier before the day (for a margin since the start of the works): not asked, nobody has them clean. `52` H-16 if the owner wants one total per chantier.
- Supplier invoices still open on that day are entered as invoices: nothing new is needed.
