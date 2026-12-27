# A new chantier from A to Z, by hand

Done on 27/12/2026 in the running app, on a computer (1280 px) and a phone (375 px), with an empty
company « SOC-A » and one chantier « PRJ-B ». Everything is invented. Everything was done by clicking,
as the person of each role, never by writing in the database. No application code was changed.
Numbers like **[26]** are the numbers of the pictures (140 screens, on a private page of the owner).

## 1. The answer in short

- **Creating the chantier is good.** A name is enough. The mistakes of the last review are now refused with a clear sentence.
- **The first day of work is not ready.** Five times somebody is stopped, and the reason is on another page, in the hands of another person.
- **One bug touches money:** a contract value typed with decimals becomes ten times bigger, in silence (W1). Repair it first.
- **More than two roles must see a chantier: yes.** Seven do today, and that is right. What is wrong is what each one finds inside (§3).
- Of 140 screens: 71 good, 44 to improve, 25 broken.

## 2. The path

| Step | Who | Result |
|---|---|---|
| Company: papers, size, 7 people | Gérant | Works. « Mise en route » is in the right order |
| Create the chantier, with mistakes on purpose | Gérant | Works, except the amount (W1) and « Fermer » (A1) |
| Team, visas | Gérant | Works, in three places (T304) |
| Price list from an Excel made for the test, 8 articles | Gérant | Quantities, prices and total right (373 843,125). Titles wrong (W2) |
| Place in the stock, cash box | Gérant | Works, but nobody tells you to do it (B2, B4) |
| Plan, contract, photo, test report, delivery paper | Gérant | Filed. Slow (T307), not found by the search (T309) |
| Trench, 2,5 m3, with a photo | Chef de chantier, then conducteur | Works: 2,5 m3 on article 101 |
| Order 200 × 12,500 = 2 500,000 | Buyer, then chef de projet | Works: BC-2026-0001, after leaving to create the article (B3) |
| Delivery with the photo of the paper | Magasinier | Refused (B1). Works after the gérant changes a box: stock 200 |
| Receipt of 45,500 | Chef de chantier, then finance | Refused while the box is empty (B4). Then paid: 1 000,000 → 954,500 |
| Contract with the client | Gérant | Form opened, **not finished** in this test (W12) |

### Clicks and time lost
Counted on the path I followed. Typing is not counted. Times are not measured with real people.

| Task | Clicks today | Could be | Why |
|---|---|---|---|
| Create, the minimum | 5 | 2 | Four steps, one is only « Suivant » |
| Add 1 person with the right to add a photo | 5 | 3 | Role and box to choose by hand |
| Team of the test (2 more people, 2 responsables) | about 20 | about 8 | Person, then responsable, then visa |
| Place in the stock | about 10 | 1 | Company depot first, then the depot of the chantier |
| Add one plan | about 6, 8 fields on screen | 3 | Title and type by hand |
| Article missing in an order | leave, create, come back, start again | 2 | No « Créer cet article » in the order |

The real loss is not clicks. It is **calling somebody**: B1, B2, B4 and B5 need the gérant while the lorry or the shop is waiting.

## 3. Who sees the chantier

« Expected » is `FolderAccessService` (MATRIX), `docs/product/ROLES-AND-ACCESS.md` and T303.

| Role | In the list | Create | Prices | Folders expected by the code | Folders seen | What the work needs |
|---|---|---|---|---|---|---|
| Gérant | all | yes | yes | all | all 9 | nothing more |
| Chef de projet | own | yes | yes | all but Finance | same | nothing more |
| Conducteur de travaux | own | no | yes | Technique, prices, Exécution, HSE, Sous-traitants | same | read « Bons de livraison » and « Qualité » |
| Chef de chantier | own | no | no | Exécution, HSE | same | **read « Plans » and « Fiches techniques »**, add test reports |
| Magasinier | own | no | no | Exécution | same | **read and add « Bons de livraison »**, read the orders without prices |
| Finance | all | no | yes | Achats, Finance (read only) | same | **add a paper in Finance** |
| Buyer | all | no | no | Achats | same | read « Fiches techniques » |
| Chef de chantier **not** on it | no | no | no | nothing | nothing | nothing |

- The screens agree with the code. The code does not agree with the work → **T303** is still true, and is more serious than we wrote.
- The person who is not on the chantier sees an empty list, and the address says « Chantier introuvable, ou vous ne le voyez pas. » Good.
- **The rule I advise:** office jobs that serve every chantier see all of them (gérant, direction, finance, buyer). Site jobs see only the chantiers where they are named. This is the rule in the code today: keep it.
- Every member sees the 8 tabs. « Règles » and « Processus » serve only the gérant and the chef de projet. For the chef de chantier and the magasinier show: Tableau de bord, Dossiers, Quantités, Équipe → T322.
- My judgement, not a measured fact. Confirm the last column with the first company.

## 4. The standard folders

HYDRA creates 8 main folders and their sub-folders alone. **Keep this list.** The names are the words of the trade.

