# Material: the screens to come, and what makes them easy to build

> **For the account that changes the front and the design. Planning only: no code of the material is written, and none starts before the owner's go.** 24/12/2026.
> What the screens must do: `suivi-materiel.md` (MV1 to MV30). Why: `suivi-scenarios.md`. Everything here is a **need**, not a design: choose the look, keep the behaviour.

## 1. In one minute
A chantier receives pipes and valves. We record **what was written, counted and refused**, **where it went**, **who signed**, and **who holds it now** (the store, or a subcontractor). Before he is paid, HYDRA compares what he received with what he laid.
Three people use it: the site manager standing beside a truck, with a phone and one hand; the storekeeper; the office.

## 2. Screens to come
| Step | Screen | Who | The one question | Page today |
|---|---|---|---|---|
| M1 T143 | **Recevoir** | Site manager, phone first | « Est-ce conforme ? » | `bl-form.component.ts` (212 lines): rebuilt |
| M1 | One reception | Office | « Que manque-t-il ? » (signature, gap, confirmation) | `bl-detail.component.ts` |
| M1 | **Chez qui ?** list of holders, then the account of one | Site manager, office | « Combien a-t-il encore ? » | New: `/stock/chez-qui`, `/stock/chez-qui/:id` |
| M2 T144 | **Donner, prêter, reprendre, envoyer** | Site manager, storekeeper | « Quoi, combien, à qui ? » | `exit-form.component.ts` grows; **not** `move-form` (725 lines) |
| M2 | **En route** | Who receives | « Est-ce arrivé ? » | New |
| M3 T41 | **Compter avant de payer** | Engineer, site manager | « Combien reste-t-il ? » | New, opened from the account of the subcontractor |
| M4 T145 | Registre, « Matériel non posé » | Accountant | A table and its Excel | New, ordinary list |

**« Recevoir », in the order of the hand**: the order (already chosen when there is one) → each line with « Conforme » or a number → « Livré où ? » (store by default) → « Signé par » → photo of the paper → « Recevoir ». Normal case: **2 presses**, plus one number for each costly line.

## 3. Pieces that would help
**Exists, will be used as it is**: `hydra-page`, `hydra-field`, `hydra-pick`, `hydra-photos`, `hydra-choice`, `hydra-grid`, `hydra-filter-bar`, `hydra-chain`, `hydra-ask`, `hydra-alert`, `hydra-peek`, `hydra-bar`, the last choice first (T138), the pictures of trades and articles (T140), the refusal with a reason in one press (T141).

**Missing.** Useful outside the material too, so they belong to `shared/`, with no business word inside:
| Need | Receives | Behaviour | Also useful for |
|---|---|---|---|
| **1. A quantity** `hydra-qty` | value, unit, proposed value, maximum | Large, number keyboard, comma or point, unit always seen; the proposed value is one press; above the maximum: a sentence, not a block | Site entries, décompte, quotes |
| **2. A line to check** `hydra-check-line` | title, picture, expected, `mustCount` | « Conforme » in one press; else counted and refused, with reason and photo; `mustCount` removes the shortcut. Three states: not seen, conforme, different | Counting the cash, inventory, checks before an order |
| **3. A division** `hydra-split` | total, unit, rows (who, how much) | Says « Reste 88 m », puts the rest in one press, cannot be sent while it does not add up | An invoice shared by chantiers, a payment shared by papers |
| **4. A proof** `hydra-proof` | name, date | Signature with the finger **or** photo of the signed paper; says which one is missing | Attachement, cash given, PV |
| **5. An account** `hydra-account` | lines with a sign, result | « Reçu 300 − prêté 24 − rendu 0 − perdu 0 = à justifier 276 »; each line opens its papers. The server sends every number | Account of a subcontractor, cash box, client |

If only two can be made: **1 and 2**. They carry the reception, the screen used every day.

**Pictures**: families of material use the pictures of T140 (pipe, valve, manhole, pump…). Missing for us: meter, elbow, flange, steel, cement, panel. One name for one thing, the same on the phone and in the office.

## 4. Rules proposed, so that the code stays easy
Proposals for `docs/core/FRONT-COMPONENTS.md` and `DESIGN-RULES.md`. The account that owns the design decides.
1. **The server decides, the screen shows.** The answer says `mustCount`, `toConfirm`, `missing: [...]`, `canGive`. The screen never calculates a balance, a tolerance or a right.
2. **One screen, one question.** What is rare goes under « Plus ». The normal case has no field to fill.
3. **Three folders.** `shared/ui` shows, `shared/forms` receives, both without a business word; `features/<module>/` knows the business. A piece used twice in two modules moves to `shared`.
4. **One feature = `<x>.api.ts` (types and calls), pages, one spec.** A new page never goes in an old large file.
5. **Never red for a person.** A gap is orange with « À expliquer »; red is for what is refused or late. The material must not accuse somebody.
6. **A number has its unit, a difference has its sign and its word**: « 7,2 m de trop ». Never the colour alone.
7. **The page says what is missing before it shows a result**: « Pas encore compté », never 0.
8. **Phone first for the acts, computer first for the lists.** Buttons at the bottom, under the thumb.
9. **Typing survives**: a refusal, a cut of the network or « back » never empties a form (`leaveGuard`, id from the phone).
10. **French words in one place per feature**: conforme, compté, refusé, chez, prêté, rendu, en route, à confirmer, à justifier. Nobody writes « transfert », « mouvement » or « emplacement » for the site manager.

## 5. Who touches what
| Free for the design account now | Please leave, or tell first |
|---|---|
| `shared/ui/**`, `shared/forms/**`, `features/home/**`, `features/projects/**`, `features/field/**` | `features/stock/bl-form`, `bl-detail`, `exit/**`, `receptions`: rebuilt by M1 and M2, a new look there would be lost |
| Old pages of `/stock` not in §2: `stock-list`, `stock-moves`, `locations-admin` | `features/stock/quote/**` and `features/stock/catalogue/**`: written on two branches that are not merged (`feature/supplier-quotes`, `feature/item-catalogue`) |

`move-form.component.ts` will not get the new acts. A piece of `shared/` may change its look freely; if its **inputs** change, say it in « Handoff notes »: quotes and catalogue already use `hydra-page`, `hydra-field`, `hydra-pick`, `hydra-grid`, `hydra-filter-bar`, `hydra-panel`, `hydra-history`.

## 6. Numbers and order: a real risk
- Taken by the open branches: V139 (quotes), V140 (catalogue), V141 and V142 (T140, T141); T140 to T142; D262 to D264. **The material takes T143, T144, T145 and D265.** Its first specification said T140 to T142 and V141: that branch, `feature/material-tracking`, is replaced by this one.
- **Flyway refuses an older number after a newer one.** If V141 reaches `main` first, V139 and V140 must be renumbered before their merge. Simplest order: PR 253, `feature/supplier-quotes`, `feature/item-catalogue`, then the branch with V141. The owner chooses; account2 renumbers if the order is another one.

## 7. When it is ready
1. The design account makes pieces 1 and 2 (then 3 to 5) with their page in `FRONT-COMPONENTS.md` and a spec, on its own branch.
2. The owner says go for M1. The server part can start without the pieces.
3. The screens of M1 use the pieces. If they are not there, M1 makes a plain version **inside** `features/stock/`, and it is replaced later.
