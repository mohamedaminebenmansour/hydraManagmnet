# Module « Sous-traitants » (`subcontract`) — the account of a subcontractor, short version (T24, C2)

> Study: `docs/plan-metier/49-UNE-SEULE-CHAINE-COMMANDE-STOCK-ST-DECOMPTE-BANQUE-CAISSE.md` §2 (compte de situation, CS-1 to CS-7), §7, §10.
> Decision of this build: **D163** (`39` §9.3). Written and built on the owner's words of 20/12/2026 and 21/12/2026 (« make the steps automatically and
> always take the best recommendation »): every choice below is the recommended option, written here so the owner can change it.
> Open questions: `52` H-02 to H-07, H-11 (§13).

## 1. Purpose
In PRJ-B the sand and the machines paid for a subcontractor are worth **40 %** of the décompte of ST-1, and no line of his décompte shows them (`49` §0).
Nobody can say, on a given day, how much is still owed to a subcontractor. This module gives **one page per subcontract** that answers it, line by line,
every line coming from a document that exists (CS-1): the work measured, what we gave him, what we paid for him, the guarantee kept back, what he has
already received. What is left becomes the « bon pour paiement », made by the one money form. Phase: execution (`docs/product/VISION.md` §3).

## 2. Today (before HYDRA)
A contract on paper (price per line), a monthly métré in Excel, a décompte in Excel with a cumul typed by hand (two wrong cumuls in PRJ-B, `49` §1), and
the deductions remembered — or not — at the end. Advances given in cash or by cheque, written in the beneficiary column of the bons. The subcontractor
discovers the deductions when he is paid, and argues.

## 3. Roles and routines
| Role | Weekly | Monthly | At the end |
|---|---|---|---|
| Chef de projet | Links what was given to the ST (stock exits, machines paid) | Types the attachement of the month, validates it | Reception: frees the guarantee |
| Conducteur | Types the attachement draft | — | — |
| Gérant | Reads « Reste à payer » of every ST, sees red lines | Approves the bon made from the account (circuit of the company) | Signs the reception |
| Finance | — | Opens the account, « Demander le paiement », pays | — |
| Sous-traitant | — | Receives the « Relevé » PDF **before** his payment (CS-4) | — |

Time gained (DS-04): the monthly décompte of one ST goes from about one hour (copy the métré, recompute the cumul, look for the deductions) to the time
of typing the quantities of the month; the deductions are already on the page.

## 4. Permissions
| Permission | Libellé FR | Default roles |
|---|---|---|
| `SUBCONTRACT_READ` | Voir les contrats de sous-traitance et le compte de chaque sous-traitant | Gérant, Direction, Finance, Comptable externe, Achats, Chef de projet, Conducteur |
| `SUBCONTRACT_WRITE` | Créer un contrat de sous-traitance, saisir un attachement, relier une déduction | Gérant, Achats, Chef de projet, Conducteur |
| `SUBCONTRACT_VALIDATE` | Valider un attachement, décider d'une déduction, libérer la retenue de garantie | Gérant, Chef de projet |

A role « Chantiers affectés » reads and writes only the contracts of its chantiers (`hydra_sees_project`). Making the bon needs `CASH_DRAFT` (the money form).
Another company sees nothing (row security, `org_id` first in every query). The contract prices are never shown to the role `SOUS_TRAITANT`
(no permission); the subcontractor receives his relevé as a PDF.

