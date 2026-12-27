# « Agréments »: the material the client accepts before it is ordered (T237, D317)

**Who and why.** Achats and the chef de projet. A pipe ordered, delivered and then refused by the client is paid twice. Page `/stock/agrements`, in « Achats ».

| Rule | What |
|---|---|
| AG1 | One line = one article of the catalogue on one chantier, with its maker or supplier, the number of the file, the day it was sent |
| AG2 | States: « À envoyer » (no day), « Chez le client » (says how many days), « Accepté », « Accepté avec remarques », « Refusé ». The two last ask what the client said |
| AG3 | A refused file stays. Another material for the same article is another line |
| AG4 | Before an order: an article that has lines on this chantier and none accepted is said (control `ORDER_NOT_AGREED`, « Prévenir » on the first day, « Demander un motif » for a structured company). An article never listed is not said: HYDRA cannot know that it had to be shown |
| AG5 | An answer is corrected, never removed. A line without an answer can be removed |
| AG7 | T246: the paper of the client, or the file sent, is joined to its line and read with the right of the line. A new paper replaces it; the old one stays in « Fiches techniques et agréments » of the chantier |
| AG6 | Reading: `PURCHASE_READ`. Writing: `PURCHASE_WRITE` on the chantier |

API: `/api/material-approvals` (GET, `/export`, POST, PUT and DELETE `/{id}`). Table `material_approval` (V187). Code: `purchase/agreement/`, `features/stock/agreement/`. Tests: `OrderCheckTest`, `agreement.spec.ts`.
