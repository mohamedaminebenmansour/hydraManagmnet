# Module « Tracés » (`line`) — the place of the work, from the phone to the money

> Task T84. Written on 23/12/2026 at the owner's request. **Specification only: nothing is built and nothing here is approved yet.**
> Product ideas: `docs/product/PROGRESS-AND-METRE.md`, `docs/product/PROJECT-MAP.md`. Order and gates: `docs/product/planning-2026-12-22/9-ROADMAP-BASE-MONEY-MAP.md`.
> Phone and sending: `docs/modules/terrain-mobile.md`, `docs/plan-metier/37`. Checked against the code of `main` at `ce6311d` and `hydra_v0` at `7e28656`.
> All names, quantities and amounts are **invented**.
>
> **Do not code from this page yet.** Ten points must change first (task T89): `docs/product/planning-2026-12-22/11-REAL-SITE-FILE-AND-PLAN.md` §4.
> Open questions and their defaults: `docs/plan-metier/52-QUESTIONS-GERANT-PAR-CATEGORIE.md` part U.

## 1. Purpose

A pipe is built along a line. HYDRA already knows **how much** was done on an article. It does not know **where**. This module adds the place, so that one
photo on site becomes, step by step: metres accepted, an attachement line, a décompte, and an expected date of payment. Phase: execution, then attachements.
It also gives the project its memory: open a place and read everything that happened there.

## 2. How everything works together

### 2.1 The parts

| Part | Its job | It never does | Exists today |
|---|---|---|---|
| Phone (`hydra_v0`) | Record a fact: photo, step, place, metres. Works without internet | Calculate money, decide | Prototype, not connected to HYDRA |
| Saisies de terrain (`field`) | Receive the fact, keep it unchanged, hold the decision | Produce money alone (R1) | Yes, without the place |
| **Tracés (`line`)** | Know the place, the steps, and what a metre of a step is worth in each article | Hold a price or an amount | **New** |
| Bordereau (`project`) | Articles, quantities and prices of the market | — | Yes |
| Marché client (`market`) | Décompte: quantities × prices, minus the retentions | Invent a quantity | Yes, quantities typed by hand |
| Sous-traitants (`subcontract`) | Attachement and account of each subcontractor, at his prices | — | Yes, quantities typed by hand |
| Prévision (`cash`) | Say when the money comes in and goes out | — | Yes, client money typed by hand (PV6) |
| Mes actions, Qui bloque quoi (`process`) | Ask the right person, say who is late | — | Yes |

### 2.2 One chain, seven states

| # | State of a metre | Who makes it change | Where it is kept |
|---|---|---|---|
| 1 | **Prévu** (planned) | The engineer who imports the line | `lin_line`, `lin_section` |
| 2 | **Déclaré** (declared) | The subcontractor or the team, on the phone | `site_entry`, `lin_work` |
| 3 | **Vu sur place** (seen on site) | The team leader, with a photo | `lin_work` |
| 4 | **Accepté** (accepted) | The conducteur or the chef de projet | `site_entry`, `lin_quantity` |
| 5 | **Dans un attachement** / **décompté** (in a paper) | The métreur or the chef de projet proposes, the gérant issues | `lin_use`, `mkt_decompte`, `sub_attachment` |
| 6 | **Attendu le…** (expected) | HYDRA: date of filing + real delay of this client; a person can change it | T65 |
| 7 | **Encaissé** (paid) | Finance records the transfer | `cash_movement` |

State 7 is known for a market, not for one metre: a client pays an amount, not a place. The map may show « encaissé » only by paying the oldest décomptes first,
and it says so.

### 2.3 The keys that hold it together

- **Article** says how much. **Place** says where. An accepted quantity of this module always has both.
- **Entry id**, made by the phone: the same entry sent ten times is one entry (R6, OFF-01).
- **Project** and **company**: on every table, as everywhere in HYDRA.
- The article key of the site is section + number, the key of the market is number + designation. They are joined by the line of the bordereau
  (`MarketQuery.site`). This module uses the key of the site (`bordereau_article`) and never makes a third one.

