# Module « Terrain mobile » (`terrain`)

> Connect the Flutter site app **hydra_v0** (repo `mohamedaminebenmansour/hydra_v0`)
> to the HYDRA backend, and remove Supabase step by step.
> Rules used: 29 (OFF-01..07, VOX-01..02, GPS-01..02, MAP-03), 22 (DB, BE, PERF),
> 25 §H (screens T1–T7, click budget), DESIGN-RULES « Mode Terrain ».
> Status: **plan**, nothing coded. Each step in §11 is one branch.

> **24/12/2026 — read this first.** The plan of the app is now in its own repository: `hydra_v0`, `AGENTS.md` then `docs/PLAN.md` (steps 0 to 9; the owner started steps 0 to 4 on 24/12/2026, which lifts D123 for them; steps 5 to 9 wait for the test on site).
> This page keeps what the **server** answers. §0 below wins over the rest of this page, over `37` §6 and over `docs/product/MOBILE-APP.md`.

## 0. What the server must offer to the app (step 1 of the app plan)

### Already there
| Need | Where |
|---|---|
| Work, delivery, cash ticket, with photos and the id made by the phone (sent twice = one) | `POST /api/field-entries`, `SiteEntryService`: 5 files, 5 MB each, JPEG, PNG, WebP or PDF |
| Sheet of the day by trade and machine, last team proposed | `/api/site-days` (`docs/modules/field/feuille-du-jour.md`) |
| My cash box, my tickets | `/api/my-cash-boxes` (`ma-caisse.md`), home page (`mes-tickets.md`) |
| Accept or refuse with a reason | `SiteEntryService.accept`, `refuse` |

### Built
| # | What | Where |
|---|---|---|
| SV1 | **Sign-in of a phone** (T128, D255, V136): one token per phone, stopped by the office, 30 days after the last contact by default. It replaces the access and refresh tokens and the tables of §5 | `docs/modules/user/connexion-telephone.md` |
| SV2 | `GET /api/mobile/start`: person, rights of this moment, only the sites where this person may write with their articles (no price), kinds of problem, settings. ETag: 304 when nothing changed. The hour is in the header `Date` | `mobile/MobileStart` |
| SV3 | `POST /api/mobile/entries`: `{sentAt, entries[≤50]}`, answer per entry `created`, `duplicate`, `rejected` (code, message) or `retry` (our fault, send again; code `MODULE_OFF`: the company put this part aside, the entry stays on the phone, T411). Each entry is its own transaction | `mobile/MobileIntake`, `field/SiteEntryIntake` (same rules as the office page) |
| SV4 | `PUT /api/mobile/media/{id}?entryId&kind=PHOTO\|VOICE&sha256`, body = raw JPEG or M4A, 5 MB. 201 received, 200 already here, 400 `MEDIA_DAMAGED` (send again), 404 `ENTRY_NOT_FOUND` (send the entry first), 409 `TOO_MANY_PHOTOS`. At most 6 files, said by `files` of the entry | `mobile/MobileFiles`, `field/SiteEntryFiles` |
| SV5 | `GET /api/mobile/entries`: what became of my entries, waiting or of the last 90 days, with the ids of the files received. ETag. **The whole list, no cursor**: a sequence can skip a change written by a longer transaction; the whole short list also repairs a phone that missed something | `mobile/MobileMine` |
| SV6 | Position, accuracy, false-position sign, clock gap, phone; `source` = `mobile`. A wrong clock or position never refuses an entry; a moment in the future is kept as now, with the gap | `site_entry`, `site_problem` (V137) |
| SV7 | Kind `PAPER` with `paperKind` `INVOICE`, `DELIVERY`, `OTHER`. The office presses « Classer » in « Saisies à vérifier » (filter « Papier à classer »); it makes no invoice and no payment | `SiteEntryService.accept` |
| SV8 | Kind `PROBLEM`: a ticket « Problème chantier », `category` from `start`, `blocking` = high priority; its voice is on the page of the ticket | `mobile/MobileProblems` |
| SV9 | « Demander de l'argent » (T130, D257, V138): kind `MONEY` with `boxId`, `amount`, `note`. It moves no money; the office sends a transfer or refuses with a reason | `cash/request/`, `docs/modules/cash/demande-argent.md` |
| SV10 | `contract/mobile/examples/*.json`, read by `MobileEntriesTest`; the same files are in `hydra_v0` | A changed field breaks a test on both sides |

