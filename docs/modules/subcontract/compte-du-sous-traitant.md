# The account of a subcontractor (T381 to T384)

**For whom:** one person of a subcontractor, on his phone. **Opened by:** who has `USER_UPDATE` and `SUBCONTRACT_READ`; the door of the company by `ORG_SETTINGS`.
**Where:** « Sous-traitants », button « Accès au téléphone » (a panel, no new page in the menu). On the phone: his own home, no page of the company.
**Click budget:** the office, 4 presses and one name to give an access, 2 to close it. Him: 1 press and the camera, or 10 digits, once.

## Rules
| | Rule |
|---|---|
| CS1 | **Closed by default.** No row in `sub_door` = closed for everybody. Closing the door, or the part « Sous-traitants » (T411), is true at his next call; opening it again brings the accesses back |
| CS2 | **He is not a person of the company.** No row in `app_user`, no role, no right: `sub_person`. No list of people, no circuit, no choice of a name can hold him |
| CS3 | He enters with a **code shown by the office**: an image `HYDRA-ST-…` or ten digits that begin with 9 (TP13), 15 minutes, once, one code at a time. No e-mail, no password, no page on a computer. 5 wrong codes in 15 minutes from one address, then it waits |
| CS4 | One token for each phone, only its print is kept. It stops with « Fermer l'accès », with the door, when he leaves, and after the silent days of the phones of the company (30) |
| CS5 | **The firm of the first day.** When his firm is joined to another one, his account would show the contracts of both: it stays closed (« À rouvrir ») until somebody gives a new access. Nothing is moved by itself |
| CS6 | **His addresses are under `/api/sub/`, and no other opens with his token.** They have their own chain (`SecurityConfig.subChain`). None takes the number of a firm: it is the one of the token. A contract that is not his is « not found » |
| CS7 | What he may see: his name, his firm, the name of the company, his contracts (reference, title, chantier, day of the signature). **Never**: a price of the client, another subcontractor, a margin, a person of the company |
| CS8 | Opening, closing, the door: in the journal, with the person who did it. His last contact is shown, not recorded in the history |
| CS9 | **One calculation.** « Mon travail, mon argent » (T383) is read from `AccountQuery`, the one of the page of the office. `HisAccount` adds nothing up; the phone adds nothing up. Every row has a sign: the rows he reads make his total |
| CS10 | Work: on his attachements (counts), and accepted on site but not on an attachement yet (said apart, counts nothing). Rock: metres accepted, waiting for the client, refused. « Votre contrat ne dit pas de prix » when it says none |
| CS11 | Left out on purpose: a label typed by the office, who was paid in his place, a deduction not decided yet, a payment already inside the starting position, every note of the calculation of the rock. Of a payment made for him he reads the **nature** (« Location »), never the name (T431) |
| CS12 | **One next step**, the nearest to his money, and who holds it: the office, the client or him. Never the name of a person. Order: payment on its way, attachement to check, to pay, attachement to make, rock, nothing waits |
| CS13 | An attachement being made is said (« en préparation »), without an amount: it counts nothing |
| CS14 | **He proposes, our foreman decides** (T384). His people by trade, his machines, his problems go to `sub_proposal`, apart: no page, no total and no cost can read one by accident. **Nothing counts before the yes** |
| CS15 | **Lists only**: trades, machines and kinds of problem come from the server (`HisWords`), his own earlier ones first. No name of a person can be written; the only free text is the note of a problem |
| CS16 | **Yes**: his people and machines join the sheet of their day, as if our foreman had written them, and only his firm is replaced. A problem becomes a ticket « (Dit par …) » in the name of our foreman. A sheet already closed refuses |
| CS17 | **No**: one of three reasons (the number is not right, not seen on the chantier, the office knows already). Never a free text: he reads it |
| CS18 | **7 days** without an answer: it is not asked any more and he reads « personne n'a répondu ». It never becomes a yes |
| CS19 | Who answers: a person of that chantier with the right of the thing itself, `FIELD_CREATE` for a team, `TICKET_WRITE` for a problem. On the phone (« Accueil ») or on « Fiches du jour ». The first answer stands |
| CS21 | **What he received** (T431): a payment says its way (« Virement ») and, when we keep a part for the State, this part and the rest. His bank and his phone agree |
| CS22 | **« Je ne suis pas d'accord »** (T431), beside each line taken, each payment and each attachement: one line, his reason, from his phone. The same rule as at the office (RL4): the deduction counts nothing until a person decides, and we are warned before paying. He reads « Vous contestez », then our answer. One question for a line at a time |
| CS20 | Said again for the same day: the new one takes the place of the one still waiting. At most 30 wait for one person |

## Proof
`HisAccountTest`: each row against `/api/subcontracts/{id}` with work, TVA, retention, rock, a deduction, a payment on its way, a starting position; one total also by hand (942,868).
`SubAccountTest.everyAddressOfTheServer_isRefused_orHisOwn`: the addresses are read from the server itself (more than 900). With his token and the numbers of everybody else's records, each one says 401 or 403, or, under `/api/sub/`, shows none of these records. An address made tomorrow is tried without a line to write.
`SubProposalTest`: nothing counts before the yes, yes, no, twice, too late, the wrong chantier, another company, a word outside the lists.
On the phone: `his_test.dart`, `sub_bar_test.dart`.

## Where
| What | Where |
|---|---|
| Back | `subaccess/`: `SubTokens`, `SubTokenFilter`, `SubSignIn`, `SubStart`, `SubDoorController` (his addresses), `HisWords`, `SubProposals`, `ProposalQuery` (CS14 to CS20); `mobile/SubAnswers`, `SubAnswerController` (the answer); `subcontract/HisAccount` (CS9 to CS13), `SubAccounts`, `SubAccountController` (the office) |
| His API | `POST /api/sub/sign-in` `{code, phoneName}`, `POST /api/sub/sign-out`, `GET /api/sub/start` and `GET /api/sub/work` (ETag), `POST /api/sub/entries` and `GET /api/sub/entries` (T384), `POST /api/sub/contracts/{id}/answer` `{id, kind, refId, reason}` (T431, 204; `id` = the key of the phone). `Authorization: Bearer …`, no cookie. Examples `contract/mobile/examples/sub-*.json` |
| API of the office | `GET /api/sub-accounts`, `PUT …/door`, `POST …` `{partyId, name}`, `POST …/{id}/code`, `POST …/{id}/close`; `GET /api/sub-proposals?projectId=`, `POST /api/sub-proposals/{id}/answer` `{accepted, reason}` |
| Tables (V238) | `sub_door`, `sub_person`, `sub_code`, `sub_phone`; `hydra_sub_may_enter` is the only place that says who may still enter |
| Tables (V239) | `sub_proposal`, `sub_proposal_line` |
| Front | `features/field/his-proposals.component.ts` (top of « Fiches du jour »), `features/subcontract/sub-access.component.ts`, `shared/code-shown.component.ts` |
| Phone | `features/his/`, `features/home/sub_bar.dart`, `Session.signInWithCode`, `SignedIn.his` |

A new address for him: in `subaccess/`, `@PreAuthorize(SubDoorController.HIS)`, the firm read from `SubPerson`, never from the request.
