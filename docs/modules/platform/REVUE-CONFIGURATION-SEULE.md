# Can a company configure HYDRA alone? (review, 27/12/2026)

**State: NOT FINISHED.** Sections 2, 3 and 4 come from reading the code (commit `6b06a017`) and public help pages.
Nothing here was checked in the running app. The three companies (3, 20 and 60 people) were **not played**.

## 1. Answer for each company
| Company | Answer |
|---|---|
| SOC-A, 3 people | not tested yet |
| SOC-B, 20 people | not tested yet |
| SOC-C, 60 people | not tested yet |

First opinion, from the code only: the ready values are good, but the settings are spread over too many pages,
and the same decision is held in several places. To be confirmed in the app.

## 2. How the others start a new company
| Software | What it does | Copy? |
|---|---|---|
| Odoo | [The country installs accounts, taxes and journals](https://www.odoo.com/documentation/19.0/applications/finance/accounting/get_started.html) | yes: one answer gives everything ready |
| Odoo | [Access rights by technical groups](https://www.odoo.com/documentation/19.0/applications/general/users/access_rights.html) | no: needs a specialist |
| Odoo | [Import with ready files; it cannot be undone](https://www.odoo.com/documentation/19.0/applications/essentials/export_import_data.html) | the files yes; no import without a way back |
| Procore | [A default project template, with the list of projects made from it](https://v2.support.procore.com/product-manuals/admin-company/tutorials/manage-project-templates) | yes |
| Procore | [Support must mark the project as a template](https://support.procore.com/products/online/user-guide/company-level/portfolio/tutorials/configure-a-project-template) | no: the owner is not alone |
| Autodesk | [The template carries roles, rights and forms](https://help.autodesk.com/cloudhelp/ENU/Docs-Admin/files/project-administration/about-templates/configure-templates/Configure_Templates_Build.html) | yes: « comme le chantier… » |
| ERPNext | [An ordered list, and one full test cycle before real use](https://docs.frappe.io/erpnext/accounting-setup-checklist) | yes |
| ERPNext | [Approval rule: amount and role, in a technical form](https://docs.frappe.io/erpnext/user/manual/en/authorization-rule) | the idea yes, the form no |
| Buildertrend | [Says if a setting touches new jobs only, or the existing ones too](https://buildertrend.com/help-article/financial-management-settings/) | yes, on every setting |
| Buildertrend | [A used cost code is put to sleep, not deleted](https://buildertrend.com/help-article/cost-codes-overview/) | yes |

## 3. Every setting, and the level it should have

Levels: **1** ready on day one, nobody touches it · **2** a simple question in normal words · **3** under « Personnaliser » · **hide** out of sight until the module is used · **remove** delete or join with another one.
« Who »: G = `ORG_SETTINGS` (the gérant by default), C = `PROCESS_ADMIN` (who sets the circuits), R = `ROLE_MANAGE`, O = the owner of the company only.
« Back »: can one button put the value of HYDRA again?

### 3.1 The company
| Setting | Where | First value | Who | Dated or history | Says what it changes | Back | Level |
|---|---|---|---|---|---|---|---|
| Identity, address, phone, tax id, RIB, logo | Entreprise → 4 tabs | empty | G | history | yes: the paper is drawn beside | no need | 2 |
| Size: Petite, Moyenne, Structurée | Mise en route, line 2 · **also** Entreprise → Commandes, which changes the orders only | none | G + C | history | yes, before the press | no | 2 |
| Menu simple or complete | Mise en route, bottom | simple | G | mark, signed | yes | yes | 2 |
| Put « Mise en route » away | Mise en route, bottom | shown | G | mark | yes | yes | 1 |
| Groupements | Entreprise → Groupements | none | G | history | yes | – | hide until a market needs it |

### 3.2 Who decides, and from what amount
| Setting | Where | First value | Who | Dated or history | Says what it changes | Back | Level |
|---|---|---|---|---|---|---|---|
| Who approves an order; free limit | Entreprise → Commandes | HYDRA: chef de projet then direction, from 5 000 TND. With a size: free up to 1 000 | C | a running request keeps its circuit | yes, with effect on past orders and « Essayer » | yes | 2 (the amounts), 3 (the levels) |
| Who approves « J'ai besoin de… » | same page, under « Personnaliser » | chef de chantier 1 000, chef de projet 10 000, gérant | C | same | partly | with the size | 3 |
| Who approves a payment | Entreprise → Paiements | the gérant approves all | C | same | yes, with effect | no | 2 |
| Amount above which another person validates | Argent → Caisses, fold « Règles de la trésorerie » | 1 000 | G | event log | half: it does not say it is another limit than « Paiements » | no | **join** with Paiements |
| Order without visa: from | Entreprise → Contrôles | 1 000 | G | history | no: it is a second copy of the free limit of an order | no | **remove**: follow the free limit |
| Own models of circuit | Accueil → Demandes et circuits → Modèles | 6 models of HYDRA | C | version kept by each request | sentence | copy | 3, and in Réglages, not in Accueil |
| Circuit stopped, or another amount, for one chantier | chantier → Règles | follows the company | C | none | yes since T301 | yes | 3 |
| Bank operation: control (free, look again, block) | Règles de la trésorerie | look again | G | event log | yes | no | 3 |
| Accepted gap of a cash count | same | 1 TND | G | event log | yes | no | 3 |
| Transfer only to an approved RIB | same | no | G | event log | yes | – | 2 |
| Buyers may create a supplier | same | yes | G | event log | yes | – | 3 |
| Ceiling of one cash ticket | no screen found | 500 | – | – | – | – | 3, with a screen, or remove |

### 3.3 Checks
| Setting | Where | First value | Who | Dated or history | Says what it changes | Back | Level |
|---|---|---|---|---|---|---|---|
| 48 controls × (mode + amount + limit) | Entreprise → Contrôles, one list of 48 | in the code | G | history | no: saved at once, no list of effects | **no** | 3. Level 2 is one question: « prévenir / demander un motif » for a group |
| « Deux preuves »: 4 checks, limit, person, blocks the month | Argent → Deux preuves → Régler | in the code | G | event log, not on the history of Entreprise | no | **no** | 3, on the same page as Contrôles |
| Money alerts: 13 kinds, limit, person, minimum per account | Argent → État des comptes → Régler | in the code | G | same | « conviennent à la plupart » | **no** | 2 for the minimum, 3 for the rest |
| Invoice against delivery: warn, reason, block; 1 % or 50 TND | Achats → Rapprochement | reason | G | history | yes | no | 2 |
| Order number | Entreprise → Contrôles, in the middle | BC-year-number | G | history | shows an example | no | 2, under « Mes papiers » |

### 3.4 Lists of words
| Setting | Where | First value | Back | Level |
|---|---|---|---|---|
| 10 lists: tests, clauses, causes of loss, of extra work, of work not done, steps of a line, reasons to jump, kinds of problem, difficult places, imposed brand | Entreprise → Contrôles, under the 48 controls | 5 to 14 words each | word by word (« Remettre ») | 1. Own page « Mes listes »; add a word also from the place where it is used |
| Causes of a stop | Chantiers → Arrêts → Règles | 8 | no | same page « Mes listes » |
| Ground, water, depth, access, weather | day sheet, « + » | 15 | no | 1. The five families are fixed, that is right |
| Trades and machines, cost of one hour | Fiches → Métiers et engins | empty | – | 2 when « Pointage » is used |
| Families of articles, with their traits | Stock → Articles → Réglages | ready families | per family | 1, change at 3 |
| Payment modes and their fields; look of the bon | Argent → fold « Règles de la trésorerie » → link | 7 modes | hide / show | 1, change at 3 |
| Models of letters (FR and AR) | Courriers → Règles | ready | – | 1, change at 3 |
| Models of subcontract, read by a lawyer | Sous-traitants → Modèles | ready, « à faire lire » | – | 2: a lawyer must read it |
| Who supplies what (material, fuel, machine…) | Sous-traitants, company → chantier → contract | ready | « Revenir à la règle de… » | 3. **The best setting of HYDRA**: three levels, each one goes back |

### 3.5 Taxes and dates
| Setting | Where | First value | Dated | Says what it changes | Back | Level |
|---|---|---|---|---|---|---|
| TVA, RS and retenue de TVA of the client | Entreprise → Taux | 19, 1.5, 25 | **yes** | yes: lists the markets it touches | cancel while not used | 1. Read with the accountant |
| Taxes of a purchase and withholdings | same page | 12 taxes | **yes** | yes | cancel a value | 1 |
| Tax calendar | Argent → Prévision → Échéances | proposed | no | yes | **yes** | 1 |
| Interest rate for late payment | À réclamer → Règles | none | **yes** | yes | remove | hide until the first late bill |
| Days of claims, delays, extra work, tests, letters | 5 panels « Règles » in 5 pages | in the code | no | partly | no | hide: show with the first record of the module |

### 3.6 People, access, phones, messages
| Setting | Where | First value | Who | Back | Level |
|---|---|---|---|---|---|
| Roles and their rights | Réglages → Rôles et accès | ready roles, copied to be changed | R | keep the ready one | 1, change at 3 |
| Who opens which folder | Entreprise → Dossiers | in the code | G | **yes**, folder by folder | 1, change at 3 |
| Name and list of the folders | nowhere (the table exists: `doc_folder_template.org_id`) | 8 folders, 26 sub-folders | – | – | 2 (T310) |
| Second step at sign-in; days a device is known | Entreprise → Connexion | nobody | G | – | 2 |
| Phones of the site: days, voice, Wi-Fi, reminder, silence | same page | 30, 60 s, at once, 18 h, 2 days | G | no | 1 |
| Morning e-mail, Monday PDF, hour | Entreprise → E-mails | off | G | – | 2 |
| Notices: on, hours, Sunday | same page | on, 7 h to 19 h | G | – | 1 |
| Who listens to the voices, late after, erase after | À écouter → Réglages | all who may; 4 h, 24 h; never | G | – | 2 (who), 3 (the rest) |
| Map: background, days without news, metres | Chantiers → Où → Réglages | no background | G | – | 3 |
| Names of the workers on the day sheet | Fiches | no | G | – | 2: personal data, a real decision |
| Goals of the trial | L'essai | 80, 90, 90, 90, 10 | O | – | **remove** from a sold company |

**Count: about 45 places to set something, on 22 pages. The page « Entreprise » says it holds the settings: it holds less than half.**

## 4. Choices fixed in the code that another company would want different
| Choice | Where in the code | Who is hurt | Do what |
|---|---|---|---|
| Folders of a chantier: 8 and 26 names | `V46`, `ProjectService.cloneTemplates` already reads the rows of the company first | everybody who has its own filing | a screen only, no new table (T310) |
| Numbers: BP, OP, PV, RC | `DocumentNumbering.PREFIXES`; only BC has a pattern (`ck number_format.doc_type`) | a company with its own numbers | extend `number_format` to the 5 papers; letters already have theirs |
| First number of a series | only for letters (« Prochain numéro ») | a company that starts in the middle of the year | the same field for the 5 papers |
| Kinds of chantier: 13, all water | `ProjectType` | roads, buildings, electricity | list of the company; keep 13 as first words |
| Kinds of ouvrage: 9, water, with their technical fields | `OuvrageType` | same | keep in code, « Autre » accepts a free name. Do **not** build a form designer |
| Kinds of signalement and their categories | `TicketType` | words differ | categories to « Mes listes »; the 4 kinds stay |
| Steps of a payment: who does each of them (chef de projet says done, finance checks and pays) | `PayCircuit` | a company where the chef de chantier or the conducteur says « fait » | one choice of role per step under « Personnaliser » |
| 30 days in which small orders are added | `PurchaseOrderApproval` | few | keep in code: it is a protection |
| Late steps: 2 days, replaced, next level | `LateSteps` | big companies | keep; later one number |
| Roles that may not go together: 2 pairs | `incompatible_role_pair`, no company column | company of 3 | keep, passes with a reason; the sentence is in English in the database |
| Rates and tax ids of Tunisia, TND, 3 decimals, hour of Tunis | `TunisianIds`, `CompanyTimeZone` | nobody before a sale outside Tunisia | keep in code. **Do not** make the currency a setting |
| « Matériel », « Chantier », « Gérant » and other words | the screens | few | keep |
| Weekly day off and public holidays | Sunday in `notice`; none elsewhere | delays counted wrong | one list « Jours fériés » later |
| Fiscal year = calendar year | numbering by year | rare | keep |

## 5. Problems, ranked (from the code; steps in the app still to write)
| # | Problem | File or place | Task |
|---|---|---|---|
| 1 | About 45 places to set something, on 22 pages; « Entreprise » holds less than half | settings pages of section 3 | T322 |
| 2 | The amount « who decides » is held several times (orders, payments, cash, controls), each 1 000 at first | `cash_self_post_limit`, `pay_finance_upto`, `pay_owner_above`, control `ORDER_APPROVER` | new |
| 3 | The size chosen in « Mise en route » changes orders, payments and controls; the same choice in Entreprise → Commandes changes the orders only | `SizePlan` | new |
| 4 | 48 controls in one list, saved at once, with no effect shown and no way back to the first value | page « Contrôles » | T322 |
| 5 | Folders of a chantier cannot be changed, but the table is ready | `ProjectService.cloneTemplates` | T310 |
| 6 | Only the order number has a pattern | `DocumentNumbering` | new |
| 7 | The refusal of two roles together is an English sentence | `incompatible_role_pair`, `ToxicPairService` | new |
| 8 | The ceiling of a cash ticket (500) has no screen | `cash_ticket_cap` | new |

## 6. Target design
1. One page « Réglages », four doors: Mon entreprise, Qui décide, Mes listes, Personnaliser.
2. « Qui décide » holds one amount for each decision; orders, payments, cash and controls read it.
3. The size gives all the values. A changed value is marked « changé par vous », with « Remettre la valeur de HYDRA ».
4. Before saving: what changes, for whom, and « les nouveaux seulement » or « ceux en cours aussi ».
5. The rules of a module appear with its first record.
6. Never a setting: separation between companies, history, money arithmetic, payment without a person's decision.

## 7. Left to do
Play the three companies from empty to the first closed month; change a limit, an approver, a folder and a role,
and put a mistake back; correct this file with what the app really shows; make the picture page.