| Folder | Advice |
|---|---|
| Administratif | Add « Autorisations » (road works, crossings, land): a pipe network waits for them |
| Technique | Add « Topographie » (levels, setting out). « Bordereaux et DQE » keeps its own rights: right |
| Exécution | Enough. This is the folder of the site |
| Qualité / Réception | « Essais de pression et désinfection » and « Béton » in place of one « PV d'essais ». Add « Plans de récolement » |
| Achats | Open « Bons de livraison » to the magasinier (T303) |
| Finance | Finance must be able to add a paper by hand (T303) |
| HSE & Environnement | Write « Sécurité et environnement »: HSE is not a word of the site |
| Sous-traitants | Enough |

Not wrong but confusing: « Attachements » (Exécution) and « Décomptes client » (Finance) are two steps of one job. One sentence in each empty folder is enough.
All of this belongs to **T310** (after three people tried it, T231). Remove the codes on the screen (« 02_TECH »). Do not add free folders inside folders: a beginner would lose papers.

## 5. Problems, the worst first

« new » = no task yet. The parent session gives the numbers.

### Blocks the work

| Id | Problem and how to see it | Task | Where |
|---|---|---|---|
| B1 | **Delivery refused at the last click.** Add a magasinier from « Équipe » without touching « Peut déposer des documents » (off). As the magasinier, receive an order with a photo → « Vous n'avez pas le droit de téléverser dans ce projet » [88]. After it is unblocked, « Télécharger » on their own delivery → « Téléchargement impossible, Dossier introuvable » [90] | T303 | `member-panel.component.ts:66`, `FolderAccessService.java` MATRIX « 05 » |
| B2 | **No place in the stock.** New chantier → try to receive. First create « Dépôt central », then the depot of the chantier, in Stock → Plus → Emplacements. « Dossier de départ » does not say it [50] | new | `site-start-words.ts`, creation in `ProjectService.create` |
| B3 | **Article missing = dead end.** New order → type an unknown article → « Aucun article de ce nom. » The supplier can be created there, the article cannot [76] | new | `stock/order/order-lines.component.ts:22` |
| B4 | **Empty cash box.** The receipt is refused after everything is filled: « Solde insuffisant dans la caisse… » [95] | T325 + one line in « Dossier de départ » (new) | `site-start-words.ts` |
| B5 | **The chef de chantier cannot open a plan** [114, 118] | T303 | `FolderAccessService.java` MATRIX « 02 » |

### Wrong

| Id | Problem and how to see it | Task | Where |
|---|---|---|---|
| W1 | **Money ×10.** New chantier, step 4, type `350000,5` or `350000.5` → the box keeps **3 500 005**. `-5000` becomes 5 000. No message. Tried twice [26] | new, first | `site-form.component.html:219`: `p-inputNumber` without decimals. Use the decimal box of T312. Check the same component in `ouvrages-tab.component.html:117-139` |
| W2 | **Titles inside titles.** Import a list with the titles TERRASSEMENTS, CONDUITES, RESERVOIR (no number) → « BORDEREAU / TERRASSEMENTS / CONDUITES / RESERVOIR » [40]. In « Quantités » the concrete is under TERRASSEMENTS [44]. Only roman or numbered titles close the title before | T323 | `BordereauImportService.java:655-663` |
| W3 | **An article cannot get its ouvrage any more.** « Activer quand même » with 3 lines without ouvrage → « Affecter à… » is gone [42]. The question does not say it [41] | new | `bordereau-tab.component.html:72` (`isDraft()`) |
| W4 | List of prices 373 843 beside a signed amount of 350 000: no word about the gap | new | activation dialog, « Dossier de départ » |
| W5 | The order says « le chef de projet puis la Direction doivent le viser ». Here only the chef de projet decides [80] | T321 | `stock/bc-detail.component.ts:75` and `:216`: fixed text. Take the steps from the server |
| W6 | « Voir » on an order to decide shows the circuit, not the article, the price or the supplier [82] | new | `process/process-timeline.component.ts`, link in `process/approval-desk.component.ts` |
| W7 | « Règles » for everybody but the gérant: « Aucun » where people **are** set, with live switches and « Marquer absent ». The server refuses, after the click [111, 130, 131] | new | `project-rules-tab.component.html`: `canManage` hides only one button. Best: hide the tab |
| W8 | Delivery: « Laissez « Compté » vide », then refused because it is empty [86] | new | `stock/bl-form.component.ts:56` and `stock/delivery/delivery-line.component.ts:21` |
| W9 | Work to check: 2 for the chef de projet, 1 for the conducteur, 2 in the list. « Ce soir » counts « Siège » as a chantier [53] | T315; « Siège » new | `backend …/place/Evening.java` |
| W10 | The buyer sees every chantier, and « Utilisateurs » says « Sans chantier » [15] | new | `users/user-status.ts` |
| W11 | Holder of the box saved, and « Cette caisse n'a pas de détenteur » stays until the page is opened again [49]. Same on the home page of finance: 1 000 after paying 45,500 [97] | new | `cash/pot-ledger-panel.component.ts:127`, `cash/count/cash-box-card.component.ts:55`, `home` |
| W12 | « Créer le marché client » leaves the chantier. The form asks the chantier again, and the client typed at the creation (MO-A) is not in the list [46, 47] | new | `site-start-words.ts:27`, `market/market-form.component.ts` |

