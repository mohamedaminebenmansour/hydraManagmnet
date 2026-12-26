# La mauvaise personne (T188)

Read it before you add an address, a table, an Excel import or an export. Decision D295.

**Why.** HYDRA had a test for each door somebody thought of. An address made tomorrow had none. Now the server is asked for its own addresses, and each one is tried by the wrong person.
**This does not replace a security check by an outside person.** That check is needed before the tenth company.

## Rules

| Nb | Rule | Where | Test |
|---|---|---|---|
| MP1 | Every address of the server is tried, without a list to keep: a new one is found alone. Without sign-in: 401 (403 for the phone, which has no session). Eight addresses are open: sign-in, forgotten password, rules of the password. | `Addresses`, `SecurityConfig` | `WrongPersonTest.withoutSignIn_nothingOpens` |
| MP2 | `doors.txt` says which of the 18 ready roles pass the door of each address. A role that gains or loses a door breaks the test, and the change is read in the review. | `backend/src/test/resources/wrong-person/doors.txt` | `eachReadyRole_opensOnlyItsDoors` |
| MP3 | An address that names a chantier asks for the permission **and this chantier**, in one place. The chantier of somebody else is « introuvable » (404), never « interdit ». | `SiteDoor` | `anotherChantier_readsNothing_changesNothing` |
| MP4 | The gérant of another company, who knows every id, reads nothing, changes nothing, and cannot tie a record of his to one of the other company. The code refuses alone: these tests connect as the owner of the database, where the wall between companies does not work. | the module | `anotherCompany_readsNothing_changesNothing`, `anotherCompany_isNeverTied` |
| MP5 | The tables and the views keep the second wall: row security forced on every table, `security_invoker` on every view. | migrations | `TenantIsolationTest` |
| MP6 | An Excel somebody gives is opened by `ExcelFile` only. Its size once opened is counted first: over 25 MB of text (about 80 000 lines), it is refused with the reason. | `ExcelFile` | `ExcelFileTest` |
| MP7 | In a CSV, a word that begins with `=`, `+`, `-` or `@` gets an apostrophe: Excel would run it. A number stays a number. In our `.xlsx` files a word is always a word, so nothing is added there. | `CashController.csv`, `shared/csv-cell.ts` | `ExportedWordsTest`, `csv-cell.spec.ts` |
| MP8 | Two people decide the same payment at the same second: one wins, the other reads who did it. | `DecisionQuery` | `DecisionOnceTest`, `PayCircuitTest` |

## What the test asks when you add something

- **A new address with a new `{part}`**: say in `wrong-person/ids.txt` which table it is.
- **A new address, or a right that changes**: `doors.txt` is different. Read the difference; if it is wanted, copy the file the test wrote.
- **A new table**: `OneOfEach` writes one record in it alone. When the table has a rule it cannot guess, add one line in `OneOfEach.SAID`.
- **An address of the whole company** (a setting, the machines, the tax): a line in `company-wide.txt` with the reason. It is a decision of the owner, not a way to make the test green.

## Faults found

| Fault | Corrected |
|---|---|
| With `PROJECT_WRITE`, a chef de projet could make and activate a version of the bordereau, stop an article, or delete an ouvrage on a chantier where he does not work | MP3, `SiteDoor` |
| A version of the bordereau could be tied to a document of another company or another chantier | the document must be in a folder of this chantier |
| A line typed in the bank forecast for another chantier could be changed or removed | only who sees the chantier; its id is no longer sent |
| The holder of the cash box of another chantier could be changed | the box must be seen |
| « À faire » showed the cash gap of a chantier the person does not see | same rule as the page of the gap |
| The relevé de caisse of a company without an office box ended in « Erreur technique » | nothing is proposed, the page opens |
| A page that sends no file where one is expected got « Erreur technique » | 415 with a sentence |
| A bon whose invoice has no amount yet could not be printed | « à compléter » |
| A small Excel that becomes hundreds of MB stopped the server for everybody | MP6 |
| A label « =… » was run as a formula in four CSV exports | MP7 |
| The tests did not use two settings of the real server (one connection by call, files up to 50 MB) | said in `application.properties` of the tests |

## Choices

- A person with a role of the whole company (`ALL`) passes the door of every chantier: it is what this scope means (D133).
- The limit of MP6 is fixed in the code: it protects the server, it is not a wish of a company.
- **T80** (the list held by the owner) is not here: it waits for the list.

## Not tried

- The addresses of the phone with a stolen key: `PhoneSignInTest` covers a key that was stopped.
- Many wrong tries from many places at once, and the network around the server: the outside check.
- Nine records cannot be opened even by their owner in `WrongPersonTest` (`CANNOT_OPEN`: a table has one record there, so it cannot be both a cash box and a bank account). Their own module tests them.
