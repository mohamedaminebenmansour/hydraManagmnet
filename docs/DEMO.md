# HYDRA Démo — company + scenario pack (T9)

A separate company « HYDRA Démo » with 9 ready-made users, 1 chantier and 11
signalements in every state. Anyone can log in and test the full app without
touching real data.

## How to switch it on

On Render (or any Spring Boot host), set **two** environment variables:

| Variable | Value | What it does |
|----------|-------|--------------|
| `SPRING_PROFILES_ACTIVE` | `demo` | Activates `DemoScenarioRunner` + `DemoTachesScenario` (and the old `DemoDataRunner`, which is now off by default). |
| `HYDRA_DEMO_PASSWORD` | e.g. `HydraDemo2026!` | The password for every demo user (BCrypt-hashed at startup). |
| `HYDRA_DEMO_MONEY` | `true` (optional) | Adds the invented money of « Argent » (T33, see « Money scenario » below). Off by default. |

**Never** set `HYDRA_DEMO_LEGACY=true` on the real server — that would run the
old big seed (`DemoDataRunner`) in the real company. It defaults to `false`;
leave it that way.

If `HYDRA_DEMO_PASSWORD` is blank, the runner logs a warning and creates
nothing.

## The company of the test (T417, `DemoTestCompany`)

One small company for the test by three people (T231, `docs/product/TEST-THREE-PEOPLE.md`). Apart from « HYDRA Démo », which is not made on that server.

| Variable | Value |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `demo` |
| `HYDRA_DEMO_PASSWORD` | the password of the three people |
| `HYDRA_DEMO_TEST` | the number of the round: `1`, then `2`, then `3` |

**To put the data back as new between two people: write the next number and start the server again** (about 30 seconds). A new company « Entreprise Essai 2 » is made, with the same e-mails and the same password. The one before is closed
and kept: nobody enters it, its phones are disconnected, nothing is deleted. The same number again changes nothing; a number already played does not come back.

| Who | Enters with |
|---|---|
| Gérant Essai (who leads the test) | `gerant.essai@demo.hydra.tn` |
| Bureau Essai (chef de projet) | `bureau.essai@demo.hydra.tn` |
| Chef de chantier Essai | `chef.essai@demo.hydra.tn` |
| Chef de pose Essai, of the subcontractor « Terrassement Essai » | no e-mail: the code that the gérant shows (« Sous-traitants », « Accès au téléphone », « Nouveau code »), good once, for 15 minutes |

What is there on the first morning, always the same: one chantier of 900 m with 16 points; the trench accepted to P5; yesterday's trench and yesterday's pipe wait for the office, the photo of the second one is black; one pipe refused
to the chef; one contract with one attachement validated and 2 000 DT paid, 1 470,040 DT left; the team of yesterday; the team of the subcontractor refused once. Open parts: chantier, problems, subcontractors, money. All the others are closed.

**On a test server only, never on the real one.** Test: `DemoTestCompanyTest`.

## Demo data lives in its own company

- Organisation **« HYDRA Démo »** (fixed id `dddddddd-0000-0000-0000-000000000001`).
- 9 users, 1 chantier (`DEMO-01`), 11 signalements — all in that org.
- The real company (created by `BootstrapRunner`) is never touched: no new
  user, project or ticket appears there.
- Re-running is safe: the runner inserts only if absent and skips a ticket if
  one with the same title already exists.

## The demo cast (9 users)

All passwords = `HYDRA_DEMO_PASSWORD`.