| SV11 | « Équipe du jour »: kind `TEAM` with `team: [{trade, count, hours, contractId}]` writes the sheet of the day (T59). Said again the same day, it replaces the people; machines, note and quantities stay. The sheet written by somebody else is not changed in silence (`DAY_EXISTS`). `start` gives the `trades` of the company and the last `team` of each site. « Mon argent »: `GET /api/mobile/money`, the same numbers as « Ma caisse », ETag | `mobile/MobileTeam`, `mobile/MobileMoney` |
| SV12 | Pictures: `picture` of each article, `tradeLooks` `[{name, picture, ar, en}]` in `start`. An app that does not know a picture shows its general one | `field/WorkPictures`, `docs/modules/field/images-telephone.md` |
| SV13 | What became of an entry without French words: `step` of the transfer of a `MONEY`, `reasonCode`, `reasonNote`, `reasonVoice`, `reasonVoiceErased` (the sound was deleted after the delay, T197); the voice at `GET /api/mobile/answers/{id}/voice`, only for its author | `answer/`, `docs/modules/field/refus.md` |
| SV14 | Sign-in with `phoneCode`, the text of the image or the 8 digits; `WRONG_PHONE_CODE` (401) for any code that is not good | `auth/phone/PhoneCodes`, `docs/modules/user/connexion-telephone.md` |
| SV15 | A message (« Dire », a WhatsApp voice shared, the answer to a question): kind `MESSAGE` of `entries`, its sounds by `media` (2 MB, M4A, OGG, WebM), `message` in what became, `sites[].speakers` in `start` (T183) | `voice/VoicePhone`, `voice/VoiceMine`, `docs/modules/field/dire-telephone.md` |
| SV16 | Places (T259, T276): `GET /api/mobile/places`, field `place` of a `WORK` or a `PROBLEM`, `POST /api/mobile/places/heard`; a voice of the map is read at `GET /api/mobile/answers/{id}/voice` | `place/PhonePlaces`, `place/PhoneWork`, `docs/modules/place/hors-ligne.md` |
| SV17 | « Équipe », his people and the machines (T354, T355). `start` gives per site `companies` (contract, name, trades and machines already used; never an amount, never the contract of another chantier) and `machines` (last sheet), and `machines` of the company, always there so that the app knows that this server reads them. `TEAM` takes `machines: [{name, count, hours, idle, contractId}]`: `idle` null = it worked. A machine not said stays on the sheet with its fuel; a loan stays and is never proposed (SC7). An app of before sends nothing and nothing changes. Examples: `team-start-response.json`, `team-entries-request.json` |
| SV18 | Earth, rock and sand (T369): `place.grounds: [{kind: EARTH, ROCK or SAND, from, to}]` on a `WORK` of a line, optional. `places` says `asksGround: true` on the steps where the app may ask; absent = an older server, or another step. No figure of rock goes to the phone | `place/Grounds`, `docs/modules/place/lignes.md` LI16 |
| SV19 | « Il me faut » and « J'ai pris » (T371): kind `NEED` with `need: {kind: MATERIAL, MACHINE, PEOPLE or OTHER, itemId, words, neededOn, urgent, taken}`, `quantity` and `uom`; `files` as for every entry. `start` gives `things` (id, name, unit, picture; always there, so that the app knows that this server reads `NEED`) and per site `usual`, the ids most used here. Never a price nor what a store holds. `GET /api/mobile/entries` gives the requests of the person with kind `NEED`: `stateLabel` the line of « Besoins », `step` DECIDE, SERVE, ORDER_VISA, ORDERED or DONE, `taken`. An app of before leaves this kind out | `mobile/MobileNeeds`, `need/SiteRequestFiles`, `docs/modules/field/besoin.md` BE-15, BE-16 |
| SV20 | « C'est arrivé » (T372): a `RECEPTION` may carry `orderId` and `arrived` (`ALL`, `MISSING`, `DAMAGED`), both optional; what the server does not recognise is left out, never refused. `start` gives per site `awaited`: the orders with something still to come (`id`, `label`, `supplier`, `expected`, `lines` with `item`, `left`, `unit`), never a price; absent = nothing awaited, or a server of before | `field/Arrivals`, `docs/modules/field/arrivee.md` AR1 to AR5 |
| SV21 | « Fin de journée » (T374): `GET /api/mobile/evening?projectId&day` (today and the seven days before) gives what was received and `missing`; a number that nobody said is null, never 0. Kind `DAY` with `day` closes it: `created` once for a person and a day, then `duplicate`. An app of before leaves the kind `DAY` of `GET /api/mobile/entries` out; a server of before answers 404 to the address and refuses the kind | `mobile/MobileEvening`, `docs/modules/field/fin-de-journee.md` FD1 to FD6 |
| SV22 | The answer to a delivery that is missing or damaged (T391): `items[].answer` of `GET /api/mobile/entries`: `state` (`OPEN`, `SOLVED`), `who`, `said`, `at`, each left out when unknown; absent = no problem, or a server of before | `mobile/MobileArrivals`, `docs/modules/field/arrivee.md` AR8 to AR12 |
| SV23 | A `NEED` may carry `position`, as every other kind (T392); no position or a false one is accepted and marked | `mobile/MobileNeeds`, `docs/modules/field/preuve-photo.md` PP4 |
| SV24 | `places` says the big work of each structure (T393): `structures[].kind` = TANK, STATION or OTHER; a line is always PIPE. `lines[].steps[].picture` names the drawing of a step (T394); without it the phone chooses by the nature | `place/WorkKind`, `guard/StepPictures`, `docs/modules/place/grands-ouvrages.md` |
| SV25 | A work without a plan (T395): `place: {workKind: PIPE, TANK, STATION or OTHER, ouvrageId, step}` on a `WORK`, `ouvrageId` optional. `places` gives `sites[].works` and, for all, `bigWorks[].steps`; without `bigWorks` the phone offers nothing without a plan | `place/FreeWorks`, `docs/modules/place/grands-ouvrages.md` GO7 to GO10 |
| SV26 | The rock (T398): `place: {lineId, step, rock: BEGIN or END, toPk, rockId, found}` on a `WORK`. `rockId` = the beginning that this end closes; `found: true` when the phone found the place. `places` gives `sites[].rocks`, those begun and not ended; without it the phone offers nothing | `place/Rocks`, `docs/modules/place/rocher.md` |
| SV27 | The rock before it is covered (T400): `places` gives `sites[].rockToMeasure` (`lineId`, `from`, `to`) and `steps[].hidesRock: true`. A `WORK` over it may carry `place.why`: `NO_WAIT`, `CLIENT_SAW`, `OFFICE_KNOWS`; without it the entry is accepted and the office reads that nobody gave a reason | `place/PhoneWork`, `docs/modules/place/rocher.md` RC14 |
| SV28 | **« Gestion »** (T382): `start` gives `manages: true` to who holds `FIELD_CHECK`; `GET /api/mobile/manage` (ETag), `POST …/decide`, `…/photos/{id}`, `…/papers/{step}`. A decision needs the network and carries the `seal` of what was read: 409 `MANAGE_CHANGED`, `MANAGE_DECIDED`, `MANAGE_OFFICE`; 404 `MANAGE_GONE` | `mobile/manage/`, `docs/modules/gestion-telephone.md` GT1 to GT10 |
| SV29 | **A subcontractor has another door** (T381): `POST /api/sub/sign-in` with the code of the office (`HYDRA-ST-` and ten digits), `GET /api/sub/start`. His token opens nothing under `/api/mobile/`, and theirs nothing under `/api/sub/`. Closed by default: 401 | `subaccess/`, `docs/modules/subcontract/compte-du-sous-traitant.md` CS1 to CS8 |
| SV30 | **His work and his money** (T383): `GET /api/sub/work`. Every figure is made by the server, with the sign of each row; the phone shows them behind its lock. Without this address (a server of before) the contract does not open | `subcontract/HisAccount`, CS9 to CS13 |
| SV31 | **What he proposes** (T384): `POST /api/sub/entries`, same envelope as `/api/mobile/entries`, kinds `TEAM` and `PROBLEM` with `contractId`, no file. Our foreman reads `sites[].proposals` and answers with an entry of kind `PROPOSAL` `{proposal: {id, accepted, reason}}`. An older phone does not see them: « Fiches du jour » has them too | `SubProposals`, `SubAnswers`, CS14 to CS20 |
| SV32 | **Three warnings** (T385) in `GET /api/mobile/manage`: figures, never a sentence to show; `reason` is for the office and for a kind that the phone does not know | `WarningQuery`, `platform/trois-alertes.md` |

