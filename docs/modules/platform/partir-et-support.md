# The company leaves with its data, and the support comes in only when invited (T201, D311)

**A company trusts HYDRA more easily when it can leave.** And a company calls the support more easily when it opens the door itself, for some hours, and sees what was read.
Nothing is deleted in this step. Two tabs of « Entreprise », for the gérant only: « Mes données » and « Support ».

## The two questions
| Screen | Its one question | What makes it easy |
|---|---|---|
| Entreprise > Mes données | Voulez-vous tout emporter ? | The button says what it gives: « Télécharger tout : 4 812 lignes et 37 fichiers ». Below: what is inside, by theme, and the earlier downloads |
| Entreprise > Support | Pour combien d'heures ouvrez-vous la porte ? | Three answers, each with a starting value: how long (4 hours), what they see (a role), why. The button says the end: « Ouvrir jusqu'à 18:20 » |
| `/support` (the person of the support, no account) | Quel code vous a donné le gérant ? | A code and a name, nothing else |

## Rules: the data
| Rule | What HYDRA does |
|---|---|
| PA1 | Only the gérant (the owner of the company), with the password typed again. Not a right that can be given: a person with every setting is refused. Five wrong passwords wait 15 minutes, as at the sign-in |
| PA2 | Every table of the database is in `takeout/lists.txt`: in which workbook and sheet, or why it is not taken. A new table breaks the build until somebody says where it goes (`TakeoutListsTest`) |
| PA3 | Not taken, on purpose: passwords, codes, keys of phones and browsers, open sign-ins, and the lists of the software that are the same for everybody. LISEZ-MOI.txt says it |
| PA4 | One ZIP: `LISEZ-MOI.txt`, ten Excel workbooks (one sheet for each list, French titles, names instead of numbers, the technical numbers last), and `fichiers/` with every scan, photo, sound and the logo. `fichiers/liste.xlsx` says which file belongs to what |
| PA5 | Everything is read at one moment: what somebody writes during the download is not half inside |
| PA6 | A file that the storage no longer has does not stop the download: it is counted and named in LISEZ-MOI.txt |
| PA7 | The ZIP is made while it is sent, and never kept on the server. The way to it is open ten minutes, for the person who asked |
| PA8 | One download at a time in a company. The same request sent twice is one request |
| PA9 | The history says who took the data, when, how many lines and files. All the owners see the list of the downloads |
| PA10 | A text too long for an Excel cell (32 767 signs) goes whole into `textes/`, and the cell says where. A list too long for a sheet goes on in the next one |
| PA11 | A voice marked « Message privé » stays out: nobody hears it before the gérant puts it back (SK1 of `../field/sons-gardes.md`). LISEZ-MOI.txt says how many there are. Found and corrected in the review of 26/12/2026 |

## Rules: the support
| Rule | What HYDRA does |
|---|---|
| PS1 | Only the gérant opens. 2, 4, 8 or 24 hours, never more. One open access at a time |
| PS2 | The support sees what a role sees (Finance, Chef de chantier…), never more; for a role of the chantier, one chantier |
| PS3 | HYDRA gives a code of 12 signs, shown once, kept as a print only. It works until the end, and only with a name |
| PS4 | The support reads and changes nothing: every other act is refused by the server, whatever the role. Files, photos, sounds and exports are refused too |
| PS5 | The gérant sees who came in, when, and which pages were read, while it happens and after |
| PS6 | At the hour, the door is closed: the end is checked at each page, not by a clock. The clock only writes « fermé tout seul » in the history. The gérant can close before |
| PS7 | The person of the support is not one of the company: nowhere in the lists of people, no step, no notice, no e-mail |
| PS8 | A band stays at the top of every page of the support: « Support : lecture seule, jusqu'à 18:20 » |

Clicks: the gérant takes everything in 2 clicks and a password; opens the support in 1 click and one sentence. The site has nothing more to do.

## Short plan (as built)
- **Data (V180)**: `data_takeout`, `support_access`, `support_view`; `app_user.is_support` (one per company, never active, so that no list, circuit or notice takes it); `hydra_support_lookup`.
- **Server**: `takeout/` (`/api/company/takeout`), `auth/support/` (`/api/company/support`, and `POST /api/support/sign-in`, open to everybody like the sign-in). `SupportDoor` stands before every address.
- **Screens**: `features/entreprise/takeout.component.ts`, `support-access.component.ts`, `features/support/`, the band in the shell.
- **Tests**: `TakeoutTest`, `TakeoutListsTest`, `SupportAccessTest`; the wrong person tries the new addresses too.

## Not in this step
- Nothing is deleted: closing an account, and how long the data is kept after, is question Y-15.
- No way to put the ZIP back into HYDRA. The backup of the server does that (`docs/REAL-SERVER.md`).
- The buttons that write stay on the screen of the support; the server refuses them. Files stay closed: the gérant sends the one that is needed.
- The support of the server itself (who holds the machine) is not covered: it needs a contract, not a screen.

## Open question
- **Y-15**: when a company stops, how long must its data stay, who asks for the deletion, and what must be kept for the tax office or the CNSS? For the owner and the lawyer. Until the answer, HYDRA deletes nothing.
