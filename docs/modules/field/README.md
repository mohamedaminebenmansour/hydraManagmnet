# Module « Saisies de terrain » (`field`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Deliveries, work done and cash vouchers seen on site, with photos, checked once by the office.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/field/` |
| Screens | `frontend/src/app/features/field/` |
| Pages | `/terrain`, `/ma-caisse` (T68, tab of « Accueil » for who holds a box) |
| API | `/api/field-entries`, `/api/my-cash-boxes` |
| Tables | `site_entry`, `site_media` |
| Permissions | `FIELD_CHECK`, `FIELD_CREATE` |
| Tests | `backend/src/test/java/tn/hydra/field/` |

## 3. Rules not to break
- An entry changes nothing alone; only the office decision creates a stock move or a payment.
- An entry is decided once and never deleted.
- « Mes tickets, mon avance » (T56) asks its numbers to the list of `/terrain`; never a second count of tickets.
- The button « Bon de caisse » of the home page (T67) opens the form of `/terrain` (`nouveau=CASH`); never a second form.
- « Ma caisse » (T68) shows the boxes held by the person who asks, whatever other right they have; the lines added up are the balance.
- A « Bon de caisse » inside a relevé being prepared is decided by the relevé only (`cash/batch/`, CB11); the entry page links to it.

## 4. Read next, in this order
1. `docs/modules/saisies-terrain.md` — the full spec, rules R1–R8, D148
2. `docs/modules/terrain-mobile.md` — phone app, frozen until money V1 works (D123)
3. `docs/modules/field/mes-tickets.md` — « Mes tickets, mon avance » of the home page, rules MA1–MA6, D195
4. `docs/modules/field/ma-caisse.md` — « Ma caisse », rules MC1–MC10, D198, D224

## 5. State and next step
Automatic test for accepting a cash voucher. Phone app: step M0 (`37` §6).
