# Structures in pieces (T255, T256, D333, D334)

A reservoir is not laid in metres. It is a slab, then walls, then a roof, and each piece has three moments: steel, form, concrete.

| Rule | |
|---|---|
| **PC1** Dimensions, then pieces | Round or rectangular: the inside size, the thicknesses, how many pieces around, how many lifts. HYDRA proposes the pieces with concrete, form and steel (kg per m³ of the plan). Or « À la main » |
| **PC2** The plan is right | Everything stays editable. The calculation is a cylinder or a box: no footing, no haunch, no opening |
| **PC3** « Coulé » is not « accepté » | The page adds up the quantities of the plan for the pieces done. It is a help to read, never an attachement |
| **PC4** The photo of the steel | Before « Béton coulé », HYDRA asks for the photo of the steel or a reason. After the concrete, nobody can see it any more |
| **PC5** The level under | A piece whose level under it is not poured asks a reason. Only the level just under |
| **PC6** A piece that started stays | It can be renamed and corrected, not removed |
| **PC7** A problem on its piece | « Signaler un problème » on the panel of a piece: same form as on a line, the place is already said. The piece has a red ring and the number of open problems |
| **PC8** A difficult piece | « Endroit difficile »: what must be ready. HYDRA has no metres here: it looks at the level under. Nothing started under it = silent, started = « peut arriver maintenant », the piece itself started = « tout n'est pas prêt » |
| **PC9** The history of a piece | Steps, photos, problems, difficult places, newest first. A piece that has one of them cannot be removed |
| **PC10** What is refused is not done any more (T414) | A step whose entry the office refused leaves the page, the phone, « Ce soir » and the history of the piece, until a correction is sent. « Fini » goes with the concrete it stands on and comes back with it. Nothing is erased: the lists read `hydra_step_away` (V242). Another person may say the same step meanwhile: the last word stays. A new list that says what is done on a piece leaves `hydra_step_away` out |

The two questions are warnings with a reason, not walls: the site is real, HYDRA may be late.
**Click budget**: a step without photo, 2 touches; with photo, 4.
