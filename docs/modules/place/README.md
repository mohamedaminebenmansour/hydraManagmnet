# Avancement — start page

Where the work is, seen every day; exact only when a person measures. Built on 27/12/2026 (T249 to T258, `docs/product/ROAD-6.md`), D329 to D334; road 7 (T265 to T275, `docs/product/ROAD-7.md`, D335 to D340) the same day, then the phone, the voice on the map and the problems of a reservoir (T259, T276, T277, D341 to D343). **Tried with invented data only: no real site and no real phone has used it.**

| Page | What | Document |
|---|---|---|
| `/ce-soir` « Ce soir » | The report of the day that nobody writes: all the chantiers, silence said, three alerts at most, who waits for what, text to paste in WhatsApp | [`ce-soir.md`](ce-soir.md) |
| `/avancement` « Lignes » | A pipe drawn straight, one strip for each step: « environ », measured, accepted | [`lignes.md`](lignes.md) |
| `/avancement?vue=ouvrages` | A reservoir as its pieces: steel, form, concrete, finished | [`pieces.md`](pieces.md) |
| `/avancement?vue=carte` | Photos, lines, problems, difficult places and messages at their place, by layers | below and [`carte.md`](carte.md) |
| `/avancement?vue=problemes` | Each problem with its place, its times, its solution, and what comes back | [`problemes.md`](problemes.md) |
| « Lignes », in the same page | The order of the steps, holes, difficult places, before covering | [`suite.md`](suite.md) |
| `/ce-soir?vue=carte` | The control tower: one sign for each chantier | [`carte.md`](carte.md) CA8 |
| A voice on the map | Touch a place, speak; « écouté par » | [`voix-carte.md`](voix-carte.md) |
| Phone, « Travail » | The big work first, its steps, a work without a plan | [`grands-ouvrages.md`](grands-ouvrages.md) |
| Phone « Travail » and « Accueil »; « Avancement » | The rock begins, the rock ends | [`rocher.md`](rocher.md) |
| « Avancement », tab « Rocher », « Carte » and « Lignes » | The rock said, measured, accepted, refused (T399) | [`rocher.md`](rocher.md) RC8 to RC12 |
| « La page à signer », « Ce soir », phone « Travail » | The proof of the rock before the pipe hides it (T400) | [`rocher.md`](rocher.md) RC13 to RC15 |
| « Avancement », tab « Tranchée » | Metres and m³ of a trench, rock apart (T378) | [`../line/quantites.md`](../line/quantites.md) |
| « Avancement », tab « À vérifier », then `/morceau/:id` | Accept or correct a stretch, all its articles at once (T379) | [`../line/verifier.md`](../line/verifier.md) |
| « Avancement → Rocher », under the list; also in the market and in the subcontract | Which article pays the rock, for each contract (T401) | [`../line/prix-du-rocher.md`](../line/prix-du-rocher.md) |
| « Avancement → Rocher », below: « Ce que le rocher a pris » | Days, metres, machine hours and fuel, rock beside earth; each figure opens its days (T402) | [`../line/cout-du-rocher.md`](../line/cout-du-rocher.md) |
| Without network | The phone app: « Jusqu'où ? », pieces, problems, voices of the map | [`hors-ligne.md`](hors-ligne.md) |

## The rule above the others
**What is seen never pays.** « Environ » is in `lin_seen` and `pce_step`. No amount, attachement, décompte, stock or cost reads these two tables. The only door to a quantity is « Mesurer », which writes a normal entry of the site « à vérifier » (`site_entry`).

## The map
| Rule | |
|---|---|
| **PL1** Nothing invented | A photo without a position is counted (« 3 photos ne sont pas sur la carte »), never placed. A position that the phone says is false is not shown. Sixty days, 200 photos |
| **PL2** The age is seen | Full = two days, ring = the week, grey = older: a photo of last month does not say where the work is. The three have a word under the map |
| **PL3** Streets are a choice of the gérant | Off on the first day. On, the browser of each person asks OpenStreetMap for the area looked at: it learns the area, never a photo or a name. The credit is always written. Its server is free and gives no promise: a company that uses it a lot must take a paid one ([its rules](https://operations.osmfoundation.org/policies/tiles/)) |
| **PL4** A message on the map is a ticket | One system, not two: `ticket_spot` only holds the place. « Pour qui » offers only people who can read it. The person receives it as every ticket |

The position of the chantier is said by who holds `FIELD_CHECK`; until then the map opens on the last photo and asks.

## Who
Read: `SITE_DAY_READ`. Say (« Jusqu'où ? », « Mesurer », a step): `FIELD_CREATE`. Plan (lines, pieces, position): `FIELD_CHECK`. Message and problem: `TICKET_WRITE`; read them: `TICKET_READ`. Cost of a problem: who sees the costs, or who wrote it. Tick « prêt »: `FIELD_CREATE` or `FIELD_CHECK`. Streets and « Règles de l'avancement »: the gérant. No new right.

## Code
Back `backend/src/main/java/tn/hydra/place/` (`PlaceController` `/api/places`; `Evening`, `StockDays`, `SiteMap`, `Lines` reads, `LineWork` writes, `LineMath` and `PieceModel` pure, `Pieces`, `PointsText`), `ticket/TicketPlaces`. Road 7: `StepOrder` and `SpecialPlaces.arrival` (pure), `LineAlerts`, `PlaceStory`, `SiteProblems`, `LinePlaceController`, `SiteProblemController` (`/api/places/problems`), `ticket/TicketProblems` (reads and counts). Front `frontend/src/app/features/place/` (`place-words.ts` and `mercator.ts` pure; `site-map.component.ts` draws the map without a library; `map-layers.ts` and `problem-words.ts` pure; `where`, `story`, `specials`, `problem-*`, `place-settings`, `evening-map` components).
Tables: V190 `place_setting`, `ticket_spot`, `project.lat/lng`; V191 `lin_line`, `lin_point`, `lin_seen`, `lin_measure`; V192 `pce_plan`, `pce_piece`, `pce_step`; V193 `lin_special`, `lin_special_need`, `plc_problem`, `lin_seen.implied_by`/`why`, `company_list_item.nature`, rules in `place_setting`. Tests: `PlaceMathTest`, `PlaceTest`, `LineOrderTest`, `SiteProblemTest`, `place-words.spec.ts`, `map-layers.spec.ts`.
V194 (T259, T276, T277): `plc_problem.piece_id`, `lin_special.piece_id`, `pce_step.entry_id`, `ticket_heard`. Phone: `PhonePlaces` (read), `PhoneWork` (write), `mobile/MobilePlacesController`; voices: `ticket/TicketVoices`. Tests: `PieceProblemTest`, `MobilePlacesTest`.
V219 (T369): `lin_ground`, earth, rock and sand of a stretch (`Grounds`; web `ground-choice`, `ground-words`).
Lists that the company edits (« Étapes d'une ligne » with order and nature, « Raisons de sauter un morceau », « Sortes de problème », « Endroits difficiles ») are in « Entreprise », « Contrôles ».

## Not done
The phone app says the work and the problems, it does not draw the map and has no « Mesurer »: these pages stay in the browser, **with network**. `docs/modules/line/spec.md` (sections, nodes, articles for each metre) stays the target; this is its light first version.
