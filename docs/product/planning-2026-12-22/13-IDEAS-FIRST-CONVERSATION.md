# The owner's first conversation (July 2026), reviewed

Written on 24/12/2026 by account2. Documents only. **Opinions of Claude, not approved.** Nothing here is a task until `TASKS.md` says so.
Source: a long conversation of the owner with another AI, before HYDRA existed. It is private: no name, no amount, no link here.
The owner's own words (field facts, ideas) are the valuable part. The answers of the other AI were checked, not trusted.

## 1. The main finding

The first need was: **« my sites are far apart, I cannot see what was done today, and I lose hours looking for photos and voice notes »**.
HYDRA became strong on another need, money. In the code of 24/12/2026 there is still **no page that shows one day of one site**:
no journal de chantier, and the phone app is not connected. The entries, photos, stops and deliveries it would show do exist.
→ The trial month must answer both needs. Otherwise the office uses HYDRA and the site stays on WhatsApp.

## 2. Ideas worth keeping

« Checked » = searched in the code and the documents on 24/12/2026.

| # | Idea | Gain, for whom | Checked | Proposal |
|---|---|---|---|---|
| 1 | **The day of a site on one page**: photos, work, deliveries, stops, what is missing; one PDF to share | Owner, project manager: no more searching. Site manager: proof of the work | In `VISION.md` (`site-diary`) and T59, not built | Read-only page on data that exists. Decide with T59 after two weeks of trial |
| 2 | **Test by hand before coding**: one team leader sends photo + step + metres; one person types it in « Nouvelle saisie » | Answers question 2 of document 8 §9 at almost no cost | The page exists | Do it in the first two weeks of the trial |
| 3 | **Proven or deduced**: closing the last chamber marks the ones before it as done | Site manager: less entry. Money: safe, because deduced is not accepted | Not found in the specification of the line | Add to T89: a deduced section has its own colour and never enters an attachement |
| 4 | **Kit of a chamber type**: the list of parts for one chamber | Storekeeper: right parts, one exit. Estimator: theoretical quantity | Not found. `docs/plan-metier/12` has the material list of an article | With T41, as a list the company edits. No fixed list in the code |
| 5 | **Days of stock left against the supplier's delay** | Buyer: orders before the stop | No minimum and no days left in the `stock` code. Late deliveries are shown | After one month of true exits; before, the figure is false |
| 6 | **Count a few articles** after a delivery, instead of a yearly inventory | Storekeeper: small effort. Owner: a stock that is true | In `roles/magasinier.md`, not built | With T41 |
| 7 | **Loss with its cause and a photo**: broken, cut, stolen, returned | Storekeeper and site manager: covered on the day. Owner: the cost | Returns and losses in `42`; a stock move has no cause today | With T41. Needed before any gap is shown |
| 8 | **Next three weeks**: what blocks each work (material, machine, paper, access) | Project manager: removes the obstacle before the day | Planned as « weekly plan » (document 8 §7) | Keep simple: a list of works and their obstacles, no Gantt |
| 9 | **True cost and time of a finished work** (reservoir by stage, network by km) to price the next one | Estimator, owner | T63 (cost against work done) and `42` | Start by hand from one finished site; T63 gives the data later |
| 10 | **Before / after photos of the defects** at the end of a site, one PDF for the client | The company: earlier acceptance, so earlier return of the guarantee | Signalements « Réserve » have before and after photos; no PDF for the client found | Small: one PDF. Good candidate if the trial site is finishing |
| 11 | **A trainee as the link between site and office** during the trial | Site manager types less; the company sees a future engineer at work | Not found anywhere | Decision of the company, no code. See §5 |

## 3. By role

| Role | What the conversation teaches | What would make them stop |
|---|---|---|
| Gérant | Wants exceptions, not thirty photos. Wants to compare the sites | An alarm that is wrong twice |
| Chef de chantier | Uses it if it **protects** them: « no material since 9:00 », with a photo | Being followed; typing at 17:00 |
| Magasinier | Is accused when something is missing. A signed exit moves the responsibility | A gap shown without a way to explain it |
| Sous-traitant | Gives data if it leads to payment | A secret score |
| Conducteur / ingénieur | Needs levels from the survey, and what blocks next week | A percentage that nobody can prove |
| Finance | A photo is not a quantity. Only accepted quantities become money | Progress and money that disagree |
| Études de prix | Wants the true quantity and time of the last similar work | Averages without the site conditions |

## 4. Bad advice, do not follow

