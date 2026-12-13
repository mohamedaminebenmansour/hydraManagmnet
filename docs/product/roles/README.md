# Roles — problems, services, design, clicks

One file per role: who they are, problems today, what HYDRA gives them, home screen,
clicks from home to goal, time gained. Read `../ADOPTION.md` first.
Time gains are **estimates to measure on a real site**, not promises.

## The data chain (why the site roles come first)
```
Sous-traitant / ouvrier ──► Chef de chantier ──► Conducteur ──► Métreur ──► Finance ──► Gérant
   presence, quantities,      validates, journal,   all sites,      attachement,  payments,    money,
   photos, problems           receptions, caisse    dispatch        décompte      échéances    decisions
```
Data is captured **once, on site**, with proof; every office role reuses it without retyping.

| Role | File | Face | Hook (what they see first) |
|------|------|------|---------------------------|
| Sous-traitant | [sous-traitant.md](sous-traitant.md) | Terrain | 💰 What I'm owed |
| Ouvrier / chef d'équipe | [ouvrier.md](ouvrier.md) | Terrain (optional) | 📅 My days, my pay |
| Chef de chantier | [chef-de-chantier.md](chef-de-chantier.md) | Terrain | 📓 Today's journal, ✔ to validate |
| Conducteur de travaux | [conducteur-de-travaux.md](conducteur-de-travaux.md) | Terrain + Bureau | 🗺 All my sites' lights |
| Magasinier / parc | [magasinier.md](magasinier.md) | Terrain + Bureau | 📦 What is missing |
| Gérant | [gerant.md](gerant.md) | Phone + Bureau | 💰 Cash, ✋ decisions |
| Chef de projet | [chef-de-projet.md](chef-de-projet.md) | Bureau | 📊 Time / money / problems |
| Métreur | [metreur.md](metreur.md) | Bureau | 📐 Attachement pre-filled |
| Finance / contrôle | [finance-controle.md](finance-controle.md) | Bureau | 🧾 Receipts to process |
| Achats | [achats.md](achats.md) | Bureau | 📥 Requests to order |
| Études / ingénieur | [etudes-ingenieur.md](etudes-ingenieur.md) | Bureau | 📑 Tenders, current plans |
| Qualité / HSE | [qualite-hse.md](qualite-hse.md) | Terrain + Bureau | ✅ Checks and tests |

One person with many roles gets one home with a section per role (`ROLES-AND-ACCESS.md` §6).

## New modules these files ask for (input for the general plan)
- `workforce` — workers, presence, paie, advances (sous-traitant, chef de chantier, RH)
- `subcontract` — sous-traitance contracts, prices, situations, retenues, penalties, blocked days
- `site-diary` — journal de chantier built from the day's events
- `attachement` / `decompte` — from validated quantities (`../PROGRESS-AND-METRE.md`)
- `alignment` / progress — tracés, PK, steps, GPS captures, checks, hybrid validation
- `map` — « Carte du projet » view over all records (`../PROJECT-MAP.md`)
- `inspection` — checklists, essais, PV
- `equipment` — machines, location, maintenance, rental rate
- Platform: offline capture queue, photo/voice/GPS proof, feed, WhatsApp share link

## Open decisions
1. ~~Sous-traitant private data~~ — decided: private by default, grants, responsibilities per
   contract; proposed: his own free workspace linked to companies. See `../SUBCONTRACT-MODEL.md`.
2. Mode Terrain technology: Angular PWA or Flutter (DESIGN-RULES §8).
3. Phone-number login with SMS code for site users (cost of SMS provider).