| # | Email | Full name (FR) | Company role | Chantier role | Notes |
|---|-------|----------------|--------------|---------------|-------|
| 1 | `gerant.demo@demo.hydra.tn` | Gérant Démo | OWNER | MANAGER | is_owner = true; bypasses every ACL |
| 2 | `achats.demo@demo.hydra.tn` | Responsable Achats | BUREAU | ENGINEER | can create/start/resolve TACHEs |
| 3 | `metre.demo@demo.hydra.tn` | Métreur | INGENIEUR | ENGINEER | uploads a deliverable in #3 |
| 4 | `finance.demo@demo.hydra.tn` | Responsable Financier | CHEF_PROJET | ENGINEER | resolves #4 |
| 5 | `travaux.demo@demo.hydra.tn` | Conducteur Travaux | CONDUCTEUR | ENGINEER | target of several tasks |
| 6 | `chef.demo@demo.hydra.tn` | Chef Chantier | CONDUCTEUR | ENGINEER | creates #9, acts on #10 |
| 7 | `quantites.demo@demo.hydra.tn` | Responsable Quantités | INGENIEUR | ENGINEER | creates #10 |
| 8 | `externe.demo@demo.hydra.tn` | Consultant Externe | SOUS_TRAITANT | — (not a member) | cannot see project tickets |
| 9 | `doc.demo@demo.hydra.tn` | Responsable Documentaire | DOC_CTRL | ENGINEER | document controller |

## One person for each real role (T205, `DemoRolesScenario`)

With `HYDRA_DEMO_MONEY=true`, same password. In the cast above « Chef Chantier » is a conducteur and « Responsable Financier » a chef de projet:
to see what a role really sees, sign in as one of these. All are members of `DEMO-01`.

| Email | Role |
|---|---|
| `equipe.demo@demo.hydra.tn` | Chef d'équipe |
| `chantier.demo@demo.hydra.tn` | Chef de chantier |
| `magasin.demo@demo.hydra.tn` | Magasinier |
| `mecanicien.demo@demo.hydra.tn` | Mécanicien |
| `metreur.demo@demo.hydra.tn` | Métreur |
| `achat.demo@demo.hydra.tn` | Achat |
| `argent.demo@demo.hydra.tn` | Finance |
| `direction.demo@demo.hydra.tn` | Direction |
| `comptable.demo@demo.hydra.tn` | Comptable externe (read only) |

## The demo chantier

- **Code**: `DEMO-01`
- **Name**: « Démo — Périmètre irrigué »
- **Client**: « CRDA Démo »
- **Gouvernorat**: Kairouan
- **Status**: ACTIF
- Created through `ProjectService.create` as the gerant, so folders, the COMMUN
  ouvrage and the default folder ACL matrix are all set up exactly like a real
  chantier.

## The 11 records (with expected state)

Every title starts with « [Démo] ».

| # | Created by | Type | Category | Title | Assigned to | Expected state |
|---|-----------|------|----------|-------|-------------|----------------|
| 1 | gerant | TACHE | DOCUMENT | Préparer le dossier de consultation PEHD | achats | OPEN, due +3 |
| 2 | gerant | TACHE | ACHAT | Demander 3 devis pour le ciment | achats | IN_PROGRESS (achats started it) |
| 3 | gerant | TACHE | TECHNIQUE | Calculer les quantités de l'attachement N°1 | metre | RESOLVED (metre started, uploaded a PDF deliverable, resolved) |
| 4 | gerant | TACHE | ADMINISTRATIF | Déposer la caution définitive | finance | CLOSED (finance resolved, gerant verified) |
| 5 | gerant | TACHE | AUTRE | Réserver la salle de réunion | travaux | CANCELLED (gerant cancelled: « Réunion déplacée sur le chantier ») |
| 6 | gerant | TACHE | DOCUMENT | Envoyer le planning au CRDA | travaux | OPEN, OVERDUE (due -2) |
| 7 | gerant | TACHE | FINANCE | Préparer les salaires d'octobre | finance | OPEN, PRIVATE, no chantier |
| 8 | achats | TACHE | ACHAT | Mettre à jour la liste des fournisseurs | achats | OPEN, no chantier |
| 9 | chef | PROBLEME | PANNE_ENGIN | Tractopelle en panne au PK 1+200 | travaux | OPEN, 1 BEFORE photo |
| 10 | quantites | RESERVE | MALFACON | Enduit fissuré sur la cuve | chef | RESOLVED (chef started, added 1 AFTER photo, resolved; origin CLIENT) |
| 11 | — | DEMANDE | INFORMATION | Demander les attestations d'assurance chantier | achats | OPEN, due +5 |

Plus 2 comments:
- On #2, achats writes « J'attends encore le devis d'Ettaamir ».
- On #6, gerant writes « Urgent, le CRDA l'a demandé hier ».

