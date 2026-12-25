# Trial: does this chantier really use HYDRA?

« L'essai », « Un souci ? » and one sheet per role (T189, D303, V175). Read `spec.md` (TR1 to TR12).

- **Back** `trial/`: `TrialQuery` = the measures (read only, never by person), `TrialSettings` = the limits, `TroubleService` = « Un souci ? », `SupportText` = figures and known names taken out.
- **Front** `features/trial/`: page `/essai`, panel `trouble-panel.component.ts` (loaded only when opened from the shell), sheets `/fiche-de-role/:role`, pictures `public/fiches/`.
- **To take new pictures** after a screen changed: `node e2e/stories/28-role-sheets.mjs`, then `python3 e2e/stories/sheets-to-webp.py <OUT>` (in `frontend/`).
- It writes in no table of another module. It can be removed after the trial.