## 3. The example, followed from end to end

It continues the example of `docs/modules/market/spec.md` MK2, so the amounts are already tested.
Line **T1**: 1,000 m of PEHD DN110, chambers R1 to R10, one every 100 m. Client prices: laying 20 a metre, chamber 500 each. The subcontractor's price for laying is 12 a metre.

| # | What happens | Figures |
|---|---|---|
| 1 | Monday, no internet. The subcontractor picks « Pose », « jusqu'à R4 », 8 pipes of 6 m, and takes a photo | Declared **48 m**, from 0+352 to 0+400 |
| 2 | The phone's GPS, between the two ends of the work | About 44 m. Shown as help, never used as a quantity |
| 3 | In the evening the phone finds the internet and sends | One entry, « À vérifier » |
| 4 | The team leader stands there, sees the pipes, takes a photo: « Vu sur place » | Still 48 m, still no money |
| 5 | The conducteur accepts | 48 m of « Pose PEHD DN110 » accepted. Worth 48 × 20 = **960** for the client, 48 × 12 = **576** for the subcontractor, before tax |
| 6 | At the end of the month, T1 has 400 m laid and 2 chambers. HYDRA proposes the attachement; the client's engineer signs | 400 × 20 + 2 × 500 = **9,000** before tax |
| 7 | The gérant issues décompte n° 1 on 31 January. TVA is added; retention, advance and taxes are taken off | Net to receive **8,150.850** |
| 8 | The forecast. The law gives 53 days: 25 March. This client really takes 150 days | Expected on **30 June** |
| 9 | The subcontractor must be paid long before. HYDRA shows the lowest point of the account before the visa | The danger is seen four months early |

One entry of one minute fed four screens: the map, the attachement, the subcontractor's account, and the forecast.

## 4. Roles and routines

| Role | Daily | Weekly | Monthly |
|---|---|---|---|
| Subcontractor, team | Declare: step, place, metres, photo (one minute) | See what is accepted, refused, still waiting | See his attachement |
| Chef de chantier | « Vu sur place » or « À refaire » with a photo | See the holes: trench open and no pipe | — |
| Conducteur, chef de projet | Accept, several at once when nothing is wrong | See the strip: where the work stops | Propose the attachement |
| Topographe, ingénieur | — | — | Import or correct the line and its levels |
| Métreur | — | — | Check the attachement against the client's engineer |
| Gérant | At most three dangers | Progress and work not yet billed | Issue the décompte |
| Finance | — | Forecast | Record the money received |

The gérant may accept at any moment, before the team leader. The page then says « Accepté sans être vu sur place » and the team leader is told. *(proposed)*

## 5. Permissions

| Permission | Libellé FR | Default roles |
|---|---|---|
| `LINE_READ` | Voir les tracés et l'avancement | OWNER, DIRECTION, CHEF_PROJET, CONDUCTEUR, INGENIEUR, CHEF_CHANTIER |
| `LINE_WRITE` | Créer un tracé, ses tronçons, ses points, ses étapes | OWNER, CHEF_PROJET, INGENIEUR |
| `LINE_PRICE` | Relier une étape à un article | OWNER, CHEF_PROJET |
| `FIELD_CONFIRM` | Dire « Vu sur place » | OWNER, CHEF_PROJET, CONDUCTEUR, CHEF_CHANTIER |

Declaring stays `FIELD_CREATE`, accepting stays `FIELD_CHECK`. A person sees only the lines of their chantiers (`hydra_sees_project`).
Prices are never on a page of this module. A subcontractor sees only his own entries; his account waits for the owner (`52` H-11, H-14).

## 6. Records

Every table has `org_id`, row security, history (`hydra_enable_history`), `created_by`, `created_at`. Lengths are `numeric(10,2)` in metres, quantities `numeric(18,3)`.
A place on a line is a distance from its start, `pk`, in metres: 352.00 is written « 0+352 ».