## How to test

Log in as any demo user (password = `HYDRA_DEMO_PASSWORD`) and walk through:

| Step | Log in as | What to check |
|------|-----------|---------------|
| 1 | `gerant.demo` | Home card « Signalements » shows the demo counts (À moi, En retard, À vérifier). |
| 2 | `gerant.demo` | Tickets list: 11 rows, TACHE chip (cyan `#0891b2`), « Bureau » in the Ouvrage/lieu column for #7 and #8, lock icon on #7 (private). |
| 3 | `achats.demo` | « [Démo] Demander 3 devis pour le ciment » is IN_PROGRESS; the comment « J'attends encore le devis d'Ettaamir » is in the timeline. |
| 4 | `metre.demo` | « [Démo] Calculer les quantités… » is RESOLVED; the « Documents livrés » section shows the PDF (filed in `02_TECH`). |
| 5 | `finance.demo` | « [Démo] Déposer la caution définitive » is CLOSED. |
| 6 | `gerant.demo` | « [Démo] Réserver la salle de réunion » is CANCELLED with reason « Réunion déplacée sur le chantier ». |
| 7 | `gerant.demo` | « [Démo] Envoyer le planning au CRDA » is OPEN with a red « En retard » badge (due 2 days ago). |
| 8 | `finance.demo` | « [Démo] Préparer les salaires d'octobre » (private, no chantier) is visible to finance (assignee). |
| 9 | `externe.demo` | Cannot see #7 or #8 (not creator/assignee, no project). They do not appear in the list or search. |
| 10 | `chef.demo` | « [Démo] Tractopelle en panne… » shows 1 photo (BEFORE). « [Démo] Enduit fissuré sur la cuve » is RESOLVED with an AFTER photo. |
| 11 | `gerant.demo` | Create a new TACHE: the 5th tile « Tâche » is cyan; choosing it hides photos/ouvrage/lieu/responsable and shows « Assigné à » (required) + « Tâche privée » checkbox. |
| 12 | `metre.demo` | Open a RESOLVED TACHE → resolve dialog says « Qu'avez-vous livré ? » and offers « Joindre le document produit » (accepts .pdf, .doc, .docx, .xls, .xlsx, .jpg, .png) when the task has a chantier. |

## What is NOT in the demo

- Money, bordereau, client market, stock and the days of the chantier: only with `HYDRA_DEMO_MONEY=true` (below).
  The old `DemoDataRunner` (off by default, `HYDRA_DEMO_LEGACY=true`) crashes
  in `seedCashTransferMovements`: do not use it.
- No binary files committed: the JPEG and the PDF are generated in code at
  startup (`InMemoryMultipartFile` + `ImageIO` for the image, a hand-written
  minimal PDF for the deliverable).


## Comptes scenario (U6 — DemoComptesScenario)

In addition to the 9 demo cast users and 11 signalements, the demo pack now
creates 6 more users in different account statuses + 1 custom role:

| Email | Name | Role | Status |
|-------|------|------|--------|
| `nouveau@demo.hydra.tn` | Nadia Nouveau | ACHAT | PENDING_FIRST_LOGIN |
| `reinit@demo.hydra.tn` | Rami Réinit | CONDUCTEUR | PENDING (admin reset; password = HYDRA_DEMO_PASSWORD) |
| `dormant@demo.hydra.tn` | Dali Dormant | INGENIEUR | DORMANT (last login 45 days ago) |
| `inactif@demo.hydra.tn` | Ines Inactive | BUREAU | INACTIVE |
| `absent@demo.hydra.tn` | Amel Absente | BUREAU | ABSENT (until +7 days) |
| `exception@demo.hydra.tn` | Elyes Exception | ACHAT + FINANCE | ACTIVE (signed exception) |

Custom role « Magasinier (démo) » with STOCK_VIEW + STOCK_MOVE, assigned to
chef.demo@demo.hydra.tn and travaux.demo@demo.hydra.tn.

See `docs/TEST-COMPTES.md` for the manual test script.


## Money scenario (T33 — DemoArgentScenario)

