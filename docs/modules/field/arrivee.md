# « C'est arrivé »: a truck, its order, its photo (T372, V221; T391, V223)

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
| AR8 | **« Il manque » and « Abîmé » become a signalement** (T391, D364): « Matériel manquant », or « Autre » for a damaged thing, with the order, the photo, the voice and the place. The truck comes in first, by itself: whatever happens to the signalement, it is never refused. Sent twice, one signalement; a correction makes no second one | `mobile/MobileArrivals`, `delivery_problem` (V223) |
| AR9 | **A named person answers.** By default who made the order (no order named: who ordered last for this chantier, else who may order), and the storekeeper is told too. The company turns it round or tells one person only: « Entreprise », « Livraisons ». Never the person who said it, never somebody away; nobody left, the gérant | `field/DeliveryPeople`, `delivery_setting`, `/api/delivery-settings` |
| AR10 | Both see it in « À faire », both may answer; answered by one, it is finished for both | `ticket_told`, `TicketAccess.told`, `MyActionsSql` |
| AR11 | It stays open until somebody writes the answer. The page of the entry says who has it, who was told and what was answered | `Arrivals.Problem`, `arrival-problem.component.ts` |
| AR12 | The site reads who has it, then the answer, in « Mes envois » (`items[].answer`). On the phone, « Parler » and « Photo » are large and at once under the picture; « Envoyer » never waits for them | `MobileArrivals.answers`; phone `form_page.dart`, `delivery_card.dart` |

The ready role « Achats » may now read the signalements and answer them: without that, who orders could not answer (V223).

## Not done
- A request « Il me faut » that became an order shows its progress in « Mes envois » (`besoin.md` BE-9); the truck is linked to the order, not to the request.
- A damaged thing is not a claim to the supplier: the office refuses it or returns it, as before.
- The answer to the site is written, not spoken.

Tests: `MobileArrivalTest`, `MobileArrivalProblemTest`, `field.spec.ts`, `arrival-problem.spec.ts`. Contract: `arrival-entries-request.json`, `arrival-start-response.json`, `arrival-mine-response.json`.