Settings of the company (« Entreprise », « Connexion », « Téléphones de chantier »): days signed in 30, voice 60 s, photos at once or on Wi-Fi, hour of the reminder 18 h.

### To build
Nothing for steps 0 to 4.

Each new column or table takes the next free migration number on the day (the V59 and V60 of §5 are old).
Later steps of the app: workers by name (step 5, new records, after the lawyer's answer O12), decisions on the phone (6), account of a subcontractor (7), map (8, after T90).

## 1. Purpose

Site staff record what happens on site (photo, voice, GPS, offline) on their phone,
and the office sees it in HYDRA, on the same project, with the same people and the same history.
One database, one login, one history.

## 2. Today (before this module)

| Part | What exists |
|---|---|
| **hydra_v0** (Flutter) | Capture screen (photo + voice + GPS), team leader dashboard, owner map, report detail with timeline, material reception with dispute, TL validation / rejection with proof photo. Local database **Isar**, offline first, push/pull sync with per-piece status (photo, voice, row), manual sync button, union-only merge (`report_merge.dart`). |
| hydra_v0 backend | **Supabase**: table `reports`, storage buckets for media. The owner screens call Supabase directly from the screens. Role chosen at build time (`--dart-define=USER_ROLE=…`), no login; default user `tl_1`. |
| **HYDRA backend** | Tickets (PROBLEME, RESERVE, DEMANDE, TACHE) with photos (`ticket_attachment`, phases BEFORE/AFTER), timeline (`ticket_comment`), ouvrage links, visibility rule `canRead`. Documents with file storage (local or S3). Login with **session cookie + CSRF** (made for the browser). Tenant on every DB connection (V58). No GPS columns, no idempotency key, no token login. |

Correction of an earlier review: the merge in hydra_v0 is **not** a plain "local wins".
It only adds information (timeline union, newer TL decision wins, media filled only when missing).
The design is good; it moves to the server side in this plan.

## 3. Roles and routines

| Role | On the phone | Online only |
|---|---|---|
| Sous-traitant / ouvrier | Report work done, problem, delivery received; answer a rejection with a photo | — |
| Chef de chantier (team leader) | Same, plus validate or reject a report with proof photo; see his zone on the map | — |
| Conducteur / patron (owner) | See the map and the list, open a report | Decide (accept, order a fix, close) |

Click budget (25 §H): problem report ≤ 4 touches, validation ≤ 2.

## 4. Permissions

- New permissions: `TERRAIN_CAPTURE` (send entries), `TERRAIN_VALIDATE` (team leader decision), reuse ticket permissions for the owner decisions.
- A phone only receives the projects its user is assigned to.
- A **device** is registered per user; the office can **revoke** a lost phone. After revocation the next sync gets 401 and the app keeps local data but cannot send.

## 5. Records (data)

> 18/12/2026 (V76, D148): `site_entry` and `site_media` **exist**, created with the inbox of the office
> (`docs/modules/saisies-terrain.md`). The id made by the phone is the primary key, so there is no `client_key`; the
> correction is `corrects_id`; kinds today: RECEPTION, WORK, CASH. Step S3 adds to these tables, it does not create them.

New tables (V59, V60…; never edit an old migration):

| Table | Main columns | Rule |
|---|---|---|
| `mobile_device` | org_id, user_id, name, platform, created_at, last_seen_at, revoked_at | one row per phone |
| `mobile_refresh_token` | org_id, device_id, token_hash (unique), expires_at, used_at, replaced_by | rotated at each refresh; reuse of an old token revokes the device |
| `site_entry` | org_id, id, **client_key (unique per org)**, kind, project_id, ouvrage_id?, parent_entry_id?, author_id, device_id, **occurred_at** (phone), **received_at** (server), lat, lng, accuracy_m, text, category, payload jsonb | **append only**: no UPDATE, no DELETE (trigger + grants) |
| `site_media` | org_id, id, client_key (unique per org), entry_id, document_id, kind PHOTO/VOICE, mime, size, sha256 | file stored by `DocumentService`, never in a public bucket |
| `site_change` | org_id, **seq** (bigserial), project_id, ref_type, ref_id, kind, created_at | feed for the phones; cursor = seq, never a clock |

`kind` of `site_entry`: `PROBLEM`, `WORK`, `RECEPTION`, `TL_VALIDATE`, `TL_REJECT`, `FIX_DONE`, `NOTE`.
A correction is a new entry pointing to the first one (`parent_entry_id`), never an edit (OFF-02).

## 6. Business rules

| ID | Rule |
|---|---|
| TER-01 | Every entry and every media carries a `client_key` (UUID made on the phone at capture). Same key twice = same result, nothing created twice (OFF-01). |
| TER-02 | The server answers each item of a batch separately: `created`, `duplicate` (with the existing id) or `rejected` (with a reason the phone shows). One bad item never blocks the others. |
| TER-03 | *(replaced by SV4)* Media first, entry second. An entry that references a media not yet received is kept as `waiting_media` and completed when the file arrives. |
| TER-04 | `occurred_at` comes from the phone, `received_at` from the server; both are shown (OFF-06). An `occurred_at` more than 7 days old or in the future is accepted but flagged. |
| TER-05 | A `PROBLEM` entry creates a ticket PROBLEME (project, ouvrage, category, GPS) with its photos as phase BEFORE; `FIX_DONE` adds phase AFTER photos; `TL_VALIDATE` / `TL_REJECT` add timeline lines. Done on the server, in the same transaction as the entry. |
| TER-06 | `WORK` and `RECEPTION` entries are stored now and shown on the map; they feed progress (PROGRESS-AND-METRE) and stock (V30) in later steps, not in this module. |
| TER-07 | The original audio is the record; any transcription is a separate, optional field (VOX-01). |
| TER-08 | GPS is snapped to the nearest ouvrage / tronçon when one is within 30 m, otherwise kept as a free point; accuracy stored (GPS-01). |
| TER-09 | Owner decisions (accept, order a fix, close) are made **online** through the existing ticket endpoints; phones learn them from the change feed. |

## 7. Controls (soft)

- Entry without photo nor voice nor text: refused on the phone (nothing to send).
- Photo older than the entry by more than 24 h (EXIF): flagged « photo ancienne ».
- Same author, same place, same category within 10 minutes: shown as « doublon possible » to the team leader, not merged automatically.

## 8. Screens and views

**Phone (hydra_v0):** keep the existing screens. Add: login screen (email + password, once), « Mes appareils » nothing on phone side, a sync bar « 3 en attente · Envoyer maintenant » (OFF-03), « reçu ✓ » per item (OFF-07).
**Web (HYDRA):** ticket detail shows the GPS point on a small map, the two times, the audio player, and « reçu du terrain »; Users page gets « Appareils » with a Révoquer button.

## 9. Excel in / out

Existing « Exporter Excel » of the ticket list includes: source (terrain / bureau), occurred_at, received_at, lat, lng.

## 10. Events, alerts, links

- Event `SiteEntryAccepted` (after commit, outbox) → notification to the team leader of the project.
- Ticket status change → row in `site_change` → phones pull it.
- Links: ticket (now), progress and stock (later), map (`PROJECT-MAP.md`).

### API (all under `/api/mobile`, stateless, bearer token, no CSRF)

| Method | Path | What |
|---|---|---|
| POST | `/auth/login` | email, password, device name → access token (15 min) + refresh token (60 days) |
| POST | `/auth/refresh` | rotate refresh token |
| POST | `/auth/logout` | revoke this device |
| GET | `/bootstrap` | me, role, permissions, my projects, ouvrages with geometry, categories |
| POST | `/media` | multipart, `client_key` → media id (idempotent) |
| POST | `/entries` | batch of entries → per-item result (TER-02) |
| GET | `/changes?after=<seq>` | changes for my projects since the cursor, max 200, `next` cursor |

## 11. Steps (one branch each)

| Step | Repo | Branch | Content | Tests |
|---|---|---|---|---|
| S0 | hydra_v0 | — (human) | Push the newest local code from the old folder to GitHub (§13 Q1) | — |
| S1 | hydra_v0 | `chore/api-layer` | Put every Supabase call behind one interface `SiteBackend` (screens stop calling Supabase directly). No behaviour change. | existing tests + one fake backend test |
| S2 | hydraManagmnet | `feature/mobile-auth` | V59 `mobile_device`, `mobile_refresh_token`; second security chain for `/api/mobile/**` (bearer, stateless, sets `TenantContext`); login / refresh / logout; « Appareils » API | login ok/ko, refresh rotation, reused refresh revokes, revoked device 401, org A cannot use org B token |
| S3 | hydraManagmnet | `feature/site-entry` | V60 `site_entry`, `site_media`, `site_change`; `/media`, `/entries`, `/changes`; append-only trigger; RLS by org | duplicate key returns same id, bad item does not block batch, update/delete refused, cursor paging, cross-org invisible |
| S4 | hydraManagmnet | `feature/site-entry-tickets` | TER-05: PROBLEM → ticket + photos + timeline; TL decisions → timeline; ticket status change → `site_change` | end-to-end: entry → ticket visible in web with photos |
| S5 | hydra_v0 | `feature/hydra-backend` | Login screen, secure token storage, `HydraBackend` implementing `SiteBackend`, outbox of entries with `client_key`, pull with cursor; switch `BACKEND=hydra|supabase` | airplane-mode test, kill app during upload → no duplicate |
| S6 | hydra_v0 | `feature/owner-on-hydra` | Owner map and list read from `/changes` + bootstrap; decisions call the ticket endpoints | owner decision reaches the subcontractor phone |
| S7 | hydraManagmnet | `feature/ticket-terrain-view` | Web ticket detail: GPS mini-map, two times, audio player; Users → Appareils | Angular build + one component test |
| S8 | both | `chore/remove-supabase` | Delete the Supabase test data (§13 Q2); remove `supabase_flutter`, keys and URL from the app; switch off the Supabase project | app builds without Supabase; grep finds no Supabase URL |

Order: S0 → S1 and S2 in parallel (different repos) → S3 → S4 → S5 → S6 → S7 → S8.
After S8: offline map package (29 §2.4), pointage, `WORK` → progress, `RECEPTION` → stock.

## 12. Acceptance (on a real phone, at SOC-A)

1. Airplane mode, 3 problem reports with photo + voice, reconnect: each appears **once** in HYDRA web, with photo, audio, GPS and both times.
2. Kill the app during a photo upload, reopen: no duplicate, nothing lost.
3. Team leader rejects with a photo; the subcontractor's phone shows it after the next sync.
4. Owner closes the ticket in the web; the phone shows « clos ».
5. A user of another company sees nothing of it.
6. Office revokes the phone: next sync refused, local entries kept and visible.
7. A problem report takes ≤ 4 touches and < 20 s without help (29 §3).

## 13. Open questions

| # | Question | Why it matters |
|---|---|---|
| Q1 | Push the newest hydra_v0 code (old folder has commits not on GitHub). | S1 must start from the latest code. |
| Q2 | ~~Is the data now in Supabase test data or real data?~~ **Answered: test data only.** S8 deletes it with the Supabase project; no import. | — |
| Q3 | Which phones: Android only, or iPhone too? | iPhone needs an Apple developer account and TestFlight for distribution. |
| Q4 | Do subcontractors get their own HYDRA account, or does the team leader report for them? | Accounts, licences, and the private subcontractor space (25 S1–S5). |
| Q5 | Map tiles: CARTO free tiles have limits for commercial use and offline download. Keep for the pilot, choose a paid or self-hosted source before selling? | Licence risk (29 §2.4). |


Checked: `mobileId` in hydra_v0 is the phone model name (« manufacturer model »), **not** a unique key.
S5 adds a UUID `client_key` per entry and per media, made at capture (TER-01).
