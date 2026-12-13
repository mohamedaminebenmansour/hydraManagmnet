# Automatic progress, métré, attachement and décompte

Idea (owner, 2026-12-11): hydraulic works are mostly **sequences along a line** (a pipe goes
trench → bed → pipe → test → backfill → road repair). Each site photo has GPS, so the app can
place it on the line, know which step it shows, compare it with the previous photo at the same
place and compute progress **automatically**. Money (attachement, décompte) needs **real
measured values**, entered by people. Everything is **hybrid**: the machine proposes and
checks, a human validates — automatically only when the risk is low.

## 1. Two kinds of works
| Kind | Examples | How progress is measured |
|------|----------|--------------------------|
| **Linéaire** (along a line) | Conduites d'adduction / distribution, collecteurs d'assainissement, pistes, câbles | Metres between PK (points kilométriques) per step |
| **Ponctuel** (points) | Regards, vannes, ventouses, vidanges, branchements, bornes, butées | Count of points per step, each a GPS point |
| **Ouvrage** (a structure) | Réservoir, château d'eau, station de pompage, brise-charge | Milestones with % (radier, voiles, coupole, étanchéité, équipements) |

## 2. The tracé (the line) and the PK
- Each linear lot has a **tracé**: a line on the map with PK 0+000 at its start. Imported from
  the client's plan (KML, DXF, GeoJSON, CSV of points from the topographe) or drawn on the map.
- Every GPS capture is **snapped** to the nearest tracé: its PK and its distance from the line.
  A capture > 30 m from any tracé (setting) is flagged « hors tracé ».
- PK = the shared language of site and office: « tronçon PK 1+200 → 1+450 ».

## 3. Steps (the sequence) — a template per type of work
Example, conduite enterrée (editable per company and per marché):
| # | Step | Proof expected | Rule |
|---|------|----------------|------|
| 1 | Implantation / piquetage | photo, topo points | — |
| 2 | Terrassement tranchée | photo of trench + depth (mètre ruban in photo) | — |
| 3 | Lit de pose (sable) | photo | ≤ step 2 |
| 4 | Pose conduite | photo, number of tubes, Ø | ≤ step 3 |
| 5 | Essai de pression | photo of manometer, PV | on a closed tronçon, ≤ step 4 |
| 6 | Remblai / grillage avertisseur | photo | ≤ step 5 (⚠ BLOCK/WARN setting: no backfill before test) |
| 7 | Réfection chaussée | photo | ≤ step 6 |
| 8 | Désinfection / mise en service | PV | whole section |
« ≤ step n » = a step can never be ahead of the previous one at the same PK. This is the
strongest automatic check, and it needs no AI.

## 4. Capture on site (Mode Terrain, ≤ 4 taps)
« 🔨 Travail » → choose step tile (only steps possible here are shown, from the PK) →
**« Début »** or **« Fin »** of today's front, or a single point → photo (GPS + time + heading
recorded) → optional voice → sent.
- The app shows the previous photo taken **at the same place** (nearest PK, previous step) next
  to the camera, like a « before/after » — the user frames the same view.
- Offline: queued with its GPS; snapped when sent.

## 5. Three quantities, never mixed
| Quantity | Who / how | Used for | Trust |
|----------|-----------|----------|-------|
| **Estimée** (auto) | PK of « Fin » − PK of « Début », per step, from phone GPS | Daily progress, planning, map colours, alerts | Approximate: phone GPS is off by several metres; ±5–10 m per point |
| **Déclarée** (human) | Sous-traitant / chef d'équipe enters the measured value: metres by tape, **number of tubes × length** (e.g. 8 × 6 m = 48 ml), number of regards | Situation of the sous-traitant, attachement draft | Real measure, but by an interested party |
| **Validée** (human) | Chef de chantier (and métreur), optionally confirmed by topographe (RTK or total station) or contradictoire with the client | **Attachement and décompte (money)** | Final |
Money is **only** computed from **validated** quantities. Estimated is never paid.

## 6. Automatic checks → confidence
Every declaration gets checks; results are shown as ✔ / ⚠ with the reason:
1. **Sequence**: step not ahead of previous step at those PK.
2. **GPS vs declared**: |déclarée − estimée| ≤ tolerance (e.g. 10 m or 10 %, setting).
3. **Material vs declared**: tubes consumed / delivered × length ≈ declared metres
   (from stock / reception). Detects over-declaration and losses.
4. **Proof complete**: photos at Début and Fin, in the tracé corridor, taken today, not reused
   (same image hash refused).
5. **Rate**: metres/day within the usual range for that team and soil (outlier flagged).
6. **Overlap**: no PK range declared twice for the same step.
7. **Marché**: cumulative ≤ quantity of the bordereau line (⚠ above 100 %: avenant needed).

