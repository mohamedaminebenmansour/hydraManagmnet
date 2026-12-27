# Avancement — start page

Where the work is, seen every day; exact only when a person measures. Built on 27/12/2026 (T249 to T258, `docs/product/ROAD-6.md`), D329 to D334. **Tried with invented data only: no real site and no real phone has used it.**

| Page | What | Document |
|---|---|---|
| `/ce-soir` « Ce soir » | The report of the day that nobody writes: all the chantiers, silence said, three alerts at most, who waits for what, text to paste in WhatsApp | [`ce-soir.md`](ce-soir.md) |
| `/avancement` « Lignes » | A pipe drawn straight, one strip for each step: « environ », measured, accepted | [`lignes.md`](lignes.md) |
| `/avancement?vue=ouvrages` | A reservoir as its pieces: steel, form, concrete, finished | [`pieces.md`](pieces.md) |
| `/avancement?vue=carte` | Photos, lines and messages at their place | below |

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
Read: `SITE_DAY_READ`. Say (« Jusqu'où ? », « Mesurer », a step): `FIELD_CREATE`. Plan (lines, pieces, position): `FIELD_CHECK`. Message: `TICKET_WRITE`. Streets: the gérant. No new right.

## Code
Back `backend/src/main/java/tn/hydra/place/` (`PlaceController` `/api/places`; `Evening`, `StockDays`, `SiteMap`, `Lines` reads, `LineWork` writes, `LineMath` and `PieceModel` pure, `Pieces`, `PointsText`), `ticket/TicketPlaces`. Front `frontend/src/app/features/place/` (`place-words.ts` and `mercator.ts` pure; `site-map.component.ts` draws the map without a library).
Tables: V190 `place_setting`, `ticket_spot`, `project.lat/lng`; V191 `lin_line`, `lin_point`, `lin_seen`, `lin_measure`; V192 `pce_plan`, `pce_piece`, `pce_step`. Tests: `PlaceMathTest`, `PlaceTest`, `place-words.spec.ts`.
Steps of a line: list « Étapes d'une ligne » in « Entreprise », « Contrôles ».

## Not done
The phone app does not have these pages: today they are used in the browser of the phone, **with network**. It is step 11 of ROAD-6. `docs/modules/line/spec.md` (sections, nodes, articles for each metre) stays the target; this is its light first version.
