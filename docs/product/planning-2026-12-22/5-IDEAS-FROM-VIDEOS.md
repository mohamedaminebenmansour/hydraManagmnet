# 5. Ideas from construction software and construction courses

22/12/2026. **Proposals, not approved.** Documents only, no code. The owner has not accepted the order below.
All examples are invented. The texts of the videos are not copied here: this page is a summary in our own words, with links.

## In short

1. Other construction software confirms the direction of HYDRA. The useful lesson is **how quickly a person enters a fact**, not more modules.
2. The first idea is **« Qui bloque quoi »** (document [6](6-QUI-BLOQUE-QUOI.md)): who must act, on what, since when.
3. The daily site sheet stays where it is, **T59, after the trial**. This page gives it a precise content.
4. The most useful lesson of the courses is **cost against work done, per lot**.

## Ideas, in the proposed order

| # | Idea | Why | What HYDRA has today | When (proposed) | Task |
|---|---|---|---|---|---|
| 1 | **« Qui bloque quoi »** | The gérant knows whom to call | « Mes actions », without the name of the person | Before or after the trial: owner's choice | T60 |
| 2 | **« À classer »** line on the home page: payments without a lot | Unclassified costs make every margin wrong; correct them each week, not at the end of the month | A banner in « Coûts par lot » and a control at month close | With T60 | T60 |
| 3 | **Monday report sent by itself** by e-mail | A report nobody has to fetch gets read | The PDF exists (`MondayPdf`), downloaded by hand; no scheduled sending | After the trial | T61 |
| 4 | **« Dossier de départ »**: what is missing on a new site (team, bordereau, contract, starting balances) | A site that starts incomplete gives wrong figures later | A site wizard in four steps; nothing lists what is still missing | After the trial | T62 |
| 5 | **Usual suppliers of the site first** in « Saisie de terrain », then « Autre » | Less typing on the phone, less matching at the office | The name is free text; the office matches it later | With T59 | T59 |
| 6 | **Cost against work done, per lot** | Invented example: 60 % of the price is spent and only 35 % of the work is done, so the lot is losing money and there is still time to act | A margin for the whole site, up to the last décompte (`ClientMargin`) | After the trial | T63 |
| 7 | **Register of extra works and client delays** | Work done without a written trace is often not paid | Nothing. Already foreseen: M13-8 (doc `13`), R15 deadline counter (doc `26`) | After the trial | T64 |
| 8 | **Client décomptes in « Prévision »**, and dates to recover retentions and cautions | This money is forgotten when nobody has the date | Retentions are computed, but have no recovery date and are not in the forecast | After the trial | T65 |
| 9 | **Daily rate of own machines** | Without it, a site that uses the company's machines looks cheaper than it is | Nothing | With T59 | T59 |

Caution for idea 6: pipes are bought before they are laid. Material bought and not yet laid must be shown apart, otherwise the lot looks like a loss.

**During the trial, without code:** for each extra work or day lost because of the client, open a « Signalement » with a photo the same day.
After a month, the number of these tells whether idea 7 is needed.

## « Fiche du jour »: content proposed for T59

Condition unchanged: only if the site manager of the trial says it is useful after two weeks. Spec first.

- **Four sections only**: photos, workers, machines, quantities.
- **Rows for people and machines**: one tap « 8 h pour tous », then only the exceptions.
- **A stopped machine asks why**, in one tap: « En panne », « En attente », « Pluie ».
- **Suggested quantity** accepted in one tap. It comes from a written rule named on the screen, never from a guess (D160).
- **« Copier hier »** copies people and machines, never the photos.
- **Weak network**: entries stay on the phone with a « non envoyé » mark, and one button « Tout envoyer ».
- **The site manager gets something back at once**: « 120 m posés sur 400 m prévus ». Quantities, never costs.

Today HYDRA has three kinds of site entry (`site_entry`: reception, work, cash), one event at a time, photo first.
It has no worker days, no machine hours and no entry without network.

Open question for the owner: may a person use the dictation of the phone's own keyboard? D160 forbids speech recognition in HYDRA.
Proposed: notes only, never amounts.

## What we leave out

| Seen elsewhere | Why not |
|---|---|
| Free report builder | Long to learn. The Excel export of every list is enough |
| Automatic reading of drawings, photos or invoices | Forbidden by D160 |
| Daily log with about twenty sections | Nobody on a small site fills it |
| Planning software with dependencies, risk register, quality and design modules | Not a need seen on our sites so far |
| Earned-value indicators (CPI, SPI) | Idea 6 says the same thing in words the gérant uses |
| Cost by section of the site | Split a large lot into smaller lots instead |

Already in HYDRA, so nothing to add: site dashboard, document revisions with the current one marked, roles per site,
Excel export, history of changes, comparison of order, delivery and invoice (T23).

## Tunisian rules to respect for ideas 7 and 8

Source: [décret 2014-1039](https://legislation-securite.tn/latest-laws/decret-n-2014-1039-du-13-mars-2014-portant-reglementation-des-marches-publics/).

- Art. 83: a deadline changes only by avenant.
- Art. 84 and 85: beyond a variation of 20 %, or a change of nature, a projet d'avenant goes to the commission first.
- Art. 86: delay caused by the public buyer, or major changes, may be compensated, on a costed request with proofs.

The courses mention a 48-hour notice: it is a foreign rule. The notice period of each cahier des charges must be read.
Not checked: CCAG and suspension rules. The decree is
[being rewritten](https://businessnews.com.tn/2026/12/15/marches-publics-un-nouveau-decret-pour-accelerer-les-projets-et-soulager-les-entreprises/1433875/),
so rates and periods must be dated parameters.

## Sources, and how far each was read

| Source | Read how |
|---|---|
| [HeavyJob mobile 101](https://www.youtube.com/watch?v=JEoh1R0VNQQ) (2017), [product page](https://hcss.com/products/time-card-software) | Detailed notes of the text, page read |
| [Raken, short film](https://www.youtube.com/watch?v=zcgaYd6Yf-Q), [help: copy a past day](https://help.rakenapp.com/en/articles/14212130-how-to-copy-work-logs-and-time-cards-in-raken) | Notes, page read |
| Procore, project manager training of a public roads department (90 min) and a project setup webinar (20 min) | Both texts read in full; the exact video links are not confirmed |
| Procore help: [daily log types](https://v2.support.procore.com/product-manuals/daily-log-project/tutorials/daily-log-types), [copy a daily log](https://support.procore.com/procore-mobile-android/user-guide/daily-log-android/tutorials/copy-a-daily-log-android) | Pages read |
| [CompanyCam guide](https://www.companycam.com/blog/beginners-guide-to-companycam), [Fieldwire on mobile](https://www.fieldwire.com/support/fieldwire-on-mobile), [Odoo: control of bills](https://www.odoo.com/documentation/19.0/applications/inventory_and_mrp/purchase/manage_deals/control_bills.html) | Pages read, videos not watched |
| Courses given by the owner: job costing (two), project controls | Read closely |
| Courses: contract administration, estimating | Money chapters read |
| Courses: risk, quality, design, scheduling | Only searched for money ideas |