| Table | Main columns | Rules |
|---|---|---|
| `lin_line` | project, `ouvrage_id`, code « T1 », name, length, status DRAFT / ACTIVE, version, archived_at | An ouvrage of type CONDUITE or ASSAINISSEMENT can hold several lines |
| `lin_vertex` | line, position, pk, lat, lng (both or none), ground level, pipe level (optional) | From the file. pk always grows. Without coordinates the strip still works |
| `lin_section` | line, name « S2 », pk_from, pk_to, attributes (diameter, trench width, soil, road) | Sections follow each other, without hole or overlap |
| `lin_point` | line, pk, code « R4 », kind REGARD / VANNE / VENTOUSE / VIDANGE / BRANCHEMENT / AUTRE, lat, lng | Code unique in the chantier. The id never changes: it carries the memory of the place |
| `lin_step` | project, code, name, order, measure METRE / POINT, `after_step_id`, proof asked | Copied from a template when the chantier starts; a later change of the template does not touch it |
| `lin_step_value` | step, section (or all), side CLIENT / SUB, `article_key` or `sub_contract_line_id`, **factor** | How much of the article one metre (or one point) gives. See LN4 |
| `lin_work` | `site_entry_id` (unique), line, step, pk_from, pk_to or point, declared metres, how it was measured (TUBES / RUBAN / TOPO), GPS metres, seen_by, seen_at, seen photo, accepted pk_from, pk_to, metres | The entry keeps the fact, this table keeps the place |
| `lin_quantity` | work, side, `article_key` or contract line, quantity | Calculated once, at the acceptance, then never edited |
| `lin_use` | quantity (unique), paper type DECOMPTE / SUB_ATTACHMENT, paper id | A quantity goes into one paper only |
| `lin_place` | record type and id (ticket, document, delivery, test…), line, pk_from, pk_to or point | Gives a place to a record of another module, without changing that module |

**No PostGIS at first.** A line has some hundreds of points; finding the nearest place is simple arithmetic in Java. PostGIS becomes useful only to search
many lines by area on the map, and it must exist on the chosen server.

### What changes in existing tables
- `site_entry` does not change. A WORK entry with a row in `lin_work` has a place; the others work as today.
- The view `site_work_done` gives, for an entry with a place, one row per CLIENT quantity of `lin_quantity`; for the others, the row of today. Its readers are
  `MarketQuery`, `SiteEntryQuery`, `SiteStateQuery` and `SiteListQuery`: their figures must not change for a chantier without a line (test first).
- An entry with a place may give several articles, and the present view has one row per entry. Check that no reader counts rows as entries.

## 7. Rules

- **LN1 — Three quantities, never mixed**: GPS (help), declared, accepted. Only the accepted one becomes a quantity of an article.
- **LN2 — The metres are measured, not calculated from the map.** The accepted metres come from pipes counted, a tape, or the topographer. `pk_from` and `pk_to` say
  where. When metres and place differ by more than 5 %, HYDRA says it.
- **LN3 — People speak in points, not in pk.** The team says « de R3 à R4 » or « jusqu'à R4 », and HYDRA writes 0+300 → 0+400. Without a line, the entry of today still exists.
- **LN4 — Factor.** Quantity of the article = accepted metres × factor. Examples:

  | Step | Article | Factor | 48 m give |
  |---|---|---|---|
  | Pose | Pose PEHD DN110 (ml) | 1 | 48 ml |
  | Terrassement, section S2, trench 0.80 × 1.50 m | Fouille en tranchée (m³) | 1.20 | 57.600 m³ |
  | Regard (point) | Regard (u) | 1 for each point | — |

  When a market pays one article by stages, the factors share it: pose 0.80 and pressure test 0.20. The total of the factors of an article above 1 is said for an
  article in metres. The trench width and depth come from the market or from the topographer, never from the phone.
- **LN5 — Never twice.** The same step on the same metres cannot be accepted twice: HYDRA shows the metres in common and proposes to cut them. « Travail refait » is
  possible with a reason, and gives 0 to the client; for the subcontractor a person decides.
