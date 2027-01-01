# Three warnings at most (T385)

**For whom:** who runs a chantier or a store. **Where:** « Accueil », card « Avant que ça bloque », and « Gestion » on the phone (T382).
**Why:** a missing tube, a machine that burns too much or that nobody sees any more stops a chantier. Each one is said with the facts it is made from, and with the page that settles it. Plain rules on what people wrote: no model, nothing guessed (D160).
**Click budget:** 1 press opens what to do; 1 press for « Pas utile ».

## Rules
| | Rule |
|---|---|
| WA1 | **Three at most.** The first of each kind, then the second of each: one kind never hides the others. « N autres attendent derrière » says what is left |
| WA2 | Each one says what, where and **why**, in figures. Nothing to say: no card. An error is silent: « Accueil » works without it |
| WA3 | **Stock bientôt fini.** Store of an active chantier: what is left ÷ what left it per day in 30 days (calendar days since the first exit of this window, 7 at least) is less than N days. Said only with exits on 3 different days, the last one less than 14 days ago. Given to a subcontractor = left. Taken back = never left. **Not said** when it is already asked for, or ordered and still to come |
| WA4 | **Trop de gasoil.** Exactly the lines « À expliquer » of « Gasoil » that are a machine (`FuelQuery`): same reference, same tolerance, same answers. The first week of a month reads the month before when the new one says nothing |
| WA5 | **Engin sans nouvelle.** A machine of ours (never one of a subcontractor), on a sheet in 60 days, on none for N days, while its last chantier wrote 2 other days since. A machine declared stopped is not said: « Engins » says it already |
| WA6 | **« Pas utile »** hides it for this person only, as long as the fact is the same: a delivery, another month, a new sheet, and it can come back. « Annuler » on the spot |
| WA7 | It is **counted** for the company: « Entreprise », « Contrôles », « « Pas utile » : N fois en 90 jours » beside the setting. Who, when and what was read are in the history |
| WA8 | The company chooses N (5 days of stock, 7 days without a sheet) or « Ne rien dire ». It never asks for a reason and never blocks. A part put aside (T411) says nothing |
| WA9 | The stock by `STOCK_VIEW`, the machines by `MACHINE_READ`, on the chantiers the person sees |

## What a press opens
| Warning | Office | Phone |
|---|---|---|
| Stock | « J'ai besoin de… » with the chantier and the article written; « Stock » for who cannot ask | « Il me faut » with the article written. A request already begun is kept |
| Gasoil | « Gasoil », the chantier and the month | Said: « À expliquer au bureau » |
| Machine | The page of the machine | « Équipe » on this chantier |

## Where
| What | Where |
|---|---|
| Back | `warning/`: `WarningQuery`, `WarningWords`, `WarningController`; settings `guard/Control` `STOCK_LOW`, `FUEL_GAP`, `MACHINE_SILENT` |
| API | `GET /api/warnings`, `POST /api/warnings/useless` and `/back` `{kind, projectId, subjectId, mark}`. Phone: `warnings` in `GET /api/mobile/manage`, `POST /api/mobile/manage/warnings` |
| Table (V240) | `warning_word` |
| Front | `features/home/warnings-card.component.ts` |
| Phone | `features/manage/warning_card.dart`, `core/api/models/manage_warning.dart` |

## Proof
`WarningTest` (facts, silence, turn, one person, another company), `ManageTest.aWarning_isPutAside_fromThePhone`, `warnings.spec.ts`, story `385-three-warnings.mjs`, phone `manage_test.dart`.

**To look at after one real month:** the count of « Pas utile ». A warning that is often not useful is set wider, or off.
