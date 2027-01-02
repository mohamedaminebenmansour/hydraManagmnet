# Spec — « Ma caisse », for a person who holds a cash box (T68)

> Decision **D198** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Design study of December 2026 (`docs/product/design-study-2026-12/2-ROLES.md`). The owner delegated the
> choices of these steps: each one is the recommended option, written here so the owner can change it.

## 1. Purpose
The holder of a box answers for its money, but the cash pages ask for `CASH_READ`, which a site manager does not have. The home page says what is left (T56), not why.
« Ma caisse » shows the box and each line that made its balance. Since T99 (**D224**) the holder also does his part there: receive, count, sign, explain.
Click budget (DS-03): 1 to read, 2 to receive money (open the line of « Accueil », « J'ai tout reçu »).

## 2. Rules
- **MC1 — Mine only.** A box is shown when the person holds it **and** `hydra_sees_pot` says yes. The right to read other boxes gives nothing here: the gérant who holds no
  box has an empty page. A box given to somebody else leaves the page at once. Another box answers 404.
- **MC2 — One balance.** « Reste à justifier » and « tickets envoyés » come from the query of the home page (`MyTicketsQuery.boxes`). All the lines added up give the balance.
- **MC2b — The drawer first (T451).** The first amount is what must be in the drawer: the balance less the tickets sent and not yet checked (`inDrawer`, SQL `hydra_box_waiting`). When the holder paid with his own
  money, that amount is 0 and « vous avez avancé » says how much (`ownMoney`). A count expects the same amount, and keeps what waited that day (`cash_count.waiting_amount`, V253).
- **MC3 — Count first (D154).** While the holder must count the box: no amount, no line, not even their number.
- **MC4 — The other account is not named.** A transfer says « Argent reçu » or « Argent rendu ou envoyé », without its label.
- **MC5 — My ticket.** A line that comes from my ticket opens it, with its photo.
- **MC6 — In the menu of the holder only** (`holdsCashBox` of `/api/auth/me`, `boxHolderOnly` in the manifest). This is a comfort; MC1 is the rule.
- **MC7 — Receive.** The holder confirms money sent to his box: all of it, or the amount that really arrived. What is missing opens a gap that the gérant decides.
- **MC8 — Count.** The holder counts his box, by notes and coins or by its total. The expected amount is shown after the count (D154). While the box must be counted first, money on its
  way is announced without its amount, and it is confirmed after the count.
- **MC9 — Sign and explain.** The holder signs a count made by somebody else, or says why not. He explains a gap of his box; he never decides it.
- **MC10 — Nothing else.** MC7 to MC9 act on a box the person holds now. Another box, or a thing of another box asked through his own, answers 404. The rules and the audit are those of the
  cash pages (`TransitService`, `CashCountService`, `CashGapService`). The cash pages stay closed without `CASH_READ`.

## 3. API and tests
`GET /api/my-cash-boxes`, `GET /api/my-cash-boxes/{id}/lines?page=` (20 per page), right `FIELD_CREATE`.
`GET /{id}/todo`, `POST /{id}/arrivals/{movementId}/receive`, `POST /{id}/counts`, `POST /{id}/counts/{countId}/sign`, `POST /{id}/gaps/{gapId}/explain` (T99). No table, no new right, no migration.
Tests: `field/MyBoxTest`, `field/MyBoxDeskTest`, `my-box.spec.ts`, `shell-box.spec.ts`.

## 4. Not in this step
- A person who gave his box to somebody else signs or explains what is left with the office.
- No filter, no Excel: the page is for a phone on site (`DESIGN-RULES.md` §2). The office has both on « Caisses ».
- The menu of five pages of the site manager: see T67 in `TASKS.md`.