## 7. Hybrid validation (setting per company, per step, per contract)
| Mode | When | Who |
|------|------|-----|
| **Auto-validé** | All checks ✔ and amount ≤ threshold (e.g. < 2,000 TND) and the step is in the « auto » list | System, the chef de chantier can still reopen within N days |
| **À valider** (default) | Any ⚠, or above threshold | Chef de chantier, swipe ✔ / ✖ with voice reason |
| **Double validation** | Large amount or end of tronçon | Chef de chantier + métreur (or topographe) |
| **Contradictoire** | Monthly attachement with the client | Métreur + client's engineer, signed PV |
Every automatic decision is logged with the checks that allowed it (audit). Start companies
with **no auto-validation**; switch on step by step once they trust the checks.

## 8. From validated quantities to attachement and décompte (automatic)
- Each step is mapped to one or more **bordereau lines**, with a weight when a price covers
  several steps. Example: « Fourniture et pose conduite PEHD Ø110 PN10 » = step 4 (pose) at
  100 %; or, if the marché pays by stage, 60 % pose + 20 % essai + 20 % remblai (setting per
  marché). Point works: one count = one unit of the line.
- **Attachement n° k** = for each bordereau line, cumulative validated quantity up to the
  date, with the list of PK ranges / points and their photos behind each figure.
- **Décompte n° k** = cumulative × prix − previous décompte, then révision, avance, retenue de
  garantie, pénalités, taxes (rules per marché, `VISION.md` §3). Same engine builds the
  **sous-traitant situations** with his own prices (`SUBCONTRACT-MODEL.md`).
- The métreur reviews in an Excel-like grid and can adjust a line with a reason (audit); export in
  the client's format.

## 9. Profile en long and topography
- Phone altitude is too imprecise for slopes and cotes. Cotes (radier, génératrice, TN) come
  from the topographe's file (CSV/DXF) attached to PK, or from a phone + external RTK receiver
  (cm-level reported in studies) — an option, not a requirement.
- The **profil en long** view shows the planned line, the executed steps by PK (coloured bands)
  and the measured cotes; ⚠ when a measured cote is outside tolerance.

## 10. Photo comparison and AI (later, optional)
- v1: same-place before/after display + image-hash duplicate check + GPS/time checks. No AI.
- Later: a model that recognises the step in a photo (open trench, pipe visible, backfilled) and
  flags a mismatch with the declared step. Research exists (object detection, iPhone LiDAR to
  measure trench width/depth), but it is a **hint for the validator, never an automatic payment**.

## 11. Views
- **Linear chart (time–location / « march chart »)**: PK on one axis, dates on the other, one
  line per step; slope = speed; gaps = stoppages. Standard in pipeline scheduling.
- Strip view per tronçon: coloured bar by step along the PK.
- Map (`PROJECT-MAP.md`), grid (Excel), attachement.

## 12. Data (sketch, for the general plan)
PostGIS extension. `alignment` (tracé, geometry LineString, lot, PK origin), `work_step_template`,
`work_capture` (geometry Point, pk, step, kind START/END/POINT, photo, voice, device time,
accuracy, hash), `work_declaration` (pk_from, pk_to or count, declared quantity, method),
`work_check` (check code, result, details), `work_validation` (mode AUTO/HUMAN/DOUBLE, who, when),
`step_price_map` (step → bordereau line, weight). Snapping with `ST_LineLocatePoint`.

## 13. Open questions
1. Which steps do clients pay separately (pose vs essai vs remblai)? Per client (SONEDE, ONAS, CRDA)?
2. Tolerances: what difference GPS vs declared is acceptable for site people?
3. Do companies have tracés in KML/DXF, or only paper plans?
4. Who measures the final attachement today (topographe, client, métreur)?

## Sources (read 2026-12-11)
- MapMyProject, chainage-based progress on a centreline: https://saffronconsulting.net/mapmyproject/home
- Onsite, geo-tagged daily progress: https://onsiteteams.com/products/construction-progress-tracking-software/
- SiteCam, photos on a project map for linear sites: https://sitecam.io/construction-photo-app/
- Smartphone + external RTK, cm-level (ISPRS 2026): https://isprs-annals.copernicus.org/articles/XI-1-2026/455/2026/isprs-annals-XI-1-2026-455-2026.pdf
- Phone + RTK on site, vertical dm-level (EPFL): https://epfl.ch/schools/enac/education/environmental-sciences-and-engineering/wp-content/uploads/2024/05/24_Bitoun_Sergi.pdf
- Underground pipe site monitoring with iPhone LiDAR (2024): https://doaj.org/article/e7b6a33d10974974916e9d9e23711987
- Computer vision progress monitoring, object detection: https://arxiv.org/pdf/2305.15097
- Linear scheduling of pipeline projects (Duffy, 2009): https://core.ac.uk/download/215295945.pdf
- Linear scheduling method: https://www.wikipedia.org/wiki/Flowline