- **LN6 — Order of the steps.** A step ahead of the step before it, at the same place (backfill without a pressure test), is said. It blocks only if the chantier asked for it.
- **LN7 — One paper only.** A quantity accepted and used in a décompte is not proposed again. If a draft is abandoned, its quantities are free again.
- **LN8 — The signed paper wins.** HYDRA proposes 400; if the client's engineer signs 390, 390 is typed with a reason. The 10 m missing stay visible as
  « accepté, non reconnu par le client ».
- **LN9 — Work not yet billed** = accepted × factor − quantities of the issued décomptes, per article, never below 0, with the date of the oldest entry. It feeds danger 2 of
  `8-VISION-REVIEWED.md` §5. The amount uses the price of the active bordereau and is shown only with `MARKET_READ`.
- **LN10 — A correction** follows R7: a new entry replaces the old one when it is accepted. If the old quantity is already in an issued paper, the difference goes to the next
  paper, negative if needed (MK5, ST5).
- **LN11 — A line in use does not move under its history.** Adding a vertex or a section is free. Changing the length after an acceptance needs a reason, keeps the points by their id,
  and shows the entries that no longer fit. Nothing is moved alone.
- **LN12 — No AI** (D160). Each message names its rule and shows the two figures compared.

## 8. Controls (shown, never blocking by default)

| Control | Rule | Message FR |
|---|---|---|
| Metres and place differ | LN2 | « 60 m déclarés entre 0+352 et 0+400, soit 48 m sur le tracé. Vérifiez. » |
| GPS far from the place | — | « Photo prise à 180 m du tronçon choisi (limite 30 m). » |
| Same metres twice | LN5, blocks the acceptance | « 12 m sont déjà acceptés entre 0+340 et 0+352. » |
| Step ahead | LN6 | « Remblai déclaré à R3–R4 : l'essai de pression n'y est pas encore accepté. » |
| Above the market | MK8 | « 1 050 ml acceptés sur 1 000 au marché : avenant à prévoir. » |
| Seen and accepted by the same person | R of `field` | « Vu et accepté par la même personne. » |
| Accepted long ago, not billed | LN9 | « 3 200 de travaux acceptés depuis plus de 45 jours, dans aucun décompte. » |

## 9. Screens

**Office**
1. **« Tracés »**, a tab of the page of the chantier: the shared list (code, ouvrage, length, % laid, % tested, accepted and not billed), filters, total, « Exporter Excel ».
2. **The strip** (`/traces/:id`): one row for each step, the distance from left to right, the chambers as marks. Grey = planned, hatched = declared, full = accepted, a ✓ = in an issued décompte.
   Colour always with a pattern or an icon. A tap on a part opens the place. It needs no map background and works for a line without coordinates.
3. **« Fiche du lieu »**: one place, newest first: photos by step, entries, tests, problems, deliveries, papers. It answers « what happened here? ».
4. **The map** (later): the same colours on a background map. Money is never drawn on it (MAP-08).

**Phone** (`hydra_v0`, after gate C)

| Screen | Taps | What the person sees |
|---|---|---|
| 1 Step | 1 | Pictures with one word: Tranchée, Lit, Pose, Essai, Remblai |
| 2 Place | 1 | The nearest place is proposed: « R3 → R4 ». « Autre lieu » opens the list |
| 3 Quantity | 1 to 3 | Number of pipes, or metres. The total is written large: « 8 × 6 = 48 m » |
| 4 Photo | 1 | Camera. Then « Envoyé » or « Gardé sur le téléphone » |

The phone keeps the lines, points and steps of its chantiers, so it can propose a place without internet. This list is a few hundred lines of text, not a map.

## 10. Excel and files

- **Import of a line**: Excel or CSV with « PK ; Latitude ; Longitude ; Cote TN ; Cote fil d'eau ; Code point ; Type ». Preview, errors by row, then confirm. Only PK is compulsory. KML and DXF
  come later, when a real file exists (`52` P-08). Coordinates in another system than GPS (Lambert, UTM) are refused with a clear message at first, never guessed.
- **Typing by hand**: length and chambers, for a paper plan. Ten chambers take a few minutes.
- **Export**: strip table (step, from, to, metres, date, state, who) and the quantities behind each line of an attachement, with the places.

