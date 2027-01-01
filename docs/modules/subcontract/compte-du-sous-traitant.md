# The account of a subcontractor (T381 to T384)

**For whom:** one person of a subcontractor, on his phone. **Opened by:** who has `USER_UPDATE` and `SUBCONTRACT_READ`; the door of the company by `ORG_SETTINGS`.
**Where:** « Sous-traitants », button « Accès au téléphone » (a panel, no new page in the menu). On the phone: his own home, no page of the company.
**Click budget:** the office, 4 presses and one name to give an access, 2 to close it. Him: 1 press and the camera, or 10 digits, once.

## Rules
| | Rule |
|---|---|
| CS1 | **Closed by default.** No row in `sub_door` = closed for everybody. Closing the door, or the part « Sous-traitants » (T411), is true at his next call; opening it again brings the accesses back |
| CS2 | **He is not a person of the company.** No row in `app_user`, no role, no right: `sub_person`. No list of people, no circuit, no choice of a name can hold him |
| CS3 | He enters with a **code shown by the office**: an image `HYDRA-ST-…` or ten digits, 15 minutes, once, one code at a time. No e-mail, no password, no page on a computer. 5 wrong codes in 15 minutes from one address, then it waits |
| CS4 | One token for each phone, only its print is kept. It stops with « Fermer l'accès », with the door, when he leaves, and after the silent days of the phones of the company (30) |
| CS5 | **The firm of the first day.** When his firm is joined to another one, his account would show the contracts of both: it stays closed (« À rouvrir ») until somebody gives a new access. Nothing is moved by itself |
| CS6 | **His addresses are under `/api/sub/`, and no other opens with his token.** They have their own chain (`SecurityConfig.subChain`). None takes the number of a firm: it is the one of the token. A contract that is not his is « not found » |
| CS7 | What he may see: his name, his firm, the name of the company, his contracts (reference, title, chantier, day of the signature). **Never**: a price of the client, another subcontractor, a margin, a person of the company |
| CS8 | Opening, closing, the door: in the journal, with the person who did it. His last contact is shown, not recorded in the history |

## Proof
`SubAccountTest.everyAddressOfTheServer_isRefused_orHisOwn`: the addresses are read from the server itself (more than 900). With his token and the numbers of everybody else's records, each one says 401 or 403, or, under `/api/sub/`, shows none of these records. An address made tomorrow is tried without a line to write.
On the phone: `his_test.dart`.

## Where
| What | Where |
|---|---|
| Back | `subaccess/`: `SubTokens`, `SubTokenFilter`, `SubSignIn`, `SubStart`, `SubDoorController` (his addresses), `SubAccounts`, `SubAccountController` (the office) |
| His API | `POST /api/sub/sign-in` `{code, phoneName}`, `POST /api/sub/sign-out`, `GET /api/sub/start` (ETag). `Authorization: Bearer …`, no cookie. Examples `contract/mobile/examples/sub-*.json` |
| API of the office | `GET /api/sub-accounts`, `PUT …/door`, `POST …` `{partyId, name}`, `POST …/{id}/code`, `POST …/{id}/close` |
| Tables (V238) | `sub_door`, `sub_person`, `sub_code`, `sub_phone`; `hydra_sub_may_enter` is the only place that says who may still enter |
| Front | `features/subcontract/sub-access.component.ts`, `shared/code-shown.component.ts` |
| Phone | `features/his/`, `Session.signInWithCode`, `SignedIn.his` |

A new address for him: in `subaccess/`, `@PreAuthorize(SubDoorController.HIS)`, the firm read from `SubPerson`, never from the request.
