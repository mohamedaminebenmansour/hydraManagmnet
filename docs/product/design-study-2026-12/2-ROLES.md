# 2. What each role must see and touch

22/12/2026. **Proposals.** Problems of each role: [7-ROLE-REVIEW.md](../planning-2026-12-22/7-ROLE-REVIEW.md); routines: `docs/core/ROLES-ROUTINES.md`. Not repeated here.
No user was watched. The numbers of taps come from the code, except « Target ».

## The rule for all roles

The home page answers three questions, in this order: **What must I do? What is late? What came back to me?**
A person who gives data receives an answer the same day. Otherwise the person stops giving it.

## Taps per task

| Role | Task of every day | Today | Target | What makes the difference |
|---|---|---|---|---|
| Gérant | Know the money available | 0 | 0 | On the home page |
| Gérant | Approve one payment | 3 | 1 or 2 | Buttons in the line; 1 if the proof is seen on the home page |
| Gérant | Know who blocks | — | 1 | PR #187 |
| Finance | Pay an invoice in full | 2 | 2 | Good already |
| Finance | Pay 10 ready invoices | about 20 | 4 | Checkboxes and one action bar; one payment order each, same rules |
| Finance | Transfer from the bank to a box | 3 fields + 1 | same | Good already; the same button everywhere |
| Finance | Explain a bank line | 2 or 3 | 1 | « C'est bien ça » on a sure proposal |
| Site manager | Send a cash ticket | 3 + photo + amount | 1 + photo + amount + send | Direct « Bon de caisse » button |
| Site manager | Know if the ticket is accepted | 2 and a search | 0 | PR #183 |
| Buyer | See late deliveries | 1 | 1 | Good already |
| Storekeeper | Give material out | long form | 3 fields + 1 | Separate short « Sortie » |
| Métreur | Prepare an attachement | types everything | checks proposals | Accepted site quantities proposed |
| Accountant | Receive the month | 1 export | 1 | Good already |

## Role by role

### Gérant — decides in two minutes, on the phone
- **First look**: money available · lowest week to come · money owed to us and late.
- **Main button**: none. The page itself is the list of decisions.
- **Menu**: Accueil, Chantiers, Argent, Achats, Stock, Réglages.
- **Makes the work easy**: the proof visible without opening; the name of the person who blocks; never the same question twice.
- **Avoid**: a dashboard with more than six figures.

### Finance — works four hours a day in lists, on a computer
- **First look**: lines left to explain, in TND · oldest unchecked ticket · payments without a source.
- **Main button**: « Nouvelle opération ».
- **Makes the work easy**: narrow menu, keyboard (Ctrl K, arrows, Enter), next line without returning, same filters the next morning.
- **Avoid**: big cards with little information. This person needs dense, calm tables.

### Site manager — thirty seconds, one hand, sun, little time
- **First look**: refused tickets · waiting tickets · refill on its way.
- **Main buttons**: Bon de caisse, Réception, Travail, Problème. Four, 64 px high at least.
- **Menu**: five pages: Accueil, Mes saisies, Ma caisse, Problèmes, Chantier.
- **Makes the work easy**: photo first, amount second, everything else proposed or left to the office.
- **Avoid**: tables, codes, lots, accounting words, costs of the site.
- If reading is hard: icon, number and one word. Research on people who read little gives the best completion with pictures rather than text or voice only [L1].

### Project manager and conducteur — several sites, moves all day
- **First look, per site**: work done against money spent · overruns · problems open for more than 7 days.
- **Main button**: « Nouvelle commande » or « Nouvel attachement », by right.
- **Makes the work easy**: the site page opens on progress, money and problems; folders come after.
- **Avoid**: asking this person to classify each expense alone.

### Métreur — quantities, and nothing twice
- **First look**: accepted quantities not yet in an attachement · overruns.
- **Makes the work easy**: the proposed quantity beside the signed one, with the difference.
- **Avoid**: copying a quantity alone into a signed document. A person always confirms.

### Buyer — compares and chases
- **First look**: late orders · deliveries without a price · price above the last one.
- **Main button**: « Nouvelle commande ».
- **Makes the work easy**: last price and supplier on the order line (exists), one button to repeat an order.

### Storekeeper — hands full, at the counter
- **First look**: what arrives today · difference of the last count.
- **Main buttons**: « Entrée », « Sortie ».
- **Makes the work easy**: article found with a few letters, diameter and pressure in large, usual receivers first.

### Accountant — once a month, from outside
- **First look**: months ready to export · missing papers.
- **Makes the work easy**: one file, always the same columns.
- **Avoid**: any other menu. This person does not come back to learn.

### Quality, safety, engineer
- **First look**: open problems with a photo, oldest first.
- **Main button**: « Signaler ».

### Subcontractor and worker
- No page for now. The subcontractor receives a PDF. Review after the trial.

## Automatic, mixed, human: how it looks

| Level | On the screen | Example |
|---|---|---|
| Automatic | Grey text « Fait par HYDRA » and « Pourquoi ? » | Bank line with the same amount, date and reference |
| Mixed | Proposal in blue, with « C'est bien ça » and « Autre » | Nature of a ticket |
| Human | Empty field or two buttons, no proposal written | Payment, RIB, cash gap |

A person must see the difference at once: what HYDRA did, what it proposes, what waits for a decision.