## 11. Links to other modules

| Module | Reads or calls |
|---|---|
| `field` | Calls `line` when an entry with a place is accepted, in the same transaction. All or nothing |
| `market`, `subcontract` | Ask `line` for the quantities free until a date, to fill a draft. The person changes or removes each line. When issued, they tell `line` which were used |
| `ticket`, `document`, `stock` | Nothing changes. `line` keeps their place in `lin_place` and reads their title |
| `cash` | Reads décomptes from `market` (T65), never from `line` |
| `process` | « À vérifier » as today; « À voir sur place » is one new line for the team leader |

`line` never reads a price and never writes in the table of another module.

## 12. Steps (one branch each)

| # | Content | After | Tests that matter |
|---|---|---|---|
| L0 | Test on paper, two weeks (M0): the note of today's entry says « T1, R3 → R4, pose, 48 m ». No code | A site and a team leader | 8 entries of 10 are complete without a reminder |
| L1 | Line, sections, points, import, page | Gate C | Sections without hole; import errors by row; another company sees nothing |
| L2 | Steps, factors | L1 | LN4 with the table above; a later template change touches nothing |
| L3 | Place on an entry, « Vu sur place », acceptance, the strip | L2 | LN5 on overlaps; **the figures of a chantier without a line do not change** |
| L4 | Proposed attachement: client, then subcontractor | L3 | Décompte n° 1 gives 8,150.850 as MK2; a quantity is never in two papers |
| L5 | « Fiche du lieu », then the background map | L4 | Rights of each record are respected: a hidden ticket stays hidden |
| L6 | Phone: steps S0 to S8 of `terrain-mobile.md`, then the four screens of §9 | L4 | Aeroplane mode, app closed during sending: no loss, no double |
| L7 | Date slider, weekly plan, dangers by place | L5, L6 | — |

L3 and L4 touch `field`, `market` and `subcontract`: the account that works on the money code must be told first. Migration and decision numbers are taken when the code starts.

## 13. What `hydra_v0` gives and what it lacks

| It has | It becomes |
|---|---|
| Type work / problem / material | `site_entry.kind`: WORK and RECEPTION. A problem creates a ticket (TER-05) |
| Photo, voice, position, offline storage | The same. The voice is kept and never transcribed (D160) |
| Validation on site within 50 m, remote, or refusal with a photo | « Vu sur place », seen from far, « À refaire ». The distance is kept as information |
| Decision of the owner | Made in HYDRA, read by the phone |
| Statuses changed on the same record | New lines added, never overwritten (OFF-02) |
| **Missing**: login, step, line, points, article, metres | L6 |

## 14. Acceptance (owner, by hand)

1. Créer T1 : 1 000 m, regards R1 à R10. La bande apparaît, toute grise.
2. Saisir « Pose, jusqu'à R4, 8 tubes de 6 m » : 48 m hachurés de 0+352 à 0+400.
3. « Vu sur place », puis « Accepter » : la couleur devient pleine, l'article « Pose » augmente de 48.
4. Saisir de nouveau les mêmes mètres : HYDRA refuse et montre les mètres en commun.
5. Préparer le décompte : 400 ml et 2 regards sont proposés. Net : 8 150,850.
6. Changer 400 en 390 avec un motif : 10 m restent « non reconnus par le client ».
7. Un chantier sans tracé : rien n'a changé.

## 15. Open questions

| # | Question | Until answered |
|---|---|---|
| 1 | Do the plans arrive in Excel, KML, DXF or on paper? (`52` P-08) | Excel or by hand |
| 2 | Does the client pay the laying at once, or by stages (laying, test, backfill)? | At once: factor 1 on laying |
| 3 | Is the trench paid with the measured depth or the depth of the plan? | The depth of the market |
| 4 | Who signs the final measure with the client's engineer? | The métreur, else the chef de projet |
| 5 | Is « Vu sur place » compulsory before the acceptance? | No. Its absence is written |
| 6 | Do the teams really speak in chambers (« R3 à R4 »)? | Checked during L0 |
