# Design rules — « understood without reading »

> **D266 (24/12/2026): `DESIGN-PLAN.md` wins** where a design document disagrees with it (its §3). This page was corrected the same day.
> Office face: exact colours, sizes and icons are proposed in `FRONT-V2.md` §5 (plan, D151). The site face below does not change.

Goal: a sous-traitant or a worker on site who reads little French (or none) uses HYDRA
like WhatsApp, Facebook or Instagram: **picture, icon, colour, big button, voice**.
Office staff keep the Excel-like screens (`VIEWS-RULES.md`). Same app, **two faces**.

Source of the site face: the first prototype **hydra_v0** (Flutter, github
`mohamedaminebenmansour/hydra_v0`). Its ideas that worked are kept below and marked *(v0)*.

## 1. Two faces of the same app

| | **Mode Terrain** (site) | **Mode Bureau** (office) |
|---|---|---|
| Who | Sous-traitant, ouvrier, chef d'équipe, chef de chantier, magasinier on site | Gérant, finance, métreur, achats, ingénieur… |
| Device | Phone, one hand, sun, gloves, bad network | PC, big screen, keyboard |
| Looks like | WhatsApp / Instagram: feed of photos, giant buttons, chat timeline | Excel / Jira: grids, filters, side panel |
| Text | Almost none: icon + 1–2 words, numbers, photos, voice | Normal French labels |
| Chosen by | Role (site roles start in Terrain) — switch button « Bureau / Terrain » | Role |

Both faces read and write the **same records** (a site « Problème » is a `ticket` of type
PROBLEME; a « Matériel » request is a ticket DEMANDE that becomes a BC; a reception is a BL).

## 2. Mode Terrain — the rules

1. **Home = 3 to 4 giant buttons, nothing else** *(v0)*. Each button ≥ 1/4 of the screen,
   a big pictogram, one word, its own colour:
   | Button | Pictogram | Colour | What happens |
   |--------|-----------|--------|--------------|
   | « Travail » | 🔨 hammer | blue | Photo of work done → optional voice → sent |
   | « Problème » | ⚠️ warning | red | Photo of the problem → voice → sent to chef de chantier |
   | « Matériel » | 📦 box | amber | Voice: « j'ai besoin de… » (no photo needed) *(v0)* |
   | « Réception » | 🚚 truck | green | Photo of the delivery / BL → confirm (only for who receives) |
2. **Photo first, then voice, never a form** *(v0)*. Camera opens directly. Typing is optional.
   Voice note (max 60 s) replaces the description; the office can listen and type a summary.
3. **Automatic context**: date, time, GPS position, chantier (nearest site or last used),
   user, phone model *(v0)*. The user never selects what the phone can know.
4. **One action per screen**, primary button at the bottom (thumb zone), 64 px high (`--hy-touch-site`),
   full width. Back = big round button top-left *(v0)*.
5. **Status = traffic light** *(v0)* on each card, always colour + icon + one word:
   🟡 ⏳ « En attente » · 🟢 ✔ « Validé » · 🔴 ✖ « Refusé » · 🔵 🚚 « Commandé » · 🔵 👁 « Vu ».
   A little tracker shows the path: Envoyé → Chef de chantier → Bureau.
6. **History = a chat timeline** *(v0)*: photos, voice bubbles with an equalizer
   ▶ 〰〰, replies from the office. Red badge = something new for me *(v0)*.
   « Refusé » cards come back with the reason (voice or text) and a big « Corriger » button.
7. **Works offline** *(v0)*: everything is saved on the phone first, sent when network
   returns. Each card shows a small cloud: ☁️✔ envoyé · ☁️⏳ en cours · ☁️✖ réessayer.
   Photos compressed on the phone (≈ 640 px, quality 70) for 3G *(v0)*.
8. **Map** for chef de chantier / conducteur / gérant *(v0)*: pins coloured by status,
   grouped when close; tap a pin → card.
9. **Numbers big, words small.** Quantities and amounts in large digits with a unit
   pictogram (ml of pipe, m³ of concrete, sacs, unités).
10. **No menus, no tables, no dropdowns with more than 6 choices** in Terrain. Choices are
    picture tiles (e.g. choose an ouvrage = photos/icons of réservoir, conduite, regard,
    brise-charge, station de pompage).
11. **Languages**: French labels, short; Arabic (tounsi-friendly) labels as an option per
    user later. Pictograms carry the meaning, so the language matters little.

