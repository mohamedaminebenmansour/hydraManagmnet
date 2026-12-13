# Métreur — « Attachement et décompte sans retaper »

Face: Bureau (PC, Excel-like grids).

## 1. Problems today
- Collects quantities from paper, WhatsApp photos, topographe files → types everything in Excel.
- Formulas break, cumulative quantities wrong, previous décompte copied by hand.
- Overruns (quantities above the marché) discovered too late for an avenant.
- Same work for client attachement **and** sous-traitant situations, twice.

## 2. What HYDRA gives him
- **Attachement pre-filled** from validated site quantities per bordereau line, with the photos
  behind each quantity (proof for the client's engineer).
- Grid like Excel: previous cumulative, this month, new cumulative, % of marché, ⚠ > 100 %.
- **Décompte generated**: cumulative × prix − previous, révision, retenue de garantie, avance,
  penalties, taxes — same numbers as his Excel model (test with his real file, fake data).
- **Sous-traitant situations** from the same quantities, with the sous-traitant's prices.
- Export the client's format (Excel/PDF); import the client's corrected attachement back
  (preview of differences).

Full model: [../PROGRESS-AND-METRE.md](../PROGRESS-AND-METRE.md) (estimée / déclarée / validée,
checks, hybrid validation, step → bordereau line mapping).

## 3. Clicks
| Goal | Clicks | Gain |
|------|--------|------|
| Monthly attachement draft | 1 | 1–3 days/month |
| Décompte n° k | 2 | 1 day/month + errors |
| Sous-traitant situation | 1 per ST | 1 h each |
