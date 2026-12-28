# Access matrix — who sees what, and how it is proven

> **Status 18/12/2026: done by T16 (D151), migration V78.** Left for later: SE-03, SE-04, SE-06 and « Voir comme… ».
> Model of roles, scopes and packs: `docs/product/ROLES-AND-ACCESS.md`. Isolation between companies: `DB-ROLES.md`.

## 1. The rule: five doors, one right

Hiding a menu entry protects nothing: the address can be typed. The same right must close five doors.

| Door | Where |
|---|---|
| 1. Menu | `*.manifest.ts` |
| 2. Page | `permGuard` in the routes. Refused: « Cette page n'est pas dans vos droits », with the name of the gérant (T320, `RightsGivers`); a false address says « Cette page n'existe pas » |
| 3. API | `@PreAuthorize` |
| 4. Rows | `hydra_sees_project`, then isolation per company |
| 5. Columns and files | Prices, bank accounts; `folder_access` |

- **AC-01** Doors 1 and 2 ask for the same permission; a test compares them, and a route without a permission fails it. One table for both
  (`core/navigation.ts`) comes with the new menu (T18).
- **AC-02** Refused by default: a new endpoint, route or folder gives nothing until a right is written.
- **AC-03** The server never sends what the person may not see. It does not send it « hidden ».
- **AC-04** A check is on a permission, never on a role name (BE-12).
- **AC-05** A wrong address answers 404; an object of another company answers the same as an object that does not exist.

## 2. Right tested → test name

Migration V78 and step S0 (T16) apply §3 and the rules SE-01, SE-02, SE-05. The review of 18/12/2026 is closed by these tests.

| Rule | Test |
|---|---|
| Each default role opens its modules and nothing else (§3) | `AccessMatrixTest.eachRole_opensItsPlaces_andNothingElse` |
| A copied role with « Chantiers affectés » never reads another chantier, on any address | `RoleScopeTest` |
| Each default role receives only its folders | `AccessMatrixTest.eachRole_seesOnlyItsFolders` |
| The folder of the client's prices, and the choice of each company on its folders (D247) | `FolderDefaultsTest` |
| The sub-folders of each work, accepted by the gérant of a company already there (D352) | `FolderEditionTest` |
| A member opens the team of the chantier; another chantier is unknown | `AccessMatrixTest.aMemberOpensTheTeamOfTheChantier_andAnotherChantierIsUnknown` |
| Order to receive: no price, no draft, no history | `AccessMatrixTest.whoReceivesGoods_seesTheOrderToReceive_withoutPrice_andNoDraft` |
| A payment form offers the accounts by name, without balance or bank details | `AccessMatrixTest.whoPreparesAPayment_choosesTheBankByName_withoutItsDetails` |
| The holder of a box sees it | `AccessMatrixTest.theHolderOfABox_seesIt_evenWithoutTheBankRight` |
| « Ma caisse » gives the boxes held by the person, nothing else | `MyBoxTest.anotherBoxDoesNotExist_alsoForWhoMayReadIt` |
| An approval is read by who takes part in it, or who may see its subject | `AccessMatrixTest.anApproval_isReadByWhoTakesPart_notByEveryMemberOfTheChantier` |
| Session: new number at login, time limits | `AccessMatrixTest.theSessionNumberChangesAtLogin_andEndsSoonerForMoneyRights` |
| A wrong address answers 404 | `AccessMatrixTest.aWrongAddress_isA404` |
| Every page has a right, the same as its menu entry | `frontend/src/app/app.routes.spec.ts` |
| Role × chantier | `RoleMatrixTest` |
| Every endpoint has a permission | `EndpointPermissionTest` |

Where the rules are: `hydra_sees_money` (a movement), `hydra_sees_pot` (a box or an account), `hydra_sees_process` (an approval),
`hydra_sees_project_any` (a chantier, several rights), `PurchaseOrderAccess` (an order without its prices), `SessionRules`.
A new list of money uses `hydra_sees_money`; it does not write the rule again.

Rule for everyone: an open security gap is never described in a commit, a pull request or a document of this repository.

## 3. Rights of the default roles

Permissions added by V78: `PURCHASE_READ`, `PURCHASE_WRITE`, `INVOICE_READ`, `INVOICE_WRITE`, `BANK_READ` (bank accounts, their
balance, company total). `STOCK_VIEW` and `STOCK_MOVE` then mean stock only.