## 3. Mode Bureau — the rules
`UX-RULES.md` + `VIEWS-RULES.md` apply. Added here:
- Site reports arrive as a **feed with photos** (like an Instagram feed) and as a grid.
- The side panel of any record shows its photos and voice notes first.

## 4. Colours — one meaning each, everywhere

**Status colours are reserved.** Nothing else may use them as main colour.
Always the token of `frontend/src/styles/_tokens.scss`, never a number. Four state colours, no fifth (D266).

| Meaning | Colour | Token | Icon |
|---------|--------|----------------------|------|
| OK / validé / fait | green | `--hy-ok` | ✔ `pi-check-circle` |
| En attente / à faire | amber | `--hy-wait` | ⏳ `pi-clock` |
| Problème / refusé / bloqué | red | `--hy-bad` | ✖ `pi-times-circle` / ⚠ |
| Information / vu | blue | `--hy-info` | ℹ `pi-info-circle` |
| Inactif / archivé | grey | `--hy-ink-2` | `pi-inbox` |
| Commandé / en route | blue | `--hy-info` | 🚚 `pi-truck` |

- Brand colour (water blue, `--hy-brand`) for what can be clicked (main button, link, open tab) and the logo.
- **Never colour alone**: always colour + icon + word (colour-blind users, sun glare).
- Contrast ≥ 4.5:1 for text, ≥ 3:1 for big icons. Test in sunlight mode (high contrast).
- Known conflict to fix: `shared/hydra-design.ts` gives `CHEF_CHANTIER` red and
  `HSE` orange, which are status colours. Roles must use the **icon + soft background**
  and a neutral accent, not status colours.

## 5. Pictograms
- One pictogram = one meaning, everywhere, listed in one file (`shared/hydra-icons.ts`):
  web uses PrimeIcons + a small set of custom SVG for the trade (pipe, réservoir, regard,
  vanne, pompe, tranchée, compacteur, pelle, camion-citerne).
- Trade objects (ouvrages, materials, equipment) get **a picture or illustrated icon**,
  not only a name. Ouvrage types have a default illustration; a chantier shows its last photo.
- Emoji are allowed in Terrain for the 4 action types *(v0)* because every phone renders them.

## 6. Sizes and touch (Terrain)
- Main buttons 64 px, every other target ≥ 48 × 48 px (office: 44 px). Space between targets ≥ 8 px.
- Base font 17 px (`--hy-text-l`; office 15 px, never under 13), numbers 24–32 px. Max 2 lines of text on a card.
- Works with one thumb: main actions in the lower half of the screen.

## 7. Feedback
- Every tap answers in < 100 ms (pressed state), a sending spinner, then a success
  animation ✔ + short vibration. Never a silent action.
- Errors in one sentence + pictogram + what to do (« Pas de réseau — envoi automatique plus tard »).

## 8. How we build Mode Terrain
**Decided (D255): B, the phone app `hydra_v0`.** The web screens stay usable on a phone. The table below is kept for its reasons.

| Option | Pros | Cons |
|--------|------|------|
| **A. Angular PWA** (installable from the browser, service worker, camera, mic, IndexedDB offline) | One codebase, one deploy, same API and roles | Offline less strong than native; iOS limits on background sync |
| **B. Keep a Flutter app** (evolve hydra_v0) on the HYDRA API | Best offline, camera, voice, map, notifications — already built in v0 | Two codebases; v0 uses Supabase directly, must move to the HYDRA API and its roles |

Old recommendation, replaced by D255: **A first** for the 4 buttons + timeline + offline queue, reusing v0's
flows and tests as the spec; move to B only if sites prove PWA offline is not enough.

## 9. Checklist for every screen
- [ ] Which face? Terrain screens: no table, ≤ 1 input besides photo/voice, giant primary button
- [ ] Every status = colour + icon + word, from §4
- [ ] Every icon from `hydra-icons.ts`, with a visible word (or aria-label in dense grids)
- [ ] Understood by someone who does not read: try it with the labels hidden
- [ ] Works offline (Terrain) or says clearly that it needs the network

## Windows (T221)
A new window is a `hydra-panel`. The windows of PrimeNG that remain take their frame, the button « Fermer » with its word, and the whole screen of a phone from one file, `frontend/src/styles/_windows.scss`: a window never styles its own frame.
