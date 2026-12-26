# Spec: the trial kit (T189, step 28)

> Decision **D303**, V175; TR13 by T197 (D304). Road: `docs/product/ROAD-2.md` step 28. Limits: `hydra_v0` `docs/PLAN.md` §5. Before it: `docs/modules/period/vrai-mois.md` (T160).

## 1. Purpose
Without numbers, the end of the trial is an opinion. The gérant sees on one page if a chantier really uses HYDRA. Everybody can say « ça ne marche pas » from the page where it happens. A new person has one sheet of paper, and nothing else, to do their main act.

## 2. Rules
**« L'essai »**
- **TR1 — One chantier, two dates.** The gérant only. Default: the last 14 days. No name of a person and no number by person, on the page and in the answer of the server.
- **TR2 — Six measures**, each with « n sur m », its limit and a sentence. Nothing to measure is said, and is not a bad mark.

| Measure | Counted | Limit |
|---|---|---|
| Days with an entry | days of work (Sunday off; the day of today only when it has one) with an entry, a sheet, a message, a request or a delivery | 8 of 10 |
| Messages heard in time | heard within the hours of « Qui écoute ? »; a message still in its delay is not counted; a call typed by the office is not counted | 9 of 10 |
| Requests answered in time | accepted, refused, or answered by a word before the end of the next working day | 9 of 10 |
| Entries read by the office in time | accepted or refused before the end of the next working day | 9 of 10 |
| Entries refused | of the entries decided; the reasons that come back | 1 of 10 at most |
| « Un souci ? » open | of the whole company, not of the chantier | 0 |

- **TR3 — Typed twice.** For each month compared with the Excel (T160): how many payments of this chantier were written in HYDRA and in the Excel, and if both say the same. No limit: it says when the Excel is no more needed, the gérant decides.
- **TR4 — The limits belong to the company** (« Changer les limites »).
- **TR5 — What HYDRA cannot see is written on the page**: the battery, an entry lost on a phone, a person who was helped.
- **TR13 — By which door (T197).** For the chantier and the dates: messages said with « Dire », added from WhatsApp, calls noted; by the day they arrived, words without a sound too. Three counts, zero is written. No limit, no state, no good or bad mark, no name, and it says nothing of a person. It answers one question: is the WhatsApp number of the company (T195) needed?

**« Un souci ? »**
- **TR6 — On every page**, one touch at the bottom, and under the name of the person. A word or a voice (one minute), nothing else is asked.
- **TR7 — Added alone**: the address of the page **without its numbers and its filters**, the name of the page in the menu, the width of the screen, the two versions, the hour. Never a picture of the screen, a title of a record or an amount. The form shows what leaves.
- **TR8 — Read by the gérant.** They put a kind (« Arrête le travail », « Montant faux », « Lent », « Pas clair », « Idée »), a word of answer, and « Réglé ». The person who wrote sees the answer the next time they open « Un souci ? ». « À faire » counts what is open.
- **TR9 — « Copier pour le support »** takes out every figure and every name that HYDRA knows (people, subcontractors, suppliers, chantiers, accounts). A name of several words goes whole, even when its words are usual (« Finance Un »). The gérant reads the text before it is copied. A voice is not copied: it is said that there is one. HYDRA sends nothing itself.

**One sheet per role**
- **TR10 — Seven sheets**, one A4 page: what this person does most, in four pictures at most, with a circle on what to touch. The pictures are taken in the real application with invented data (`node e2e/stories/28-role-sheets.mjs`), so a screen that changes is taken again.
- **TR11 — Everybody opens the sheet of their role** (« Ma fiche », under their name); the gérant opens and prints all of them.
- **TR12 — Arabic** for the sheets of the site (chef d'équipe, chef de chantier, magasinier). **It is a draft**: « À relire » is printed on it until the gérant says that a person who reads Arabic has read it.

## 3. Choices made without the owner (D303)
A separate module `trial/`, that can be taken away after the trial. « Un souci ? » is not a « Signalement »: a signalement is work of the chantier with a person and a date; a souci speaks of HYDRA.
At the bottom of the page and not in the header, which is already full on a phone. The phone app has no « Un souci ? » yet: its « Dire » button exists, and its page « Compte » is the place for it later.

## 4. Data and API
V175: `trouble` (words, sound, page, versions, kind, answer), `trial_setting` (limits, who said that the Arabic was read).
`GET /api/trial`, `PUT /api/trial/limits`, `GET /api/trial/arabic`, `PUT /api/trial/arabic`; `POST /api/troubles`, `GET /api/troubles/mine`, `GET /api/troubles`, `GET /api/troubles/{id}/voice`, `PUT /api/troubles/{id}`, `GET /api/troubles/support`.
Rights: the gérant for the page and the list; any signed-in person writes a souci and reads their own.

## 5. Touches
Say a souci: 3 (« Un souci ? », the word, « Envoyer »). Read the trial: 2. Print a sheet: 3.

## 6. Tests
`TrialTest`: each measure on both sides of its limit, no name in the answer, another company, a person without the right; the doors, also at zero. `TroubleTest`: sent twice, empty, a false sound, a page with an id in its address, the text for the support. Story `28-trial-kit.mjs`.

## 7. What only people can do
A person who never saw HYDRA does the main act of their role with the sheet alone. DP-27 the same day: two people of a site, the words hidden. The Arabic is read. A real phone.
