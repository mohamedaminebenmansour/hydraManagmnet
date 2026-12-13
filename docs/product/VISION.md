# HYDRA — product vision (read before designing any module)

## 1. Who it is for
Tunisian companies doing **hydraulic works**: water pipes (adduction, distribution, AEP),
sewer networks (assainissement), reservoirs (réservoirs, châteaux d'eau), pumping stations,
brise-charges, irrigation (CRDA / Génie rural), connections (branchements).
Clients are mostly public owners (SONEDE, ONAS, CRDA, communes) and some private ones.

What these companies look like:
- **Small office**: often 2–5 people in the office, one person holds many jobs
  (the gérant also prices tenders, the accountant also does purchases).
- Most work happens **on site**, by people with a phone, not a desk.
- **Everything lives in Excel** today: bordereaux, attachements, décomptes, caisse, stock.
- Not used to software. They stop using any tool that is slower than their Excel.

## 2. Product principles (every screen must respect them)
1. **Easier than Excel or it's not done.** A task that takes 3 clicks in Excel must not
   take 6 in HYDRA.
2. **Excel in, Excel out.** Every list exports to Excel; every bulk entry can come from
   Excel (download template → fill → upload → preview → confirm). See `docs/core/VIEWS-RULES.md`.
3. **Roles are jobs, not people.** One person can hold many roles. A company of 2 and a
   company of 50 use the same app with different role assignments. See `ROLES-AND-ACCESS.md`.
4. **The home page is the job.** Each person sees what *their* roles must do today,
   this week, this month… (`docs/core/ROLES-ROUTINES.md`).
5. **One chantier, A to Z.** All data hangs on the project; the project page shows where
   it is in the lifecycle below.
6. **Warn, don't block** (by default). Small companies cannot respect every control;
   controls are `OFF/INFO/WARN/BLOCK` per company (`docs/core/PLAN-CORE.md`).
7. **French site vocabulary**, no ERP jargon (`docs/core/UX-RULES.md`).
8. **Same numbers as their Excel.** When we replace a spreadsheet, HYDRA must give the
   same totals on the same data (as Contrôle does with `analyse.py`).

## 3. The project lifecycle, A to Z

| # | Phase (FR) | What happens | Main roles | Key documents | HYDRA module |
|---|-----------|--------------|------------|---------------|--------------|
| 1 | **Veille & appels d'offres** | Find tenders, decide go / no-go, buy the dossier | Gérant, Responsable études de prix | Avis, cahier des charges (CPS, CCTP), BPU / DQE | `tender` (later) |
| 2 | **Étude de prix & soumission** | Price the bordereau (sous-détails: matériaux, main-d'œuvre, matériel), caution provisoire, submit | Études de prix, Gérant, Finance | Bordereau des prix, DQE chiffré, caution provisoire, offre | `tender` (later) + `bordereau` |
| 3 | **Attribution & marché** | Award, sign the marché, caution définitive, avance de démarrage | Gérant, Finance | Marché signé, caution définitive, ordre de service (OS) | `project` + `guarantee` (later) |
| 4 | **Préparation** | OS de commencement, planning, installation de chantier, plans d'exécution, approvals of materials (agrément), orders of pipes / fittings, team and equipment | Chef de projet, Ingénieur méthodes, Planificateur, Achats | Planning, plans, notes de calcul, fiches d'agrément, BC | `project`, `document`, `planning` (later), `purchase` |
| 5 | **Exécution** | Daily site work: trenching, pipe laying, backfill, pressure tests, disinfection; reservoir civil works (ferraillage, coffrage, béton, étanchéité); journal de chantier; supplies; site cash; incidents | Conducteur de travaux, Chef de chantier, Topographe, Magasinier, Qualité, HSE | Journal de chantier, PV d'essai, BL, bons de caisse, photos, réserves | `site-diary` (later), `stock`, `cash`, `ticket` |
| 6 | **Attachements** | Measure what is done, per bordereau line, often with the client's engineer (contradictoire) | Métreur, Conducteur de travaux | Attachement (quantités par article), métrés, plans de récolement | `attachement` (later) on top of `bordereau` |
| 7 | **Décomptes** | Turn attachements into money: décompte provisoire n° k = cumulative quantities × prices − previous, révision des prix, retenue de garantie, avance repayment, penalties, taxes (TVA, retenue à la source) | Métreur, Finance, Gérant | Décompte provisoire, situation, facture | `decompte` (later) |
| 8 | **Encaissement** | Follow payment of each décompte by the client | Finance, Gérant | Ordonnancement, virement | `cash` / money core |
| 9 | **Réception provisoire** | PV de réception, list of reserves, as-built plans | Chef de projet, Qualité | PV de réception provisoire, réserves, dossier de récolement | `ticket` (RESERVE), `document` |
| 10 | **Garantie** | Fix reserves, keep the works for the guarantee period | Chef de projet | Levée des réserves | `ticket` |
| 11 | **Réception définitive & clôture** | PV définitive, décompte général et définitif (DGD), release of caution / retenue de garantie, archive | Gérant, Finance | PV définitive, DGD, mainlevée | `decompte`, `guarantee` |

Exact rates and delays (caution %, retenue de garantie %, révision formula, payment
deadlines) are **settings per marché**, never constants in code. Confirm them with
a real company before coding a module.

## 4. Building block order (proposal)
Done or started: organisation, users/roles, projects, documents, bordereau + ouvrages,
tickets, approvals (process), cash, stock, purchases, contrôle.
Next, in lifecycle order: `attachement` → `decompte` → `guarantee` (cautions, RG) →
`site-diary` (journal de chantier) → `planning` → `tender`.
Each module starts with a spec from `docs/product/MODULE-SPEC-TEMPLATE.md`.