### Annoying

| Id | Problem | Task |
|---|---|---|
| A1 | « Fermer » in the creation loses everything, no question [28] | T305, T317 |
| A2 | Add a document: 8 fields, title not taken from the file, « Titre et type requis » and the file is lost, « Pending », « KB » [58, 59, 62] | T307 |
| A3 | A document has no approve and no rename, does not say its folder, the old revision is not marked « remplacée » [61, 63]. Ctrl K does not find it [64]. No link from the chantier to the register [66] | T309 |
| A4 | « Place libre » beside « Déjà prêt : responsable »; the chef de chantier is an « Ingénieur » [30] | T304 |
| A5 | Rules named « Paiement, équilibrée, grand », replaced rules still listed [36] | new |
| A6 | Import preview: titles counted as « avertissements », no price, `850.5` with a dot [39]. « La version active sera archivée » when there is none [41] | T323 |
| A7 | The « Fonction » of a new person is lost [13]. 17 jobs without a word [13] | T308 |
| A8 | « Rien à faire. Tout est à jour » in an empty company [3] | new |
| A9 | Phone: the steps of the creation are cut [21]; « ApprouverSupprimer » in the rights by folder [11]; messages cover the title | new |
| A10 | 12 buttons on the home page of the chef de chantier [67] | T322 |
| A11 | « mL » for metres reads as millilitre [78]. « Importée » on a photo taken by hand [71] | T321 |
| A12 | 13 types of chantier before the name, ten technical fields for one tank [17, 20] | new |
| A13 | Folder page without title or name of the chantier, « 0 document(s) », codes [55, 56] | T310 |
| A14 | Finance accepts the receipt, then must also press « Exécuter » [96, 97] | new, ask the owner: two looks may be wanted |

## 6. The review of 27/12/2026: repaired or still true

| Point of `REVUE-2026-12-27.md` | Now |
|---|---|
| 1. Folder page cannot be read (T300) | **Repaired**, computer and phone [60] |
| 2. « Règles » says the opposite (T301) | **Repaired** for the gérant [36]. New fault for the others: W7 |
| 3. Revision refused (T302) | **Repaired** for the normal case: Rev.0 → Rev.A [63]. The free name « V2.1 » and two people at once were not tried again |
| 4. Default rights (T303) | **Still true**, worse: it stops a delivery (B1) |
| 5. Who does what, five places (T304) | **Still true** |
| 6. Creation lets mistakes in (T305) | **Repaired:** double click, code already used, impossible date, short date, end before start. **Still true:** « Fermer ». **New:** W1 |
| 7. Delete or close a chantier (T306) | Not tried again |
| 8. Adding a document (T307) | **Still true** |
| 9. A person who left; phone and « Fonction » lost (T308) | « Fonction » lost: **still true**. The rest was not tried again |
| 10. Rename, approve, find (T309) | **Still true**, but the question before deleting is now clear [65] |
| Decimals of site work (T312) | **Repaired:** 2,5 stays 2,5 [70] |
| « Cette page n'est pas dans vos droits » (T320) | A clear message is shown for « Utilisateurs » [133]. Other pages not tried |

## 7. The best design I recommend

No new module. Fewer questions, and a list that ends with « ready to work ».

**Creation: one page.** Name (the only one needed), client, signed amount, start, end. Type, code and ouvrages under « Plus de détails ». The amount is read back in words: this alone would have shown W1. People are not asked here, they are the first line of the list below.

**« Avant le premier jour »** in place of « Dossier de départ », same block, two lines more. Each line does the thing on **this** chantier and does not open an empty list:

1. Bordereau
2. Équipe
3. Dépôt du chantier: one button « Créer » (and the central depot if there is none)
4. Argent dans la caisse: the holder, then « Donner une avance »
5. Contrat du client: opened with this chantier and this client

**« Équipe »: one line per person.** Person, place in the chantier (filled from the job), and one sentence: « Voit les plans, pas les prix. Tient la caisse. » Rights and visas follow the place. The box « Peut déposer des documents » goes away. « Règles » stays for the gérant only.

**Add a document: file first.** Title from the file, type from the folder, one button « Ajouter ». If the title exists already: « C'est une nouvelle révision ? ».

Try the sketches with three people (T231) before building them. B1 to B5 and W1 do not need that test: they are faults.

### Order of work
1. W1 (money).
2. B1 and B5 together: T303.
3. B2, B3, B4: small, and the first day works.
4. W2 with T323, W3, W12: the price list and the contract.
5. W5 to W8 and W11: sentences and pages that say the wrong thing.
6. T307, T309, then T304 and T310 after the test with three people.

## 8. What was not tested

- A real, messy Excel price list (T323): the file of this test was clean and small.
- Finishing the contract with the client, an invoice, a situation, a décompte.
- Two people changing the same thing at the same time. Slow network. The phone app itself: the phone pictures are the web page at 375 px.
- The jobs Direction, Métreur, Qualité, HSE, Mécanicien, Chef d'équipe, and a subcontractor.
- Real people. The verdicts are the judgement of one reviewer.
