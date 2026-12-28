# « Sur le chantier »: his people, his machines, his work (T352 to T355)

Who gains: the conducteur and the office, who had to open thirty sheets to know what a subcontractor did in a month.
Why: `docs/product/ROAD-11.md` §3.

| Rule | |
|---|---|
| **SC1** Nothing is typed twice | The pages read `site_day_line.contract_id` (the sheet of the day) and `site_work_done` (accepted quantities). No new table |
| **SC2** No name, no wage, no cost | A trade and a number. The page has no amount, whoever reads it |
| **SC3** A fact, not a judgement | « 14 jours, 62 présences, 496 h, 180 ml acceptés ». Two different works are never added together: their number is said. No mark, no ranking, nothing is deducted from here |
| **SC4** No sheet is not an absence | « Pas de fiche » when nobody wrote; « Une fiche, rien d'écrit sur lui » when the sheet does not name him. Rain, breakdown and waiting keep their word |
| **SC5** « Prévu, personne vu » | Only when « La semaine » names him that day, a sheet of that chantier exists, and nothing says that he came: no line, no quantity. Shown to who reads the sheets. No message is sent to him |
| **SC6** The phone | See `docs/modules/terrain-mobile.md`: his company, the trades and the machines already used. Never an amount, never the contract of another chantier. « Ajouter un sous-traitant »: two touches. A machine: one touch, « A travaillé », « En panne », « En attente », « Pluie »; the same touch again takes it back |
| **SC7** Our machine lent to him | Is money: the phone never proposes it again and never counts it twice; the office says it on the sheet |

**Pages.** Tab « Sur le chantier » of `/sous-traitants/:id` (`?onglet=chantier`), one month at a time, opens on the last month that says something about him.
« Ce soir » (`docs/modules/place/ce-soir.md`) and « Hier » (`docs/modules/field/pointage.md` PT-17): « Nous : 4 personnes, 32 h », then one line for each subcontractor.
**Who reads.** The tab: `SUBCONTRACT_READ` on the chantier. The link to the sheet of a day: only with `SITE_DAY_READ`.
**Code.** `subcontract/ContractSite` (`GET /api/subcontracts/{id}/site?month=`), `field/OtherTeams` (« Ce soir » and « Hier »); front `contract-site.component`, `crew-words.ts` (`otherTeamSay`, `oursSay`).
**Tests.** `ContractSiteTest`, `OtherTeamsTest`, `contract-site.spec.ts`, `other-teams.spec.ts`.
**Click budget.** From his contract: 1. His day on « Ce soir »: 0.
