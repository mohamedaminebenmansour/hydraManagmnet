# 3. The voice: from the site to a record (T176, T178)

## 1. What exists
Voice of 60 s in « J'ai besoin de… », in a problem from the phone, in a field entry and in a refusal. The original sound is the proof (VOX-01), and an instruction counts only when an authorised person confirms it (VOX-02). Requests have a circuit, an owner and a late time (`docs/modules/field/besoin.md`).

**What is missing:** the form asks the kind before the voice; one request holds one thing; no list of voices; no filter; a voice received by WhatsApp has no way in (its usual sound file is not in the accepted types); the sender does not know that somebody listened.

## 2. Two choices, one list
```
 SITE                                   OFFICE
 [ Dire ]     press, speak, send ──┐
 [ Choisir ]  the form of today ───┼──► « À écouter » ──► a person listens ──► request / problem / delivery / answer
 Voice from WhatsApp, added ───────┘        (one owner, a late time)               the sound stays joined
```
- **« Dire »**: chantier known (or one press), record, optional photo, « Urgent », send. **3 presses, no word to read.**
- **« Choisir »**: unchanged. It goes straight to its circuit, nobody has to listen.
- **« Ajouter un message reçu »**: the office or the chef de chantier adds the sound file and says who sent it and when.

## 3. Rules proposed
| Rule | What |
|---|---|
| VM-1 | A voice is a **message**. By itself it changes no stock, no order, no money, no delay |
| VM-2 | It always has one owner, found by rule (chantier, then kind), and a late time. Nobody free: all who may; nobody: the gérant |
| VM-3 | One voice may become several records (« 3 vannes, et la pompe est en panne »). Each one keeps a link to the voice, and the second in the sound if the person marks it |
| VM-4 | It ends in one of four ways: turned into records, answered, joined to an existing record, or closed with a reason. Never deleted from the list by hand |
| VM-5 | The records are made through the same doors as a typed one, with the same rights and circuits. No second way into the database |
| VM-6 | Not clear? « Je n'ai pas compris »: the sender gets the question, by voice or by word, and answers on the same message |
| VM-7 | The sender sees « Envoyé », « Écouté par… », « Devenu… » or the reason. No amount |
| VM-8 | **Two hours are kept**: said at, received at. For a message added by the office, also who added it, and that the hour was typed by a person |
| VM-9 | Danger comes first, always. The person who listens may change the kind and « Urgent »; the first choice stays in the history |
| VM-10 | Who may listen: the sender, the owner, who decides or serves on this chantier, the gérant. Not other subcontractors |
| VM-11 | Before the first voice, one sentence says who can listen and how long it is kept. No use to judge a worker, no recording of a call |
| VM-12 | Same sound sent twice = one message |

## 4. « À écouter » : the page of the office
Filters: chantier, who, subcontractor, kind (matériel, engin, personnes, problème, danger, pas encore dit), urgent, late, « pour moi », period, text of the notes. Counted, paginated, exported like every table. **HYDRA cannot search inside the sound**: it filters what a person or the sender said beside it.

One line = play (×1, ×1.5, ×2), who, chantier, age. Beside it, the short form to fill while listening: thing, quantity, unit, day, for whom. « Ajouter une autre chose » for the second one. HYDRA shows what it already knows (in stock, already ordered, who must bring it by contract), as in a request today.

**Presses for the office:** listen, choose the thing, quantity, « Créer » = 4 for a simple message.
**Offline:** the phone keeps the voice and sends it later; the hour said is the hour of the phone and is marked so.

## 5. Later: voice → words → JSON → the office validates
**Today D160 forbids it** (no speech recognition, no LLM). Only the owner can lift it. Here is why to wait, and what to prepare.

| Fact found | Meaning |
|---|---|
| [LinTO](https://arxiv.org/html/2504.02604v1) tested a well-known general model on Tunisian speech: half to more than all of the words wrong, depending on the test | Not usable as it is |
| Models trained on Tunisian: [about 32 to 37 % of words wrong](https://huggingface.co/medyas/FarukSTT) in two sources ([second](https://aclanthology.org/2025.arabicnlp-main.5.pdf)); the best model of LinTO: about 5 to 37 % depending on the test | On ordinary speech, up to one word in three. Tests differ, so the figures are not compared with each other |
| Not one of these sources measures **quantities** or a noisy site | It is exactly what we need. Only our own test can say it |
| A general LLM can answer in [JSON that follows a fixed shape](https://platform.claude.com/docs/en/build-with-claude/structured-outputs) | It guarantees the **shape**, not that « 50 » was said. How it would receive sound must be checked on that day |

**Shape to prepare** (this is also what the office form of today fills by hand):
```json
{ "message": "VM-0042", "proposals": [
  { "kind": "MATERIAL", "said": "vanne de 110", "itemId": null, "quantity": 3, "unit": "u",
    "neededOn": null, "forContract": "ST-014", "unsure": ["itemId", "neededOn"] } ] }
```
Rules for that day: the machine writes a **proposal**, never a record; what it is not sure of stays empty and is marked; article, quantity and unit are pressed one by one by a person, not « Tout valider »; the words of the machine are shown as an aid, never as proof; the page works the same when the service is off; sound sent to a company abroad needs the lawyer's answer first.

**Gate before any build (T181):** 200 real voices with consent, already turned into records by a person; run outside HYDRA; count the wrong things, quantities and units. My proposal: go on only if fewer than 2 wrong quantities in 100 reach the person **without** being marked unsure, and if the office is really faster with it. If not, stop.

## 6. What can go wrong
| Scenario | Answer |
|---|---|
| The office does not listen for two days | Late, reminder, « Qui bloque quoi ». If it lasts, the trial says that voice has no owner in this company: stop, do not add a feature |
| People send everything by voice, even what they could choose | Count both ways each month; put the usual things of the chantier first in « Choisir » |
| « Bring what we said yesterday » | « Je n'ai pas compris », or join the message to the record of yesterday |
| Two persons turn the same voice into two orders | One message is held by who opened it; HYDRA shows what it already became |
| An angry or private message | Closed with a reason; hidden from others by the gérant, with a trace |
| A subcontractor says he asked, no message in HYDRA | Add his WhatsApp message with its hour; the page says it was added later and by whom |

## 7. Trial, and done means
Two weeks, one chantier, one listener. Success: 9 voices of 10 listened to in the day, fewer calls about material, and people still using it in the second week. Measured, not felt.
Done (T176): the four ends, one voice → two records, sent twice, two listeners at once, rights by chantier, another company sees nothing, a WhatsApp sound accepted by its content and not by its name.
