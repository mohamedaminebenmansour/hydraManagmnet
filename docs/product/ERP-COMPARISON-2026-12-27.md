# HYDRA compared with the products that exist

> 27/12/2026, claude (account2). Research and reading only: no code changed, no product tried, HYDRA not run.
> HYDRA was read on `main` at `421945d1`; PR 319 (`feature/road-8-proof`: proofs behind each paper, one inbox) is **counted here as built**, from its documents; it was not merged on that day.
> It updates [`08`](../plan-metier/08-BENCHMARK-LOGICIELS.md), [`13`](../plan-metier/13-BENCHMARK-PAR-MODULE.md) and [the comparison of 22/12](planning-2026-12-22/4-MARKET-COMPARISON.md). **It corrects one sentence of `13`**: « nobody covers this company from end to end » can no longer be written without a proof. Products from Tunisia and Algeria now cover large parts of it.
> The opinions are Claude's and are not approved. Task lines are proposals (§8).

## 1. The answer on one page

**HYDRA is not alone, and it is late on one thing only: being used.**

The rival to watch is not Procore. It is a cheap product from the region, in Arabic and French, that a company can try today. On 27/12/2026 at least four such products say they do a good part of what HYDRA does. One of them, Bativis, sells in dinars from 39 TND a month.

**Where HYDRA is better** (on paper and in tests, not yet in real life)
1. **The cash of the site.** Boxes, tickets, blind count, refill, bank matching. Only iMOZ and MAB (Morocco) mention cash among the regional products, without detail.
2. **What a subcontractor is owed, and why.** Work, retention, advance, material given, his answer to the statement. Almawarid is close; the others say much less.
3. **The proof.** Each paid or billed quantity keeps its days, places and photos, and one metre is paid once. From a payment one goes back to the photo, and on to the client's money. No page we read describes this whole path (PR 319).
4. **Fair to both sides.** The subcontractor can contest a line, and what he waits for is written with its hour. We did not find this elsewhere.

**Where HYDRA is worse**
1. **No real user.** Swifto says 500+ companies and MAB says 100+ (their own figures). HYDRA has zero finished real months.
2. **No client invoice.** It stops at the décompte. Swifto, Almawarid, iMOZ, MAB and Graneet all go on to the invoice.
3. **Arabic is a list of words under the French ones**, not yet read by an Arabic reader. Bativis, Almawarid and Rochemère offer the whole screen in Arabic, from right to left.
4. **No workers' pay.** HYDRA counts days and stops there. Bativis puts pay on its first page.
5. **No price revision and no tender.** Almawarid, Rochemère and Graneet calculate the revision. iMOZ starts from the tender.

**Where HYDRA is too heavy.** The design plan counted 56 pages in the menu. The code holds 48 automatic controls (`guard/Control.java`). The menu is now simple by default, which is right, but every page behind it still has to be kept correct. No company of ten people asked for this quantity.

**What a small company would miss on the first day**: its invoice, the pay of its workers, a whole screen in Arabic, a phone app installed and proven, and somebody who answers when it is stuck.

**Would a customer pay?** Probably for two sentences: « I know what I owe each subcontractor » and « I know where the cash went ». Nobody will pay more for the map, the pieces of a reservoir or the memory of problems until a real site has used them. **This is an opinion: no price was ever tested.**

**The decision this page supports**: stop adding. Put one real month through HYDRA, then sell a small HYDRA (site, subcontractor, cash, décompte), not the big one.

## 2. How to read the facts

| Mark | Means |
|---|---|
| **[O]** | Official page of the product, opened on 27/12/2026. It says what the seller claims, not that it works |
| **[S]** | Read only in the summary of a search engine; the page itself was not opened |
| **[T]** | Third party: comparison site, press or a competitor. Weaker |
| **not stated** | The pages we opened do not say it. **It does not prove that the product lacks it** |

Capterra, Software Advice and TrustRadius refused automatic reading, and the Google Play pages came back empty. So **the user complaints of this page are thin**, and mostly second hand. For the regional products **we looked for no reviews one by one, and the searches showed none**. The cheapest way to know more is to ask three companies.

