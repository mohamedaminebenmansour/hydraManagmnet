# The first minute of each role (T375)

## Why
Nobody reads a guide and nobody watches a film. A person believes HYDRA when one press gives something real: a photo answered, a day read, work sent.

## Rules
| Rule | What | Where |
|---|---|---|
| PM1 | One sentence, one button, one real result. No tour, no bubble, no film, nothing invented: when nothing real waits, nothing is shown | `HomeFirst`, `first-minute.component` |
| PM2 | **Conducteur** (who checks the works): « … a envoyé une photo de … Regardez-la, puis dites oui ou non », button « Voir la photo ». Until they have answered one; then never again, on any device | kind `CHECK`, `site_entry.decided_by` |
| PM3 | **Gérant**, and a conducteur who has no photo to answer: « Vos 3 chantiers sur une page, sans téléphoner », button « Lire la journée ». During the first 30 days of the account, until it was opened once on this device, only with a chantier that runs. Without a chantier, « Mise en route » is there as before | kind `EVENING` |
| PM4 | « Accueil » never waits for it: asked apart (`GET /api/home/first`), and an error stays silent | `@defer`, SpeedTest |
| PM5 | **Site**, on the phone: see `hydra_v0/docs/DESIGN.md` | done (hydra_v0 PR 13) |

**Touches**: 1 to the photo, 2 to « Refuser » with its reason or to the quantity to accept.

Tests: `HomeFirstTest`, `first-minute.spec.ts`. To see with the owner: does each one do something useful within one minute?
