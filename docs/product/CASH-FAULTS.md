# What the cash box, the supplier and the client found (ROAD-16, group B, 02/01/2027)

Three invented accounts, played on a server started as a real one: one month of a site cash box (`446`), one purchase from the need to the bank (`447`), one client from the site to the bank (`448`),
thirty problems (`449`), and each line with its paper, each total on every page, PDF and Excel (`450`). The expected amounts stand at the top of each story, written by hand **before** a page was opened.

**Every stored amount was right**: the bank, the site box, what is left to the supplier, what the client owes, the retention, the cost of the chantier. **22 totals read on pages, in the PDF and in Excel: 21 equal, 1 that the page did not say.**
What is wrong is what a page does not say, and the money that goes without a word.

## Faults
| # | Found | Story | Wanted | Task |
|---|---|---|---|---|
| CF1 | « Ma caisse » and « Mon argent » say 600,000 when the drawer holds 110,200: the 489,800 of tickets sent and not yet checked are beside it, never subtracted | 446 | The first amount is what must be in the drawer now | T451 |
| CF2 | A count while tickets wait gives a false gap of −489,800, and the holder must explain money that is not missing | 446 | The count expects the balance less the tickets sent; only the rest is a gap | T451 |
| CF3 | The credit note of a supplier can be typed and never validated (« Saisissez le montant TTC »): « À payer » stays 648,253 too high | 447, 449 | An « avoir » is a paper like the others: validated, taken from what is left to him, its tax also | T451 |
| CF4 | An invoice is paid in full while a credit note, or broken goods sent back, waits: nothing said | 449 (19) | Said before the payment, with the amount | T451 |
| CF5 | No page compares the statement of the supplier with our account | 447 | His balance is typed once; HYDRA says the difference and the lines that may explain it | T451 |
| CF6 | The client pays less than the décompte (442,250, then 1 500,000): nothing said, and nowhere to write why | 448, 449 (26) | « Il manque … sur le décompte n° … », and the reason kept (penalty, error, tax) | T451 |
| CF7 | One transfer of the client for two décomptes: the form does not say how HYDRA shares it | 449 (27) | The share of each décompte is said before « Enregistrer » | T451 |
| CF8 | The same transfer of the client typed twice: nothing said | 449 (28) | The warning of a payment that looks like another, for money that comes in | T451 |
| CF9 | The money of the client written on another chantier: nothing said | 449 (29) | « Ce client ne doit rien sur ce chantier. Il doit … sur … » | T451 |
| CF10 | No page says together what the client owes and what we owe on the same chantier (14 030,700 and 4 760,000) | 448 | Both on the page « Argent » of the chantier, and the difference | T451 |
| CF11 | The page of the supplier says what was paid, not what is left, and does not list his invoices | 450 | What is left first, then each invoice with its rest and its paper | T451, T452 |
| CF12 | « À payer »: three clicks to the paper of an invoice. Money received from the client: no road to its paper. Money sent to a box: no paper and nothing says so | 450 | « Voir la preuve » on each line, or « Pas de papier » | T452 |
| CF13 | The payment page shows four equal orange warnings, in no order; on a phone they are under the whole form, after the button of the amount | 449 (18, 24) | The one that loses money first, one sentence with what to do; the others folded; seen on a phone before « Envoyer » | T453 |

**State (T460, 02/01/2027): all thirteen are corrected on the branch `fix/cash-repairs`** and the stories 446 to 450 are green. CF6 is said as an information with a place for the reason, not as a warning: a client who pays in two times is normal.

Each repair has a test that failed first. Every new check **warns on the first day**: the gérant chooses more in « Entreprise », « Contrôles ».

## Who sees the prices
| Step | Sees the price | Does not |
|---|---|---|
| Request | nobody: a request has a quantity and a day | |
| Order | gérant, finance, achat, chef de projet, conducteur | magasinier, chef de chantier |
| Delivery | nobody: the page of a delivery shows quantities only | |
| Invoice | gérant, finance, achat, chef de projet | conducteur, magasinier, chef de chantier |
| Payment | gérant, finance | everybody else |

## Already right, and kept so by the stories
Two persons for a relevé: the holder never accepts his own tickets. The count before the box goes to another person, and a person who still holds money cannot leave without a word. A refill sent and not counted stays « en route ». A ticket above the limit, a delivery note used twice, the invoice before the delivery, the price above the order, a changed RIB, the same payment by cash and by bank: each one is said, asked or stopped. The table of the thirty is printed by `449-thirty-problems.mjs`.
