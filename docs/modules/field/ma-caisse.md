# Spec — « Ma caisse », for a person who holds a cash box (T68)

> Decision **D198** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Design study of December 2026 (`docs/product/design-study-2026-12/2-ROLES.md`). The owner delegated the
> choices of these steps: each one is the recommended option, written here so the owner can change it.

## 1. Purpose
The holder of a box answers for its money, but the cash pages ask for `CASH_READ`, which a site manager does not have. The home page says what is left (T56), not why.
« Ma caisse » shows the box and each line that made its balance. It only reads. Click budget (DS-03): 1, the second tab of « Accueil ».

## 2. Rules
- **MC1 — Mine only.** A box is shown when the person holds it **and** `hydra_sees_pot` says yes. The right to read other boxes gives nothing here: the gérant who holds no
  box has an empty page. A box given to somebody else leaves the page at once. Another box answers 404.
- **MC2 — One balance.** « Reste à justifier » and « tickets envoyés » come from the query of the home page (`MyTicketsQuery.boxes`). All the lines added up give the balance.
- **MC3 — Count first (D154).** While the holder must count the box: no amount, no line, not even their number.
- **MC4 — The other account is not named.** A transfer says « Argent reçu » or « Argent rendu ou envoyé », without its label.
- **MC5 — My ticket.** A line that comes from my ticket opens it, with its photo.
- **MC6 — In the menu of the holder only** (`holdsCashBox` of `/api/auth/me`, `boxHolderOnly` in the manifest). This is a comfort; MC1 is the rule.

## 3. API and tests
`GET /api/my-cash-boxes`, `GET /api/my-cash-boxes/{id}/lines?page=` (20 per page), right `FIELD_CREATE`. No table, no new right, no migration.
Tests: `field/MyBoxTest`, `my-box.spec.ts`, `shell-box.spec.ts`.

## 4. Not in this step
- « Reçu » and the count stay behind `CASH_READ`, as before: opening them to every holder gives a new right, which the owner decides.
- No filter, no Excel: the page is for a phone on site (`DESIGN-RULES.md` §2). The office has both on « Caisses ».
- The menu of five pages of the site manager: see T67 in `TASKS.md`.
