# HYDRA mobile app (Flutter) — plan

> **24/12/2026**: ideas and reasons. The current plan of the app, and the table of what it replaced here, are in the repository `hydra_v0`, `docs/PLAN.md` (§6). What the server answers: `docs/modules/terrain-mobile.md` §0.

> The phone app for **every** role, not only the site. Starts from the hydra_v0 prototype.
> Technical connection to the backend: `docs/modules/terrain-mobile.md` (steps S0–S8).
> Rules it builds on: DESIGN-RULES « Mode Terrain », 25 §H (T1–T7), 29 (offline, voice, GPS).
> Verdicts: **KEEP**, **CHANGE**, **ADD**, **POSTPONE**, **VALIDATE FIRST**.

## 1. The owner's ideas, checked

| Idea | Verdict | Why |
|---|---|---|
| Phone app for all people, office and site | KEEP, with a split | Everyone has a phone; decisions should not wait for a desk. But heavy work stays on the web (§5). |
| Minimum clicks on site | KEEP | Field apps are judged on task speed, not features (field-worker UX studies). Budget: 4 touches for a report, 2 for a decision. |
| Icons, almost no words | CHANGE: **icon + one word** | Users guessed what a labelled icon does 88 % of the time, 60 % without label, 34 % for icons unique to one app (UserTesting, 190 Android icons). NN/g: icons need a visible label. Our icons are business-specific (attachement, décompte), so they are the 34 % case. One short word under each icon, and an audio hint for people who cannot read. |
| Like Facebook / Instagram / TikTok | KEEP the gestures, CHANGE the goal | Keep: big picture first, a feed of cards, a camera button in the middle, bottom bar, swipe. Do not copy: endless feed built to keep people watching. A work app must end the task fast; the feed shows **what needs me first**. |
| Even a 5-year-old can use it | KEEP as the test | See §2. Test with a real worker, no help, no reading (§9). |
| All complexity in the backend | KEEP | The phone shows ready-made cards; the server computes statuses, totals, who must act. |
| Screen never blocks | KEEP | §4. |
| Never lose data; sync never restarts from zero | KEEP, highest priority | §4. If data is lost once, the site goes back to WhatsApp (23). |
| Build backend, web and mobile at the same time | KEEP, with one contract | §7. |

## 2. Why a child can use YouTube or TikTok without reading

Research does not test this directly for YouTube; what it shows, plus Microsoft's studies with 570 low-literate users (India, Philippines, South Africa):

| Reason | What it means | HYDRA rule |
|---|---|---|
| **The content is the picture** | A thumbnail tells what the video is; nothing to read | MOB-01: every card shows its **photo** first (problem, delivery, receipt). No photo → a big pictogram. |
| **One main gesture** | Tap to play, swipe for next | MOB-02: one big main action per screen, always at the same place (bottom centre). |
| **Same elements everywhere** | Familiar parts repeat; confidence grows | MOB-03: same card, same buttons, same colours in every module. A new module adds cards, not new patterns. |
| **Instant feedback** | Tap → something happens at once | MOB-04: every tap answers in < 100 ms (sound, vibration, colour), even offline. |
| **Nothing breaks** | No dialog, no form, no "are you sure" | MOB-05: no confirmation dialogs; **« Annuler » for 5 seconds** after an action. |
| **Browsing, not typing** | Search with text is the hard part for non-readers | MOB-06: no typing needed: voice, photo, tiles, giant number pad. Text is optional. |
| Graphics beat voice menus | In Microsoft's study 100 % finished a task with the graphical UI, 72 % with spoken dialogue; text UIs were unusable for first-time low-literate users | MOB-07: graphics first; voice for **recording**, not for navigation. |
| Icons are cultural | Icons not adapted to local culture fail (study with illiterate immigrants) | MOB-08: draw our pictograms from local site objects (our pipe, our truck, our ticket stamp); test them with SOC-A workers before coding. |

## 3. The work itself: constraints on a hydraulic site

| Constraint | Answer |
|---|---|
| Gloves, dirty or wet fingers | MOB-09: touch targets **≥ 60 dp**, 16 dp apart; main button 72 dp+. Material's 48 dp is too small with gloves. |
| Sun and glare | MOB-10: no big white surfaces; high contrast; text ≥ 18 sp; status never by colour alone (colour + pictogram). Test outside at noon. |
| One hand (other hand holds a tool) | MOB-11: actions in the thumb zone (bottom third); nothing important in the top corners. |
| Noise (machines) for voice notes | MOB-12: show the recording level; one tap to re-record; photo always allowed instead. |
| No network, or weak | §4. |
| Cheap Android phones, small storage, shared phones | MOB-13: app < 50 MB; photos compressed to ~300 KB; warn at 80 % storage, never fail silently; a « changer d'utilisateur » that keeps the queue of each user separate. |
| Paid mobile data | MOB-14: text and GPS go at once; photos and audio can wait for WiFi (setting per company). |
| French, Arabic, darija; some cannot read | MOB-15: FR and AR (RTL) from day one; audio hint on long-press of any icon (recorded voice, not robot voice). |
| Fear of being watched or blamed | MOB-16: show the worker what is sent and to whom; facts, not accusations (29 MAP-09); GPS only when saving an entry, never tracking all day. |
| Tired at the end of the day | MOB-17: « Ma journée » builds the daily report by itself; the worker only adds a voice note (25 T7). |

