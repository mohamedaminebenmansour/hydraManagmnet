# Module « Saisies de terrain » (`field`)

Status: V1.8 merged (PR #97, 18/12/2026, D148). Start page of the module: `docs/modules/field/README.md`.
Sources: `docs/plan-metier/35` §11 (SAI-01…06), `37` (OFF-01…07), `docs/modules/terrain-mobile.md`. This fiche does not repeat them.

## 1. Purpose
What happens on site reaches the books **once, after a person of the office has checked it**: a delivery, a quantity of work, a
cash voucher. For the people of the chantier, the project manager, the buyer and the treasurer. The phone app will later send
into the same inbox; the screens of the office will not change.

## 2. Today (before HYDRA)
Photos of delivery notes and vouchers arrive by WhatsApp, are typed days later or never, and nobody can say which photo
proves which receipt. The same paper can be typed twice.

## 3. Roles and routines
| Role | Daily | Weekly | Monthly |
|------|-------|--------|---------|
| Site manager (CHEF_CHANTIER, INGENIEUR) | « Nouvelle saisie »: what happened, photo, save (4 clicks with one chantier) | see what was refused, « Corriger » | — |
| Project manager (CHEF_PROJET, CONDUCTEUR) | « Mes actions » → photo on the left, decision on the right (2 clicks + the quantity) | — | nothing left to check |
| Buyer (ACHAT) | deliveries: the order is proposed, type what the paper says | — | — |
| Treasurer (FINANCE) | vouchers: box, nature, « Accepter » | — | « Valider le mois » counts what is left |

## 4. Permissions
| Permission | Libellé FR | Default roles |
|------------|-----------|---------------|
| `FIELD_CREATE` | Enregistrer une saisie de terrain | OWNER, BUREAU, FINANCE, ACHAT, CHEF_PROJET, CONDUCTEUR, INGENIEUR, CHEF_CHANTIER |
| `FIELD_CHECK` | Vérifier les saisies de terrain | OWNER, FINANCE, ACHAT, CHEF_PROJET, CONDUCTEUR |

Checking also needs the right of what the entry becomes (stock for a delivery, payment for a voucher): `hydra_can_check_entry`.
To add an entry: the owner, or a member of the chantier who may upload documents. A person sees their own entries; a checker
sees those of their chantiers.

## 5. Records
`site_entry`: the fact (who, when on site, when received, position, note, party, paper number, quantity, amount) and the one
decision (accepted or refused, by whom, what it became). `site_media`: its photos, stored as documents, with their fingerprint.
View `site_work_done`: accepted quantities. RLS, history.

## 6. Business rules
- **R1** — An entry changes nothing alone: no stock, no money, no quantity before the decision.
- **R2** — The fact is never edited nor deleted (trigger). A mistake is corrected by a new entry linked to the first one.
- **R3** — Decided once. Two people on the same entry: the second is told it is already done.
- **R4** — Accepted, it becomes: a **receipt in stock**; a **payment sent for approval** (the box goes down only after the visa);
  or a **quantity done** on an article of the bordereau. The target module applies its own checks; all or nothing.
- **R5** — A refusal needs a reason, shown to the author.
- **R6** — The same entry sent twice is one entry (id made by the sender).
- **R7** — Only a refused entry or a quantity done is corrected here. A receipt or a payment is corrected on its own page. The new
  quantity replaces the old one when it is accepted, not before.
- **R8** — The quantity received is **never prefilled** from the order: it is read on the paper. Supplier and order are proposed only
  when there is no doubt, and stay visible.
- **R9** — A photo added on the web is « Importée », never « Prise sur place ».
- **R10** — Another amount than the voucher needs a reason; both amounts are kept on the payment.
- **R11** — « Annuler cette quantité » (T292, V207): an accepted quantity said twice or on the wrong chantier. For who checks the entries (`FIELD_CHECK`),
  with a reason; « Saisie en double » and « Mauvais chantier » are one press. It writes a new entry of zero that names the first; nothing is erased, the author sees
  « Quantité annulée » and the reason on his phone. A signed paper does not change: the next one takes the quantity back and says it (`proof/README.md` PV4).
  Metres measured by the entry leave the map; what a person marked by hand stays. Said again by « Corriger » on the cancellation, it counts again.
- **R12** — One person checks the work of a chantier (T315, V208): the person the company names in the tab « Équipe » (place `WORK_CHECK`, with a replacement),
  else HYDRA takes one: conduct of the works, then measures, then head of the project, then anybody else with `FIELD_CHECK`, the gérant last. An absent or closed account is passed over.
  The home page, the bell and the e-mail of the others do not count this work; they may still open and check it. The gérant still sees all, as for the approvals (D155).
  Problems, deliveries and papers wait for the same people as before.
- **R13** — Who sent an entry is not who accepts it (T350, D361, V209): a quantity, a delivery or a ticket waits for another person who may check it, else for the gérant.
  It is the control `SITE_SELF` of « Contrôles »: a company of one or two people chooses « prévenir » and goes on, and it is written in the history. The gérant always may, written too.
  Taking back what one sent, and filing a paper, stay free. In a relevé of a box, the person who sent one of its tickets does not validate it. Test: `OwnEntryTest`.

## 7. Controls (shown, never blocking)
| Control | Meaning |
|---------|---------|
| Sans photo | nothing proves the entry |
| Photo déjà utilisée | the same file is on another entry (a photo taken again, or cropped, is not detected) |
| Reçue plus de 7 jours après | late |
| Heure du téléphone, sans position, position simulée | phone entries only |
| Saisie et vérifiée par la même personne | only the gérant, or when the company chose it (R13); written on the page |
| Cumul above the quantity of the bordereau | said before accepting |
| `FIELD_TODO` in « Valider le mois » | WARN, with a link |

## 8. Screens
- **« Saisies de terrain »** `/terrain`: shared list (filters, views « À vérifier » / « Refusées », pages, totals, Excel).
- **« Nouvelle saisie »**: three large buttons, photo, then the few fields of that kind.
- **One entry** `/terrain/:id`: the paper on the left, the decision on the right; afterwards what it became, with today's state.
- **« Mes actions »**: one line per entry to check, late after 2 days.

## 9. Excel
Export of the filtered list. No import.

## 10. Links
Calls `BonLivraisonService` (receipt), `PaymentFacade` (payment), `DocumentService` (photos). Reads `bordereau_article`. Writes only
`site_entry` and `site_media`.

## 11. Not in V1.8
The phone app and `POST /api/sync/push` (`37` §6); several articles in one work entry; progress compared with cost (`12`); a photo
opened from the stock or payment page goes through the document as before.

## 12. Acceptance (owner, by hand)
Sign out and in first: a session opened before the update does not have the new permissions. Create a stock location for the chantier.
1. « Nouvelle saisie », « Livraison reçue », photo d'un BL → la saisie est « À vérifier », le stock n'a pas bougé.
2. « Mes actions » → la ligne est là. Saisir la quantité du papier, « Accepter » → « reçu en stock », avec le lien.
3. Un bon de caisse de 80, payé 75 → HYDRA demande pourquoi. Accepter → « en attente de validation », la caisse n'a pas changé.
4. Le gérant vise le paiement → la même saisie dit « payé ».
5. Travaux réalisés, 120 ML sur un article → « déjà fait 0 sur … ». Accepter, puis « Corriger » à 100 → le cumul devient 100.
   « Annuler cette quantité » → le cumul redevient 0, les deux saisies restent visibles.
6. Refuser sans motif → impossible. Avec un motif → l'auteur le voit et peut corriger.
7. Deux saisies avec la même photo → « Photo déjà utilisée ».
8. Avec un compte d'un autre chantier : rien n'apparaît.
