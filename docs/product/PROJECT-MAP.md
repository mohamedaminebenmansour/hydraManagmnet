# Carte du projet — the project's memory on a map

Idea (owner, 2026-12-11): WhatsApp has the data but it is lost in the messages. HYDRA keeps
**everything that happened on a project on one map**: work, photos, problems, tests,
deliveries, people, history. Click a place → see its whole story.

## 1. Principle: every record has a place
Every capture from site (`PROGRESS-AND-METRE.md`), ticket, test, delivery, bon, document can
carry a position (GPS point, PK on a tracé, or the ouvrage it belongs to). The map is not a
separate module: it is **a view** of all records (`VIEWS-RULES.md` « Carte »). Nothing is typed
twice for the map.

## 2. Layers (each can be switched on/off, icon + word)
| Layer | Shows | Look |
|-------|-------|------|
| Tracés | Planned lines with PK marks | Grey line, PK labels every 100 m |
| Avancement | Each step along the line, coloured by step | Coloured bands (trench, pipe, test, backfill, road) — legend with icons |
| Ouvrages | Réservoirs, stations, brise-charges, regards, vannes, branchements | Pictogram + % ring |
| Photos | Every site photo | Thumbnails, grouped when close (cluster with count) |
| Problèmes / réserves | Open tickets | 🔴 pin, size by age; closed = grey (history only) |
| Essais | Pressure tests, compactage, béton | ✔ green / ✖ red |
| Blocages | Zones where work is blocked, with the counter of days | Hatched red segment |
| Livraisons / stock | Where materials were delivered or stored | 📦 |
| Équipes | Where each team / sous-traitant worked today | Avatar of the team |
| Réseaux existants | Concessionnaires (STEG, Tunisie Télécom, SONEDE network…) imported from plans | Thin coloured lines, ⚠ when trench is near |
| Fond de carte | Plan, satellite, client plan (image or DXF overlay) | Switch top-right |

## 3. History: the time slider
- A slider at the bottom: drag it to any date → the map shows the state **at that date**
  (progress bands, open problems, photos taken until then).
- ▶ « Lecture »: plays the project from start to today (progress moving along the line) —
  useful for the client meeting and for claims.
- Compare two dates side by side (« Avant / Après »).

## 4. « Fiche du lieu » — click anywhere
Click a point or a PK → side panel with **everything about that place**, newest first:
- every photo of every step at that PK (before/after strip), with who, when, GPS accuracy;
- declarations and validations (estimée / déclarée / validée), attachement and décompte where
  it was paid;
- tests and PVs; problems and their resolution; deliveries; voice notes (playable);
- documents linked to that ouvrage (plans, visas).
One click « Partager » → WhatsApp link to this fiche (login required to open).

## 5. Filters and search
- Filters like the grid: by step, by team / sous-traitant, by date range, by status,
  « seulement mes chantiers ».
- Search box: « PK 1+250 », a ouvrage name, a ticket number, a sous-traitant.
- « Ce qui a changé depuis ma dernière visite » (new photos/problems highlighted) —
  the WhatsApp « unread » idea, but organised.

## 6. Per role
| Role | Default layers | Main use |
|------|----------------|----------|
| Gérant | Ouvrages %, problems, blocages | All projects on one national map, traffic lights |
| Conducteur | Avancement, équipes, problems, livraisons | Plan tomorrow, see stoppages |
| Chef de chantier | His tracé, photos, problems | Capture and check his front |
| Métreur | Avancement validé, attachement ranges | Prove quantities with photos per PK |
| Sous-traitant | His lots only, his declarations and their status | See what is validated, what is refused and where |
| Client (later, read-only link) | Avancement, essais | Transparent progress |

## 7. Export
- As-built (récolement) export: KML / GeoJSON / DXF of executed lines and points with PK, dates,
  tests — the base of the dossier de récolement.
- PDF map with legend for reports.

## 8. Technical notes (for the general plan)
- PostGIS in PostgreSQL (geometry columns, spatial indexes GiST, `ST_LineLocatePoint` for PK).
- Frontend: MapLibre GL or Leaflet; vector tiles; clustering; **offline tiles** of the project
  area for Mode Terrain.
- History = query by date on append-only records (`created_at`, validations), no copies.
- Big projects: load by visible area (bbox) and zoom level; photos as thumbnails first.

## 9. Open questions
1. Base maps: OpenStreetMap / satellite provider allowed and affordable in Tunisia?
2. Do clients give network plans of concessionnaires in digital form?
3. Should the client see a read-only map? (strong selling point, but sensitive)

## Sources (read 2026-12-11)
- ArcGIS Field Maps (offline maps, field capture, utility network): https://www.esri.com/en-us/arcgis/products/arcgis-field-maps
- Field Maps for water network management: https://www.esri.com/en-us/industries/blog/articles/taking-network-management-to-the-field-with-arcgis-field-maps-and-arcgis-utility-network
- Wilmington: contractors add as-built data to the city's maps: https://www.esri.com/en-us/lg/industry/water/stories/city-of-wilmington-department-of-public-works-case-study
- Fulcrum field data for water utilities: https://www.fulcrumapp.com/lps/water-utility-field-data/
- MapMyProject, chainage zones and work front on the map: https://saffronconsulting.net/mapmyproject/home