## 4. Never block, never lose, never restart from zero

| ID | Rule |
|---|---|
| SYN-01 | **Save on the phone first**, in one local transaction, in < 100 ms. The screen shows « ✓ enregistré » at once, then goes back. Sending happens after, out of sight. |
| SYN-02 | Heavy work never runs on the screen thread: compression and hashing in a background isolate; uploads by the **operating system's background transfer** (Android WorkManager, iOS background URLSession), so they continue when the app is in the background. |
| SYN-03 | **Outbox**: each entry and each file is one item with its own state (waiting → sending → received). A crash keeps the states; the next run continues where it stopped (already the hydra_v0 design). |
| SYN-04 | **Resumable upload**: a file is sent in pieces; after a cut, the phone asks the server « how much do you have? » and sends only the rest (tus protocol, being standardised at the IETF as « resumable uploads »). Never restart a 5 MB file from byte 0. |
| SYN-05 | Upload the file, then attach it: the entry points to files by id; a file can arrive before or after its entry (terrain-mobile TER-03). |
| SYN-06 | A local file is deleted only after the server confirms **the same checksum** (sha256). |
| SYN-07 | Every item has a `client_key`; sending twice never creates twice (TER-01). Retries wait longer each time (2 s, 4 s, 8 s… max 10 min). |
| SYN-08 | Long server work (PDF, décompte, import) answers « accepté » at once with a job id; the result arrives later in the change feed. The phone never waits on an open request. |
| SYN-09 | The sync bar is always visible when something waits: « 3 en attente · Envoyer ». Tap = details per item, with a « réessayer » for a rejected one and the reason in plain words. |
| SYN-10 | iPhone: background transfer is opportunistic and differs between debug and release builds. Test on TestFlight builds, not only debug. |
| SYN-11 | Local database: hydra_v0 uses **isar_community**, a maintenance-mode fork of Isar (the original no longer builds with current SDKs). VALIDATE FIRST: move to **Drift (SQLite)** before real data grows — mature transactions and migrations. One step, with a migration test from the old database. |

## 5. Phone or web: who does what

Pattern seen in construction software: field apps (Fieldwire, Raken) capture on the phone and send to the office web; office-first apps (Procore) are criticised for mobile apps that copy the desktop and miss features. HYDRA rule:

> **Phone = capture, see, decide, answer. Web = prepare, configure, compare, analyse, print.**

| Need | Phone | Web |
|---|---|---|
| Report problem, work, delivery, expense, presence | **yes (main)** | view |
| Map of my zone, history of a point | yes | yes (full map, all layers) |
| Approve / reject (expense, payment request, attachement, BC) | **yes**: card with photo, amount, 2 buttons | yes |
| Notifications, « à faire » | yes | yes |
| Chat on a record (comment, voice) | yes | yes |
| Owner dashboard: cash, alerts, delays | yes, 1 screen of key figures | yes, full |
| Create a contract, set subcontract options (27) | no | **yes** |
| Bordereau import, Excel import / export | no | **yes** |
| Attachement and décompte preparation, certificat | view and sign | **prepare** |
| Settings, roles, users, « Nos règles » | revoke a lost phone only | **yes** |
| Big tables, filters, comparisons, purchase comparison | no (short lists only) | **yes** |
| Print, PDF, letters (Courrier) | view PDF | **yes** |

## 6. Screens

Bottom bar, same for everyone (icon + word): **Accueil · Carte · ⊕ (big, centre) · À faire · Moi**.
The ⊕ opens tiles: Problème, Travail, Livraison, Dépense, Présence — only those the role may use.

| Role | Accueil (feed, « what needs me » first) | ⊕ tiles |
|---|---|---|
| Ouvrier / sous-traitant | My orders, my rejected entries to fix, what I sent today | Problème, Travail, Livraison |
| Chef de chantier | Entries to validate, problems of my zone, my cash box | + Dépense, Présence |
| Conducteur de travaux | Validations, delays per tronçon, open réserves | + Ordre (from the map) |
| Magasinier | Deliveries to receive, stock exits requested | Livraison, Sortie |
| Finance | Payment requests, cash boxes to refill, expenses without receipt | (none) |
| Patron | 4 figures (cash, to pay, to receive, alerts), decisions waiting | (none) |
| Bureau de contrôle (guest) | Réserves to check | Réserve |

Card (one component for all): photo or pictogram · one-line title · place (tronçon) · status colour + pictogram · who must act · time. Swipe right = main action, tap = detail.