## 3. The table

### 3.1 Who, price, start

| Product | For whom | Public price | How a project starts; folders and access |
|---|---|---|---|
| **Procore** (USA) | Contractors, owners, trades; large | No amount. A yearly fee by product and by the volume of works, users unlimited [O](https://www.procore.com/pricing). An outside estimate says 15,000 to 80,000 USD a year [S](https://www.scanmanifold.com/blog-posts/procore-pricing-2026-contractors) | A long form, or a project template prepared before; each person receives a permission template [O](https://support.procore.com/products/online/user-guide/company-level/portfolio-company/tutorials/create-a-new-project). A folder can be private [S](https://support.procore.com/products/online/user-guide/project-level/documents/permissions) |
| **Autodesk Forma Build** (ex Construction Cloud) | Same, strong on plans | On quote [O](https://construction.autodesk.com/pricing/). A comparison site says from 165 USD per user and month [T](https://www.selecthub.com/p/construction-management-software/autodesk-build/) | Not verified |
| **Odoo** | Any small company, 1 to 250 people | One app free. Standard shown at 35.20 CAD and Custom at 57.90 CAD per user and month, first-year discount [O](https://www.odoo.com/pricing). Construction add-ons: 27 to 1,500 USD in the list we read [O](https://apps.odoo.com/apps/modules/browse?search=construction) | Not verified |
| **ERPNext** | Any company with a technical person | Software free; hosting from about 5 USD a month, installation from 2,000 USD [T](https://www.erpresearch.com/pricing/erpnext) | Projects, tasks, time, costs [O](https://docs.frappe.io/erpnext/projects); template and access not stated there |
| **Graneet** (France) | 2 to 100 M€ of turnover | Not public; plans for 3, 7, 15 users [O](https://www.graneet.com/fr/tarifs). A search summary gives 249 € a month from directories; no page opened confirms it | Rights and approval circuits from the second plan [O](https://www.graneet.com/fr/tarifs) |
| **Obat** (France) | Craftsmen, up to 50 people | About 25 to 129 € a month before tax, 20 € per person added [O](https://www.obat.fr/tarifs/) (the columns were read by a tool: check) | Rights by role |
| **Sage Batigest Connect** (France) | Small building firms | From 36, 55 and 122 € a month [S](https://quel-logiciel-btp.fr/solution/sage-batigest); the official page refused to open | Not verified |
| **Alobees** (France) | 5 to 100 people, site side | From 90 € a month, plus 10 € per user [O](https://www.alobees.com/tarifs) | Own folders with controlled access [O](https://www.alobees.com/) |
| **Kalitics** (France) | 700+ companies (its figure), public works included | Not stated [O](https://www.kalitics.com/) | Not stated |
| **Bativis** (Tunisia, Morocco, Algeria) | Small building firms | **39, 99 and 249 TND a month** before tax; 14 days free [O](https://bativis.com/pricing) | Import of sites, workers and suppliers from Excel [O](https://bativis.com/); roles owner, admin, chief; finer rights in the top plan |
| **Swifto** (Tunis) | Any small company, with a BTP page | **59.9 TND (5 users) and 270 TND (10 users) a month** [O](https://www.swifto.io/tarifs.html) | Rights by profile; purchases tied to a site [O](https://www.swifto.io/pages/solutions/erp-btp.html) |
| **UniGes Chantier** (Sfax) | Building and public works | Not stated [O](https://unilog.tn/nos-produits/gestion-chantier-btp/) | Not stated |
| **Deluxe BTP** (Tunis) | Craftsmen to groups; a Windows program | Not stated [O](https://deluxe-informatique.com/deluxe-plugin-btp.php) | Project tied to market, client and control office; user rights and a log |
| **Almawarid** (Oran) | SMEs of Algeria | Not found; 14 days of trial [O](https://almawarid.app/logiciel-gestion-chantier-algerie/) | Short form, then six building phases with weights; the site chief sees only his sites |
| **Rochemère** (Algeria) | Building and public works | Pilot free for 30 days, one real contract, 5 users; price not stated [O](https://www.rochemere.co/) | Company, then name, code, type, budget, dates; eleven ready roles [O](https://www.rochemere.co/docs/fr/organisation/equipe-et-acces) |
| **iMOZ BTP** (Casablanca) | Building, public works, roads | Not stated; users unlimited [O](https://imozbtp.com/) | The file is born at the tender, with its price list |
| **HYDRA** | Small hydraulic-works firms | **None, never tested** | A short form, a list of what is missing, the price list from Excel; folders by role, changed by the company |

Also found in Tunisia, not studied: [AirDevis](https://airdevis.fr/pays/tunisie/) (quotes and invoices, 99 to 429 TND a month, not joined to El Fatoora) [O] and [eFactureTN](https://efacturetn.com/fr/facture-electronique-btp-construction) (progress bills, 10 % retention, electronic invoice) [O].

### 3.2 Site and money

| Product | Daily site report | Paying a subcontractor | Bill to the client | Site cash box | Phone without network | Arabic / French |
|---|---|---|---|---|---|---|
| **Procore** | Very complete: people, machines, deliveries, delays, weather… [O](https://support.procore.com/products/online/user-guide/project-level/daily-log) | Needs an approved contract and an open billing period first [O](https://support.procore.com/products/online/user-guide/project-level/invoicing/tutorials/about-subcontractor-invoices) | Yes, fed by the approved subcontractor invoices [S](https://support.procore.com/products/online/financial-management-user-guides/specialty-contractor-financial-management-user-guide) | Not stated | Only what was opened before; sent later [S](https://v2.support.procore.com/faq-can-i-use-procores-mobile-application-offline) | French on the help site; no Arabic in that menu |
| **Autodesk** | Yes; a published log is closed [S](https://knowledge.autodesk.com/search-result/caas/CloudHelp/cloudhelp/ENU/BIM360D-Mobile-Apps/files/About-the-BIM-360-iOS-Mobile-App/GUID-15B4EBC1-6A43-4E52-9C69-D069434C31A6-html.html) | Not verified | Not verified | Not verified | Yes [S](https://construction.autodesk.com/resources/autodesk-build/onboarding-to-autodesk-build/) | French yes, **Arabic no** [O](https://help.autodesk.com/view/BUILD/ENU/?guid=Supported_Languages) |
| **Odoo** | Not verified | Add-ons | Add-ons with retention, in the American form [O](https://apps.odoo.com/apps/modules/browse?search=construction) | Not verified | Not verified | Not verified. No Tunisian page in the official list [O](https://www.odoo.com/documentation/19.0/applications/finance/fiscal_localizations.html); 51 add-ons answer « tunisia »: El Fatoora, withholding, pay [O](https://apps.odoo.com/apps/modules/browse?search=tunisia) |
| **ERPNext** | Not stated | « Subcontracting » means a factory that works our material, **not a site** [O](https://docs.frappe.io/erpnext/subcontracting) | Invoices by time or stage | Not verified | Not verified | Not verified |
| **Graneet** | Spoken report, written by AI [O](https://www.graneet.com/fr) | Direct payment by the client | Situations, retention, revision, final account | Not stated | Not stated | Arabic not stated |
| **Obat** | Not stated | Not stated | Situations, retention | Not stated | Not stated | Arabic not stated |
| **Alobees** | Photos, messages, reports | Not stated | Not stated | Not stated | The site asks for a connection | Arabic not stated |
| **Kalitics** | Report and photos in one message | Yes, with direct payment | Situations, retention, final account | Not stated | Not stated | Arabic not stated |
| **Bativis** | Not stated; days of workers **and automatic pay** | Not stated (suppliers only) | Not stated | Expenses with a photo read by a machine | **Yes**, saved then sent [O](https://bativis.com/) | **Both, right to left** |
| **Swifto** | Not stated | Orders, invoices, payments, what is owed | Situations, retention, withholding | Not stated (its « caisse » is for shops) | Its sales apps work offline [O](https://www.swifto.io/pages/fonctionnalites/mobile.html); nothing for a site | Arabic only for notifications |
| **UniGes** | Yes | Follow-up; payment not stated | Not stated | Not stated | Android app; offline not stated | Arabic not stated |
| **Deluxe BTP** | Daily attachements with teams and machines | Named, not described | **Décomptes from the measurement sheet**, withholding, advances | Not stated | Not stated | Arabic not stated |
| **Almawarid** | People, work, weather, photos; **two days of silence are said** | **Contract by metre, validated work, retention, advance; never pays more than the net due** | Numbered situations, revision, retention, then invoice | Not stated | Not stated for this module | **Both** |
| **Rochemère** | One entry a day, signed then locked [O](https://www.rochemere.co/docs/fr/chantier/journal); its first page also promises a chat with photos, positions and voices turned into text | Weak: the paid amount is typed by hand [O](https://www.rochemere.co/docs/fr/projet/sous-traitance) | Situations, revision, penalties, retention, final account | Not stated | **Only the diary and the days**, waiting in the browser [O](https://www.rochemere.co/docs/fr/chantier/mobile-et-hors-ligne) | **Both, right to left** |
| **iMOZ** | Yes, on a phone [O](https://imozbtp.com/fonctionnalites/suivi-travaux-production) | Situation of each one | Attachement to décompte in one press, guarantees | **Partly**: small site expenses | Not stated | Arabic not stated |
| **HYDRA** | Yes, and an evening page that nobody writes | Yes, the richest we read; above the due it **warns** | Décompte, retention, advance, withholding. **No invoice, no revision** | **Yes, the richest we read** | Built in the phone app, **never on a real phone** | French; **some Arabic words** |

GestiumERP (Algeria) and MAB (Morocco) were also read: both go from measured work to a bill with retention; neither states offline or a price ([GestiumERP](https://www.cirtasoft.com/logiciel-btp-algerie/), [MAB](https://mab.nsynergy.ma/)) [O].

**Near the map idea**: [Aimsio](https://aimsio.com/industries/pipeline-construction/) (pipelines) follows work by section and crew, works fully offline and bills from the measured quantities [O]. So the idea is sound, and it is not new. In India, [Onsite](https://onsiteteams.com/pricing) joins days, pay, subcontractor bills and client bills for about 200 USD per user and year [O]: a good model of a small, cheap, complete product.

### 3.3 What users complain about

| Product | Complaints | Source |
|---|---|---|
| Procore | Price, long to learn, slow with big files, weak offline, price that rises at renewal | [T](https://checkthat.ai/brands/procore/reviews) (generated summary), [T](https://www.getonecrew.com/post/procore-reviews) (a competitor). Its Android app has 3.6 out of 5, against 4.6 on iPhone, on [its own page](https://www.procore.com/pricing) [O] |
| Autodesk | Expensive for a small firm, limited site report, tedious planning | [T](https://www.selecthub.com/p/construction-management-software/autodesk-build/) |
| Odoo | Real cost is the installation and the changes; each yearly version makes the custom code work again | [S](https://ventor.tech/odoo/why-odoo-works-for-thousands-but-failed-for-you/amp/), partly written by sellers |
| Graneet | Hidden price, no real phone app, rigid documents, simple planning. The 20 reviews we saw are all good | [T](https://www.skello.io/blog/avis-graneet-alternatives) (a competitor), [T](https://www.appvizer.fr/construction/btp/graneet) |
| Obat | Bugs with photos and printing, address typed twice, no link to the accounts. General mark 4.6 out of 5 | [T](https://fr.trustpilot.com/review/obat.fr), first page only |
| Products of the region | **No review seen** | — |

The same three come back: **price that is not clear, too much to learn, a phone that fails on site.** HYDRA can fail on all three.

### 3.4 The true competitor: Excel, WhatsApp and paper

| | |
|---|---|
| Who uses it | Almost certainly every future customer. **We found no Tunisian figure for construction** |
| Nearest study | 89 small contractors in South Africa, interviewed by telephone: 68 % use WhatsApp for work, some with voice notes because writing is hard, **and none uses a construction app** ([university of the Witwatersrand](https://wiredspace.wits.ac.za/bitstreams/5151ee7d-ec7a-429c-b814-9c8456d4361b/download), text read) |
| Price | Zero, and no training |
| What it does badly | A message can become a contract notice by accident, important ones are lost, and a person can delete them ([two lawyers](https://constructionmanagement.co.uk/should-we-use-whatsapp-for-site-communications/)) [O] |
| What it does better than HYDRA | Everybody knows it. Any new column takes ten seconds. It never refuses. It works on a bad network |
| How HYDRA beats it | Only where Excel **loses money**: work paid twice, an advance not taken back, a retention forgotten, a box that does not balance |

A company does not leave Excel because a product has more pages. It leaves the day the product finds money that Excel lost.

## 4. The law that changes the order

Electronic invoices were extended to **services** on 01/01/2026 (finance law 2026, article 53) [T](https://www.efatourti.tn/faq/). In December 2026 the deputies voted to move the **fines** to 01/01/2028; the duty itself stays [T](https://managers.tn/2026/12/03/facturation-electronique-les-sanctions-reportees-a-janvier-2028/). One search result says the law was published on 11/12/2026; we did not see the official journal. Suppliers of the State were already concerned (`docs/plan-metier/45`).

**No source says if hydraulic works are « services ».** It is question K-07 for the accountant. The fine of 2028 gives time; it does not remove the need for an invoice.

## 5. HYDRA, module by module

Judged on code and documents, not on use. « Keep » means: finish and prove, not extend.

| Module | Verdict | Why, and against whom |
|---|---|---|
| `cash` Trésorerie | **Keep, simplify** | The best reason to buy. Also the largest code (19,000 lines). A gérant needs four pages: to pay, boxes, bank, forecast |
| `subcontract` Sous-traitants | **Keep: first thing to sell** | Better than everything read except Almawarid, which refuses to pay above the due. HYDRA says it and lets it pass (`SubcontractorDue`) |
| `market` Marchés clients | **Keep, missing part** | Good décompte. Missing: price revision, and the invoice after it |
| `sales` Factures émises | **Missing** | Only the preparation (S1) is built. Every regional product that bills has it |
| `purchase` Achats | **Keep, freeze** | Order, delivery and invoice are compared by line: as good as the big ones. A small firm often has no order: the short path must stay the first one |
| `stock` Matériel | **Simplify** | « Given against laid » is useful for pipes. True only if every exit is written, which small firms rarely do. Start with pipes and valves |
| `field` Saisies, Pointage | **Keep, missing part** | The sheet of the day is good. Days are counted, never paid |
| `place` Avancement, carte | **Freeze** | The nicest idea, and the least proven. Seven pages of rules, no real site. Show it, do not extend it |
| `line` Tracés | **Remove** (the document) | A light version is built in `place`. Two plans for one thing will confuse the next helper |
| `project` Chantiers | **Keep** | « What is still missing » is better than the long form of Procore |
| `document` Documents | **Keep, freeze** | Folders by role are enough. No marks on plans: not our fight |
| `ticket` Signalements | **Keep** | Problem, voice and place in one record |
| `proof` Preuves du chantier (PR 319) | **Keep: show it when selling** | One metre in one paper of the subcontractor and one of the client, refused twice by the database. It is worth nothing if the site enters nothing: « 10 ml sans preuve » will be the normal sentence of the first months |
| `process` Circuits de visa, Mes actions | **Keep the inbox, simplify the rest** | One page for all that waits (PR 319) is what a gérant needs. Three ready sizes are right. The free editor should be ours, not the customer's |
| `check` Deux preuves, and the 48 controls | **Simplify** | Rich and honest. But a person warned at each step stops reading. Keep those that find money |
| `cost` Coûts par lot | **Merge later** | One page « margin of the chantier » is the question of the gérant (Graneet's strong point) |
| `letter` Courriers | **Keep, freeze** | Protects in a dispute; not a reason to buy |
| `tender` Offres | **Missing, later** | iMOZ begins there. Do it only if three companies ask |
| `controle` Contrôle caisse | **Remove after the trial** | It proves the old Excel of one company. A second company does not need this page |
| `period` Clôtures | **Keep** | The month beside the Excel depends on it |
| `trial` L'essai, soucis | **Keep one year, then hide** | It serves the test company |
| `organization`, `user` | **Keep** | Sizes and roles are right. One page of rights is enough for a small firm |
| `platform` Mise en route, partir | **Keep: show it when selling** | « Take all your data away in one press » answers the first fear of a buyer |
| Phone app (`hydra_v0`) | **Prove first** | Without a real phone on a real site, « offline » is a promise like the others |

## 6. What only HYDRA has, and what it is worth

« Alone » means: not found in the pages we read.

| Feature | Alone? | Would somebody pay? |
|---|---|---|
| Cash box with ticket, blind count and refill | Nearly (iMOZ and MAB name cash; Onsite names expenses) | **Yes.** Abroad it is rare because sites pay by card or transfer. In Tunisia cash is daily: absent for a reason that is not ours |
| Statement that the subcontractor can contest | Not found | **Yes, indirectly.** The gérant pays, for fewer quarrels. The subcontractor will not pay |
| « Who waits for whom », fair to both sides | Not found | **Maybe.** A gérant may dislike a tool that proves he was late. Ask before promising it |
| From the payment to the photo | Not found as one path | **Yes, for a tax control or a dispute.** Rarely opened. A reason to trust, not a daily use. Limits: papers validated before have no list, and an entry without « fait par » proves nothing for a subcontractor |
| One metre is never in two papers of the same side | Not found. Almawarid and others refuse too much **quantity**, which is another check | **Yes**: work paid twice is money lost, and Excel cannot see it |
| A late correction is said in the next paper | Not found | Not alone. It avoids a quarrel |
| Three quantities side by side: done, due, billed | Partly (Procore, Graneet by budget) | **Yes**: « you owe 1,000 m and billed 900 » is found money |
| What is seen never pays | A rule, not a feature | Nobody pays for it; it avoids a disaster |
| Memory of problems, pieces of a reservoir, voice on the map | Not found together | **Not proven.** Perhaps absent because sites do not fill it |
| No AI in the product | The others go the other way: Rochemère writes the voices, Bativis reads tickets, Graneet writes reports | **No customer will pay for the absence.** Keep the choice for cost and trust, but do not sell it. Show the gesture without typing instead |

## 7. The ten lessons, most useful first

| # | Lesson | From | Module |
|---|---|---|---|
| 1 | **A real month is worth more than ten features.** The products of the region are weaker in places and already in use | Swifto, MAB | `trial`, `period` |
| 2 | **Put a clear price in dinars.** The market already says 39 to 270 TND a month for a small firm. HYDRA can cost more only if it finds money. Hidden prices are a common complaint | Bativis, Swifto; Graneet | `platform` |
| 3 | **The bill must go to the end.** Work, décompte, invoice. Without it the office keeps its Word file, and Excel beside it | Swifto, iMOZ | `sales` |
| 4 | **Say what the offline phone does and does not do.** Rochemère writes the list, shows « waiting » on each card, and a button to try again. Never answer only « yes » | Rochemère, Procore | `field`, phone app |
| 5 | **Workers' money brings the daily data.** Days × rate − advances = what is left. A paper to sign, not a pay slip, and no social declaration | Bativis, Onsite | `field` |
| 6 | **Let the company choose « never above the due ».** HYDRA warns today; some gérants want a wall. The gérant can still say yes, with a reason | Almawarid | `subcontract`, `cash` |
| 7 | **First value in one hour.** Import the lists, open one site, see one true figure. A free month on one real contract sells better than a demonstration | Bativis, Rochemère | `platform` |
| 8 | **Arabic: start with the paper of the subcontractor**, then his screens, then the rest. A person must read the words first | Bativis, Almawarid, Rochemère | `subcontract`, `platform` |
| 9 | **Price revision: write the accepted amount first**, with its paper. The formula and its indexes come when a real contract needs them | Almawarid, Rochemère, Graneet | `market` |
| 10 | **Few pages, and remove what nobody opens.** « Too much to learn » is what users say of the big ones. Count the pages opened in the trial month, then hide the rest | Procore, Odoo | all, `trial` |

### The five things NOT to copy

1. **A price by user or by volume of works.** By user, the site shares one password and the proof dies. By volume, the bill rises in a good year. Take one price by company.
2. **AI that writes the report or reads the ticket.** The owner decided it (D160), and a wrong amount read by a machine destroys « exact when we pay ».
3. **Complete accounting and pay slips.** Other products and the accountant do it. Send them a clean Excel.
4. **Plans, 3D models, formal question registers and big schedules.** That is the ground of Procore and Autodesk. A small pipe-laying firm receives its plans on paper or PDF.
5. **A second WhatsApp.** Rochemère puts a chat in the site diary. Keep WhatsApp for talk, and HYDRA for what touches money, material or proof.

## 8. Proposed task lines

For the session that keeps `TASKS.md`: numbers are not reserved here. The order is the order of value.

| # | Task | Module | Size | Waits for |
|---|---|---|---|---|
| P1 | **No new module or page before T231 and T232.** Write it as a decision, so that no helper adds one | all | none | the owner |
| P2 | T231 with **two tasks taken from rivals**: open a site from an Excel, and write a day without network on a real phone | `trial`, `field` | small | 3 people |
| P3 | Invoice from a décompte (S2 of T35), printed first; the electronic file after | `sales` | medium | accountant: K-07, K-08, K-10 to K-12, K-14 |
| P4 | Setting « Payer plus que le dû »: warn, ask a reason, or refuse (`Control`) | `subcontract`, `cash` | small | — |
| P5 | The statement of the subcontractor in Arabic and French, on one sheet | `subcontract` | small | an Arabic reader |
| P6 | « Reste à payer aux ouvriers »: days × rate − advances, a paper to sign. It changes D313 | `field`, `cash` | medium | the owner's yes, the lawyer (O12) |
| P7 | Price revision as one accepted amount with its paper, in the décompte | `market` | small | one real contract |
| P8 | Pages opened during the trial, counted by page and by role, never by person; then hide the unused ones | `trial` | small | T232 |
| P9 | Close the document `line/spec.md`: say « replaced by `place` » and move what is still useful | `line`, `place` | small | — |
| P10 | One page « the offer »: a price by company in TND, one free month on one real contract, what is not included. Tested with three companies (T233) | `platform` | small | T232 |

**Questions for the owner**: do your workers receive their money from the site cash? Which contracts have a price revision? Would the first company pay 100 TND a month? 250? If it hesitates at 100, the problem is not a missing feature.

## 9. What could not be verified

- Nothing was tried. A seller's page can promise more than the program does, and « not stated » can hide a feature.
- **How many hydraulic-works companies in Tunisia use one of these products: unknown.** No source found.
- The prices of UniGes, Deluxe BTP, Almawarid, Rochemère, iMOZ and MAB. We asked for no quote.
- Official pages that refused to open: Sage Batigest, ERPNext prices. Pages missing for Autodesk: daily log, offline, bills.
- Tolteck (works offline, 19 to 25 € a month, for craftsmen) [O](https://www.tolteck.com/fr-fr/tarifs/) and Finalcad (site reports, offline) [O](https://www.orisha.com/fr/construction/logiciel/finalcad) were read, and left out: too far from this customer.
- What to do next, by a person: ask two small companies which program they opened and stopped using, and why. It will teach more than this page.
