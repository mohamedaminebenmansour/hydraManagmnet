# The fuel of a day sheet: our store or a station (T444)

Before T444 the sheet said the litres, not where they came from. The store said one thing, the sheets another, and nobody knew if it was the same fuel. Now one question, one confirmation.

## Rules
- **GD1 — Asked once.** When litres are typed on the sheet, one question for the whole sheet: « D'où vient le gasoil ? » « De notre dépôt » / « D'une station ». The last answer of the chantier is already chosen. Nobody answered yet: the form asks before it saves.
- **GD2 — The phone.** It writes no litres. It sends nothing about them, and what is written stays.
- **GD3 — Prepared, not written.** « De notre dépôt »: the litres wait for who moves the stock (`STOCK_MOVE`), in « À faire » and on top of « Sorties de matériel ». **Nothing leaves the stock before this person says yes.**
  It is a calculation (view `fuel_to_give`): litres of the sheet minus the litres already answered. A sheet changed from 170 to 200 asks for 30 more, never for 200.
- **GD4 — The yes.** The store that has fuel and the litres are already filled; the litres may be corrected. It writes a normal « Sortie » (T117). No fuel in stock: HYDRA says so.
- **GD5 — Never twice.** An exit of fuel written by hand the same day for the same chantier: « Est-ce le même gasoil ? ». Yes ties it to the sheet, no exit is added. The server refuses a second one that nobody called another.
  One exit answers for one sheet only. « Rien n'est sorti du dépôt » needs a reason and closes the question. An exit taken back opens the question again.
- **GD6 — A subcontractor.** Our machine lent to him: its litres are already on his account by the loan (QA-8), so the exit has no name on it. **His own** machine filled by us: one more line, the exit is in his name and reaches his account like any material. Each litre is there once.
- **GD7 — A station.** It empties no store: « Gasoil » (GL8) no longer expects these litres from the store. Three tickets at most may be joined, seen with the sheet. **The ticket writes no expense**: the money is the ticket of the cash box, written there once.

## Chosen
- One answer for a sheet, not for each machine: the order says « ask once ». Two sources on one day: the larger one is said, the difference shows on « Gasoil ».
- His own machine filled at a station: HYDRA does not put it on his account, nobody knows who paid. Who paid for him writes the payment « pour lui ».
- Sheets of before T444 say nothing: no exit is prepared for the past.

## Where
Back: `field/SheetFuel`, `stock/FuelExitQuery`, `FuelExitService`, `FuelExitController`, V251 (`fuel_exit`, `fuel_paper`, `site_day.fuel_from`). Front: `features/field/day-fuel.component.ts`, `features/stock/exit/fuel-to-confirm.component.ts`. Tests: `FuelFromStoreTest`, `site-day.spec.ts`, `fuel-to-confirm.spec.ts`.

`GET /api/stock/fuel-exits`, `GET /api/stock/fuel-exits/start`, `POST /api/stock/fuel-exits` (`STOCK_MOVE`) · `POST /api/site-days/{id}/fuel-ticket` (who may change the sheet) · `GET /api/site-days/fuel-tickets/{id}` (`SITE_DAY_READ`).
