# Lines: « Jusqu'où ? » and « Mesurer » (T252, T253, T254, T360, D331, D332, D363)

| Rule | |
|---|---|
| **LI1** A line = a name and its points | Pasted from Excel: name, distance from the start, and the latitude and longitude if they are known. HYDRA says line by line what it did not understand. Without positions the line is followed, but is not on the map. National coordinates (X, Y in metres) are refused with a sentence, not converted |
| **LI2** Said in points | « P9 + 30 m », as on the site; never a number of metres to calculate |
| **LI3** It starts where it stopped | « Depuis » is the end of the block of this step that was said last (T266: a filled hole sends to the true end). The same metres said twice count once |
| **LI4** Proposed, never written alone | The photo of the last days or the phone proposes a place with its distance from the line. A person says yes. A fault of 20 m is accepted: it is « environ » |
| **LI5** Seen can be removed | By who said it, or who checks. It stays in the history |
| **LI6** « Mesurer » is a normal entry | Article, quantity, note, « à vérifier ». The quantity field stays empty and the plan is written under it: a proposed number would be signed without a tape. A part already measured for this step is refused: a metre is not paid twice |
| **LI7** A line that is used keeps its distances | Points may be added at its end, and positions; else what was said would move |
| **LI8** The same metres count once (T360, **D363**) | The sheet of the day, « Jusqu'où ? » and « Mesurer » keep the same stretch: line, step, from, to (`lin_measure`). Whatever the day and whoever says it. Compared for the same line, step and **article**: the pipe and its sand are two works at one place |
| **LI9** Only the new part counts | When two stretches overlap, the page of the check says how many metres are already counted and by whom, and proposes the share that is new. More is refused; nothing new is refused. The person types the quantity on the sheet; HYDRA only proposes at the check |
| **LI10** A quantity without its place is asked | Only when metres of the same article are already placed on a line of the chantier in the last 60 days: the place, or a reason (`SITE_PLACE`, a check that the company changes). A chantier without lines sees no question |
| **LI11** What is taken back frees its metres | A quantity refused or cancelled holds nothing. A correction keeps the place of what it corrects and is never stopped by it (functions `hydra_entry_counts`, `hydra_entry_stretch`) |

**Click budget**: « Jusqu'où ? » from « Accueil »: 4 touches (the line of « Accueil », « Où je suis » or a photo, « Enregistrer »; one more to change the step).
**Limit**: the length is the one of the plan, not of the pipe on the ground (slopes, curves, waste). That is why it never pays.
