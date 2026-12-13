# Sous-traitant (subcontractor) — « Mon argent, mon équipe, ma preuve »

Face: **Mode Terrain** (phone). Most important external user: if he uses HYDRA, the site data
comes in by itself.

## 1. Who he is
Small boss (tâcheron) with 3–30 workers, sometimes his own equipment (mini-pelle, compacteur).
Paid per quantity (ml de conduite posée, m³ de terrassement, regards, branchements) or per
lot (génie civil réservoir). Often on 2–4 sites of different main contractors.
Reads little, works fast, phone always in hand, WhatsApp all day.

## 2. His problems today
| Problem | Consequence |
|---------|-------------|
| Doesn't know exactly how much he is owed (situations, retenues, avances, penalties mixed) | Fights with the main contractor, distrust, slows work |
| Paid late, can't prove what he did | Cash stress, pays workers late, workers leave |
| Disputes: « ce n'est pas fait », « mal fait », « retard à cause de vous » | Penalties he can't contest; no photo, no date |
| Pointage of workers on paper or memory | Wrong pay, conflicts with workers, can't calculate his real cost |
| Advances (avances) to workers forgotten | Loses money |
| Materials given by the main contractor: no record of what he received / returned | Charged for missing material |
| Doesn't know his margin on a lot until the end | Takes losing jobs |
| Work blocked (no material, no plans, client not ready) and nobody records it | Delay blamed on him |
| Goes fast, skips steps (tests, photos before backfill) | Re-work, penalties, no proof |

## 3. What HYDRA gives him (services)

### 3.1 « Mon argent » (home screen, always first)
Big figures, per main contractor and per chantier:
- 💰 **Gagné** this month (quantities validated × prix unitaires)
- ✔ **Payé** · ⏳ **Reste à payer** · 📅 **Prochain paiement** (date expected)
- ➖ Retenues: retenue de garantie, avances to repay, penalties — **each with its reason and proof**
- 📉 **Mon coût** (workers + materials he bought) → **Ma marge** (estimate)
Tap a figure → the list behind it. Nothing hidden: same numbers the main contractor sees.

### 3.2 « Mon équipe » — presence in 1 screen
- Grid of worker photos; **one tap = present** ✔ (green), long tap = half day / absent.
- Default = yesterday's team pre-ticked → usually **1 tap « Valider la présence »**.
- GPS + time recorded (proof the team was on site).
- From presence: days × daily rate − advances = **paie de la semaine** per worker, auto.
- « Avance » button on a worker: amount + voice → deducted from his pay.
- Export: liste de paie (PDF/Excel) to pay cash or by transfer; worker signs on the phone
  (finger signature) or confirms with a photo → **décharge** = proof of payment.

### 3.3 « Mon travail » — progress = money
- Pick the task (picture tiles from the lot's bordereau lines: 🟦 pose conduite Ø110,
  ⬛ regard, 🏗 voile réservoir…), enter the quantity with a big number pad
  (« 48 ml »), take a photo → sent.
- Each declared quantity shows its value: « 48 ml × 12,500 = 600,000 TND ».
- Status traffic light: ⏳ déclaré → ✔ validé par chef de chantier → 💰 dans la situation.
- Refused → comes back with the reason and a big « Corriger ».
- End of month: **situation prepared automatically** from validated quantities.

### 3.4 « Matériel » — what he received and holds
- Receive material from the main contractor: photo of the delivery, quantities from the list
  (pipes, fittings, cement) → both sides see it.
- Consumption suggested from progress (48 ml posés → 8 tubes de 6 m consumed) → **stock left
  on his side** computed.
- ⚠ Warning when stock left won't cover tomorrow's planned work, or when consumption is far
  above the theoretical (« 15 tubes pour 48 ml — vérifier casse/perte »).
- Returns and breakage (casse) with photo → no false charge.
- His own equipment: « Matériel utilisé aujourd'hui » checkboxes → rental rate per day if he
  bills it (« taux matériel »), fuel with photo of the receipt.

### 3.5 « Problème / Blocage » — his shield
- ⚠️ button: photo + voice: « pas de tuyaux », « plan pas reçu », « terrain occupé ».
- Each blocking report starts a **timer** visible to both sides: blocked days are recorded and
  **cannot be counted as his delay**. Shown in the penalty calculation.

### 3.6 « Pénalités et réserves »
- Any penalty or reserve against him appears with: rule, amount, date, the proof it's based on.
- « Contester » button: voice + photo → goes to the chef de projet with a due date.
  No silent deductions.

## 4. Design and clicks
Home = 4 giant tiles: 💰 Mon argent · 👷 Mon équipe · 🔨 Mon travail · ⚠️ Problème
(📦 Matériel inside « Mon travail » or as a 5th tile when he manages material).
| Goal | Clicks from home | Today |
|------|------------------|-------|
| Presence of the day (same team) | **2** (tile + « Valider ») | Paper/memory, 10 min + errors |
| Declare progress with photo | **4** (tile, task tile, number, photo/send) | WhatsApp + argue later |
| See what I'm owed | **1** | Phone call, days of waiting |
| Report a blockage | **3** (tile, photo, send; voice optional) | Phone call, no trace |
| Weekly worker pay | **2** (Mon équipe → « Paie de la semaine ») | 1 hour of calculation |
Estimated gain: ~1 h/day of calculations, calls and disputes (to measure on site).

## 5. Data ownership and contract (decided 2026-12-11)
Private by default; he grants access to a company if he wants. Who pays workers, who does
pointage, who supplies materials, who holds stock and equipment is set **per contract**
(responsibility matrix + presets). His screens adapt: e.g. if the company pays his workers,
« Mon équipe » shows presence only and the paie appears as a deduction in « Mon argent ».
Full model: [../SUBCONTRACT-MODEL.md](../SUBCONTRACT-MODEL.md).

## 6. Links to modules
`ticket` (Problème, réserves) · `attachement`/`decompte` (situations sous-traitant) · `stock`
(material given / returned) · `cash` (payments, décharges) · new: `workforce` (workers,
presence, paie), `subcontract` (contracts, prix, retenues, penalties).