| Default role | Chantiers | Orders | Invoices | Stock | Cash boxes | Banks | Changed by V78 |
|---|---|---|---|---|---|---|---|
| Gérant | all | write | write | write | all | yes | — |
| Direction | all | read | read | read | read | yes | + `CASH_READ`: they close the month but cannot open the cash boxes |
| Finance | all, read | read | write | no | all | yes | − stock |
| Comptable externe | all, read | read | read | no | read | yes | − stock |
| Achats | all, read | write | write | write | no | no | − cash: the one who buys does not also ask for the payment |
| Chef de projet | theirs | write | read | write | theirs | no | − banks |
| Conducteur | theirs | read | no | write | theirs | no | − invoices, − banks, − writing orders |
| Bureau | all | read | no | no | no | no | − invoices, − cash, − stock |
| Chef de chantier | theirs | to receive, **no price** | no | write | own box | no | − invoices, − prices |
| Chef d'équipe (V151) | theirs | no | no | no | own box | no | new: sheet of the day, entries, papers, problems; **no price**, no document folder |
| Mécanicien (V164) | all | no | no | no | no | no | new: machines and breakdowns, papers, needs, problems; **no price** |
| Ingénieur, HSE, contrôle documentaire | theirs | no | no | no | no | no | − orders, − invoices, − stock |
| QA | theirs | no | no | no | no | no | same, − cash |
| Sous-traitant | shared documents | no | no | no | no | no | — |
| Magasinier (V125) | theirs | to receive, no price | no | write, articles | no | no | new |
| Métreur (V125) | theirs | no | no | no | no | no | new |

**DP-23 (24/12/2026)**: « Sous-traitant » reads the quantities planned in the bordereau, never who works on the chantier: no team, hours or quantity done by others, and only
their own line in the member list. `OutsiderSeesNobodyElseTest` opens every address without another id that this role can read; a new one is tried without changing the test.

`STOP_DECLARE` (V122, T94): say that the site is stopped, with a photo, and see the stops of one's chantiers, without any amount. Gérant, chef de projet, conducteur, chef de chantier, ingénieur. Proof: column « stops » of
`AccessMatrixTest`. Asking the client and recording the answer need `MARKET_WRITE`.

`TEST_NOTE` (V135, T123): note a test on the site with its photo, and see those of one's chantiers. Chef de projet, conducteur, chef de chantier, ingénieur, métreur, QA, gérant, and every role with `QUALITY_WRITE`. It becomes a report only when a person with
`QUALITY_WRITE`, `FIELD_CHECK` or `MARKET_WRITE` accepts it. Proof: `SiteTestTest`.

`EXTRA_WRITE` (V134, T122): write down a work that is not in the contract, with its photo, and see those of one's chantiers, without any amount. Gérant, chef de projet, conducteur, chef de chantier, ingénieur, métreur.
Its price and the request to the client need `MARKET_WRITE`, the amounts `CLIENT_PRICE_READ`. Proof: `ExtraWorkTest`.

`LETTER_READ`, `LETTER_WRITE` (V123, T95): the register of letters of one's chantiers. Writing: Gérant, chef de projet, conducteur, bureau, contrôle documentaire. Reading only: direction, finance, ingénieur. Proof: `LetterTest`.

Money to claim (V124, T104): no new permission; finance also receives `LETTER_WRITE` (it writes the letter of its claim). Reading with `MARKET_READ`; asking with `MARKET_WRITE` or `CASH_DRAFT`; limits and interest rates with `ORG_SETTINGS`. Proof: `ClaimTest`.

Every job can work (V125, V126, T110 to T113, T59). Proof: `JobRightsTest`, `SiteDayTest`.
- `CLIENT_PRICE_READ`: prices of the bordereau and amount of the market. Gérant, direction, finance, comptable externe, chef de projet, conducteur, bureau, métreur, and each role made by a company that
  had `MARKET_READ` or `PROJECT_WRITE`. `ProjectService`, the bordereau and the article pages leave the price out for the others.