## 7. Building backend, web and mobile at the same time

1. **One contract file**: `api/mobile.yaml` (OpenAPI) in hydraManagmnet. Written **first** for each feature.
2. From it: Spring interfaces and DTOs are generated for the backend; a Dart client for Flutter; a **mock server** so the phone can be built before the backend is ready.
3. One feature = up to 3 branches with the same name in the 2 repos (`feature/x` backend+web in hydraManagmnet, `feature/x` in hydra_v0). Three Claude sessions can work at once, one per branch, never on the same files.
4. CI fails if the backend no longer matches the contract (contract test), and if the generated Dart client does not compile (`dart analyze` on the generated folder too — `flutter analyze` may skip it).
5. Merge order: contract → backend → web and mobile.

## 8. Steps (after or alongside terrain-mobile S0–S8)

| Step | Repo | Content |
|---|---|---|
| M1 | hydraManagmnet | `api/mobile.yaml` for S2–S4 endpoints; mock server; contract test in CI |
| M2 | hydra_v0 | Design system in Flutter: colours, 60 dp buttons, card, sync bar, pictograms, FR/AR, audio hint |
| M3 | hydra_v0 | Isar → Drift migration with test (SYN-11) |
| M4 | hydra_v0 | Background transfer + resumable upload client (SYN-02, SYN-04); backend side: tus endpoint for `/media` |
| M5 | hydra_v0 | Bottom bar + ⊕ tiles + feed « what needs me » per role (§6), fed by `/bootstrap` and `/changes` |
| M6 | both | Approvals on the phone (payment request, expense) — after the money slice exists on the backend |
| M7 | hydra_v0 | Offline map package (29 §2.4) |

## 9. Acceptance test (with SOC-A)

- A worker who has never seen the app sends a problem report in **< 20 s, ≤ 4 touches**, without help and without reading.
- Gloves on, outside at noon: every button hit on the first try.
- Airplane mode during a 5 MB upload, back online: the upload continues from where it stopped (server log shows one partial + one resume, not two full uploads).
- App killed during sending, phone restarted: nothing lost, nothing doubled.
- Each pictogram is named correctly by 4 of 5 workers before it is coded (MOB-08).

## Sources

- Icon labels: [NN/g, Icon usability](https://www.nngroup.com/articles/icon-usability/); [UserTesting, icon study](https://www.usertesting.com/blog/user-friendly-ui-icons/)
- Low-literate users: [Microsoft Research, UIs for low-literate users](https://www.microsoft.com/en-us/research/project/uis-low-literate-users/); [Medhi et al., ToCHI](https://www.microsoft.com/en-us/research/wp-content/uploads/2016/02/ToCHI2711_Medhi.pdf); [Thies 2015](https://courses.cs.washington.edu/courses/cse490c/18au/readings/medhi-thies-2015.pdf); [Knoche, « Text is not the enemy »](https://vbn.aau.dk/ws/files/309756266/TextIsNotTheEnemy_NUI_Workshop.pdf)
- Children and video apps: [Literacy Now, YouTube Kids](https://www.literacyworldwide.org/blog/literacy-now/2019/02/22/youtube-kids-app-how-multimodality-supports-and-challenges-young-childrens-digital-literacy-skills); [Hammond et al. 2025, scoping review](https://ueaeprints.uea.ac.uk/id/eprint/100404)
- Field workers: [UTS, guidelines for field technicians](https://www.uts.edu.au/news/2016/08/new-guidelines-mobile-application-design); [OzCHI 2016 paper](https://opus.lib.uts.edu.au/bitstream/10453/106060/4/ozchi2016-short-library-version.pdf); [Glance, apps for construction workers](https://thisisglance.com/learning-centre/how-should-i-design-apps-for-construction-workers) (vendor)
- Construction apps: [Fieldwire vs Procore](https://www.fieldwire.com/blog/fieldwire-vs-procore-comparison/) (vendor); [SelectHub, Procore vs Fieldwire](https://www.selecthub.com/construction-management-software/procore-vs-fieldwire/)
- Resumable uploads: [tus protocol](https://tus.io/protocols/resumable-upload); [IETF draft, resumable uploads](https://www.ietf.org/archive/id/draft-ietf-httpbis-resumable-upload-12.txt); [background_downloader](https://pub.dev/packages/background_downloader); [Apple forum, background upload in release builds](https://developer.apple.com/forums/thread/807754)
- Isar status: [isar_community](https://pub.dev/packages/isar_community); [isar_db notes](https://pub.dev/documentation/isar_db/latest/)
- Contract-first: [OpenAPI, one contract for Go, Flutter](https://dev.to/tkode_dev/i-let-my-openapi-spec-do-the-work-one-contract-for-go-flutter-and-the-llm-c20); [API-first Angular + Spring](https://github.com/klagrida/api-first-angular-springboot)

Vendor and blog sources give directions, not proof. The pixel sizes and pictograms must be tested with SOC-A workers on their own phones.
