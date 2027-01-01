# Module « Saisies de terrain » (`field`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Deliveries, work done and cash vouchers seen on site, with photos, checked once by the office. The sheet of the day: people, machines, hours, quantity (T59).

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/field/`; « J'ai besoin de… » `need/` (T164, `besoin.md`); « À écouter » `voice/` (T176, `a-ecouter.md`; T185, `ecouter-vite.md`; from the phone T183, `dire-telephone.md`; where the sounds are and « Message privé » T186, `sons-gardes.md`: only `answer/SoundStore` reads or writes a sound, and every page asks `site_message_part.playable`) |
| Screens | `frontend/src/app/features/field/`, `features/need/`, `features/voice/` |
| Pages | `/a-ecouter` (T176), `/besoins` (T164), `/terrain`, `/fiches` and `/fiches/:projectId/:day` (T59), `/ma-caisse` (T68, tab of « Accueil » for who holds a box) |
| API | `/api/field-entries`, `/api/site-days`, `/api/site-teams`, `/api/site-requests`, `/api/voices`, `/api/my-cash-boxes`; from the phone `/api/mobile/entries`, `/api/mobile/media/{id}`, `/api/mobile/money` (`mobile/`) |
| Tables | `site_entry`, `site_media`, `site_day`, `site_day_line`, `site_resource`, `site_resource_rate` (V126), `site_condition`, `site_day_condition` (V127), `site_problem`, `site_problem_media` (V137), `site_day_phone` (V138), `site_team`, `site_team_line` (V151), `site_request`, `site_request_photo`, `site_request_act` (V153) |
| Permissions | `VOICE_LISTEN` (V166), `FIELD_CHECK`, `FIELD_CREATE`, `PAPER_SEND` (V147), `SITE_DAY_READ` |
| Tests | `backend/src/test/java/tn/hydra/field/` |

## 3. Rules not to break
- An entry changes nothing alone; only the office decision creates a stock move or a payment.
- An entry is decided once and never deleted.
- Before « Accepter », `SiteEntryChecks` asks the controls of the company: far above the bordereau, same thing twice (`POST /api/field-entries/{id}/check`, D249).
- « Mes tickets, mon avance » (T56) asks its numbers to the list of `/terrain`; never a second count of tickets.
- The button « Bon de caisse » of the home page (T67) opens the form of `/terrain` (`nouveau=CASH`); never a second form.
- `Accueil` of the site (T127, D254): `siteTiles` puts first the act done most (sheet of the day; « Réceptionner » for the storekeeper; else « Bon de caisse »); stops, extra works and tests are links under the tiles.
- « Ma caisse » (T68) shows the boxes held by the person who asks, whatever other right they have; the lines added up are the balance.
- A « Bon de caisse » inside a relevé being prepared is decided by the relevé only (`cash/batch/`, CB11); the entry page links to it.

- An entry comes in through `SiteEntryIntake`, its files through `SiteEntryFiles`, from the page and from the phone; `SiteEntryService` keeps the decision (T129).
- A quantity said on the sheet of the day is an ordinary entry: it counts only after the check. Hours are never an expense (PA6).
- Who did the work (`site_entry.contract_id`) is said by the person who checks, never guessed (QT2, QT3).
- A correction keeps the article and « Fait par » of what it corrects (T365): the article the office took, else the one said on site. The person who checks sees both and may change them. An article said in the correction wins, and another article asks « Fait par » again.

- A photographed invoice or delivery note is never only filed: `PaperBecomes` makes it an invoice, a receipt, or joins it to one (T148, PA2).

## 4. Read next, in this order
1. `docs/modules/saisies-terrain.md` — the full spec, rules R1–R8, D148
2. `docs/modules/terrain-mobile.md` — phone app: what the server must offer (§0); the app's own plan is in `hydra_v0`; steps 0 to 4 started on 24/12/2026
3. `docs/modules/field/mes-tickets.md` — « Mes tickets, mon avance » of the home page, rules MA1–MA6, D195
4. `docs/modules/field/ma-caisse.md` — « Ma caisse », rules MC1–MC10, D198, D224
5. `docs/modules/field/feuille-du-jour.md` — sheet of the day FJ1–FJ11, quantities typed once QT1–QT4, D240, D241
   and `docs/modules/field/equipe.md` — chef d'équipe, teams, EQ-1 to EQ-10, D276
6. `docs/modules/field/images-telephone.md` — a picture for each trade and article on the phone IM1–IM5, D262
7. `docs/modules/field/refus.md` — a refusal understood without reading, RF1–RF5, D263
8. `docs/modules/field/papiers.md` — a paper becomes an invoice, a receipt or a refusal, PA1–PA10, D268
9. `docs/modules/field/heures-par-metier.md` — `/heures`, hours by trade and by article (T170), HM1–HM6, D289
10. `docs/modules/field/engins.md` — `/engins`, breakdowns, mechanic, hired machine against its invoice (T171), EN1–EN9, D290
11. `docs/modules/field/a-ecouter.md` — `/a-ecouter`, a voice, a WhatsApp file or a call becomes a request or a problem (T176), VO-1 to VO-16, D293
13. `docs/modules/field/dire-telephone.md` — « Dire » in the phone app, without network: the message before its sound, the same voice twice, the question answered by voice (T183), DT-1 to DT-11, D298
12. `docs/modules/field/ecouter-vite.md` — ten voices in ten minutes: the next message, keys, « Confier à… », known speakers, WhatsApp answer (T185), EV-1 to EV-11, D297
17. `docs/modules/field/reunion.md` — `/reunion`, the meeting of the chantier, each decision a task (T229), RC-1 to RC-6
18. `docs/modules/field/rapport-du-mois.md` — `/rapport/<chantier>/<mois>`, the day, the week or the month of a chantier, page, PDF and Excel, columns of the company, no amount (T245, T376, T377), RM1 to RM17
16. `docs/modules/field/semaine.md` — `/semaine`, the works of the week, what can stop them, what was done (T228, T234, T235), SW-1 to SW-8
22. `docs/modules/field/planning.md` — idea for later, not approved: a plan from the bordereau, corrected by the real work, PG1 to PG10
15. `docs/modules/field/pointage.md` — `/pointage`, who was there day by day, read from the sheets (T214), PT-1 to PT-4, and the names of our own people on a sheet (T215, T216), PT-5 to PT-13, the month of each person and the week that is checked (T217, T218), PT-14 to PT-16, D313
14. `docs/modules/field/sons-gardes.md` — the sounds in files, « Message privé », how long they are kept, who heard (T186), SK1 to SK8, D300
19. `docs/modules/field/arrivee.md` — « C'est arrivé »: the order recognised on site, « Tout est là », « Il manque », « Abîmé » (T372), AR1 to AR7; who answers a delivery with a problem (T391), AR8 to AR12
20. `docs/modules/field/fin-de-journee.md` — « Fin de journée »: what was received, what is missing, « C'est ça » (T374), FD1 to FD6
21. `docs/modules/field/premiere-minute.md` — the first minute of the conducteur, of the gérant and of the site (T375), PM1 to PM5
22. `docs/modules/field/preuve-photo.md` — what a photo proves, one sentence on every page (T392), PP1 to PP6

## 5. State and next step
Automatic test for accepting a cash voucher. Phone app: the server is ready for steps 0 to 4 (T128 to T130), with pictures and refusals for people who do not read (T140, T141).
23. `docs/modules/gestion-telephone.md` — « Gestion » on the phone: decide in two touches (T382), GT1 to GT10