- `STOCK_CONFIRM` (V160, T143, D285): confirms a delivery that the subcontractor signed alone. Gérant, chef de projet, conducteur, chef de chantier; not the storekeeper. Not the person who typed it when another can. Proof: `TrueDeliveryTest`.
- `ITEM_WRITE` (T136, D259): creates, corrects and imports articles. Gérant, achat, and each role made by a company that had `STOCK_ADMIN`.
- `PAPER_SEND` (V147, T148, D268): hands in the photo of a paper and reads what it became, never an amount. Each role that has `FIELD_CREATE`, and direction, QA, HSE, document control; not the outside accountant nor the subcontractor. An invoice paper is decided with `INVOICE_WRITE`, a delivery paper with `STOCK_MOVE`. Proof: `PaperToInvoiceTest`.
- `QUALITY_WRITE`: tests of quality, page `/essais`. Gérant, QA. `SITE_DAY_READ`: sheets of the day. Who has `FIELD_CREATE` or `FIELD_CHECK`, and direction, QA, HSE.
- `MACHINE_READ`: machines and « En panne »; who has `SITE_DAY_READ`, and the mechanic. `MACHINE_REPAIR`: gérant, conducteur, chef de chantier, mécanicien (T171).
- `VOICE_LISTEN`: hears the messages of the chantiers and makes a request or a problem of them; at the start, who has `FIELD_CHECK`, and Bureau, Achat, Magasin, Chef de chantier (T176). « Qui écoute ? » is changed by the gérant or `ORG_SETTINGS`, and by the chef de projet for a chantier of theirs.
- `TICKET_WRITE` for chef de chantier, QA, HSE; `TICKET_READ` and `STOP_DECLARE` for HSE; `CTL_READ` for finance.
- Two more default roles: **Magasinier** (`MAGASIN`: stock and its places, chooses the articles without creating them (T136), deliveries, problems; no price, no money) and **Métreur** (`METREUR`: bordereau with prices, décompte and attachement in
  draft, check of the entries; never issues a bill, no cash, no bank).

- « Own box »: the rule exists (`hydra_sees_pot`), but the cash pages still ask for `CASH_READ`. The holder reads the own
  box, and only that one, on « Ma caisse » (T68, `/api/my-cash-boxes`, right `FIELD_CREATE`). A conducteur or chef de projet who holds the central box already sees it.
- « No price »: the server leaves the price fields of the order out of its answer for a person without `PURCHASE_READ`.
  The stock tables hold quantities only.
- In a company of two people, one person holds several roles and gets the sum. The small office is not blocked.
- Roles created by a company: they receive the new purchase and invoice rights only if they already had `CASH_READ` or
  `STOCK_MOVE`. « Journal » lists the roles that changed (`ROLE_RIGHTS_SPLIT`).
- After the update, everyone signs in again.

### Folders (`folder_access`, existing defaults in `FolderAccessService.MATRIX`)
| Folder | Read before V78 | Added by V78 |
|---|---|---|
| 01 Administratif | Gérant, direction, chef de projet, contrôle documentaire | Bureau |
| 02 Technique | Gérant, chef de projet, ingénieur, conducteur, QA, contrôle documentaire | — (V125: métreur) |
| 03 Exécution | Gérant, chef de projet, conducteur, chef de chantier, ingénieur | Bureau (V125: métreur, magasinier) |
| 04 Qualité | Gérant, chef de projet, QA, contrôle documentaire | — |
| 05 Achats | Gérant, achats, finance, chef de projet | Comptable externe |
| 06 Finance | Gérant, direction, finance | Comptable externe |
| 07 HSE | Gérant, chef de projet, conducteur, HSE | Chef de chantier |
| 08 SST | Gérant | HSE, chef de projet, conducteur |

A folder the person cannot read is not sent, not even its name. A search result follows the same rule.

## 4. Session and login

| Rule | Content |
|---|---|
| SE-01 | New session number at each login and after a password change |
| SE-02 | End after **1 hour** without activity for a person holding a money or administration right, 12 hours for the others; 12 hours in all |
| SE-03 | The password is asked again before: approving a RIB, changing rights, reopening a month |
| SE-04 | Second factor (code of an application) for the gérant, finance and administrators, **before real data** |
| SE-05 | Headers of the site: `Content-Security-Policy` (first in « report only »), `frame-ancestors 'none'`, `nosniff`, HTTPS kept |
| SE-06 | « Personnes et accès » shows the last login and lets the gérant close a session at once |

S0 does SE-01, SE-02 and SE-05. SE-03, SE-04 and SE-06 come with the step « Réglages », or earlier if real data arrives first.

OWASP gives shorter limits (2 to 5 minutes for sensitive applications, 15 to 30 for the others). One hour is our compromise for an
office that types all day; SE-03 covers the sensitive acts.

## 5. The test that keeps it true

`AccessMatrixTest`: each default role signs in on the real server, calls one list or object per module, and the answers are compared with
**a table in the test** equal to §3: open or refused, rows of another chantier absent, prices absent, folders present or absent.
A new module adds its column in the same branch. On the front: every route has a permission, and the menu is the one of `FRONT-V2.md` §3.
Existing and kept: `EndpointPermissionTest` (an endpoint without a permission fails), isolation between companies.

« **Voir comme…** » (gérant, read only) lets a person check the same thing without a second account.

## 6. Sources
- OWASP, broken access control, first risk of 2025: https://owasp.org/Top10/2025/A01_2025-Broken_Access_Control/
- OWASP, authorization (least right, refuse by default, check each request, never trust the screen): https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html
- OWASP, sessions (new number after login, limits): https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html