## 5. Records (data, migration V87)
| Table | Fields | Notes |
|---|---|---|
| `sub_contract` | reference (typed, unique per company), title, project, party (type `SUB`), signed_on, `price_basis` HT/TTC, `vat_rate` (%, used when HT), `retention_rate` (%), `advance_cap_rate` (%), `supply_rule` DEDUCT/OFFERED/ASK, received_on, note | One **active** contract per subcontractor and chantier (ST3). version, archived_at |
| `sub_contract_line` | position, code (n° d'article), designation, unit, quantity (`numeric(18,4)`), unit_price (`numeric(18,3)`) | Frozen once used by a validated attachement (ST5) |
| `sub_attachment` | number (1, 2, 3… per contract), period_end, status DRAFT → VALIDATED, note, validated_by/at | One draft at a time; validated = frozen by the database |
| `sub_attachment_line` | contract line, quantity **of the period** (`numeric(18,4)`, may be negative to correct) | The cumul is calculated, never typed (ST4) |
| `sub_charge` | source STOCK (a stock exit) or PAYMENT (a posted payment to someone else), unit_price (stock only), decision DEDUCT/OFFERED/ASK, note, decided_by/at | One document for one subcontractor only. Removing = archived |

No balance is stored (CS-1, DB-06): the account is calculated each time from these tables, `stock_move` and `cash_movement`.

## 6. Business rules and calculations
- **ST1 — The account (« Compte du sous-traitant »).** Calculated, never stored, in this order:

  | Ligne | Source |
  |---|---|
  | Travaux validés (HT or TTC, as the contract) | Σ validated attachement quantities × contract price, rounded to the millime per line |
  | + TVA (only when the contract is HT) | Travaux HT × `vat_rate`, rounded to the millime |
  | − Retenue de garantie | Travaux TTC × `retention_rate`; 0 once the reception is recorded (« libérée le … ») |
  | − Fourni par nous | Stock exits linked to the ST with decision « Déduire »: quantity of the exit × unit price of the link |
  | − Payé à sa place | Payments to a third party linked to the ST with decision « Déduire »: amount of the payment |
  | **= Dû au sous-traitant** | |
  | − Déjà payé | Posted payments (`OUT`) to this subcontractor on this chantier, not cancelled (a payment and its « Contre-passer » are both left out) |
  | − Bons en circuit | Payments to him not yet posted, sent to their approval circuit: counted so that nobody makes a second bon for the same money |
  | **= Reste à payer** | Becomes the bon (ST8) |

- **ST2 — The example of `49` §2, to the millime.** Contract TTC, retention 5 %, two lines: « Terrassement » 5 000 m³ × 8 = 40 000 and « Pose PEHD DN110 »
  5 000 ml × 12 = 60 000. Attachement n°1: 2 000 m³ and 1 500 ml (34 000). Attachement n°2: 3 000 m³ and 3 500 ml; cumul 100 000. Sand given: 30 voyages × 300 = 9 000.
  Machines paid to a renter for him: 10 000. Advance paid: 30 000; payment of situation n°1: 25 000.
  → 100 000 − 5 000 − 9 000 − 10 000 = **76 000 dû**; − 55 000 paid = **21 000 reste à payer**. Test `SubcontractTest.theExampleOf49_toTheMillime`.
- **ST3 — One active contract per subcontractor and chantier.** A payment is linked to a contract by its subcontractor and its chantier, with no field to fill
  on the payment. A second contract for the same pair is refused (message: close or archive the first).
- **ST4 — Cumul = previous + period, always calculated** (`49` §1, last line). The attachement asks the quantity of the period; the screen shows the previous
  cumul, the new cumul and its amount before saving (DS-06). A cumul below 0 is refused. A cumul above the contract quantity is **said** (« Dépasse le
  contrat de … »), not blocked: the engineer measures, HYDRA compares (`49` §7).
- **ST5 — A validated attachement is frozen** by the database (trigger), with its lines and with the contract lines it uses. A mistake is corrected by the next
  attachement (negative quantity). Its date may not be before the previous one. Attachements are numbered 1, 2, 3… per contract, the number is given at creation.
- **ST6 — « Pour qui ? » is asked from the account** (CS-2): « Ajouter une déduction » lists the stock exits of the chantier (those given to this ST first)
  and the posted payments of the chantier to other parties, not yet linked to any ST. One document goes to one ST only (unique index).
  Stock has no price (`ACCESS-MATRIX` §3): the link asks one, proposed from the **last order price** of the article (rule named on the screen,
  « Dernier prix de commande BC-… »), or typed.
- **ST7 — HYDRA never deducts alone** (CS-3). The decision of a link starts from the contract (« Déduire », « Offert », « Demander à chaque fois »); « Demander »
  leaves the line **à décider**: shown on the account with its amount, not subtracted, until a person with `SUBCONTRACT_VALIDATE` decides. Default of a new
  contract: « Demander à chaque fois ». A deduction reduces what we pay, never the contract amount (CS-5).
- **ST8 — The bon is made by the one money form** (cash README §3, T31–T33): « Demander le paiement » opens « Nouvelle opération » filled with the subcontractor,
  the chantier, the amount left and the label « Situation n°k — contrat ». Its circuit, its number and its PDF are those of every payment. Nothing is written
  by this module in the money tables.
- **ST9 — Reste négatif = paid ahead** (CS-6): « Demander le paiement » is closed and the page says the amount paid in advance. Within the cap of ST10 it is an advance the
  contract allows: orange « Avance en cours ». Above the cap: red « Trop payé ». (Choice: a red line for an allowed advance would cry wolf.)
- **ST10 — Advance cap.** Money paid ahead of the work (`max(0, déjà payé + bons en circuit − dû)`) above `advance_cap_rate` × contract amount (TTC) is said in
  orange on the account and on the list (`49` §7: the advances are the real risk). Default 10 %. Not a block: the gérant decides.
- **ST11 — Guarantee.** Kept at `retention_rate` (default 5 %, `49` §7) on the works TTC; « Réception : libérer la retenue » records the date, after which the
  retention line is 0 and the money becomes due. The arrêté of 23/09/2025 (20 % guarantee given by the ST) stays a question (`52` H-11).
- **ST12 — VAT and basis fixed by contract** (CS-7): HT or TTC is chosen once, with the rate; it does not change once an attachement is validated (ST5).
  The retention at source (RS) belongs to the payment, not here (`49` §9); until T24d the screen and the relevé say it is not deducted by HYDRA yet.

**T24b (21/12/2026, D165, recommended options taken without waiting, as the owner asked):**
- **ST13 — Avenant.** Once an attachement is validated, « Modifier le contrat » keeps the words (reference, objet, signature, supply rule, cap) and the
  lines change **only by an avenant** (`sub_amendment`, V89): numbered 1, 2, 3… per contract, a date (between the signature and today), an objet, quantities
  moved on existing lines (plus or minus) and new lines. The price of a line never changes (a new price is a new line: the cumul of the old one stays true).
  A quantity may not go below the cumul already validated (BLOCK). The line itself is never rewritten: contract quantity = line + its avenants, so the
  trigger of ST5 stays as it is. An avenant is final once saved (trigger `SUB_AMENDMENT_LOCKED`): a mistake is corrected by the next one. It needs
  `SUBCONTRACT_VALIDATE` (it changes the amount of the contract). Before any validated attachement there is no avenant: the contract is still edited.
  The contract page shows the avenants (objet, changes in words, change of amount in the contract basis) and the relevé PDF lists them.
  (Choices: deltas rather than new quantities, so two people never overwrite each other; no draft avenant, because the paper is signed first.)
- **ST14 — « Remis à » on the stock exit.** The stock exit form (Sortie, Consommation from a chantier store) offers « Remis à » with the subcontractors that
  have a contract on this chantier (names only, right `STOCK_MOVE`). Such an exit is **not** linked alone (CS-3): it waits on his account
  (« Remis à …, pas encore rattaché », counted in the state « À décider ») with the proposed price; « Rattacher » links it in one click at that price, then the
  contract rule applies (ST7).
- **ST15 — Home lines** for who has `SUBCONTRACT_VALIDATE` on the chantier: « Attachement(s) de sous-traitant à valider » (drafts) and « Sous-traitant(s) :
  déduction(s) à décider » (decisions « À décider » + exits not linked). One contract: the line opens it on the right tab; several: the list.

**T24c (21/12/2026, D166, recommended options taken without waiting, as the owner asked):**
- **ST16 — « Pour qui ? » on the payment** (CS-2). The money form asks « Pour qui ? » on a payment (Payer) once its chantier has subcontractors: « Pour nous
  (le chantier) » by default, or one of the subcontractors with a contract there (never the one being paid). Stored on the payment itself
  (`cash_movement.for_party_id`, V90), like « Remis à » on the stock exit: the money module never reads a contract, the subcontract module reads the payment.
  Written on the draft, so the visa sees it; a corrected draft may change or drop it; a validated payment keeps it (money guard, except the party merge).
  Once the payment is **posted** (not in circuit, not cancelled) it waits on his account like a stock exit given to him: « Payé pour lui », counted
  « À décider », on the home line « Sous-traitant : déduction à décider », first in « Ajouter une déduction »; « Rattacher » links it in one click, then the
  contract rule applies (ST7). HYDRA never deducts alone. (Choices: stored on the payment rather than in a subcontract table, so one save writes one row and
  the modules stay one-way; in-circuit payments wait until posted, because a refused bon must not move an account.)
- **ST17 — Release of the retention, with its reason** (T443: now with its paper and the gérant's yes, `retenue-rendue.md`)**.** « Libérer la retenue » (`SUBCONTRACT_VALIDATE`) asks why: **réception définitive** (needs one
  validated attachement; n° of the PV optional) or **caution bancaire** (allowed before any work, since the guarantee replaces the retention; its n° is
  required). The date may not be in the future nor before the signature. The account line and the relevé PDF say « libérée le … (caution bancaire n° …) ».
  « Retirer la libération » takes it back (the retention is kept again). The screen reminds the public-works rule (release 4 months after the réception
  définitive, or against a guarantee: décret 2014-1039 art. 111–112) without enforcing it: the contract with the subcontractor decides.
- Left for **T24d**: **RS on the bon** — a retention at source must create a debt to the State in the money core (otherwise the cost of the chantier would
  be the net paid, not the gross); its rate for subcontracted works is to confirm with the accountant (`52` H-15). The money alert « Avance ST au-dessus du
  plafond » is built (`SUB_ADVANCE`, V102): same figures as the list (`AccountQuery`), for who sees the bank and the contracts; it closes when the work covers the advance. The ST portal (needs the owner: `52` H-11, H-14).

## 7. Controls (soft)
| Control | What it checks | Mode | Message FR |
|---|---|---|---|
| Quantité au-delà du contrat | Cumul of a line > contract quantity | WARN | « Dépasse le contrat de 120 ml (5 120 sur 5 000). Vérifiez le métré. » |
| Cumul négatif | Cumul of a line < 0 | BLOCK | « Le cumul de « Pose PEHD » deviendrait négatif. Corrigez la quantité de la période. » |
| Déduction à décider | Linked line with decision ASK | INFO (orange on the account) | « 2 déductions à décider : 9 000,000 TND non déduits. » |
| Reste négatif | Reste < 0 | WARN (red) | « Le sous-traitant a reçu 4 000,000 TND de plus que son dû. Pas de nouveau bon. » |
| Avance au-dessus du plafond | ST10 | WARN (orange) | « Avance de 30 000 au-dessus du plafond de 10 % (10 000). » |
| Deuxième contrat | ST3 | BLOCK | « Ce sous-traitant a déjà un contrat actif sur ce chantier : ST-C-1. » |

## 8. Screens and views
- **« Sous-traitants »** (`/sous-traitants`, tab 5 of « Achats », else of « Chantiers »; `SUBCONTRACT_READ`). Table view (DS-10): Contrat, Sous-traitant,
  Chantier, Montant du contrat, Travaux validés, Dû, Payé ou en circuit (bons en attente de visa compris, pour que Dû − Payé = Reste), Reste à payer, État (vert « À jour », bleu « À payer », orange « À décider » / « Avance en cours »,
  rouge « Trop payé » = avance au-dessus du plafond). Filters: chantier, sous-traitant, état; search; pagination; total of the filtered rows; « Exporter Excel ». Action « Nouveau contrat ».
  Phone: the same table folds to rows (the grid does it).
- **Contract page** (`/sous-traitants/:id`). Head: sous-traitant, chantier, contrat, « Reste à payer » first (DS-06), buttons « Demander le paiement », « Relevé PDF »,
  « Nouvel attachement ». Tabs:
  1. **Compte** — the lines of ST1, each with its source; red / orange states; « dont payé d'avance ».
  2. **Travaux** — contract lines: quantity, price, amount, cumul validated, % done; « Modifier le contrat ».
  3. **Attachements** — list n°, date, amount of the period, cumul, state; a draft opens its form; « Valider » for `SUBCONTRACT_VALIDATE`.
  4. **Déductions** — linked documents with source, amount, decision (Déduire / Offert / À décider); « Ajouter une déduction ».
- **Click budget** (DS-03): monthly attachement = Achats → Sous-traitants → contract → « Nouvel attachement » → type → « Enregistrer » → « Valider »;
  the bon = 1 click from the account to a filled money form.

## 9. Excel in / out
- « Exporter Excel » on the list: the same columns, the filtered rows, a total line.
- « Relevé PDF » of one contract: head, the lines of ST1, the attachements, the deductions with their source; same numbers as the page.
- No import in this step (the contract lines are typed; a bordereau import comes with T27).

## 10. Events, alerts, links to other modules
- Reads `cash_movement` (payments), `stock_move` (exits), `purchase_order_line` (last price), `party`, `project`. Writes only its own tables.
- Every table has the change history (`hydra_enable_history`) and every action an event log line (`SUBCONTRACT_*`).
- No new money alert in this step (the account page and the list show the states). Next: a home card « Attachements à valider » and a money alert
  « Avance ST au-dessus du plafond » (doc 50).

## 11. Steps (one branch each)
| # | Branch | Content | Migration | Tests |
|---|---|---|---|---|
| T24 | `claude/project-thread-9tuxvw` | This spec; contract, attachements, deductions, account, bon, relevé PDF, list and Excel | V87 | `SubcontractTest`, `subcontract.spec.ts` |
| T24b | `claude/project-thread-9tuxvw` | Avenant (ST13), « Remis à » on the stock exit (ST14), home lines (ST15) | V89 | `SubcontractAmendmentTest`, `subcontract.spec.ts` |
| T24c | `claude/project-thread-9tuxvw` | « Pour qui ? » on the payment form (ST16), retention released at réception définitive or by a bank guarantee (ST17) | V90 | D166 |
| T24d | later | RS on the bon (debt to the State in the money core), alert « Avance ST au-dessus du plafond », ST portal | — | — |
| T26 | `feature/c4-lead-account` | The same account reversed: what the main contractor owes us | — | — |

## 12. Acceptance (by hand, in French)
1. Achats → Sous-traitants → « Nouveau contrat »: ST-1, PRJ-A, TTC, retenue 5 %, deux lignes (terrassement 5 000 m³ × 8, pose 5 000 ml × 12). Montant 100 000.
2. « Nouvel attachement »: 2 000 et 1 500. L'écran montre cumul et montant avant d'enregistrer : 34 000. « Valider ».
3. Deuxième attachement : 3 000 et 3 500 → cumul 100 000. Une quantité qui dépasse le contrat est signalée, pas refusée.
4. « Ajouter une déduction » : la sortie de stock du sable (30 voyages), prix proposé = dernier prix de commande, mettre 300 → « À décider » ; « Déduire ».
   Le paiement au loueur d'engins (10 000) → « Déduire ».
5. Payer l'avance (30 000) et la situation n°1 (25 000) par « Demander le paiement ». Le compte dit **21 000 reste à payer**.
6. « Relevé PDF » : mêmes chiffres. Le Contrôle Excel donne le même total sur la liste.
7. Un deuxième ST avec une avance de 30 000 sans travaux : ligne rouge « Trop payé » (avance au-dessus du plafond), pas de bouton « Demander le paiement ».
8. (T24b) Travaux → « Avenant » : +1 000 m³ sur le terrassement et une ligne « Regard de vanne » 4 × 500. Le contrat passe de 100 000 à 110 000 ; une
   baisse sous le cumul validé est refusée ; l'avenant n°1 apparaît sous les travaux et dans le relevé PDF.
9. (T24b) Stock → Sortie depuis le magasin du chantier, « Remis à » ST-1. Le compte de ST-1 dit « 1 sortie de stock remise… pas encore rattachée »,
   l'accueil du chef de projet dit « Sous-traitant : déduction à décider » ; « Rattacher » au prix proposé, puis « Déduire ».

10. (T24c) Argent → Nouvelle opération → Payer « Loueur engins » 1 190 sur PRJ-A, « Pour qui ? » ST-1. Une fois payé, le compte de ST-1 dit « 1 paiement
    fait pour ST-1… pas encore rattaché » ; « Rattacher », puis « Déduire » : « Payé à sa place » = 1 190.
11. (T24c) Travaux → « Libérer la retenue » → Caution bancaire sans numéro : refusé ; avec « CB-7 » : la ligne dit « libérée le … (caution bancaire n° CB-7) »
    et la retenue devient due. « Retirer la libération » la garde de nouveau.

## 13. Open questions (`52`)
H-02 (contract and price per line), H-04 (when the ST is paid), H-05 (who validates the attachement: chef de projet by default), H-06 (retention rate and
duration, advance amount and recovery: 5 % and 10 % by default), H-07 (what we give: deducted at cost by default once decided), H-11 (approval by the public
buyer and the 20 % guarantee), `49` Q2 (the « 8 % » of the ST décomptes).
