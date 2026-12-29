# « C'est arrivé »: a truck, its order, its photo (T372, V221)

## Why
The driver waits. The person on site takes the photo of the bon de livraison and says what they see. The office finds the right order by itself, because the site has already recognised it.

## Rules
| Rule | What | Where |
|---|---|---|
| AR1 | The phone knows the orders that this chantier still waits for (confirmed, something left to receive): number, supplier, day, things and what is left. Twenty at most, the first awaited first. Never a price. Only for who may write on site | `Arrivals.awaited`, `start` → `sites[].awaited` |
| AR2 | **A truck is never stopped.** An order closed meanwhile, unknown, of another chantier or of another company, a word that this server does not know, no photo: the entry comes in. What HYDRA does not recognise is left out, never invented | `Arrivals.known`, `Arrivals.word` |
| AR3 | Three words: « Tout est là », « Il manque », « Abîmé ». « Il manque » and « Abîmé » are said in the list of entries to check too | `site_entry.arrived`, warnings `MISSING`, `DAMAGED` |
| AR4 | The office opens the entry: the order recognised on site is chosen, with its photo beside it. « Tout est là » proposes the quantities that were awaited, because somebody counted them; « Il manque » and « Abîmé » leave them empty: only what is kept is written, the rest stays awaited on the order | `field-decision.component.ts`, `linesOf`, `arrivalHint` |
| AR5 | Only the office receives. The phone never moves the stock and shows no quantity to pay | `SiteEntryService.accept`, unchanged |
| AR6 | **Nobody types on site** (T390, D364). The photo of the paper, one picture, « Envoyer ». Number, supplier and note wait together under « Écrire (facultatif) », closed, on the phone and on the web. The office reads the number on the photo, which stays beside the fields, and writes it once; what the site wrote is proposed | phone `write_field.dart`; `field-entry-dialog`, `field-decision` (`N° du bon`) |
| AR7 | One order awaited is proposed **with « Une autre, ou je ne sais pas » beside it**: a truck of another supplier is never sent under it by habit | phone `arrival_fields.dart` |

## Not done
- A request « Il me faut » that became an order shows its progress in « Mes envois » (`besoin.md` BE-9); the truck is linked to the order, not to the request.
- A damaged thing is not a claim to the supplier: the office refuses it, returns it or opens a « signalement », as before.

Tests: `MobileArrivalTest`, `field.spec.ts`. Contract: `arrival-entries-request.json`, `arrival-start-response.json`.