Only with `HYDRA_DEMO_MONEY=true`. Every name and amount is invented. Written
through the real services (accounts, third parties, the money form, the visas,
invoices, bank import, cash count), in one transaction: if one step fails,
nothing is left half done. Done once: skipped when the demo company already has
a bank account. Off by default because posted money can never be deleted, so a
company with money can no longer be removed (the older demo tests remove theirs).

| What | Content | Shows on |
|------|---------|----------|
| Accounts | « Compte courant Banque Démo », « Compte travaux Banque Exemple », « Caisse centrale », the DEMO-01 cash box held by `chef.demo` | Caisses, État des comptes |
| Third parties | CRDA Démo (client), Tuyaux et Raccords Démo, Quincaillerie Exemple, Station Carburant Démo, Terrassement Démo SARL (sous-traitant) | Tiers |
| Money in | Avance de démarrage 120 000,000 (−45 days), décompte n°1 86 450,500 (−12 days) | Où va l'argent |
| Transfers | 30 000,000 to the works account; 3 000,000 to the site box, confirmed by the chef; 1 500,000 still on its way (−2 days) | Caisses, Mes actions of the chef |
| Invoices | FA-D-101 23 800,000 (15 000,000 paid), FA-D-202 4 165,000 (nothing paid), FA-D-103 5 950,000 (payment waiting for a visa) | À payer |
| Payments | 3 approved and posted (FA-D-101, gasoil 450,000 from the site box, sous-traitant advance 18 000,000); 2 waiting for a visa (9 500,000, 5 950,000); 1 refused (2 200,000, « Le montant ne correspond pas au devis ») | Bons pour paiement, Mes actions |
| Bank statement | 7 lines on the main account: 5 linked, 2 bank fees (35,400 and 12,500) left to explain | Banque, À expliquer |
| Cash count | Site box counted 2 530,000 for 2 550,000 expected: a gap of 20,000 | Comptages, Écarts de caisse |
| Client market (T40, `DemoMarcheScenario`) | DEMO-01: bordereau of 5 articles, 1 200 000,000 HT; market AO-DEMO-01 with CRDA Démo; décomptes n°1 (125 600,000 HT) and n°2 (111 200,000 HT) issued; 3 site entries accepted. Two checks speak on purpose: 14 regards for 12 in the market, 1 900 ml of pipe billed for 1 700 laid | Marchés clients, Accueil |
| Chantiers (T30) | DEMO-01 gets a market of 1 200 000,000 (its advance is 10 %); a second chantier « Démo — Station de pompage » (market 380 000,000, `finance.demo` manager) pays its sous-traitant 26 000,000 (−6 days) before any receipt: « payé plus qu'encaissé » above the 20 000 limit | Tableau de bord, État des comptes |
| Purchases and stock (T206, `DemoStockScenario`, played by `achat.demo` and `magasin.demo`) | Three articles; one order of 16 220,000 HT to Tuyaux et Raccords Démo with its number and its visas, received in part (400 ml of tube on 600, 40 elbows); one draft order of cement; one price request with one quote; 120 ml taken for the work, 280 ml left | Commandes, Réceptions, Stock, Sorties, Demandes de prix |
| Days of the chantier (T206, `DemoTerrainScenario`, played by `chantier.demo`, `metreur.demo`, `finance.demo`) | Contract ST-DEMO-01 with Terrassement Démo SARL (105 000,000 HT), attachement n°1 validated (26 950,000 HT) and n°2 to validate; « Équipe de pose » and three sheets of the day; the tractopelle broken since yesterday; 30 bags of cement and two masons asked; one work in plus with its photo | Sous-traitants, Fiches du jour, Engins, Demandes du chantier, Travaux en plus |
| Prévision (T31) | Typed lines: « Décompte provisoire n°2 » 95 000,000 in 24 days (DEMO-01), salaries 22 000,000 every month on the 28th, leasing 3 800,000 on the 5th, a guarantee of 40 000,000 in 60 days; tax calendar left on the proposed dates (amounts « à saisir ») | Prévision, Tableau de bord, Récap du lundi |

Balances after the seed: main account 132 450,500, works account 12 000,000,
site box 2 550,000. Test: `DemoArgentScenarioTest` (each test rolls back).