| Advice | Why not |
|---|---|
| Block the reports of a client who has not paid | These are the client's proofs for its own disputes. Stop new entries after notice; **reading and export stay open** |
| 15 % gap = theft, one threshold for all | A gap has five innocent causes: cuts, breakage, wrong measure, late entry, return not written. Tolerance per family, and a question (document 8 §7) |
| Hide the gap from the site manager | They learn it from the first quarrel, and the entries stop. Show it to them first, so that they explain |
| No login on the site phone | Then nobody signed anything, and the photo proves nothing about who |
| Levels from Google Earth for the pipes | Errors of about 2 m measured (§5). A sewer falls by a few millimetres per metre. Levels come from the survey |
| Phone must be within 5 m | A phone's GPS is wrong by 5 to 10 m (document 8 §8) |
| Unofficial WhatsApp sender | Against WhatsApp's terms; the number can be banned. Use « Partager », or the official service |
| Score of foremen and subcontractors | Hides the reasons. Show facts: late, refused, redone |
| Do not look at Odoo | Wrong: it is what the customer compares with. Look at it for one hour |
| « 50 % », « 85 % » chances of success, « no competitor » | Invented numbers. At least five products target this market (§5) |
| Voice turned into text by an AI | D160: the recording is kept, nothing is transcribed |

## 5. What the research says

| Subject | Found | Confidence |
|---|---|---|
| Google Earth levels | RMSE 2.79 m against levelling ([FIG 2019](https://fig.net/resources/proceedings/fig_proceedings/fig2019/papers/ts05f/TS05F_chigbu_okezie_et_al_10129.pdf)); 2.27 m on roads ([PLOS One 2017](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC5405931/)) | Good |
| Looking ahead and removing obstacles | More work made ready → more of the week's plan done ([UC study](https://escholarship.org/content/qt1wr2c7mv/qt1wr2c7mv_noSplash_92155f1a8d9ae00eccc8eb5a5d9e49de.pdf)). Simulation and cases; no productivity figure found | Medium |
| Material losses | 5 to 10 % of materials wasted in general, about 5 % for building pipes ([PSYCON](https://openresearch.lsbu.ac.uk/download/1ca43260b9a6acfefc4b32aa6efaf4a1ff7a49c2f1060e8411eadd13b2ba6763/277889/PSYCON3_paper_17.pdf)). **Nothing found on theft, nor on buried networks** | Weak: measure our own |
| People on site refuse software | 61 % of 153 North American contractors put worker acceptance in their top three obstacles ([Dodge 2018](https://www.constructiondive.com/news/dodge-worker-acceptance-it-integration-top-challenges-to-construction-tec/524111/)) | Medium, other country |
| Personal data | The law of 2004 stays in force; a bill to replace it (095/2025) was in committee in 2026 ([WMC](https://www.webmanagercenter.com/2026/02/23/562193/tunisie-vers-un-nouveau-cadre-legal-pour-renforcer-la-protection-des-donnees-personnelles/)). Photos and positions of workers: declaration to INPDP, lawyer first (O12) | Good on the state, not on the details |
| Competitors in Tunisia | [Swifto](https://www.swifto.io/pages/solutions/erp-btp.html), [UniGes Chantier](https://unilog.tn/nos-produits/batiment-et-travaux-publics/), [Megasoft](https://www.megasofterp.com/logiciel-gestion-de-chantier-tunisie/), [eFactureTN](https://efacturetn.com/fr/facture-electronique-btp-construction), [Bativis](https://bativis.com/) (works offline). Read on their sites, not tried. None seen on hydraulic networks | Medium |
| WhatsApp | Automated sending outside the official service breaks the terms ([WhatsApp](https://faq.whatsapp.com/5957850900902049/?locale=en_US)) | Good |
| Trainee contract (CIVP, ex-SIVP) | 12 months, company adds at least 150 TND per month ([Idaraty](https://idaraty.tn/fr/procedures/obtention-de-contrat-de-stage-dinitiation-a-la-vie-professionnelle-sivp)). Renewal may have ended on 01/10/2025 ([AllAfrica](https://fr.allafrica.com/stories/202509120642.html)): ask ANETI | Medium |

## 6. Order proposed

1. **Now, no code**: ideas 2 and 9 (by hand, from one finished site), and one hour looking at Odoo and Bativis.
2. **In T89, documents**: idea 3.
3. **During the trial**: decide idea 1 with T59; idea 10 if the site is finishing.
4. **After one month of true stock moves**: 7, then 6, 4, 5, inside T41. This order matters: without 7, every gap looks like a fault.
5. **Later**: idea 8, then a library of mistakes, which needs a year of data.
