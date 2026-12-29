# « J'ai besoin de… »: the request that climbs (T164, D278)

**Today the chantier asks by phone, and nobody knows who has the request.** Now one form sends it, HYDRA finds who decides, and one line says at every minute where it is.

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| BE-1 | One form, five drawings: matériel, engin, personnes, argent, autre chose. A photo or the voice is enough for who does not write. The form never asks « à qui ? » (DM2) | `need-ask.component` |
| BE-2 | HYDRA answers before anybody is asked (DM4): in the store of the chantier, in another store, already ordered, over the need typed for the chantier, what the contract of the subcontractor says. No amount, and no name of a chantier the person does not see | `SiteRequestAnswers` |
| BE-3 | What the store of the chantier holds, without a doubt, goes straight to the storekeeper (DM1). The rest climbs by its value: last known price × quantity | `SiteRequestCircuit` |
| BE-4 | A material without a known price, already ordered, or over the need is a doubt: a second level sees it (EC-02 of the circuits). A machine, people or « autre chose » has no value and stops at the first level | `SiteRequestCircuit` |
| BE-5 | Who holds a level and is under its limit does not wait for somebody else, except when there is a doubt. The gérant never waits | same |
| BE-6 | Urgent (DM5): the holder of a level acts at once within their limit, and says why within 2 days (« Demande urgente à expliquer »). For the others, urgent is only read first and late after 4 hours | same, `NEED_WHY` |
| BE-7 | A request ends as an exit, a transfer, an order, a day, a word, or a refusal with its reason (DM3). Each act is written by the module that owns it, with its own rules: stock never negative, the order keeps its own visa | `SiteRequestServe` |
| BE-8 | A part may be given: the rest stays open, with an owner. Never more than asked. An exit taken back or an order cancelled opens the request again by itself: the state is computed, not typed | view `site_request_now` |
| BE-9 | A draft order is not an order: the buyer still has the request until the order is sent. An order is not the end either (T335, V197): « Commande à valider : <who> », then « Commandé, livraison prévue le … », then « Livré le … ». « Terminée » only when everything ordered came, or somebody who serves answered with a word. An order closed before the end serves only what came: the rest is to order again. `state` stays `SERVE` until then (the phone reads it so); `stage` = `ORDER_VISA` or `ORDERED` says the rest. The buyer has nothing left to do meanwhile | same |
| BE-10 | Always an owner: the storekeeper, the buyer, or the person who decided. When there is none, or they are away, everybody who may; when nobody may, the gérant by name | `hydra_request_turn` |
| BE-11 | Late: 1 day without a decision, 2 days without an act, or the day asked is passed; urgent: 4 hours. Once ordered: the day promised by the supplier is passed. It is only a colour and a reminder. Accueil, « À faire », « Qui bloque quoi » and « Demandes » show it | `waits_long` |
| BE-12 | Money is the request that exists (T130), asked for a box the person holds. It is read in the same list, never written twice | `SiteRequestAsk` |
| BE-13 | Who reads one request: who asked, who decides or decided, who serves this chantier, the gérant. Not the subcontractor | `hydra_sees_request` |
| BE-14 | The size of the company (T163) also writes who decides of a request; each level can be changed in the same place | `CompanySize.requests` |
| BE-15 | « Il me faut » of the phone (T371, V220) writes this same request, by the same door. The photos and the voice come after it, one by one; sent twice = one. Said without network it is never lost for a detail: a material taken off the list is kept in words, a day already gone becomes today. Its progress is in « Mes envois », with the line of « Besoins » | `mobile/MobileNeeds`, `SiteRequestFiles` |
| BE-16 | « J'ai pris » is a request already taken (`taken`): nobody decides, the storekeeper has it at once and writes the exit (« Écrire la sortie »). The stock moves only then, so it is never wrong because of a phone. It cannot be sent or ordered; it can be refused with a reason | `SiteRequestCircuit.taken`, `SiteRequestServe.gone` |

## Short plan (as built)
- Data: V153 (`site_request`, `site_request_photo`, `site_request_act`, a view, three functions, HYDRA's circuit « Demande du chantier »).
- Back: `need/` (`SiteRequestAsk`, `SiteRequestAnswers`, `SiteRequestCircuit`, `SiteRequestQuery`, `SiteRequestServe`), `/api/site-requests`. The decision is a visa like any other: `/api/processes`.
- Front: `features/need/`, page `/besoins`, tab « Demandes » of Chantiers; fourth button of the chef d'équipe; « Promis pour ce jour » on the page of a day; « Qui décide » in Entreprise.
- Permissions: ask `FIELD_CREATE`; give and send `STOCK_MOVE`; order `PURCHASE_WRITE`; a machine or people: who decided, or `FIELD_CHECK`.
- Touches: 5 for 20 couplings (the button, « Matériel », the thing, how much, « Envoyer »); 2 for the storekeeper (the line, « Donner »); 1 for the decision (« Valider » in « À décider »).
- Tests: `need/SiteRequestTest` (each « Done » line, each rule, sent twice, two people at once, another company, another chantier, the subcontractor), `need.spec.ts`, `size-circuit.spec.ts`, `home.spec.ts`.

## Not done
- Since T178 a request for a subcontractor says until which day we may bring it (`docs/modules/subcontract/horloge-du-materiel.md`).
- The phone sends it since T371, without network too.
- « Il doit l'apporter lui-même » is said thing by thing since T165 (`docs/modules/subcontract/qui-apporte-quoi.md`).
- Two things = two requests. Saturdays, Sundays and holidays count in the delays.
