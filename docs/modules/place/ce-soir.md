# « Ce soir »: the report that nobody writes (T249, T257, T258, D329, D334)

Who gains: the gérant, who asks for the news of the day every evening by phone.

| Rule | |
|---|---|
| **CS1** Nobody types it | HYDRA reads what the day left: sheets, entries, lines, pieces, deliveries, photos, voices. Nothing is stored: a correction made later is in the report |
| **CS2** Silence is said | A chantier without news is written first in the sentence and with the age of its last news. An empty line would look like a calm day |
| **CS3** Each number says what it is | « 238,5 ML » was measured; « environ 90 m » was seen. Metres of a line: only what that day added |
| **CS4** Three alerts at most | For one chantier: problem, machine down, stop, late delivery, stock, a hole left too long, a difficult place that is near and not ready (T266, T271). The others are counted in one line. Only for today, and only what this person sees on its own page. No amount on the page |
| **CS5** Days of stock left | What is in the store of the chantier ÷ what left it for the work, for one day, over 21 days. Said only after exits on three different days: before, it would be a guess. Under 5 days by default (`place_setting.stock_days`) |
| **CS6** « Qui attend quoi » | Facts with days, the same words for both sides: asked on, answered on, waits for n days. Never who is wrong. After one day of waiting |
| **CS7** Nothing leaves alone | « Copier pour WhatsApp » copies a text; the person pastes it where they want. HYDRA sends nothing |
| **CS9** Ours and his apart | « Nous : 4 personnes, 32 h », then one line for each subcontractor; « prévu, personne vu » follows `docs/modules/subcontract/sur-le-chantier.md` SC5 (T353) |
| **CS8** The control tower | « Voir la carte »: one sign for each chantier (T275, `carte.md` CA8) |
| **CS10** Closed by the site | « Journée fermée par … à … », said on the phone (T374, `docs/modules/field/fin-de-journee.md`). A day that nobody closed says nothing |

The clock of late material of a subcontractor is another page, already built: `docs/modules/subcontract/horloge-du-materiel.md`.
**Click budget**: read, 1 touch from « Accueil »; send, 2.
